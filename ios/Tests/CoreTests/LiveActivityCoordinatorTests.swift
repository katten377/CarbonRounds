import Foundation
import XCTest
@testable import CarbonRoundsCore

private actor FakeLiveBackend: LiveActivityBackend {
    var mode: LiveActivityCapability = .scheduled
    var authorized = true
    var foreground = true
    var blockEnd = false
    var failRequest = false
    var delayRequest = false
    var snapshots: [LiveActivitySnapshot] = []
    var requested: [LiveActivityPlan] = []
    var ended: [String] = []
    var updated: [String] = []
    var startedRequest = false

    func capability() async -> LiveActivityCapability { mode }
    func isAuthorized() async -> Bool { authorized }
    func isForeground() async -> Bool { foreground }
    func activities() async -> [LiveActivitySnapshot] { snapshots }

    func request(_ plan: LiveActivityPlan) async throws {
        startedRequest = true
        if delayRequest { try await Task.sleep(for: .milliseconds(50)) }
        if failRequest { throw FakeError.rejected }
        if snapshots.contains(where: { $0.phase.isOutstanding }) { throw FakeError.duplicate }
        requested.append(plan)
        let phase: LiveActivityPhase
        switch plan.mode { case .immediate: phase = .active; case .scheduled: phase = .pending }
        snapshots.append(LiveActivitySnapshot(id: "activity-\(requested.count)", target: plan.target, phase: phase))
    }

    func update(id: String, target: LiveActivityTarget) async {
        updated.append(id)
        snapshots = snapshots.map {
            $0.id == id ? LiveActivitySnapshot(id: id, target: target, phase: $0.phase) : $0
        }
    }

    func end(id: String) async {
        ended.append(id)
        if !blockEnd { snapshots.removeAll { $0.id == id } }
    }

    func configure(mode: LiveActivityCapability? = nil, authorized: Bool? = nil, foreground: Bool? = nil,
                   blockEnd: Bool? = nil, failRequest: Bool? = nil, delayRequest: Bool? = nil) {
        if let mode { self.mode = mode }
        if let authorized { self.authorized = authorized }
        if let foreground { self.foreground = foreground }
        if let blockEnd { self.blockEnd = blockEnd }
        if let failRequest { self.failRequest = failRequest }
        if let delayRequest { self.delayRequest = delayRequest }
    }

    func replaceSnapshots(_ value: [LiveActivitySnapshot]) { snapshots = value }
    func snapshot() -> (activities: [LiveActivitySnapshot], requested: [LiveActivityPlan],
                        ended: [String], updated: [String]) {
        (snapshots, requested, ended, updated)
    }
    func hasStartedRequest() -> Bool { startedRequest }
    enum FakeError: Error { case rejected, duplicate }
}

final class LiveActivityCoordinatorTests: XCTestCase {
    let now = Date(timeIntervalSince1970: 1_800_000_000)
    var enabled: AppSettings { AppSettings(liveActivityEnabled: true) }

    private func round(_ id: Int = 1, _ offset: TimeInterval = 3600, title: String = "Round") -> Contest {
        Contest(id: id, name: title, startTimeSeconds: Int64(now.timeIntervalSince1970 + offset),
                durationSeconds: 7200)
    }

