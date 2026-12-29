import Foundation
#if canImport(UserNotifications)
import UserNotifications
#endif

public enum NotificationAuthorization: Equatable, Sendable {
    case notDetermined, denied, authorized, provisional, ephemeral

    public var allowsScheduling: Bool {
        switch self {
        case .authorized, .provisional, .ephemeral: return true
        case .notDetermined, .denied: return false
        }
    }
}

public struct PendingNotification: Equatable, Sendable {
    public let id: String
    public let fireDate: Date?
    public let title: String
    public let body: String

    public init(id: String, fireDate: Date?, title: String, body: String) {
        self.id = id
        self.fireDate = fireDate
        self.title = title
        self.body = body
    }

    public func matches(_ plan: PlannedNotification) -> Bool {
        guard id == plan.id, title == plan.title, body == plan.body,
              let fireDate else { return false }
        return abs(fireDate.timeIntervalSince(plan.fireDate)) < 0.5
    }
}

/// The protocol enables deterministic schedule tests without touching the actual notification
/// center or making external requests.
public protocol NotificationBackend: Sendable {
    func authorizationStatus() async -> NotificationAuthorization
    func requestAuthorization() async throws -> Bool
    func pending() async -> [PendingNotification]
    func deliveredIDs() async -> Set<String>
    func removePending(ids: [String]) async
    func removeDelivered(ids: [String]) async
    func schedule(_ notification: PlannedNotification) async throws
}

public enum NotificationSchedulerError: Error, LocalizedError, Sendable {
    case notAuthorized, capacityExceeded, elapsedDeadline

    public var errorDescription: String? {
        switch self {
        case .notAuthorized: return "Разрешите уведомления в настройках iOS."
        case .capacityExceeded: return "Достигнут лимит запланированных уведомлений iOS."
        case .elapsedDeadline: return "Время уведомления уже прошло."
        }
    }
}

/// A tiny, bounded record of *observed* deliveries, also useful if a user clears the
/// Notification Center and later changes the clock/time zone. This is not a claim that iOS
/// exposes a complete history of notifications shown while the application never ran.
enum DeliveryHistory {
    static func merged(previous: [String: Double], observed: Set<String>, now: Date) -> [String: Double] {
        let stamp = now.timeIntervalSince1970
        var entries = previous.filter {
            NotificationPlanner.isScheduledID($0.key) && $0.value.isFinite
                && stamp - $0.value <= 7 * 86_400
        }
        for id in observed where NotificationPlanner.isScheduledID(id) { entries[id] = stamp }
        let newest = entries.sorted {
            $0.value == $1.value ? $0.key < $1.key : $0.value > $1.value
        }.prefix(256)
        return Dictionary(uniqueKeysWithValues: newest.map { ($0.key, $0.value) })
    }
}

private final class LocalDeliveryHistory: @unchecked Sendable {
    private let defaults: UserDefaults
    private let key = "carbonrounds.notification.delivered.v1"

    init(defaults: UserDefaults = .standard) { self.defaults = defaults }

    func remember(_ observed: Set<String>, now: Date) -> Set<String> {
        let previous = defaults.dictionary(forKey: key) as? [String: Double] ?? [:]
        let current = DeliveryHistory.merged(previous: previous, observed: observed, now: now)
        if current != previous { defaults.set(current, forKey: key) }
        return Set(current.keys)
    }
}

/// Serializes reconciliations, even when multiple SwiftUI tasks update in parallel. The last
/// queued settings snapshot wins. Existing valid requests are preserved; changed text/times
/// are updated under the same ID. Pending requests belonging to other features are untouched.
public struct NotificationReconciliation: Equatable, Sendable {
    public let count: Int
    public let truncated: Bool
}

