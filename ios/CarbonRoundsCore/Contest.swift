import Foundation

/// A public Codeforces contest. There is deliberately no account/session material here.
public struct Contest: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let id: Int
    public let name: String
    public let type: String
    public let phase: String
    public let startTimeSeconds: Int64?
    public let durationSeconds: Int64

    public init(id: Int, name: String, type: String = "CF", phase: String = "BEFORE",
                startTimeSeconds: Int64?, durationSeconds: Int64) {
        self.id = id
        self.name = name
        self.type = type
        self.phase = phase
        self.startTimeSeconds = startTimeSeconds
        self.durationSeconds = durationSeconds
    }

    /// Unix timestamps are absolute; local calendar conversion occurs only at display/digest time.
    public var startDate: Date? {
        guard let seconds = startTimeSeconds, seconds > 0, seconds <= 253_402_300_799 else {
            return nil
        }
        return Date(timeIntervalSince1970: TimeInterval(seconds))
    }

    /// Registration takes place on the official site, never through an unofficial registration API.
    public var contestURL: URL { URL(string: "https://codeforces.com/contest/\(id)")! }
    public var registrationURL: URL { URL(string: "https://codeforces.com/contestRegistration/\(id)")! }

    public var occurrenceID: String? {
        guard startDate != nil, let start = startTimeSeconds else { return nil }
        return "\(id)@\(start)"
    }

    public func remainingSeconds(at now: Date) -> Int64? {
        guard let start = startDate else { return nil }
        return Int64(max(0, min(Double(Int64.max / 2), ceil(start.timeIntervalSince(now)))))
    }

    static func chronological(_ a: Self, _ b: Self) -> Bool {
        switch (a.startDate, b.startDate) {
        case let (.some(lhs), .some(rhs)) where lhs != rhs: return lhs < rhs
        case (.some, .none): return true
        case (.none, .some): return false
        default: return a.id < b.id
        }
    }
}

public struct ContestDayGroup: Equatable, Identifiable, Sendable {
    /// Nil for a contest whose date has not been announced.
    public let date: Date?
    public let contests: [Contest]
    public var id: String {
        date.map { "day:\(Int64($0.timeIntervalSince1970))" } ?? "unscheduled"
    }

    public init(date: Date?, contests: [Contest]) {
        self.date = date
        self.contests = contests
    }
}

public enum ContestSchedule {
    /// Excludes started rounds, not user-skipped ones. An untimed round remains discoverable
    /// but can never generate a notification or acquire an invented start time.
    public static func groups(contests: [Contest], now: Date = Date(),
                              calendar: Calendar = .current) -> [ContestDayGroup] {
        let upcoming = contests.filter {
            $0.phase == "BEFORE" && ($0.startDate.map { $0 > now } ?? ($0.startTimeSeconds == nil))
        }.sorted(by: Contest.chronological)
        var groups: [Date: [Contest]] = [:]
        var unscheduled: [Contest] = []
        for contest in upcoming {
            if let date = contest.startDate {
                groups[calendar.startOfDay(for: date), default: []].append(contest)
            } else {
                unscheduled.append(contest)
            }
        }
        var result = groups.keys.sorted().map {
            ContestDayGroup(date: $0, contests: groups[$0] ?? [])
        }
        if !unscheduled.isEmpty { result.append(ContestDayGroup(date: nil, contests: unscheduled)) }
        return result
    }
}
