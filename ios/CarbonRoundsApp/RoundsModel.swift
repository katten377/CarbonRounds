import SwiftUI
import ActivityKit
import CarbonRoundsCore

@MainActor
final class RoundsModel: ObservableObject {
    @Published private(set) var settings = AppSettings()
    @Published private(set) var contests: [Contest] = []
    @Published private(set) var lastRefreshed: Date?
    @Published private(set) var isRefreshing = false
    @Published private(set) var refreshFailed = false
    @Published private(set) var authorization: NotificationAuthorization = .notDetermined
    @Published private(set) var planFailed = false
    @Published private(set) var notice: String?
    @Published private(set) var liveActivityStatus: LiveActivityStatus = .disabled
    #if DEBUG
    @Published private(set) var liveActivityQAStatus = "none"
    #endif

    private let api = ContestAPI()
    private let store = LocalStore()
    private let emergencyNotifications = "carbonrounds.emergency.notificationsOff"
    private let emergencyLive = "carbonrounds.emergency.liveOff"
    private func applyEmergencyDisable() {
        let defaults = UserDefaults.standard
        if defaults.bool(forKey: emergencyNotifications) { settings.notificationsEnabled = false }
        if !settings.notificationsEnabled || defaults.bool(forKey: emergencyLive) { settings.liveActivityEnabled = false }
    }
    private let scheduler = NotificationScheduler()
    private var lastAttempt: Date?
    @Published private(set) var storageAvailable = true
    @Published private(set) var notificationPlanLimited = false
    private var planRevision = 0
    private var planTask: Task<Void, Never>?
    private let fixture: Bool
    let liveActivityQAEnabled: Bool
    private let liveBackend: SystemLiveActivityBackend
    private let liveCoordinator: LiveActivityCoordinator
    private var liveRevision = 0
    private var liveTask: Task<Void, Never>?
    private var liveBoundaryTask: Task<Void, Never>?
    private var liveStateTask: Task<Void, Never>?
    private var sceneIsActive = false
    private var resetAllLiveIssues = false
    private var resetLiveContestIDs: Set<Int> = []

    init() {
        #if DEBUG
        let qaEnabled = ProcessInfo.processInfo.arguments.contains("--liveactivity-qa")
        fixture = ProcessInfo.processInfo.arguments.contains("--ui-testing") || qaEnabled
        #else
        let qaEnabled = false
        fixture = false
        #endif
        liveActivityQAEnabled = qaEnabled
        let backend = SystemLiveActivityBackend(qaOnly: qaEnabled)
        liveBackend = backend
        if qaEnabled {
            liveCoordinator = LiveActivityCoordinator(backend: backend, issueStore: InMemoryLiveActivityIssueStore())
        } else {
            liveCoordinator = LiveActivityCoordinator(backend: backend, issueStore: LocalLiveActivityIssueStore())
        }
        #if DEBUG
        if fixture {
            let now = Int64(Date().timeIntervalSince1970)
            contests = [
                Contest(id: 101, name: "Codeforces Round #101 (Div. 2)", type: "CF",
                        phase: "BEFORE", startTimeSeconds: now + 7_200, durationSeconds: 7_200),
                Contest(id: 102, name: "Educational Codeforces Round 42 (Rated for Div. 2)",
                        type: "ICPC", phase: "BEFORE", startTimeSeconds: now + 25_200,
                        durationSeconds: 7_200),
                Contest(id: 103, name: "Codeforces Round #103 (Div. 3)", type: "CF",
                        phase: "BEFORE", startTimeSeconds: now + 97_200, durationSeconds: 9_000),
                Contest(id: 104, name: "Codeforces Global Round", type: "CF",
                        phase: "BEFORE", startTimeSeconds: nil, durationSeconds: 10_800)
            ]
            if ProcessInfo.processInfo.arguments.contains("--light") {
                settings.theme = .light
            } else {
                settings.theme = .dark
            }
            lastRefreshed = Date()
            authorization = .authorized
            return
        }
        #endif

        do {
            if let state = try store.load() {
                contests = state.contests
                settings = state.settings.normalized()
                lastRefreshed = state.lastRefreshed
            }
        } catch {
            // Preserve a possibly recoverable cache; do not overwrite it with defaults.
            storageAvailable = false
            settings.notificationsEnabled = false
            settings.liveActivityEnabled = false
            notice = "Не удалось прочитать сохранённые данные. Напоминания приостановлены. В настройках можно повторить чтение или восстановить хранилище."
        }
        applyEmergencyDisable()
    }

    private func persist(contests: [Contest], settings: AppSettings, date: Date?) -> Bool {
        guard !fixture else { return true }
        guard storageAvailable else {
            notice = "Локальное хранилище недоступно. Изменения не сохранены."
            return false
        }
        do {
            try store.save(StoredState(contests: contests, settings: settings, lastRefreshed: date))
            return true
        } catch {
            notice = "Не удалось сохранить данные. Повторите попытку."
            return false
        }
    }