public actor NotificationScheduler {
    private let backend: any NotificationBackend
    private let deliveryHistory: LocalDeliveryHistory?
    private var tail: Task<NotificationReconciliation, Error>?
    private var generation = 0

    public init(backend: any NotificationBackend) {
        self.backend = backend
        self.deliveryHistory = nil
    }

    #if canImport(UserNotifications)
    public init() {
        self.backend = SystemNotificationBackend()
        self.deliveryHistory = LocalDeliveryHistory()
    }
    #endif

    public func authorizationStatus() async -> NotificationAuthorization {
        await backend.authorizationStatus()
    }

    public func requestAuthorization() async throws -> Bool {
        try await backend.requestAuthorization()
    }

    public func reconcile(contests: [Contest], settings: AppSettings,
                          now: Date = Date(), calendar: Calendar = .current) async throws -> Int {
        try await reconcileDetailed(contests: contests, settings: settings, now: now, calendar: calendar).count
    }

    public func reconcileDetailed(contests: [Contest], settings: AppSettings,
                                  now: Date = Date(), calendar: Calendar = .current) async throws -> NotificationReconciliation {
        let predecessor = tail
        let backend = self.backend
        let history = self.deliveryHistory
        generation += 1
        let revision = generation
        let task = Task<NotificationReconciliation, Error> {
            if let predecessor { _ = try? await predecessor.value }
            return try await Self.apply(backend: backend, contests: contests,
                                        settings: settings, now: now, calendar: calendar, history: history)
        }
        tail = task
        defer { if generation == revision { tail = nil } }
        return try await task.value
    }

    private nonisolated static func apply(backend: any NotificationBackend,
                                           contests: [Contest], settings: AppSettings,
                                           now: Date, calendar: Calendar, history: LocalDeliveryHistory?) async throws -> NotificationReconciliation {
        let pending = await backend.pending()
        let own = pending.filter { NotificationPlanner.isScheduledID($0.id) }
        let delivered = await backend.deliveredIDs()
        let knownDelivered = delivered.union(history?.remember(delivered, now: now) ?? [])
        let authorization = await backend.authorizationStatus()
        guard settings.notificationsEnabled, authorization.allowsScheduling else {
            let isOwned: (String) -> Bool = { NotificationPlanner.isScheduledID($0) || $0 == NotificationPlanner.testID }
            await backend.removePending(ids: pending.map(\.id).filter(isOwned))
            await backend.removeDelivered(ids: delivered.filter(isOwned).sorted())
            return NotificationReconciliation(count: 0, truncated: false)
        }

        // Keep 4 slots in reserve and never let this planner displace unrelated pending requests.
        let otherCount = pending.count - own.count
        let capacity = max(0, min(NotificationPlanner.maximumOwnedPending, 64 - otherCount))
        let result = NotificationPlanner.makePlanDetailed(contests: contests, settings: settings,
                                                 now: now, calendar: calendar,
                                                 alreadyDelivered: knownDelivered, capacity: capacity)
        let plan = result.requests
        let desiredIDs = Set(plan.map(\.id))
        await backend.removePending(ids: own.filter { !desiredIDs.contains($0.id) }.map(\.id))

        // Remove displayed reminders for skipped, cancelled, elapsed or rescheduled rounds.
        // Leave an already delivered daily digest alone unless digest is disabled; it is an
        // historical notice, and keeping its ID visible prevents a duplicate after timezone changes.
        let eligibleRounds = contests.filter {
            $0.phase == "BEFORE" && ($0.startDate ?? .distantPast) > now
                && !settings.skippedIDs.contains($0.id)
        }
        let validOccurrences = Set(eligibleRounds.compactMap(\.occurrenceID))
        let validOffsets = Set(settings.normalized().reminderMinutes)
        let staleDelivered = delivered.filter { id in
            if id.hasPrefix(NotificationPlanner.reminderPrefix) {
                let suffix = id.dropFirst(NotificationPlanner.reminderPrefix.count)
                let pieces = suffix.split(separator: ".", omittingEmptySubsequences: false)
                guard pieces.count == 2, let minutes = Int(pieces[1]) else { return true }
                return !validOccurrences.contains(String(pieces[0])) || !validOffsets.contains(minutes)
            }
            return id.hasPrefix(NotificationPlanner.digestPrefix) && !settings.digestEnabled
        }
        await backend.removeDelivered(ids: staleDelivered.sorted())

        var failure: (any Error)?
        for request in plan {
            if own.first(where: { $0.id == request.id })?.matches(request) == true { continue }
            do {
                try await backend.schedule(request)
            } catch {
                // Never leave an obsolete notification with the old date or digest text.
                // A failed replacement must be visible but cannot block unrelated reminders.
                if own.contains(where: { $0.id == request.id }) {
                    await backend.removePending(ids: [request.id])
                }
                if failure == nil { failure = error }
            }
        }
        if let failure { throw failure }
        return NotificationReconciliation(count: plan.count, truncated: result.truncated)
    }

    public func testNotification() async throws {
        let predecessor = tail
        let backend = self.backend
        generation += 1
        let revision = generation
        let task = Task<NotificationReconciliation, Error> {
            if let predecessor { _ = try? await predecessor.value }
            try await Self.scheduleTest(backend: backend)
            return NotificationReconciliation(count: 0, truncated: false)
        }
        tail = task
        defer { if generation == revision { tail = nil } }
        _ = try await task.value
    }

    private nonisolated static func scheduleTest(backend: any NotificationBackend) async throws {
        guard await backend.authorizationStatus().allowsScheduling else {
            throw NotificationSchedulerError.notAuthorized
        }
        let pending = await backend.pending()
        guard pending.count < 64 || pending.contains(where: { $0.id == NotificationPlanner.testID }) else {
            throw NotificationSchedulerError.capacityExceeded
        }
        let notification = PlannedNotification(
            id: NotificationPlanner.testID, fireDate: Date().addingTimeInterval(2),
            title: "CarbonRounds", body: "Уведомления работают", contestIDs: [])
        try await backend.schedule(notification)
    }
}

