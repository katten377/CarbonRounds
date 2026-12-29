import Foundation
import XCTest
@testable import CarbonRoundsCore

final class LiveActivityPlannerTests: XCTestCase {
    let now = Date(timeIntervalSince1970: 1_800_000_000)
    var enabled: AppSettings { AppSettings(liveActivityEnabled: true) }

    private func round(_ id: Int, _ offset: TimeInterval?, phase: String = "BEFORE",
                       title: String = "Round") -> Contest {
        Contest(id: id, name: title, phase: phase,
                startTimeSeconds: offset.map { Int64(now.timeIntervalSince1970 + $0) },
                durationSeconds: 7200)
    }

    func testOlderOSOnlyStartsInsideCountdownAtExactBoundary() {
        let early = round(1, 1801)
        XCTAssertNil(LiveActivityPlanner.plan(contests: [early], settings: enabled,
                                               capability: .foregroundOnly, authorized: true, now: now))
        XCTAssertEqual(LiveActivityPlanner.nextBoundary(contests: [early], settings: enabled,
                                                         capability: .foregroundOnly, authorized: true, now: now),
                       now.addingTimeInterval(1))
        let exact = round(1, 1800)
        let plan = LiveActivityPlanner.plan(contests: [exact], settings: enabled,
                                             capability: .foregroundOnly, authorized: true, now: now)
        XCTAssertEqual(plan?.mode, .immediate)
        XCTAssertEqual(plan?.target.start, now.addingTimeInterval(1800))
        XCTAssertNil(LiveActivityPlanner.plan(contests: [round(1, 0), round(2, -1)], settings: enabled,
                                               capability: .scheduled, authorized: true, now: now))
    }

    func testSDK26SchedulesAbsoluteDateInsideBoundedHorizon() {
        let round = round(1, 3600)
        let plan = LiveActivityPlanner.plan(contests: [round], settings: enabled,
                                            capability: .scheduled, authorized: true, now: now)
        XCTAssertEqual(plan?.mode, .scheduled(now.addingTimeInterval(1800)))
        XCTAssertEqual(plan?.target.occurrenceID, "1@1800003600")
        let far = self.round(2, LiveActivityPlanner.scheduleHorizon + 1801)
        XCTAssertNil(LiveActivityPlanner.plan(contests: [far], settings: enabled,
                                               capability: .scheduled, authorized: true, now: now))
        XCTAssertEqual(LiveActivityPlanner.nextBoundary(contests: [far], settings: enabled,
                                                         capability: .scheduled, authorized: true, now: now),
                       now.addingTimeInterval(1))
        let bound = self.round(3, LiveActivityPlanner.scheduleHorizon + 1800)
        XCTAssertNotNil(LiveActivityPlanner.plan(contests: [bound], settings: enabled,
                                                  capability: .scheduled, authorized: true, now: now))
    }

    func testNearestEligibleTieBreakUnknownStartedAndSkipped() {
        let rows = [round(8, 2000), round(3, 2000), round(1, 1000), round(2, nil),
                    round(4, -1), round(5, 800, phase: "FINISHED"), round(-2, 500)]
        let plan = LiveActivityPlanner.plan(contests: rows, settings: AppSettings(skippedIDs: [1], liveActivityEnabled: true),
                                            capability: .scheduled, authorized: true, now: now)
        XCTAssertEqual(plan?.target.contestID, 3)
        XCTAssertEqual(plan?.mode, .scheduled(now.addingTimeInterval(200)))
    }

    func testDisabledUnauthorizedUnavailableNeverPlans() {
        let rows = [round(1, 1000)]
        for settings in [AppSettings(), AppSettings(notificationsEnabled: false, liveActivityEnabled: true)] {
            XCTAssertNil(LiveActivityPlanner.plan(contests: rows, settings: settings,
                                                   capability: .scheduled, authorized: true, now: now))
        }
        XCTAssertNil(LiveActivityPlanner.plan(contests: rows, settings: enabled,
                                               capability: .scheduled, authorized: false, now: now))
        XCTAssertNil(LiveActivityPlanner.plan(contests: rows, settings: enabled,
                                               capability: .unavailable, authorized: true, now: now))
    }

    func testExtremeUnicodeBoundAndOrdinaryNotificationsIndependent() {
        let title = "A" + String(repeating: "\u{0301}", count: 10_000)
        let contest = round(1, 7200, title: title)
        let target = LiveActivityPlanner.nextTarget(contests: [contest], settings: enabled, now: now)
        XCTAssertLessThanOrEqual(target?.title.utf8.count ?? Int.max, 804)
        let plain = AppSettings(digestEnabled: false)
        let live = AppSettings(digestEnabled: false, liveActivityEnabled: true)
        XCTAssertEqual(NotificationPlanner.makePlan(contests: [contest], settings: plain, now: now),
                       NotificationPlanner.makePlan(contests: [contest], settings: live, now: now))
    }

    func testOldSettingsDecodeAndNewToggleRoundTrip() throws {
        let old = """
        {"contests":[],"settings":{"theme":"dark","accent":"mint","reminderMinutes":[30,10],
        "notificationsEnabled":true,"digestEnabled":false,"digestHour":9,"digestMinute":15,"skippedIDs":[42]}}
        """
        let state = try JSONDecoder().decode(StoredState.self, from: Data(old.utf8))
        XCTAssertFalse(state.settings.liveActivityEnabled)
        XCTAssertEqual(state.settings.theme, .dark)
        XCTAssertEqual(state.settings.accent, .mint)
        XCTAssertEqual(state.settings.reminderMinutes, [30, 10])
        XCTAssertEqual(state.settings.skippedIDs, [42])
        XCTAssertEqual(state.settings.digestHour, 9)
        XCTAssertEqual(state.settings.digestMinute, 15)
        var new = state
        new.settings.liveActivityEnabled = true
        let restored = try JSONDecoder().decode(StoredState.self, from: JSONEncoder().encode(new))
        XCTAssertEqual(restored, new)
    }
}
