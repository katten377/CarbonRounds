import Foundation
import XCTest
@testable import CarbonRoundsCore

final class NotificationPlannerTests: XCTestCase {
    private func calendar(_ zone: String = "Europe/Moscow") -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: zone)!
        return calendar
    }

    private func date(_ year: Int = 2027, _ month: Int = 1, _ day: Int = 1,
                      _ hour: Int = 0, _ minute: Int = 0, zone: String = "Europe/Moscow") -> Date {
        calendar(zone).date(from: DateComponents(year: year, month: month, day: day,
                                                 hour: hour, minute: minute))!
    }

    private func contest(_ id: Int, _ start: Date?) -> Contest {
        Contest(id: id, name: "Contest \(id)", startTimeSeconds: start.map {
            Int64($0.timeIntervalSince1970)
        }, durationSeconds: 7200)
    }

    func testDefaultsScheduleTwoRemindersAndMorningDigest() {
        let now = date(2027, 1, 1, 8)
        let start = date(2027, 1, 1, 17)
        let round = contest(1, start)
        let plan = NotificationPlanner.makePlan(contests: [round], settings: AppSettings(),
                                                 now: now, calendar: calendar())
        XCTAssertEqual(plan.map(\.fireDate), [date(2027, 1, 1, 10), start.addingTimeInterval(-1800),
                                             start.addingTimeInterval(-600)])
        XCTAssertEqual(plan.first?.contestIDs, [1])
        XCTAssertEqual(plan.first?.body, "17:00  Contest 1")
        XCTAssertEqual(plan.last?.id, NotificationPlanner.reminderID(contest: round, minutes: 10))
    }

    func testNoDigestOnEmptySkippedOrMorningOnlyDay() {
        let now = date()
        let early = contest(1, date(2027, 1, 1, 9))
        let skipped = contest(2, date(2027, 1, 1, 16))
        let untimed = contest(3, nil)
        let plan = NotificationPlanner.makePlan(contests: [early, skipped, untimed], settings: AppSettings(skippedIDs: [2]),
                                                 now: now, calendar: calendar())
        XCTAssertEqual(plan.count, 2)
        XCTAssertTrue(plan.allSatisfy { $0.contestIDs == [1] })
        XCTAssertFalse(plan.contains { $0.id.hasPrefix(NotificationPlanner.digestPrefix) })
        XCTAssertTrue(NotificationPlanner.makePlan(contests: [], settings: AppSettings(),
                                                    now: now, calendar: calendar()).isEmpty)
    }

    func testSkipRetainsVisibleRoundButSuppressesAllNotifications() {
        let now = date()
        let round = contest(4, date(2027, 1, 1, 17))
        let settings = AppSettings(skippedIDs: [4])
        XCTAssertEqual(ContestSchedule.groups(contests: [round], now: now, calendar: calendar()).first?.contests, [round])
        XCTAssertEqual(NotificationPlanner.makePlan(contests: [round], settings: settings,
                                                     now: now, calendar: calendar()), [])
    }

    func testNoCatchupOrAlreadyDeliveredDuplicate() {
        let round = contest(1, date(2027, 1, 1, 17))
        let now = date(2027, 1, 1, 16, 40)
        let plan = NotificationPlanner.makePlan(contests: [round], settings: AppSettings(), now: now, calendar: calendar())
        XCTAssertEqual(plan.map(\.fireDate), [date(2027, 1, 1, 16, 50)])
        XCTAssertTrue(NotificationPlanner.makePlan(contests: [round], settings: AppSettings(), now: now,
                                                    calendar: calendar(), alreadyDelivered: Set(plan.map(\.id))).isEmpty)
    }

    func testPostponeChangesOccurrenceIDsAndDefaultRemindersKeepAbsoluteTime() {
        let now = date()
        let old = contest(1, date(2027, 1, 1, 17))
        let new = contest(1, date(2027, 1, 2, 17))
        let a = NotificationPlanner.makePlan(contests: [old], settings: AppSettings(digestEnabled: false),
                                              now: now, calendar: calendar())
        let b = NotificationPlanner.makePlan(contests: [new], settings: AppSettings(digestEnabled: false),
                                              now: now, calendar: calendar("America/New_York"))
        XCTAssertTrue(Set(a.map(\.id)).isDisjoint(with: Set(b.map(\.id))))
        XCTAssertEqual(b.map(\.fireDate), [new.startDate!.addingTimeInterval(-1800), new.startDate!.addingTimeInterval(-600)])
    }

    func testDSTDigestAndTimezoneChange() {
        // US DST spring-forward day. A 02:30 digest must land on the same local day.
        let zone = "America/New_York"
        let now = date(2027, 3, 14, 0, zone: zone)
        let round = contest(1, date(2027, 3, 14, 19, zone: zone))
        let settings = AppSettings(reminderMinutes: [30], digestHour: 2, digestMinute: 30)
        let plan = NotificationPlanner.makePlan(contests: [round], settings: settings, now: now,
                                                 calendar: calendar(zone))
        XCTAssertEqual(plan.count, 2)
        XCTAssertTrue(calendar(zone).isDate(plan[0].fireDate, inSameDayAs: round.startDate!))
        let hours = calendar(zone).component(.hour, from: plan[0].fireDate)
        XCTAssertEqual(hours, 3)
        XCTAssertEqual(calendar(zone).component(.minute, from: plan[0].fireDate), 30)
        let moved = NotificationPlanner.makePlan(contests: [round], settings: AppSettings(digestHour: 10), now: now,
                                                  calendar: calendar("Europe/Moscow"))
        XCTAssertEqual(moved.last?.fireDate, round.startDate!.addingTimeInterval(-600))
    }

    func testHalfHourDSTGapMatchesAndroidCivilTimeShift() {
        let zone = "Australia/Lord_Howe"
        let now = date(2027, 10, 3, 0, zone: zone)
        let round = contest(1, date(2027, 10, 3, 19, zone: zone))
        let settings = AppSettings(reminderMinutes: [30], digestHour: 2, digestMinute: 15)
        let plan = NotificationPlanner.makePlan(contests: [round], settings: settings,
                                                 now: now, calendar: calendar(zone))
        XCTAssertEqual(plan.count, 2)
        XCTAssertEqual(plan.first?.fireDate, date(2027, 10, 3, 2, 45, zone: zone))
    }

    func testHalfHourDSTOverlapChoosesEarlierInstant() {
        let zone = "Australia/Lord_Howe"
        let now = date(2027, 4, 4, 0, zone: zone)
        let round = contest(1, date(2027, 4, 4, 19, zone: zone))
        let settings = AppSettings(reminderMinutes: [30], digestHour: 1, digestMinute: 45)
        let plan = NotificationPlanner.makePlan(contests: [round], settings: settings,
                                                 now: now, calendar: calendar(zone))
        XCTAssertEqual(plan.count, 2)
        // 01:45 occurs twice: UTC+11 first, then UTC+10:30.
        XCTAssertEqual(plan.first?.fireDate, date(2027, 4, 3, 14, 45, zone: "UTC"))
    }

    func testLargestConfiguredOffsetSetKeepsNearestSixty() {
        let now = date()
        let start = date(2027, 1, 2, 0)
        let round = contest(1, start)
        let offsets = Array(1...10_080)
        let settings = AppSettings(reminderMinutes: offsets, digestEnabled: false)
        let plan = NotificationPlanner.makePlan(contests: [round], settings: settings,
                                                 now: now, calendar: calendar())
        XCTAssertEqual(plan.count, 60)
        XCTAssertEqual(plan.first?.fireDate, now.addingTimeInterval(60))
        XCTAssertEqual(plan.last?.fireDate, now.addingTimeInterval(3600))
        let detail = NotificationPlanner.makePlanDetailed(contests: [round], settings: settings,
                                                          now: now, calendar: calendar())
        XCTAssertEqual(detail.requests, plan)
        XCTAssertTrue(detail.truncated)
        let none = NotificationPlanner.makePlanDetailed(contests: [round], settings: settings,
                                                        now: now, calendar: calendar(), capacity: 0)
        XCTAssertTrue(none.requests.isEmpty)
        XCTAssertTrue(none.truncated)
    }
    func testCapacityEarliestFirstAndDeterministicTies() {
        let now = date()
        let rounds = (1...80).reversed().map { contest($0, date(2027, 1, 1, 17)) }
        let plan = NotificationPlanner.makePlan(contests: rounds, settings: AppSettings(digestEnabled: false),
                                                 now: now, calendar: calendar(), capacity: 1000)
        XCTAssertEqual(plan.count, NotificationPlanner.maximumOwnedPending)
        XCTAssertEqual(Set(plan.map(\.id)).count, plan.count)
        XCTAssertTrue(plan.allSatisfy { $0.fireDate == date(2027, 1, 1, 16, 30) })
        XCTAssertEqual(plan.map(\.id), plan.map(\.id).sorted())
        XCTAssertEqual(NotificationPlanner.makePlan(contests: rounds, settings: AppSettings(),
                                                     now: now, calendar: calendar(), capacity: 2).count, 2)
        XCTAssertTrue(NotificationPlanner.makePlan(contests: rounds, settings: AppSettings(notificationsEnabled: false),
                                                    now: now, calendar: calendar()).isEmpty)
    }
}