#if canImport(UserNotifications)
/// UIKit/SwiftUI controls foreground presentation; system preferences (Focus, quiet delivery,
/// Scheduled Summary) are respected. This does not claim periodic execution after Force Quit.
public final class SystemNotificationBackend: NotificationBackend, @unchecked Sendable {
    private let center: UNUserNotificationCenter

    public init(center: UNUserNotificationCenter = .current()) {
        self.center = center
    }

    public func authorizationStatus() async -> NotificationAuthorization {
        let settings = await center.notificationSettings()
        switch settings.authorizationStatus {
        case .notDetermined: return .notDetermined
        case .denied: return .denied
        case .authorized: return .authorized
        case .provisional: return .provisional
        case .ephemeral: return .ephemeral
        @unknown default: return .denied
        }
    }

    public func requestAuthorization() async throws -> Bool {
        try await center.requestAuthorization(options: [.alert, .sound, .badge])
    }

    public func pending() async -> [PendingNotification] {
        await center.pendingNotificationRequests().map { request in
            let fire: Date?
            if let trigger = request.trigger as? UNCalendarNotificationTrigger {
                fire = trigger.nextTriggerDate()
            } else if let trigger = request.trigger as? UNTimeIntervalNotificationTrigger {
                fire = trigger.nextTriggerDate()
            } else {
                fire = nil
            }
            return PendingNotification(id: request.identifier, fireDate: fire,
                                       title: request.content.title, body: request.content.body)
        }
    }

    public func deliveredIDs() async -> Set<String> {
        Set(await center.deliveredNotifications().map { $0.request.identifier })
    }

    public func removePending(ids: [String]) async {
        if !ids.isEmpty { center.removePendingNotificationRequests(withIdentifiers: ids) }
    }

    public func removeDelivered(ids: [String]) async {
        if !ids.isEmpty { center.removeDeliveredNotifications(withIdentifiers: ids) }
    }

    public func schedule(_ notification: PlannedNotification) async throws {
        guard notification.fireDate > Date() else {
            throw NotificationSchedulerError.elapsedDeadline
        }
        let content = UNMutableNotificationContent()
        content.title = notification.title
        content.body = notification.body
        content.sound = .default
        content.threadIdentifier = "carbonrounds.contests"
        // No critical alert, no time-sensitive privilege, no special background mode.
        content.userInfo = ["contestIDs": notification.contestIDs]
        // A non-repeating, explicit UTC date avoids local-time drift for contest reminders.
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(secondsFromGMT: 0)!
        var date = utc.dateComponents([.year, .month, .day, .hour, .minute, .second],
                                      from: notification.fireDate)
        date.calendar = utc
        date.timeZone = utc.timeZone
        let trigger = UNCalendarNotificationTrigger(dateMatching: date, repeats: false)
        try await center.add(UNNotificationRequest(identifier: notification.id,
                                                    content: content, trigger: trigger))
    }
}
#endif
