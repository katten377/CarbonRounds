import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

public enum ContestAPIError: Error, LocalizedError, Equatable, Sendable {
    case httpStatus(Int)
    case invalidResponse
    case apiFailure
    case emptyHistory
    case duplicateContest(Int)
    case invalidContest(Int)
    case oversizedResponse

    public var errorDescription: String? {
        switch self {
        case .httpStatus(let code): return "Codeforces: HTTP \(code)"
        case .invalidResponse: return "Некорректный ответ Codeforces"
        case .apiFailure: return "Codeforces не вернул расписание"
        case .emptyHistory: return "Codeforces вернул пустой список"
        case .duplicateContest: return "Противоречивые данные о соревновании"
        case .invalidContest: return "Некорректные данные соревнования"
        case .oversizedResponse: return "Слишком большой ответ Codeforces"
        }
    }
}

final class CodeforcesRedirectDelegate: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse, newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        // A schedule request is one read of the exact API endpoint. Do not follow
        // any redirect, including a self-redirect that would bypass rate limiting.
        completionHandler(nil)
    }
}
/// Anonymous, read-only exchange with the official Codeforces API. No stored cookies,
/// account data, paid APIs or retry loops. Concurrent requests share one in-flight fetch.
public actor ContestAPI {
    public static let endpoint = URL(string: "https://codeforces.com/api/contest.list?gym=false")!
    private let session: URLSession
    private let testTransport: Bool
    private var lastAttempt: ContinuousClock.Instant?
    private var inFlight: Task<[Contest], Error>?

    public init(session: URLSession? = nil) {
        testTransport = session != nil
        if let session = session {
            self.session = session
        } else {
            let config = URLSessionConfiguration.ephemeral
            config.httpCookieStorage = nil
            config.httpShouldSetCookies = false
            config.urlCredentialStorage = nil
            config.urlCache = nil
            config.requestCachePolicy = .reloadIgnoringLocalCacheData
            config.timeoutIntervalForRequest = 12
            config.timeoutIntervalForResource = 20
            self.session = URLSession(configuration: config, delegate: CodeforcesRedirectDelegate(), delegateQueue: nil)
        }
    }

    public func fetchContests() async throws -> [Contest] {
        if let inFlight { return try await inFlight.value }
        let clock = ContinuousClock()
        let minimumInterval = Duration.milliseconds(2500)
        let previousAttempt = lastAttempt
        let session = self.session
        let testTransport = self.testTransport
        let task = Task<[Contest], Error> {
            // Official rate limit is one request per two seconds. Use a monotonic clock.
            if let previousAttempt {
                let earliest = previousAttempt.advanced(by: minimumInterval)
                if earliest > clock.now {
                    try await clock.sleep(until: earliest)
                }
            }
            self.lastAttempt = clock.now
            var request = URLRequest(url: Self.endpoint)
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            request.setValue("CarbonRounds/1.0.3 iOS", forHTTPHeaderField: "User-Agent")
            let limit = 32 * 1024 * 1024
            if testTransport {
                let (data, response) = try await session.data(for: request)
                try Self.validate(response)
                return try Self.decode(data)
            }
            #if canImport(FoundationNetworking)
            let (data, response) = try await session.data(for: request)
            try Self.validate(response)
            return try Self.decode(data)
            #else
            let (bytes, response) = try await session.bytes(for: request)
            defer { bytes.task.cancel() }
            try Self.validate(response)
            guard response.expectedContentLength < 0 ||
                  response.expectedContentLength <= Int64(limit) else {
                throw ContestAPIError.oversizedResponse
            }
            var data = Data()
            if response.expectedContentLength > 0 {
                data.reserveCapacity(Int(response.expectedContentLength))
            }
            for try await byte in bytes {
                guard data.count < limit else { throw ContestAPIError.oversizedResponse }
                data.append(byte)
            }
            return try Self.decode(data)
            #endif
        }
        inFlight = task
        defer { inFlight = nil }
        return try await task.value
    }

    private nonisolated static func validate(_ response: URLResponse) throws {
        guard let http = response as? HTTPURLResponse,
              http.url == endpoint else { throw ContestAPIError.invalidResponse }
        guard http.statusCode == 200 else {
            throw ContestAPIError.httpStatus(http.statusCode)
        }
    }

    private struct Reply: Decodable {
        let status: String
        let result: [Row]?
    }

    private struct Row: Decodable {
        let contest: Contest?
        let historicalID: Int?
        let phase: String
        enum CodingKeys: String, CodingKey { case phase, id }
        init(from decoder: Decoder) throws {
            let container = try decoder.container(keyedBy: CodingKeys.self)
            let decodedPhase = try container.decode(String.self, forKey: .phase)
            phase = decodedPhase
            switch decodedPhase {
            case "BEFORE":
                contest = try Contest(from: decoder)
                historicalID = nil
            case "CODING", "PENDING_SYSTEM_TEST", "SYSTEM_TEST", "FINISHED":
                contest = nil
                // Historical rows do not need the full Contest schema. An
                // absent ID is acceptable, but an explicitly malformed ID is not.
                if container.contains(.id) {
                    guard let id = try? container.decode(Int.self, forKey: .id), id > 0 else {
                        throw ContestAPIError.invalidResponse
                    }
                    historicalID = id
                } else {
                    historicalID = nil
                }
            default:
                throw ContestAPIError.invalidResponse
            }
        }
    }

    /// Rejects an incomplete or contradictory response instead of poisoning the last-good cache.
    /// An actual nonempty history containing no upcoming contests is a valid empty schedule.
    public nonisolated static func decode(_ data: Data) throws -> [Contest] {
        guard data.count <= 32 * 1024 * 1024 else { throw ContestAPIError.oversizedResponse }
        let reply = try JSONDecoder().decode(Reply.self, from: data)
        guard reply.status == "OK" else { throw ContestAPIError.apiFailure }
        guard let rows = reply.result, !rows.isEmpty else { throw ContestAPIError.emptyHistory }
        var entries: [Int: Contest] = [:]
        var historicalPhases: [Int: String] = [:]
        for row in rows {
            if let id = row.historicalID {
                guard entries[id] == nil else { throw ContestAPIError.duplicateContest(id) }
                if let previous = historicalPhases[id], previous != row.phase {
                    throw ContestAPIError.duplicateContest(id)
                }
                historicalPhases[id] = row.phase
                continue
            }
            guard let contest = row.contest else { continue }
            guard contest.id > 0, contest.durationSeconds > 0,
                  !contest.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                  contest.name.utf8.count <= 4096, contest.type.utf8.count <= 128,
                  !contest.type.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                  contest.startTimeSeconds == nil || contest.startDate != nil else {
                throw ContestAPIError.invalidContest(contest.id)
            }
            guard historicalPhases[contest.id] == nil else {
                throw ContestAPIError.duplicateContest(contest.id)
            }
            if let existing = entries[contest.id], existing != contest {
                throw ContestAPIError.duplicateContest(contest.id)
            }
            entries[contest.id] = contest
        }
        return entries.values.sorted(by: Contest.chronological)
    }
}
