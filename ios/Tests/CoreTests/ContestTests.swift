import Foundation
import XCTest
@testable import CarbonRoundsCore

final class ContestTests: XCTestCase {
    private func decode(_ text: String) throws -> [Contest] {
        try ContestAPI.decode(Data(text.utf8))
    }

    private func row(id: Int, start: String = ",\"startTimeSeconds\": 2000000000",
                     name: String = "Round", duration: String = "7200") -> String {
        """
        {"id": \(id), "name": "\(name)", "type": "CF", "phase": "BEFORE", "durationSeconds": \(duration)\(start)}
        """
    }

    func testDecodeSortsAndKeepsUntimed() throws {
        let data = """
        {"status":"OK","result":[
        \(row(id: 1, start: "")),
        {"phase":"FINISHED"},
        \(row(id: 2, start: ",\"startTimeSeconds\": 1900000000")),
        \(row(id: 3)),
        \(row(id: 4, start: ",\"startTimeSeconds\": null"))
        ]}
        """
        let contests = try decode(data)
        XCTAssertEqual(contests.map(\.id), [2, 3, 1, 4])
        XCTAssertNil(contests[2].startDate)
        XCTAssertNil(contests[3].startDate)
        XCTAssertEqual(contests[0].registrationURL.absoluteString, "https://codeforces.com/contestRegistration/2")
        XCTAssertEqual(contests[0].contestURL.absoluteString, "https://codeforces.com/contest/2")
    }

    func testAPIRejectsMissingHistoryButAcceptsHistoryOnly() throws {
        XCTAssertThrowsError(try decode("{\"status\":\"FAILED\",\"comment\":\"retry later\"}"))
        XCTAssertThrowsError(try decode("{\"status\":\"OK\",\"result\":[]}"))
        XCTAssertThrowsError(try decode("{\"status\":\"OK\"}"))
        XCTAssertThrowsError(try decode("{\"status\":\"OK\",\"result\": [{\"phase\":\"UNKNOWN\"}]}"))
        XCTAssertEqual(try decode("{\"status\":\"OK\",\"result\":[{\"phase\":\"FINISHED\"}]}"), [])
    }

    func testBadUpcomingRecordRejectsEntireResponse() {
        let badRows = [
            row(id: -1), row(id: 1, name: " "), row(id: 2, duration: "0"),
            row(id: 3, duration: "\"7200\""), row(id: 4, start: ",\"startTimeSeconds\": -1"),
            row(id: 5, start: ",\"startTimeSeconds\": 9999999999999"),
            row(id: 6, start: ",\"startTimeSeconds\": \"tomorrow\"")
        ]
        for bad in badRows {
            XCTAssertThrowsError(try decode("""
                {"status":"OK","result":[\(row(id: 19)),\(bad)]}
                """), "Should reject: \(bad)")
        }
    }

    func testDuplicateIdenticalCoalescesConflictingRejects() throws {
        XCTAssertEqual(try decode("{\"status\":\"OK\",\"result\":[\(row(id: 8)),\(row(id: 8))]}").count, 1)
        XCTAssertThrowsError(try decode("""
            {"status":"OK","result":[\(row(id: 8)),\(row(id: 8, name: "Changed"))]}
            """))
    }

