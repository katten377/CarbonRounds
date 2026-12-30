import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import XCTest
@testable import CarbonRoundsCore

/// Offline response that looks like a valid schedule but is only a Partial Content reply.
private final class PartialContestProtocol: URLProtocol, @unchecked Sendable {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let response = HTTPURLResponse(url: ContestAPI.endpoint, statusCode: 206,
                                       httpVersion: "HTTP/1.1",
                                       headerFields: ["Content-Type": "application/json"])!
        let body = #"{"status":"OK","result":[{"phase":"BEFORE","id":9,"name":"Partial","type":"CF","startTimeSeconds":2000000000,"durationSeconds":7200}]}"#
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(body.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

final class ContestAPIIntegrityTests: XCTestCase {
    private let upcoming = #"{"phase":"BEFORE","id":9,"name":"Round","type":"CF","startTimeSeconds":2000000000,"durationSeconds":7200}"#

    private func decode(_ rows: [String]) throws -> [Contest] {
        let json = "{\"status\":\"OK\",\"result\":[\(rows.joined(separator: ","))]}"
        return try ContestAPI.decode(Data(json.utf8))
    }

    func testMixedPhaseDuplicateRejectsBothInputOrders() {
        for phase in ["CODING", "PENDING_SYSTEM_TEST", "SYSTEM_TEST", "FINISHED"] {
            let historical = "{\"phase\":\"\(phase)\",\"id\":9}"
            for rows in [[upcoming, historical], [historical, upcoming]] {
                XCTAssertThrowsError(try decode(rows)) { error in
                    XCTAssertEqual(error as? ContestAPIError, .duplicateContest(9))
                }
            }
        }
    }

    func testMinimalHistoryWithoutIDAndDifferentHistoricalIDsStillDecode() throws {
        let history = [#"{"phase":"FINISHED"}"#,
                       #"{"phase":"FINISHED","id":10}"#,
                       #"{"phase":"CODING","id":11}"#]
        XCTAssertEqual(try decode(history), [])
        XCTAssertEqual(try decode(history + [upcoming]).map(\.id), [9])
        XCTAssertEqual(try decode([upcoming, upcoming]).map(\.id), [9])
    }

    func testConflictingHistoricalPhasesDoNotBecomeAnEmptySchedule() throws {
        let phases = ["CODING", "PENDING_SYSTEM_TEST", "SYSTEM_TEST", "FINISHED"]
        for first in phases {
            let one = "{\"phase\":\"\(first)\",\"id\":10}"
            XCTAssertEqual(try decode([one, one]), [])
            for second in phases where first != second {
                let other = "{\"phase\":\"\(second)\",\"id\":10}"
                for rows in [[one, other], [other, one], [upcoming, one, other]] {
                    XCTAssertThrowsError(try decode(rows)) { error in
                        XCTAssertEqual(error as? ContestAPIError, .duplicateContest(10))
                    }
                }
            }
        }
    }

    func testExplicitMalformedHistoricalIDsRejectTheResponse() {
        for invalid in ["null", #""legacy""#, "9.5", "0", "-1", "true", "999999999999999999999999"] {
            let history = #"{"phase":"FINISHED","id":\#(invalid)}"#
            XCTAssertThrowsError(try decode([history]), invalid)
            XCTAssertThrowsError(try decode([upcoming, history]), invalid)
        }
    }

    func testPartialHTTPResponseCannotBecomeAnAcceptedSchedule() async throws {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [PartialContestProtocol.self]
        let session = URLSession(configuration: configuration)
        defer { session.invalidateAndCancel() }
        let api = ContestAPI(session: session)
        do {
            _ = try await api.fetchContests()
            XCTFail("HTTP 206 must not replace the last-good schedule")
        } catch ContestAPIError.httpStatus(let status) {
            XCTAssertEqual(status, 206)
        }
    }

    func testRedirectDelegateRejectsSelfRedirectAndUnexpectedEndpoint() {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [PartialContestProtocol.self]
        let session = URLSession(configuration: configuration)
        let task = session.dataTask(with: ContestAPI.endpoint)
        defer { task.cancel(); session.invalidateAndCancel() }
        let delegate = CodeforcesRedirectDelegate()
        let response = HTTPURLResponse(url: ContestAPI.endpoint, statusCode: 302,
                                       httpVersion: "HTTP/1.1", headerFields: nil)!
        // The task is never resumed; exercise the actual delegate without network access.
        for url in [ContestAPI.endpoint, URL(string: "https://example.invalid/")!] {
            var called = false
            delegate.urlSession(session, task: task, willPerformHTTPRedirection: response,
                                newRequest: URLRequest(url: url)) { request in
                called = true
                XCTAssertNil(request)
            }
            XCTAssertTrue(called)
        }
    }
}
