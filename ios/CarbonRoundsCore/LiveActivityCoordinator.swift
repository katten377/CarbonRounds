import Foundation

public struct LiveActivitySnapshot: Equatable, Sendable {
    public let id: String
    public let target: LiveActivityTarget
    public let phase: LiveActivityPhase
    public let contentStart: Date

    public init(id: String, target: LiveActivityTarget, phase: LiveActivityPhase,
                contentStart: Date? = nil) {
        self.id = id
        self.target = target
        self.phase = phase
        self.contentStart = contentStart ?? target.start
    }
}

public protocol LiveActivityBackend: Sendable {
    func capability() async -> LiveActivityCapability
    func isAuthorized() async -> Bool
    func isForeground() async -> Bool
    func activities() async -> [LiveActivitySnapshot]
    func request(_ plan: LiveActivityPlan) async throws
    func update(id: String, target: LiveActivityTarget) async
    func end(id: String) async
}

/// Stores only small occurrence IDs/expiry dates, never account or device information.
public protocol LiveActivityIssueStore: Sendable {
    func load() async -> [String: Double]
    func save(_ values: [String: Double]) async
}

public actor InMemoryLiveActivityIssueStore: LiveActivityIssueStore {
    private var values: [String: Double] = [:]
    public init() {}
    public func load() -> [String: Double] { values }
    public func save(_ values: [String: Double]) { self.values = values }
}

public enum LiveActivityStatus: String, Equatable, Sendable {
    case disabled, unavailable, waiting, pending, active, suppressed, blocked, failed
}

public struct LiveActivityResult: Equatable, Sendable {
    public let status: LiveActivityStatus
    public let nextBoundary: Date?
    public init(status: LiveActivityStatus, nextBoundary: Date?) {
        self.status = status
        self.nextBoundary = nextBoundary
    }
}