    func testGroupsUsingLocalCalendarAndNoInventedDate() {
        let now = Date(timeIntervalSince1970: 1_767_225_600)
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 3 * 3600)!
        let first = Contest(id: 1, name: "A", startTimeSeconds: Int64(now.timeIntervalSince1970 + 600),
                            durationSeconds: 100)
        let second = Contest(id: 2, name: "B", startTimeSeconds: Int64(now.timeIntervalSince1970 + 90_000),
                             durationSeconds: 100)
        let past = Contest(id: 3, name: "C", startTimeSeconds: Int64(now.timeIntervalSince1970 - 20),
                           durationSeconds: 100)
        let unknown = Contest(id: 4, name: "D", startTimeSeconds: nil, durationSeconds: 100)
        let invalid = Contest(id: 5, name: "E", startTimeSeconds: -100, durationSeconds: 100)
        let finished = Contest(id: 6, name: "F", phase: "FINISHED",
                                startTimeSeconds: Int64(now.timeIntervalSince1970 + 500), durationSeconds: 100)
        let groups = ContestSchedule.groups(contests: [unknown, finished, invalid, second, past, first],
                                            now: now, calendar: calendar)
        XCTAssertEqual(groups.map { $0.contests.map(\.id) }, [[1], [2], [4]])
        XCTAssertEqual(groups.first?.date, calendar.startOfDay(for: first.startDate!))
        XCTAssertNil(groups.last?.date)
        XCTAssertEqual(first.remainingSeconds(at: now), 600)
        XCTAssertEqual(first.remainingSeconds(at: now.addingTimeInterval(601)), 0)
        XCTAssertNil(unknown.remainingSeconds(at: now))
    }

    func testFailedDecodeLeavesLastGoodCacheAndFreshSandboxStartsEmpty() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let file = directory.appendingPathComponent("state.json")
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = LocalStore(fileURL: file)
        let previous = StoredState(contests: [Contest(id: 1, name: "Cached", startTimeSeconds: 2_000_000_000,
                                                     durationSeconds: 7200)],
                                   settings: AppSettings(skippedIDs: [1]), lastRefreshed: Date(timeIntervalSince1970: 100))
        try store.save(previous)
        let before = try Data(contentsOf: file)
        XCTAssertThrowsError(try ContestAPI.decode(Data("{\"status\":\"FAILED\"}".utf8)))
        XCTAssertEqual(try store.load(), previous)
        XCTAssertEqual(try Data(contentsOf: file), before)
        // Removing the local app sandbox is equivalent to a clean installation for this store.
        try FileManager.default.removeItem(at: file)
        XCTAssertNil(try store.load())
    }
    func testCorruptStoreRecoveryPreservesOriginal() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let file = directory.appendingPathComponent("state.json")
        defer { try? FileManager.default.removeItem(at: directory) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let invalid = Data("invalid-json".utf8)
        try invalid.write(to: file)
        let store = LocalStore(fileURL: file)
        XCTAssertThrowsError(try store.load())
        try store.backupAndReset()
        let files = try FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)
        let backup = try XCTUnwrap(files.first { $0.lastPathComponent.hasPrefix("state.corrupt.") })
        XCTAssertEqual(try Data(contentsOf: backup), invalid)
        let recovered = try XCTUnwrap(store.load())
        XCTAssertFalse(recovered.settings.notificationsEnabled)
        XCTAssertTrue(recovered.contests.isEmpty)
    }

    func testResetOfMissingStoreStartsDisabledWithoutInventedBackup() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let file = directory.appendingPathComponent("state.json")
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = LocalStore(fileURL: file)
        try store.backupAndReset()
        let state = try XCTUnwrap(store.load())
        XCTAssertFalse(state.settings.notificationsEnabled)
        XCTAssertFalse(state.settings.liveActivityEnabled)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: directory.path), ["state.json"])
    }

    func testSemanticallyInvalidSaveDoesNotReplaceLastGoodStore() throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let file = directory.appendingPathComponent("state.json")
        defer { try? FileManager.default.removeItem(at: directory) }
        let store = LocalStore(fileURL: file)
        let round = Contest(id: 1, name: "Valid", startTimeSeconds: 2_000_000_000, durationSeconds: 7200)
        let previous = StoredState(contests: [round])
        try store.save(previous)
        let bytes = try Data(contentsOf: file)
        let invalid = [[round, round], [Contest(id: 1, name: " ", startTimeSeconds: nil, durationSeconds: 7200)],
                       [Contest(id: 1, name: "Finished", phase: "FINISHED", startTimeSeconds: nil, durationSeconds: 7200)]]
        for rows in invalid {
            XCTAssertThrowsError(try store.save(StoredState(contests: rows)))
            XCTAssertEqual(try Data(contentsOf: file), bytes)
            XCTAssertEqual(try store.load(), previous)
        }
    }

    func testEmergencyDisablePreservesOrdinaryLivePreferenceWithoutFlags() {
        let disabled = AppSettings(notificationsEnabled: false, liveActivityEnabled: true)
        XCTAssertEqual(disabled.applyingEmergencyDisable(notificationsOff: false, liveOff: false), disabled)
        let enabled = AppSettings(liveActivityEnabled: true)
        let allOff = enabled.applyingEmergencyDisable(notificationsOff: true, liveOff: false)
        XCTAssertFalse(allOff.notificationsEnabled)
        XCTAssertFalse(allOff.liveActivityEnabled)
        let liveOff = enabled.applyingEmergencyDisable(notificationsOff: false, liveOff: true)
        XCTAssertTrue(liveOff.notificationsEnabled)
        XCTAssertFalse(liveOff.liveActivityEnabled)
    }

    func testSettingsAndLocalStoreRoundTrip() throws {
        let file = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString, isDirectory: true)
            .appendingPathComponent("state.json")
        defer { try? FileManager.default.removeItem(at: file.deletingLastPathComponent()) }
        let store = LocalStore(fileURL: file)
        XCTAssertNil(try store.load())
        let state = StoredState(contests: [Contest(id: 1, name: "A", startTimeSeconds: nil, durationSeconds: 10)],
                                settings: AppSettings(theme: .dark, accent: .mint,
                                                      reminderMinutes: [30, 30, 0, 10081, 10],
                                                      digestHour: -1, digestMinute: 60,
                                                      skippedIDs: [-1, 5]),
                                lastRefreshed: Date(timeIntervalSince1970: 100))
        try store.save(state)
        let result = try XCTUnwrap(store.load())
        XCTAssertEqual(result.contests, state.contests)
        XCTAssertEqual(result.lastRefreshed, state.lastRefreshed)
        XCTAssertEqual(result.settings.reminderMinutes, [30, 10])
        XCTAssertEqual(result.settings.skippedIDs, [5])
        XCTAssertEqual(result.settings.digestHour, 10)
        XCTAssertEqual(result.settings.digestMinute, 0)
        XCTAssertEqual(result.settings.theme, .dark)
        XCTAssertEqual(result.settings.accent, .mint)
        try store.save(StoredState(settings: AppSettings(reminderMinutes: [])))
        XCTAssertEqual(try store.load()?.settings.reminderMinutes, [])
    }
}
