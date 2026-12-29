import Foundation
import XCTest
@testable import CarbonRoundsCore

private actor FakeNotificationBackend: NotificationBackend {
    var auth: NotificationAuthorization = .authorized
    var requests: [String: PendingNotification] = [:]
    var delivered: Set<String> = []
    var adds: [String] = []
    var failures: Set<String> = []

    func authorizationStatus() async -> NotificationAuthorization { auth }
    func requestAuthorization() async throws -> Bool { auth.allowsScheduling }
    func pending() async -> [PendingNotification] { Array(requests.values) }
    func deliveredIDs() async -> Set<String> { delivered }
    func removePending(ids: [String]) async {
        for id in ids { requests.removeValue(forKey: id) }
    }
    func removeDelivered(ids: [String]) async { delivered.subtract(ids) }
    func schedule(_ notification: PlannedNotification) async throws {
        if failures.contains(notification.id) { throw TestFailure.request }
        requests[notification.id] = PendingNotification(id: notification.id,
                                                        fireDate: notification.fireDate,
                                                        title: notification.title,
                                                        body: notification.body)
        adds.append(notification.id)
    }

    func setAuth(_ value: NotificationAuthorization) { auth = value }
    func setDelivered(_ value: Set<String>) { delivered = value }
    func addUnrelated(_ count: Int) {
        for id in 0..<count {
            let key = "other.\(id)"
            requests[key] = PendingNotification(id: key, fireDate: nil, title: "", body: "")
        }
    }
    func setFailures(_ value: Set<String>) { failures = value }
    func snapshot() -> (ids: Set<String>, adds: [String], delivered: Set<String>) {
        (Set(requests.keys), adds, delivered)
    }
    enum TestFailure: Error { case request }
}

final class NotificationSchedulerTests: XCTestCase {
    let now = Date(timeIntervalSince1970: 1_800_000_000)

    func round(_ id: Int, delay: TimeInterval = 7200, name: String = "Contest") -> Contest {
        Contest(id: id, name: name, startTimeSeconds: Int64(now.timeIntervalSince1970 + delay),
                durationSeconds: 100)
    }