/// Serial reconciliation, independent of UNUserNotificationCenter. A successful request is
/// recorded even if the user later removes its Activity; an identical occurrence is not
/// automatically resurrected. Explicit re-enable/unskip may clear that suppression.
public actor LiveActivityCoordinator {
    private let backend: any LiveActivityBackend
    private let issueStore: any LiveActivityIssueStore
    private var tail: Task<LiveActivityResult, Never>?
    private var generation = 0

    public init(backend: any LiveActivityBackend,
                issueStore: any LiveActivityIssueStore = InMemoryLiveActivityIssueStore()) {
        self.backend = backend
        self.issueStore = issueStore
    }

    public func reconcile(contests: [Contest], settings: AppSettings, now: Date = Date(),
                          resetAllIssues: Bool = false,
                          resetContestIDs: Set<Int> = []) async -> LiveActivityResult {
        let predecessor = tail
        let backend = self.backend
        let issueStore = self.issueStore
        generation += 1
        let revision = generation
        let task = Task<LiveActivityResult, Never> {
            if let predecessor { _ = await predecessor.value }
            return await Self.apply(backend: backend, issueStore: issueStore,
                                    contests: contests, settings: settings, now: now,
                                    resetAllIssues: resetAllIssues,
                                    resetContestIDs: resetContestIDs)
        }
        tail = task
        defer { if generation == revision { tail = nil } }
        return await task.value
    }

    private nonisolated static func bounded(_ values: [String: Double], now: Date) -> [String: Double] {
        let ordered = values.filter {
            $0.value.isFinite && $0.value >= now.timeIntervalSince1970
        }.sorted { $0.value == $1.value ? $0.key < $1.key : $0.value > $1.value }.prefix(64)
        return Dictionary(uniqueKeysWithValues: ordered.map { ($0.key, $0.value) })
    }

    private nonisolated static func remember(_ target: LiveActivityTarget, in issues: inout [String: Double]) {
        issues[target.occurrenceID] = target.start.addingTimeInterval(48 * 60 * 60).timeIntervalSince1970
    }

    private nonisolated static func pendingBoundary(plan: LiveActivityPlan,
                                                    boundary: Date?, now: Date) -> Date? {
        // If the app is still active and the system has not transitioned, re-check once
        // after the grace window rather than waiting until the actual contest deadline.
        let graceEnd = plan.target.countdownStart.addingTimeInterval(90)
        if case .immediate = plan.mode, graceEnd > now {
            return min(boundary ?? graceEnd, graceEnd)
        }
        return boundary
    }
    private nonisolated static func apply(backend: any LiveActivityBackend,
                                          issueStore: any LiveActivityIssueStore,
                                          contests: [Contest], settings: AppSettings, now: Date,
                                          resetAllIssues: Bool, resetContestIDs: Set<Int>) async -> LiveActivityResult {
        let capability = await backend.capability()
        let authorized = await backend.isAuthorized()
        let intended = LiveActivityPlanner.plan(contests: contests, settings: settings,
                                                 capability: capability, authorized: authorized, now: now)
        let boundary = LiveActivityPlanner.nextBoundary(contests: contests, settings: settings,
                                                         capability: capability, authorized: authorized, now: now)
        let current = await backend.activities()
        var issues = bounded(await issueStore.load(), now: now)
        if resetAllIssues { issues.removeAll() }
        if !resetContestIDs.isEmpty {
            issues = issues.filter { entry in
                guard let first = entry.key.split(separator: "@").first, let id = Int(first) else { return false }
                return !resetContestIDs.contains(id)
            }
        }
        // Every system-visible occurrence has been issued, even when persistence was interrupted.
        for snapshot in current {
            let explicitlyReset = resetAllIssues || resetContestIDs.contains(snapshot.target.contestID)
            if snapshot.phase.isOutstanding || !explicitlyReset {
                remember(snapshot.target, in: &issues)
            }
        }

        let outstanding = current.filter { $0.phase.isOutstanding }
        let matching = outstanding.filter { snapshot in
            guard let intended, snapshot.target.occurrenceID == intended.target.occurrenceID else { return false }
            switch (intended.mode, snapshot.phase) {
            case (.scheduled(_), .pending):
                // Pending update semantics aren't guaranteed. Cancel/reissue changed text.
                return snapshot.target == intended.target && snapshot.contentStart == intended.target.start
            case (.immediate, .pending):
                // Give ActivityKit a short transition grace. A request still pending long
                // after its start must be cancelled before an immediate replacement.
                return snapshot.target == intended.target && snapshot.contentStart == intended.target.start
                    && now.timeIntervalSince(intended.target.countdownStart) < 90
            case (.immediate, .active):
                return true
            default:
                return false
            }
        }.sorted {
            if $0.phase == .active && $1.phase != .active { return true }
            if $1.phase == .active && $0.phase != .active { return false }
            return $0.id < $1.id
        }
        let retained = matching.first
        let obsolete = outstanding.filter { $0.id != retained?.id }
        for snapshot in obsolete { await backend.end(id: snapshot.id) }

        // Apple documents ending active activities; pending cancellation must be confirmed from
        // the actual system list. Do not stack a replacement while an obsolete request survives.
        let afterEnd = await backend.activities()
        let remainingIDs = Set(afterEnd.filter { $0.phase.isOutstanding }.map(\.id))
        for snapshot in obsolete where !remainingIDs.contains(snapshot.id) {
            // A clock rollback can move an already-active countdown before its opening.
            // End the misleading activity, but do not replay its scheduled alert.
            let rolledBack: Bool
            if let intended, case .scheduled(_) = intended.mode {
                rolledBack = snapshot.phase == .active
                    && snapshot.target.occurrenceID == intended.target.occurrenceID
            } else {
                rolledBack = false
            }
            if snapshot.target.start > now, snapshot.phase != .stale, !rolledBack,
               snapshot.phase != .unknown, snapshot.target.occurrenceID != retained?.target.occurrenceID {
                // App-initiated cancellation, not a user dismissal. Re-enable the future occurrence
                // when it is eligible again (e.g. skip/unskip or a nearer contest appeared).
                issues.removeValue(forKey: snapshot.target.occurrenceID)
            }
        }
        let unexpected = afterEnd.filter { $0.phase.isOutstanding && $0.id != retained?.id }
        if !unexpected.isEmpty {
            await issueStore.save(bounded(issues, now: now))
            let retry = now.addingTimeInterval(30)
            return LiveActivityResult(status: .blocked, nextBoundary: min(boundary ?? retry, retry))
        }

        guard let intended else {
            await issueStore.save(bounded(issues, now: now))
            if !settings.notificationsEnabled || !settings.liveActivityEnabled {
                return LiveActivityResult(status: .disabled, nextBoundary: nil)
            }
            if !authorized || capability == .unavailable {
                return LiveActivityResult(status: .unavailable, nextBoundary: nil)
            }
            return LiveActivityResult(status: .waiting, nextBoundary: boundary)
        }

        if let retained, let actual = afterEnd.first(where: { $0.id == retained.id && $0.phase.isOutstanding }) {
            if actual.phase == .active
                && (actual.target != intended.target || actual.contentStart != intended.target.start) {
                await backend.update(id: actual.id, target: intended.target)
            }
            let checked = await backend.activities().first(where: {
                $0.id == actual.id && $0.phase.isOutstanding
            })
            await issueStore.save(bounded(issues, now: now))
            switch checked?.phase {
            case .active: return LiveActivityResult(status: .active, nextBoundary: boundary)
            case .pending: return LiveActivityResult(status: .pending,
                                                      nextBoundary: pendingBoundary(plan: intended, boundary: boundary, now: now))
            case .none: return LiveActivityResult(status: .suppressed, nextBoundary: boundary)
            default: return LiveActivityResult(status: .blocked, nextBoundary: boundary)
            }
        }

        guard issues[intended.target.occurrenceID] == nil else {
            await issueStore.save(bounded(issues, now: now))
            return LiveActivityResult(status: .suppressed, nextBoundary: boundary)
        }
        guard await backend.isForeground(), await backend.isAuthorized() else {
            await issueStore.save(bounded(issues, now: now))
            return LiveActivityResult(status: .waiting, nextBoundary: boundary)
        }
        do {
            try await backend.request(intended)
            remember(intended.target, in: &issues)
            await issueStore.save(bounded(issues, now: now))
            let actual = await backend.activities().first(where: {
                $0.target.occurrenceID == intended.target.occurrenceID && $0.phase.isOutstanding
            })
            switch actual?.phase {
            case .pending: return LiveActivityResult(status: .pending,
                                                      nextBoundary: pendingBoundary(plan: intended, boundary: boundary, now: now))
            case .active: return LiveActivityResult(status: .active, nextBoundary: boundary)
            default: return LiveActivityResult(status: .suppressed, nextBoundary: boundary)
            }
        } catch {
            // Ordinary notification scheduling has never been altered.
            await issueStore.save(bounded(issues, now: now))
            return LiveActivityResult(status: .failed, nextBoundary: boundary)
        }
    }
}
