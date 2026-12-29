import Foundation

public enum LiveActivityCapability: Equatable, Sendable {
    case unavailable, foregroundOnly, scheduled
}

public enum LiveActivityPhase: Equatable, Sendable {
    case pending, active, stale, ended, dismissed, unknown
    public var isOutstanding: Bool { self != .ended && self != .dismissed }
}

public struct LiveActivityTarget: Equatable, Sendable {
    public let contestID: Int
    public let startTimeSeconds: Int64
    public let title: String

    public init(contestID: Int, startTimeSeconds: Int64, title: String) {
        self.contestID = contestID
        self.startTimeSeconds = startTimeSeconds
        // Keep ActivityKit's combined static/dynamic content comfortably below 4KB.
        self.title = String(String(decoding: title.utf8.prefix(800), as: UTF8.self).prefix(160))
    }

    public var occurrenceID: String { "\(contestID)@\(startTimeSeconds)" }
    public var start: Date { Date(timeIntervalSince1970: TimeInterval(startTimeSeconds)) }
    public var countdownStart: Date { start.addingTimeInterval(-LiveActivityPlanner.leadTime) }
}

public enum LiveActivityStartMode: Equatable, Sendable {
    case immediate
    case scheduled(Date)
}

public struct LiveActivityPlan: Equatable, Sendable {
    public let target: LiveActivityTarget
    public let mode: LiveActivityStartMode

    public init(target: LiveActivityTarget, mode: LiveActivityStartMode) {
        self.target = target
        self.mode = mode
    }
}

public enum LiveActivityPlanner {
    public static let leadTime: TimeInterval = 30 * 60
    /// Product policy, not an asserted Apple limit. Avoid occupying a scarce pending slot
    /// indefinitely based on an increasingly stale online contest schedule.
    public static let scheduleHorizon: TimeInterval = 72 * 60 * 60

    public static func nextTarget(contests: [Contest], settings: AppSettings,
                                  now: Date) -> LiveActivityTarget? {
        guard settings.notificationsEnabled, settings.liveActivityEnabled else { return nil }
        return contests.filter {
            $0.id > 0 && $0.phase == "BEFORE" && $0.durationSeconds > 0
                && !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                && !settings.skippedIDs.contains($0.id)
                && ($0.startDate.map { $0 > now } ?? false)
        }.sorted(by: Contest.chronological).first.flatMap { contest in
            guard let start = contest.startTimeSeconds else { return nil }
            return LiveActivityTarget(contestID: contest.id, startTimeSeconds: start,
                                      title: contest.name)
        }
    }

    public static func plan(contests: [Contest], settings: AppSettings, capability: LiveActivityCapability,
                            authorized: Bool, now: Date) -> LiveActivityPlan? {
        guard authorized, capability != .unavailable,
              let target = nextTarget(contests: contests, settings: settings, now: now) else { return nil }
        if now >= target.countdownStart {
            return LiveActivityPlan(target: target, mode: .immediate)
        }
        guard capability == .scheduled,
              target.countdownStart.timeIntervalSince(now) <= scheduleHorizon else { return nil }
        return LiveActivityPlan(target: target, mode: .scheduled(target.countdownStart))
    }

    /// One future wake while the application is active; not a background task guarantee.
    public static func nextBoundary(contests: [Contest], settings: AppSettings,
                                    capability: LiveActivityCapability, authorized: Bool,
                                    now: Date) -> Date? {
        guard authorized, capability != .unavailable,
              let target = nextTarget(contests: contests, settings: settings, now: now) else { return nil }
        if target.countdownStart <= now { return target.start }
        if capability == .scheduled {
            let horizonEntry = target.countdownStart.addingTimeInterval(-scheduleHorizon)
            if horizonEntry > now { return horizonEntry }
        }
        return target.countdownStart
    }
}
