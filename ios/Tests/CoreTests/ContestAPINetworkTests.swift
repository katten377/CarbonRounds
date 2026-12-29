import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif
import XCTest
@testable import CarbonRoundsCore

/// Intercepts *every* request of the test URLSession. No DNS, sockets, user sessions or
/// production Codeforces traffic are involved in this suite.
private final class StubCodeforcesProtocol: URLProtocol, @unchecked Sendable {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard request.url == ContestAPI.endpoint,
              request.httpMethod == "GET" || request.httpMethod == nil,
              request.value(forHTTPHeaderField: "Cookie") == nil,
              request.value(forHTTPHeaderField: "Authorization") == nil else {
            client?.urlProtocol(self, didFailWithError: URLError(.unsupportedURL))
            return
        }
        let body = """
        {"status":"OK","result":[{"phase":"BEFORE","id":9,"name":"Offline test","type":"CF","startTimeSeconds":2000000000,"durationSeconds":7200}]}
        """
        let data = Data(body.utf8)
        let response = HTTPURLResponse(url: ContestAPI.endpoint, statusCode: 200,
                                       httpVersion: "HTTP/1.1",
                                       headerFields: ["Content-Type": "application/json"])!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: data)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

private final class UnavailableCodeforcesProtocol: URLProtocol, @unchecked Sendable {
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        let response = HTTPURLResponse(url: ContestAPI.endpoint, statusCode: 503,
                                       httpVersion: "HTTP/1.1", headerFields: nil)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}

final class ContestAPINetworkTests: XCTestCase {
    private func session(_ protocolClass: AnyClass) -> URLSession {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [protocolClass]
        configuration.httpCookieStorage = nil
        configuration.urlCredentialStorage = nil
        return URLSession(configuration: configuration)
    }

    func testAnonymousReadOnlyEndpointWithMockTransport() async throws {
        let session = session(StubCodeforcesProtocol.self)
        defer { session.invalidateAndCancel() }
        let api = ContestAPI(session: session)
        let contests = try await api.fetchContests()
        XCTAssertEqual(contests.map(\.id), [9])
        XCTAssertEqual(contests.first?.name, "Offline test")
    }

    func testHTTPUnavailableStaysAnErrorRatherThanEmptySuccess() async throws {
        let session = session(UnavailableCodeforcesProtocol.self)
        defer { session.invalidateAndCancel() }
        let api = ContestAPI(session: session)
        do {
            _ = try await api.fetchContests()
            XCTFail("503 must not overwrite the last-good schedule")
        } catch ContestAPIError.httpStatus(let status) {
            XCTAssertEqual(status, 503)
        }
    }
}
