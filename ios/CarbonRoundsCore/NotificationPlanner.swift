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

    private static func timeString(_ date: Date, calendar: Calendar) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "ru_RU")
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: date)
    }

    /// Creates only future, one-shot notifications, never a repeating empty digest.
    /// No retroactive catch-up alerts: iOS may have already delivered a notification while
    /// the app was inactive. Matching occurrence IDs prevent duplicate pending alerts.
    public static func makePlan(contests: [Contest], settings: AppSettings,
                                now: Date = Date(), calendar: Calendar = .current,
                                alreadyDelivered: Set<String> = [], capacity: Int = maximumOwnedPending)
    -> [PlannedNotification] {
        let settings = settings.normalized()
        guard settings.notificationsEnabled, capacity > 0 else { return [] }
        var unique: [Int: Contest] = [:]
        for contest in contests.sorted(by: Contest.chronological) {
            guard contest.id > 0, contest.phase == "BEFORE", !settings.skippedIDs.contains(contest.id),
                  let start = contest.startDate, start > now else { continue }
            if unique[contest.id] == nil { unique[contest.id] = contest }
        }
        let upcoming = unique.values.sorted(by: Contest.chronological)
        let limit = min(capacity, maximumOwnedPending)
        var requests: [PlannedNotification] = []
        var byDay: [Date: [Contest]] = [:]

        func precedes(_ lhs: PlannedNotification, _ rhs: PlannedNotification) -> Bool {
            lhs.fireDate == rhs.fireDate ? lhs.id < rhs.id : lhs.fireDate < rhs.fireDate
        }
        // Only retain the first system-capacity candidates instead of allocating every possible
        // reminder (the Android-compatible interval range contains 10,080 possible offsets).
        func insert(_ request: PlannedNotification) {
            if requests.count == limit, let last = requests.last, !precedes(request, last) { return }
            let index = requests.firstIndex { precedes(request, $0) } ?? requests.endIndex
            requests.insert(request, at: index)
            if requests.count > limit { requests.removeLast() }
        }

        for contest in upcoming {
            guard let start = contest.startDate else { continue }
            for minutes in settings.reminderMinutes {
                guard let id = reminderID(contest: contest, minutes: minutes),
                      !alreadyDelivered.contains(id) else { continue }
                let fire = start.addingTimeInterval(-TimeInterval(minutes) * 60)
                guard fire > now else { continue }
                // Offsets are descending, so later candidates for this contest cannot beat
                // the current horizon when their fire dates are strictly later.
                if requests.count == limit, let last = requests.last, fire > last.fireDate { break }
                let body = "Начало в \(timeString(start, calendar: calendar))"
                insert(PlannedNotification(id: id, fireDate: fire,
                                           title: String(contest.name.prefix(180)), body: body,
                                           contestIDs: [contest.id]))
            }
            if settings.digestEnabled {
                byDay[calendar.startOfDay(for: start), default: []].append(contest)
            }
        }

        for (day, contests) in byDay {
            // nextTime handles nonexistent wall-clock times on DST transitions.
            guard let fire = calendar.date(bySettingHour: settings.digestHour,
                                           minute: settings.digestMinute, second: 0, of: day,
                                           matchingPolicy: .nextTime,
                                           repeatedTimePolicy: .first,
                                           direction: .forward),
                  calendar.isDate(fire, inSameDayAs: day), fire > now else { continue }
            let id = digestID(day: day, calendar: calendar)
            guard !alreadyDelivered.contains(id) else { continue }
            let laterRounds = contests.filter { ($0.startDate ?? .distantPast) > fire }
            guard !laterRounds.isEmpty else { continue }
            // Prevent long notifications from dumping an unbounded payload. The remaining
            // contests are visible in the app, and the count remains accurate.
            let displayed = laterRounds.prefix(5).compactMap { contest -> String? in
                guard let start = contest.startDate else { return nil }
                return "\(timeString(start, calendar: calendar))  \(contest.name.prefix(180))"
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
        return requests
    }
}
