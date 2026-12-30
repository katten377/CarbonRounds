import Foundation

public struct PlannedNotification: Equatable, Identifiable, Sendable {
    public let id: String
    public let fireDate: Date
    public let title: String
    public let body: String
    public let contestIDs: [Int]

    public init(id: String, fireDate: Date, title: String, body: String, contestIDs: [Int]) {
        self.id = id
        self.fireDate = fireDate
        self.title = title
        self.body = body
        self.contestIDs = contestIDs
    }
}

public struct NotificationPlan: Equatable, Sendable {
    public let requests: [PlannedNotification]
    public let truncated: Bool
}

public enum NotificationPlanner {
    public static let reminderPrefix = "carbonrounds.reminder."
    public static let digestPrefix = "carbonrounds.digest."
    public static let testID = "carbonrounds.test.manual"
    /// Conservative allowance under the legacy 64 pending-notification system limit.
    public static let maximumOwnedPending = 60

    public static func isScheduledID(_ id: String) -> Bool {
        id.hasPrefix(reminderPrefix) || id.hasPrefix(digestPrefix)
    }

    public static func reminderID(contest: Contest, minutes: Int) -> String? {
        contest.occurrenceID.map { reminderPrefix + $0 + "." + String(minutes) }
    }

    /// The local civil day is stable across locale changes; contest deadlines are absolute UTC.
    private static func digestID(day: Date, calendar: Calendar) -> String {
        var civil = Calendar(identifier: .gregorian)
        civil.timeZone = calendar.timeZone
        let date = civil.dateComponents([.year, .month, .day], from: day)
        return digestPrefix + String(format: "%04d-%02d-%02d",
                                     date.year ?? 0, date.month ?? 0, date.day ?? 0)
    }

    /// Match Android's LocalDateTime.atZone: choose the earlier instant in an
    /// overlap and shift a nonexistent civil time by the actual gap length.
    /// Calendar.nextTime may skip the entire day on a half-hour DST transition.
    private static func digestFire(day: Date, hour: Int, minute: Int, calendar: Calendar) -> Date? {
        let zone = calendar.timeZone
        var civil = Calendar(identifier: .gregorian)
        civil.timeZone = zone
        var components = civil.dateComponents([.year, .month, .day], from: day)
        components.hour = hour
        components.minute = minute
        components.second = 0
        // Interpret the requested wall-clock fields on a fixed-offset timeline.
        civil.timeZone = TimeZone(secondsFromGMT: 0)!
        guard let wall = civil.date(from: components) else { return nil }
        // Sample both sides of the local day to capture the offsets before and
        // after any civil-time transition, including sub-hour changes.
        let offsets = Set([-2, -1, 0, 1, 2].map { dayOffset in
            zone.secondsFromGMT(for: wall.addingTimeInterval(TimeInterval(dayOffset) * 86_400))
        })
        var best: (fire: Date, shift: Int)?
        for offset in offsets {
            let fire = wall.addingTimeInterval(-TimeInterval(offset))
            // Rendering this instant in the real zone moves the wall clock by
            // exactly the difference between the assumed and effective offsets.
            let shift = zone.secondsFromGMT(for: fire) - offset
            guard shift >= 0, calendar.isDate(fire, inSameDayAs: day) else { continue }
            if let current = best {
                guard shift < current.shift || (shift == current.shift && fire < current.fire) else { continue }
            }
            best = (fire, shift)
        }
        return best?.fire
    }

    /// Creates only future, one-shot notifications, never a repeating empty digest.
    /// No retroactive catch-up alerts: iOS may have already delivered a notification while
    /// the app was inactive. Matching occurrence IDs prevent duplicate pending alerts.
    public static func makePlan(contests: [Contest], settings: AppSettings,
                                now: Date = Date(), calendar: Calendar = .current,
                                alreadyDelivered: Set<String> = [], capacity: Int = maximumOwnedPending)
    -> [PlannedNotification] {
        makePlanDetailed(contests: contests, settings: settings, now: now, calendar: calendar,
                         alreadyDelivered: alreadyDelivered, capacity: capacity).requests
    }

