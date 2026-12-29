import ActivityKit
import CarbonRoundsCore
import Foundation
import UIKit

private enum LiveActivityRequestError: Error {
    case unavailable, notForeground, invalidDeadline, existingActivity, unauthorized
}

/// Requests are made only while the application is actually active. The SDK26 branch is
/// conditionally compiled so the earlier iOS17 deployment target and old SDK builds work.
@MainActor
final class SystemLiveActivityBackend: LiveActivityBackend {
    private let qaOnly: Bool

    init(qaOnly: Bool = false) { self.qaOnly = qaOnly }

    private func relevant(_ activity: Activity<RoundActivityAttributes>) -> Bool {
        !qaOnly || (997_001...997_099).contains(activity.attributes.contestID)
    }

    private var current: [Activity<RoundActivityAttributes>] {
        Activity<RoundActivityAttributes>.activities.filter(relevant)
    }

    func capability() async -> LiveActivityCapability {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) { return .scheduled }
        #endif
        return .foregroundOnly
    }

    func isAuthorized() async -> Bool { ActivityAuthorizationInfo().areActivitiesEnabled }
    func isForeground() async -> Bool { UIApplication.shared.applicationState == .active }

    private func phase(_ state: ActivityState) -> LiveActivityPhase {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *), state == .pending { return .pending }
        #endif
        switch state {
        case .active: return .active
        case .stale: return .stale
        case .ended: return .ended
        case .dismissed: return .dismissed
        default: return .unknown
        }
    }

    func observeFirstActivityState(_ onChange: @escaping @MainActor () -> Void) async {
        guard let activity = current.first(where: { phase($0.activityState).isOutstanding }) else { return }
        var previous = phase(activity.activityState)
        for await state in activity.activityStateUpdates {
            guard !Task.isCancelled else { return }
            let next = phase(state)
            if next != previous {
                previous = next
                onChange()
            }
        }
    }
    func activities() async -> [LiveActivitySnapshot] {
        current.map { activity in
            LiveActivitySnapshot(id: activity.id,
                                 target: LiveActivityTarget(contestID: activity.attributes.contestID,
                                                            startTimeSeconds: activity.attributes.startTimeSeconds,
                                                            title: activity.content.state.title),
                                 phase: phase(activity.activityState),
                                 contentStart: activity.content.state.start)
        }
    }

    private func content(_ target: LiveActivityTarget) -> ActivityContent<RoundActivityAttributes.ContentState> {
        ActivityContent(state: RoundActivityAttributes.ContentState(title: target.title, start: target.start),
                        staleDate: target.start, relevanceScore: 0.9)
    }

    func request(_ plan: LiveActivityPlan) async throws {
        // Recheck synchronously after every preceding await in the coordinator.
        guard UIApplication.shared.applicationState == .active else { throw LiveActivityRequestError.notForeground }
        guard ActivityAuthorizationInfo().areActivitiesEnabled else { throw LiveActivityRequestError.unauthorized }
        guard !current.contains(where: { phase($0.activityState).isOutstanding }) else {
            throw LiveActivityRequestError.existingActivity
        }
        let target = plan.target
        let now = Date()
        guard target.start > now else { throw LiveActivityRequestError.invalidDeadline }
        let attrs = RoundActivityAttributes(contestID: target.contestID,
                                            startTimeSeconds: target.startTimeSeconds)
        let content = content(target)

        switch plan.mode {
        case .immediate:
            guard now >= target.countdownStart else { throw LiveActivityRequestError.invalidDeadline }
            _ = try Activity<RoundActivityAttributes>.request(attributes: attrs, content: content, pushType: nil)
        case .scheduled(let start):
            // If the request crossed the boundary while awaiting ActivityKit, request immediate
            // only in the actual countdown window. Never schedule an already-past date.
            if start <= now, now >= target.countdownStart {
                _ = try Activity<RoundActivityAttributes>.request(attributes: attrs, content: content, pushType: nil)
                return
            }
            guard start == target.countdownStart, start > now else {
                throw LiveActivityRequestError.invalidDeadline
            }
            #if compiler(>=6.2)
            if #available(iOS 26.0, *) {
                // ActivityKit requires an alert configuration when scheduling. The ordinary
                // -30/-10 local reminders remain independent, including if this request fails.
                let alert = AlertConfiguration(title: "CarbonRounds",
                                               body: "До старта тура 30 минут",
                                               sound: .default)
                _ = try Activity<RoundActivityAttributes>.request(attributes: attrs, content: content,
                                                                  pushType: nil, style: .standard,
                                                                  alertConfiguration: alert, start: start)
                return
            }
            #endif
            throw LiveActivityRequestError.unavailable
        }
    }

    func update(id: String, target: LiveActivityTarget) async {
        guard let activity = current.first(where: { $0.id == id }),
              activity.activityState == .active,
              activity.attributes.contestID == target.contestID,
              activity.attributes.startTimeSeconds == target.startTimeSeconds else { return }
        await activity.update(content(target))
    }

    func end(id: String) async {
        guard let activity = current.first(where: { $0.id == id }),
              phase(activity.activityState).isOutstanding else { return }
        // On iOS26 this is also attempted for pending requests; the coordinator checks the
        // subsequent system list rather than assuming cancellation succeeded.
        await activity.end(nil, dismissalPolicy: .immediate)
    }
}

/// A tiny app-local ledger, covered by the existing own-app UserDefaults privacy reason.
actor LocalLiveActivityIssueStore: LiveActivityIssueStore {
    private let key = "carbonrounds.liveactivity.issued.v1"
    private let defaults = UserDefaults.standard

    func load() -> [String: Double] {
        defaults.dictionary(forKey: key) as? [String: Double] ?? [:]
    }

    func save(_ values: [String: Double]) {
        if values != load() { defaults.set(values, forKey: key) }
    }
}