    func testRepeatedRefreshKeepsSinglePendingAndUpdateTextReschedulesPending() async {
        let fake = FakeLiveBackend()
        let c = LiveActivityCoordinator(backend: fake)
        let first = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(first.status, .pending)
        let second = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(second.status, .pending)
        var state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        XCTAssertEqual(state.ended.count, 0)
        let changed = await c.reconcile(contests: [round(title: "Renamed")], settings: enabled, now: now)
        XCTAssertEqual(changed.status, .pending)
        state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 2)
        XCTAssertEqual(state.ended, ["activity-1"])
        XCTAssertEqual(state.activities.map(\.target.title), ["Renamed"])
    }

    func testImmediateUpdatesRenameInPlaceWithoutReposting() async {
        let fake = FakeLiveBackend()
        await fake.configure(mode: .foregroundOnly)
        let c = LiveActivityCoordinator(backend: fake)
        let first = await c.reconcile(contests: [round(1, 100)], settings: enabled, now: now)
        XCTAssertEqual(first.status, .active)
        let renamed = await c.reconcile(contests: [round(1, 100, title: "New")], settings: enabled, now: now)
        XCTAssertEqual(renamed.status, .active)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        XCTAssertEqual(state.updated, ["activity-1"])
        XCTAssertEqual(state.activities.first?.target.title, "New")
    }

    func testSkipUnskipRescheduleAndCancel() async {
        let fake = FakeLiveBackend()
        let c = LiveActivityCoordinator(backend: fake)
        _ = await c.reconcile(contests: [round()], settings: enabled, now: now)
        let skip = await c.reconcile(contests: [round()], settings: AppSettings(skippedIDs: [1], liveActivityEnabled: true),
                                     now: now)
        XCTAssertEqual(skip.status, .waiting)
        var state = await fake.snapshot()
        XCTAssertTrue(state.activities.isEmpty)
        let restore = await c.reconcile(contests: [round()], settings: enabled, now: now, resetContestIDs: [1])
        XCTAssertEqual(restore.status, .pending)
        let reschedule = await c.reconcile(contests: [round(1, 4200)], settings: enabled, now: now)
        XCTAssertEqual(reschedule.status, .pending)
        state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 3)
        XCTAssertEqual(state.activities.count, 1)
        XCTAssertEqual(state.activities.first?.target.start, now.addingTimeInterval(4200))
        _ = await c.reconcile(contests: [], settings: enabled, now: now)
        state = await fake.snapshot()
        XCTAssertTrue(state.activities.isEmpty)
    }

    func testObsoletePendingThatCannotEndBlocksReplacement() async {
        let fake = FakeLiveBackend()
        let c = LiveActivityCoordinator(backend: fake)
        _ = await c.reconcile(contests: [round()], settings: enabled, now: now)
        await fake.configure(blockEnd: true)
        let result = await c.reconcile(contests: [round(2, 7200)], settings: enabled, now: now)
        XCTAssertEqual(result.status, .blocked)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        XCTAssertEqual(state.activities.count, 1)
        XCTAssertEqual(state.ended, ["activity-1"])
    }

    func testNoForegroundRequestEvenWhenSchedulingSupported() async {
        let fake = FakeLiveBackend()
        await fake.configure(foreground: false)
        let c = LiveActivityCoordinator(backend: fake)
        let background = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(background.status, .waiting)
        let none = await fake.snapshot()
        XCTAssertTrue(none.requested.isEmpty)
        await fake.configure(foreground: true)
        let foreground = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(foreground.status, .pending)
        await fake.configure(foreground: false)
        let retained = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(retained.status, .pending)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        XCTAssertTrue(state.ended.isEmpty)
    }

    func testPermissionRevokedAndMasterDisabledEndOutstanding() async {
        let fake = FakeLiveBackend()
        let c = LiveActivityCoordinator(backend: fake)
        _ = await c.reconcile(contests: [round()], settings: enabled, now: now)
        await fake.configure(authorized: false)
        let unauthorized = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(unauthorized.status, .unavailable)
        var state = await fake.snapshot()
        XCTAssertTrue(state.activities.isEmpty)
        await fake.configure(authorized: true)
        _ = await c.reconcile(contests: [round()], settings: enabled, now: now)
        let disabled = await c.reconcile(contests: [round()],
                                         settings: AppSettings(notificationsEnabled: false, liveActivityEnabled: true), now: now)
        XCTAssertEqual(disabled.status, .disabled)
        state = await fake.snapshot()
        XCTAssertTrue(state.activities.isEmpty)
    }

    func testDismissalAndColdRestartSuppressSameOccurrenceUntilExplicitReset() async {
        let fake = FakeLiveBackend()
        let ledger = InMemoryLiveActivityIssueStore()
        let c = LiveActivityCoordinator(backend: fake, issueStore: ledger)
        _ = await c.reconcile(contests: [round()], settings: enabled, now: now)
        await fake.replaceSnapshots([]) // User removed the original Live Activity.
        let reopened = LiveActivityCoordinator(backend: fake, issueStore: ledger)
        let suppressed = await reopened.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(suppressed.status, .suppressed)
        var state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        let reset = await reopened.reconcile(contests: [round()], settings: enabled, now: now, resetAllIssues: true)
        XCTAssertEqual(reset.status, .pending)
        state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 2)
    }

    func testExplicitResetIgnoresTerminalSnapshotWithoutReplayingAutomatically() async throws {
        let fake = FakeLiveBackend()
        let target = try XCTUnwrap(LiveActivityPlanner.nextTarget(contests: [round()], settings: enabled, now: now))
        await fake.replaceSnapshots([LiveActivitySnapshot(id: "dismissed", target: target, phase: .dismissed)])
        let c = LiveActivityCoordinator(backend: fake)
        let ordinary = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(ordinary.status, .suppressed)
        let explicit = await c.reconcile(contests: [round()], settings: enabled, now: now, resetAllIssues: true)
        XCTAssertEqual(explicit.status, .pending)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
    }

    func testExpiredStaleActivityEndsAndClockRollbackDoesNotReplay() async throws {
        let fake = FakeLiveBackend()
        let target = try XCTUnwrap(LiveActivityPlanner.nextTarget(contests: [round(1, 300)], settings: enabled, now: now))
        await fake.replaceSnapshots([LiveActivitySnapshot(id: "stale", target: target, phase: .stale)])
        let c = LiveActivityCoordinator(backend: fake)
        let expired = await c.reconcile(contests: [round(1, 300)], settings: enabled, now: now.addingTimeInterval(301))
        XCTAssertEqual(expired.status, .waiting)
        let rollback = await c.reconcile(contests: [round(1, 300)], settings: enabled, now: now)
        XCTAssertEqual(rollback.status, .suppressed)
        let state = await fake.snapshot()
        XCTAssertEqual(state.ended, ["stale"])
        XCTAssertTrue(state.requested.isEmpty)
    }

    func testActiveClockRollbackEndsWithoutReplayingScheduledAlert() async {
        let fake = FakeLiveBackend()
        let c = LiveActivityCoordinator(backend: fake)
        let round = round(1, 120)
        let started = await c.reconcile(contests: [round], settings: enabled, now: now)
        XCTAssertEqual(started.status, .active)
        let rolledBack = await c.reconcile(contests: [round], settings: enabled,
                                           now: now.addingTimeInterval(-3600))
        XCTAssertEqual(rolledBack.status, .suppressed)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        XCTAssertTrue(state.activities.isEmpty)
        XCTAssertEqual(state.ended, ["activity-1"])
    }

    func testActiveIncorrectDynamicDeadlineRepairedInPlace() async throws {
        let fake = FakeLiveBackend()
        let contest = round(1, 300)
        let target = try XCTUnwrap(LiveActivityPlanner.nextTarget(contests: [contest], settings: enabled, now: now))
        await fake.replaceSnapshots([LiveActivitySnapshot(id: "inconsistent", target: target,
                                                          phase: .active, contentStart: now.addingTimeInterval(900))])
        let c = LiveActivityCoordinator(backend: fake)
        let result = await c.reconcile(contests: [contest], settings: enabled, now: now)
        XCTAssertEqual(result.status, .active)
        let state = await fake.snapshot()
        XCTAssertEqual(state.updated, ["inconsistent"])
        XCTAssertEqual(state.activities.first?.contentStart, target.start)
        XCTAssertTrue(state.requested.isEmpty)
    }
    func testDuplicateExistingActivitiesRetainOneDeterministically() async throws {
        let fake = FakeLiveBackend()
        let target = try XCTUnwrap(LiveActivityPlanner.nextTarget(contests: [round()], settings: enabled, now: now))
        await fake.replaceSnapshots([
            LiveActivitySnapshot(id: "z", target: target, phase: .pending),
            LiveActivitySnapshot(id: "a", target: target, phase: .pending)])
        let result = await LiveActivityCoordinator(backend: fake).reconcile(contests: [round()],
                                                                            settings: enabled, now: now)
        XCTAssertEqual(result.status, .pending)
        let state = await fake.snapshot()
        XCTAssertEqual(state.activities.map(\.id), ["a"])
        XCTAssertEqual(state.ended, ["z"])
        XCTAssertTrue(state.requested.isEmpty)
    }

    func testPendingTransitionGraceAvoidsDuplicateThenReplacesOnlyAfterEnd() async {
        let fake = FakeLiveBackend()
        let c = LiveActivityCoordinator(backend: fake)
        _ = await c.reconcile(contests: [round(1, 1900)], settings: enabled, now: now)
        let withinGrace = await c.reconcile(contests: [round(1, 1900)], settings: enabled,
                                            now: now.addingTimeInterval(110))
        XCTAssertEqual(withinGrace.status, .pending)
        XCTAssertEqual(withinGrace.nextBoundary, now.addingTimeInterval(190))
        let afterGrace = await c.reconcile(contests: [round(1, 1900)], settings: enabled,
                                           now: now.addingTimeInterval(200))
        XCTAssertEqual(afterGrace.status, .active)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 2)
        XCTAssertEqual(state.ended, ["activity-1"])
        XCTAssertEqual(state.requested.last?.mode, .immediate)
    }

    func testRequestFailureDoesNotSuppressRetryOrOrdinaryReminders() async {
        let fake = FakeLiveBackend()
        await fake.configure(failRequest: true)
        let c = LiveActivityCoordinator(backend: fake)
        let failed = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(failed.status, .failed)
        let notifications = NotificationPlanner.makePlan(contests: [round()], settings: enabled, now: now)
        XCTAssertTrue(notifications.contains { $0.id.hasSuffix(".30") })
        XCTAssertTrue(notifications.contains { $0.id.hasSuffix(".10") })
        await fake.configure(failRequest: false)
        let retried = await c.reconcile(contests: [round()], settings: enabled, now: now)
        XCTAssertEqual(retried.status, .pending)
    }

    func testQueuedSkipWaitsForOutstandingRequestAndEndsIt() async {
        let fake = FakeLiveBackend()
        await fake.configure(delayRequest: true)
        let c = LiveActivityCoordinator(backend: fake)
        let first = Task { await c.reconcile(contests: [round()], settings: enabled, now: now) }
        for _ in 0..<100 {
            if await fake.hasStartedRequest() { break }
            try? await Task.sleep(for: .milliseconds(1))
        }
        let second = Task { await c.reconcile(contests: [round()],
                                               settings: AppSettings(skippedIDs: [1], liveActivityEnabled: true), now: now) }
        _ = await first.value
        let skipped = await second.value
        XCTAssertEqual(skipped.status, .waiting)
        let state = await fake.snapshot()
        XCTAssertEqual(state.requested.count, 1)
        XCTAssertEqual(state.ended, ["activity-1"])
        XCTAssertTrue(state.activities.isEmpty)
    }
}