    public static func makePlanDetailed(contests: [Contest], settings: AppSettings,
                                        now: Date = Date(), calendar: Calendar = .current,
                                        alreadyDelivered: Set<String> = [], capacity: Int = maximumOwnedPending)
    -> NotificationPlan {
        let settings = settings.normalized()
        guard settings.notificationsEnabled else { return NotificationPlan(requests: [], truncated: false) }
        var unique: [Int: Contest] = [:]
        for contest in contests.sorted(by: Contest.chronological) {
            guard contest.id > 0, contest.phase == "BEFORE", !settings.skippedIDs.contains(contest.id),
                  let start = contest.startDate, start > now else { continue }
            if unique[contest.id] == nil { unique[contest.id] = contest }
        }
        let upcoming = unique.values.sorted(by: Contest.chronological)
        let limit = max(0, min(capacity, maximumOwnedPending))
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "ru_RU")
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "HH:mm"
        var truncated = false
        var requests: [PlannedNotification] = []
        var byDay: [Date: [Contest]] = [:]

        func precedes(_ lhs: PlannedNotification, _ rhs: PlannedNotification) -> Bool {
            lhs.fireDate == rhs.fireDate ? lhs.id < rhs.id : lhs.fireDate < rhs.fireDate
        }
        // Only retain the first system-capacity candidates instead of allocating every possible
        // reminder (the Android-compatible interval range contains 10,080 possible offsets).
        func insert(_ request: PlannedNotification) {
            guard limit > 0 else { truncated = true; return }
            if requests.count == limit, let last = requests.last, !precedes(request, last) {
                truncated = true; return
            }
            let index = requests.firstIndex { precedes(request, $0) } ?? requests.endIndex
            requests.insert(request, at: index)
            if requests.count > limit { requests.removeLast(); truncated = true }
        }

        for contest in upcoming {
            guard let start = contest.startDate else { continue }
            let body = "Начало в \(formatter.string(from: start))"
            for minutes in settings.reminderMinutes {
                guard let id = reminderID(contest: contest, minutes: minutes),
                      !alreadyDelivered.contains(id) else { continue }
                let fire = start.addingTimeInterval(-TimeInterval(minutes) * 60)
                guard fire > now else { continue }
                // Offsets are descending, so later candidates for this contest cannot beat
                // the current horizon when their fire dates are strictly later.
                if requests.count == limit, let last = requests.last, fire > last.fireDate {
                    truncated = true; break
                }
                insert(PlannedNotification(id: id, fireDate: fire,
                                           title: String(contest.name.prefix(180)), body: body,
                                           contestIDs: [contest.id]))
            }
            if settings.digestEnabled {
                byDay[calendar.startOfDay(for: start), default: []].append(contest)
            }
        }

        for (day, contests) in byDay {
            guard let fire = digestFire(day: day, hour: settings.digestHour, minute: settings.digestMinute,
                                        calendar: calendar), fire > now else { continue }
            let id = digestID(day: day, calendar: calendar)
            guard !alreadyDelivered.contains(id) else { continue }
            let laterRounds = contests.filter { ($0.startDate ?? .distantPast) > fire }
            guard !laterRounds.isEmpty else { continue }
            // Prevent long notifications from dumping an unbounded payload. The remaining
            // contests are visible in the app, and the count remains accurate.
            let displayed = laterRounds.prefix(5).compactMap { contest -> String? in
                guard let start = contest.startDate else { return nil }
                return "\(formatter.string(from: start))  \(contest.name.prefix(180))"
            }
            var body = displayed.joined(separator: "\n")
            if laterRounds.count > displayed.count {
                body += "\nЕщё \(laterRounds.count - displayed.count)"
            }
            insert(PlannedNotification(id: id, fireDate: fire,
                                       title: "Сегодня на Codeforces", body: body,
                                       contestIDs: laterRounds.map(\.id)))
        }

        // The bounded insertion keeps stable order, including simultaneously due rounds.
        return NotificationPlan(requests: requests, truncated: truncated)
    }
}