    func changeSettings(_ change: (inout AppSettings) -> Void) {
        let previous = settings
        var next = previous
        change(&next)
        next = next.normalized()
        guard persist(contests: contests, settings: next, date: lastRefreshed) else {
            if !next.notificationsEnabled && previous.notificationsEnabled {
                UserDefaults.standard.set(true, forKey: emergencyNotifications)
                UserDefaults.standard.set(true, forKey: emergencyLive)
                settings.notificationsEnabled = false
                settings.liveActivityEnabled = false
                updateNotifications()
            } else if !next.liveActivityEnabled && previous.liveActivityEnabled {
                UserDefaults.standard.set(true, forKey: emergencyLive)
                settings.liveActivityEnabled = false
                updateNotifications()
            }
            return
        }
        settings = next
        if next.notificationsEnabled && !previous.notificationsEnabled {
            UserDefaults.standard.removeObject(forKey: emergencyNotifications)
        }
        if next.liveActivityEnabled && !previous.liveActivityEnabled {
            UserDefaults.standard.removeObject(forKey: emergencyLive)
        }
        let explicitEnable = next.liveActivityEnabled && next.notificationsEnabled
            && (!previous.liveActivityEnabled || !previous.notificationsEnabled)
        updateNotifications(resetLiveIssues: explicitEnable,
                            resetContestIDs: previous.skippedIDs.subtracting(next.skippedIDs))
    }

    func retryStorage(reset: Bool = false) async {
        guard !fixture, !storageAvailable else { return }
        do {
            if reset { try store.backupAndReset() }
            guard let state = try store.load() else {
                notice = "Сохранённые данные не найдены. Можно начать с нового хранилища."
                return
            }
            settings = state.settings.normalized()
            contests = state.contests
            lastRefreshed = state.lastRefreshed
            storageAvailable = true
            applyEmergencyDisable()
            notice = nil
            updateNotifications()
            await refresh()
        } catch {
            notice = "Хранилище пока недоступно. Исходные данные не удалены."
        }
    }

    func toggleSkipped(_ contest: Contest) {
        changeSettings {
            if $0.skippedIDs.remove(contest.id) == nil {
                $0.skippedIDs.insert(contest.id)
            }
        }
    }

    func activate() async {
        sceneIsActive = true
        if !fixture {
            authorization = await scheduler.authorizationStatus()
            updateNotifications()
            await refreshIfDue()
        }
    }

    func refreshIfDue() async {
        guard lastAttempt.map({ let age = Date().timeIntervalSince($0); return age < 0 || age >= 300 }) ?? true else { return }
        await refresh()
    }

    func refresh() async {
        guard !fixture, !isRefreshing else { return }
        isRefreshing = true
        lastAttempt = Date()
        defer { isRefreshing = false }
        do {
            let fetched = try await api.fetchContests()
            try Task.checkCancellation()
            let date = Date()
            // The currently loaded preferences win if the user edited them during the fetch.
            guard persist(contests: fetched, settings: settings, date: date) else {
                refreshFailed = true
                return
            }
            contests = fetched
            lastRefreshed = date
            refreshFailed = false
            updateNotifications()
        } catch is CancellationError {
            // The next foreground activation may retry a cancelled request.
            lastAttempt = nil
        } catch {
            guard !Task.isCancelled else {
                lastAttempt = nil
                return
            }
            refreshFailed = true
        }
    }

    /// One serial reconciliation loop; edits during a pending asynchronous write
    /// enqueue the newest snapshot instead of racing another scheduler call.
    func updateNotifications(resetLiveIssues: Bool = false, resetContestIDs: Set<Int> = []) {
        guard !fixture else { return }
        updateLiveActivity(resetAll: resetLiveIssues, resetIDs: resetContestIDs)
        planRevision += 1
        guard planTask == nil else { return }
        planTask = Task { [weak self] in
            await self?.reconcileNotifications()
        }
    }

    private func reconcileNotifications() async {
        defer { planTask = nil }
        while true {
            let revision = planRevision
            let snapshot = contests
            var preferences = settings
            if !storageAvailable { preferences.notificationsEnabled = false }
            let status = await scheduler.authorizationStatus()
            var failed = false
            var limited = false
            do {
                let result = try await scheduler.reconcileDetailed(
                    contests: snapshot, settings: preferences, now: Date(), calendar: .current
                )
                limited = result.truncated
            } catch {
                failed = true
            }
            if revision == planRevision {
                authorization = status
                planFailed = failed
                notificationPlanLimited = limited
                return
            }
        }
    }

    func deactivate() {
        sceneIsActive = false
        liveBoundaryTask?.cancel()
        liveBoundaryTask = nil
        liveStateTask?.cancel()
        liveStateTask = nil
        // Do not end a valid scheduled/active activity simply because the app goes to background.
    }