    private var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        return calendar
    }

    func testReconcileIdempotentUpdatesChangedTextUnderSameIdentifiers() async throws {
        let fake = FakeNotificationBackend()
        let scheduler = NotificationScheduler(backend: fake)
        let settings = AppSettings(digestEnabled: false)
        let original = round(1)
        let count = try await scheduler.reconcile(contests: [original], settings: settings,
                                                  now: now, calendar: calendar)
        XCTAssertEqual(count, 2)
        let first = await fake.snapshot()
        _ = try await scheduler.reconcile(contests: [original], settings: settings,
                                          now: now, calendar: calendar)
        let second = await fake.snapshot()
        XCTAssertEqual(first.ids, second.ids)
        XCTAssertEqual(second.adds.count, 2)
        _ = try await scheduler.reconcile(contests: [round(1, name: "Updated")], settings: settings,
                                          now: now, calendar: calendar)
        let updated = await fake.snapshot()
        XCTAssertEqual(first.ids, updated.ids)
        XCTAssertEqual(updated.adds.count, 4)
    }

    func testRescheduleCancelSkipUnskipAndUnrelatedPreserved() async throws {
        let fake = FakeNotificationBackend()
        await fake.addUnrelated(1)
        let scheduler = NotificationScheduler(backend: fake)
        let settings = AppSettings(digestEnabled: false)
        _ = try await scheduler.reconcile(contests: [round(3)], settings: settings, now: now, calendar: calendar)
        let prior = await fake.snapshot()
        _ = try await scheduler.reconcile(contests: [round(3, delay: 10_000)], settings: settings,
                                          now: now, calendar: calendar)
        let rescheduled = await fake.snapshot()
        XCTAssertEqual(prior.ids.intersection(rescheduled.ids), ["other.0"])
        _ = try await scheduler.reconcile(contests: [round(3, delay: 10_000)],
                                          settings: AppSettings(digestEnabled: false, skippedIDs: [3]),
                                          now: now, calendar: calendar)
        let skipped = await fake.snapshot()
        XCTAssertEqual(skipped.ids, ["other.0"])
        _ = try await scheduler.reconcile(contests: [round(3, delay: 10_000)], settings: settings,
                                          now: now, calendar: calendar)
        let unskipped = await fake.snapshot()
        XCTAssertEqual(unskipped.ids, rescheduled.ids)
        _ = try await scheduler.reconcile(contests: [], settings: settings, now: now, calendar: calendar)
        let cancelled = await fake.snapshot()
        XCTAssertEqual(cancelled.ids, ["other.0"])
    }

    func testPermissionDenyAndQuietAuthorization() async throws {
        let fake = FakeNotificationBackend()
        let scheduler = NotificationScheduler(backend: fake)
        let settings = AppSettings(digestEnabled: false)
        await fake.setAuth(.provisional)
        let allowed = try await scheduler.reconcile(contests: [round(1)], settings: settings,
                                                    now: now, calendar: calendar)
        XCTAssertEqual(allowed, 2)
        await fake.setAuth(.denied)
        let denied = try await scheduler.reconcile(contests: [round(1)], settings: settings,
                                                   now: now, calendar: calendar)
        XCTAssertEqual(denied, 0)
        let state = await fake.snapshot()
        XCTAssertEqual(state.ids, [])
        do {
            try await scheduler.testNotification()
            XCTFail("Denied notifications must not schedule a test")
        } catch NotificationSchedulerError.notAuthorized {
            // Expected.
        }
    }

    func testAlreadyDeliveredNotReaddedAndSkippedDeliveredRemoved() async throws {
        let fake = FakeNotificationBackend()
        let scheduler = NotificationScheduler(backend: fake)
        let contest = round(9)
        let id = try XCTUnwrap(NotificationPlanner.reminderID(contest: contest, minutes: 30))
        await fake.setDelivered([id, "other.delivered"])
        let count = try await scheduler.reconcile(contests: [contest], settings: AppSettings(digestEnabled: false),
                                                  now: now, calendar: calendar)
        XCTAssertEqual(count, 1)
        let state = await fake.snapshot()
        XCTAssertFalse(state.ids.contains(id))
        _ = try await scheduler.reconcile(contests: [contest],
                                          settings: AppSettings(digestEnabled: false, skippedIDs: [9]),
                                          now: now, calendar: calendar)
        let after = await fake.snapshot()
        XCTAssertEqual(after.delivered, ["other.delivered"])
        XCTAssertTrue(after.ids.isEmpty)
    }

    func testCapacityHonorsOtherFeaturesAndTestIDDoesNotMultiply() async throws {
        let fake = FakeNotificationBackend()
        let scheduler = NotificationScheduler(backend: fake)
        await fake.addUnrelated(62)
        let rounds = (1...10).map { round($0) }
        let count = try await scheduler.reconcile(contests: rounds,
                                                  settings: AppSettings(digestEnabled: false),
                                                  now: now, calendar: calendar)
        XCTAssertEqual(count, 2)
        let before = await fake.snapshot()
        XCTAssertEqual(before.ids.count, 64)
        do {
            try await scheduler.testNotification()
            XCTFail("Test must not displace scheduled notifications at capacity")
        } catch NotificationSchedulerError.capacityExceeded {
            // Expected.
        }
        // In an ordinary app state,
        // four reserved slots provide room for the single deterministic test request.
        let small = FakeNotificationBackend()
        let testScheduler = NotificationScheduler(backend: small)
        try await testScheduler.testNotification()
        try await testScheduler.testNotification()
        let tests = await small.snapshot()
        XCTAssertEqual(tests.ids, [NotificationPlanner.testID])
        await small.addUnrelated(1)
        await small.setDelivered([NotificationPlanner.testID, "other.delivered"])
        _ = try await testScheduler.reconcile(contests: [], settings: AppSettings(notificationsEnabled: false),
                                              now: now, calendar: calendar)
        let disabled = await small.snapshot()
        XCTAssertEqual(disabled.ids, ["other.0"])
        XCTAssertEqual(disabled.delivered, ["other.delivered"])
    }

    func testFailedReplacementRemovesObsoleteRequest() async throws {
        let fake = FakeNotificationBackend()
        let scheduler = NotificationScheduler(backend: fake)
        let settings = AppSettings(digestEnabled: false)
        let roundA = round(5)
        _ = try await scheduler.reconcile(contests: [roundA], settings: settings,
                                          now: now, calendar: calendar)
        let id = try XCTUnwrap(NotificationPlanner.reminderID(contest: roundA, minutes: 30))
        await fake.setFailures([id])
        do {
            _ = try await scheduler.reconcile(contests: [round(5, name: "Changed")], settings: settings,
                                              now: now, calendar: calendar)
            XCTFail("Replace failure must be visible")
        } catch FakeNotificationBackend.TestFailure.request {
            let state = await fake.snapshot()
            XCTAssertFalse(state.ids.contains(id))
            XCTAssertEqual(state.ids.count, 1)
        }
    }

    func testObservedDeliveryHistoryBoundedAndExpires() {
        let stamp = now.timeIntervalSince1970
        let recent = NotificationPlanner.digestPrefix + "2027-01-01"
        let old = NotificationPlanner.reminderPrefix + "old"
        let other = "other.id"
        let first = DeliveryHistory.merged(previous: [old: stamp - 8 * 86_400, other: stamp],
                                           observed: [recent, other, NotificationPlanner.testID], now: now)
        XCTAssertEqual(first, [recent: stamp])
        let earlier = DeliveryHistory.merged(previous: first, observed: [],
                                             now: now.addingTimeInterval(-3600))
        XCTAssertEqual(earlier, first)
        let many = Set((1...400).map { NotificationPlanner.reminderPrefix + String($0) })
        let bounded = DeliveryHistory.merged(previous: first, observed: many, now: now)
        XCTAssertEqual(bounded.count, 256)
    }
    func testPartialAddFailureStillAttemptsOtherRequests() async throws {
        let fake = FakeNotificationBackend()
        let scheduler = NotificationScheduler(backend: fake)
        let contest = round(1)
        let bad = try XCTUnwrap(NotificationPlanner.reminderID(contest: contest, minutes: 30))
        await fake.setFailures([bad])
        do {
            _ = try await scheduler.reconcile(contests: [contest], settings: AppSettings(digestEnabled: false),
                                              now: now, calendar: calendar)
            XCTFail("An add failure must stay visible")
        } catch FakeNotificationBackend.TestFailure.request {
            let snapshot = await fake.snapshot()
            XCTAssertEqual(snapshot.ids, [NotificationPlanner.reminderID(contest: contest, minutes: 10)!])
        }
    }
}