    /// Keep authorization independent of the standard notification permissions.
    func observeLiveActivityAuthorization() async {
        guard !fixture else { return }
        let info = ActivityAuthorizationInfo()
        var last = info.areActivitiesEnabled
        for await enabled in info.activityEnablementUpdates {
            guard !Task.isCancelled else { return }
            if enabled != last {
                last = enabled
                updateLiveActivity()
            }
        }
    }

    private func updateLiveActivity(resetAll: Bool = false, resetIDs: Set<Int> = []) {
        guard !fixture else { return }
        resetAllLiveIssues = resetAllLiveIssues || resetAll
        resetLiveContestIDs.formUnion(resetIDs)
        liveRevision += 1
        guard liveTask == nil else { return }
        liveTask = Task { [weak self] in
            await self?.reconcileLiveActivities()
        }
    }

    private func reconcileLiveActivities() async {
        defer { liveTask = nil }
        while true {
            let revision = liveRevision
            let resetAll = resetAllLiveIssues
            let resetIDs = resetLiveContestIDs
            resetAllLiveIssues = false
            resetLiveContestIDs.removeAll()
            var preferences = settings
            if !storageAvailable { preferences.liveActivityEnabled = false }
            let result = await liveCoordinator.reconcile(contests: contests, settings: preferences,
                                                          now: Date(), resetAllIssues: resetAll,
                                                          resetContestIDs: resetIDs)
            if revision == liveRevision {
                liveActivityStatus = result.status
                scheduleLiveBoundary(result.nextBoundary)
                observeCurrentActivity(result.status)
                return
            }
        }
    }

    /// A single foreground deadline wake (the widget renders its countdown itself).
    /// It is cancelled when leaving the app; no polling or background mode is installed.
    private func scheduleLiveBoundary(_ boundary: Date?) {
        liveBoundaryTask?.cancel()
        liveBoundaryTask = nil
        guard sceneIsActive, let boundary else { return }
        let delay = max(0.25, min(86_400, boundary.timeIntervalSinceNow))
        liveBoundaryTask = Task { [weak self] in
            do { try await Task.sleep(for: .milliseconds(Int64(delay * 1000))) }
            catch { return }
            guard !Task.isCancelled else { return }
            self?.updateLiveActivity()
        }
    }

    private func observeCurrentActivity(_ status: LiveActivityStatus) {
        liveStateTask?.cancel()
        liveStateTask = nil
        guard sceneIsActive, status == .pending || status == .active || status == .blocked else { return }
        let backend = liveBackend
        liveStateTask = Task { [weak self] in
            await backend.observeFirstActivityState { [weak self] in
                self?.updateLiveActivity()
            }
        }
    }

    #if DEBUG
    enum LiveActivityQAAction: Equatable { case immediate, pending, cancel }

    /// Explicit simulator-only QA actions. No CF API, account, persistent preferences or
    /// ordinary UNUserNotificationCenter requests are triggered by this fixture.
    func runLiveActivityQA(_ action: LiveActivityQAAction) async {
        guard liveActivityQAEnabled else { return }
        let now = Date()
        if action == .pending, await liveBackend.capability() != .scheduled {
            liveActivityQAStatus = "unavailable"
            return
        }
        let delay: Int64 = action == .pending ? 1920 : 120
        let round = Contest(id: action == .pending ? 997_002 : 997_001,
                            name: "Codeforces Round — ActivityKit QA",
                            startTimeSeconds: Int64(now.timeIntervalSince1970) + delay, durationSeconds: 7200)
        let result = await liveCoordinator.reconcile(
            contests: action == .cancel ? [] : [round],
            settings: AppSettings(liveActivityEnabled: action != .cancel),
            now: now, resetAllIssues: action != .cancel
        )
        let states = await liveBackend.activities().filter { $0.phase.isOutstanding }
        if result.status == .blocked || result.status == .failed || result.status == .unavailable {
            liveActivityQAStatus = result.status.rawValue
        } else if states.contains(where: { $0.phase == .active }) {
            liveActivityQAStatus = "active"
        } else if states.contains(where: { $0.phase == .pending }) {
            liveActivityQAStatus = "pending"
        } else if states.isEmpty {
            liveActivityQAStatus = "none"
        } else {
            liveActivityQAStatus = "blocked"
        }
    }
    #endif
    func requestAuthorization() async {
        guard !fixture else { return }
        do {
            _ = try await scheduler.requestAuthorization()
            authorization = await scheduler.authorizationStatus()
            updateNotifications()
        } catch {
            notice = "Не удалось запросить разрешение на уведомления."
        }
    }

    func testNotification() async {
        guard !fixture else { return }
        guard settings.notificationsEnabled, authorization.allowsScheduling else { return }
        do {
            try await scheduler.testNotification()
            notice = "Тест поставлен в очередь. Показ зависит от настроек iOS и режима фокусирования."
        } catch {
            notice = "Не удалось запланировать тестовое уведомление."
        }
    }

    func dismissNotice() {
        notice = nil
    }
}
