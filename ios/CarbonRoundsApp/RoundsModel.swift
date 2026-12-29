import SwiftUI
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

    private let api = ContestAPI()
    private let store = LocalStore()
    private let scheduler = NotificationScheduler()
    private var lastAttempt: Date?
    private var storageAvailable = true
    private var planRevision = 0
    private var planTask: Task<Void, Never>?
    private let fixture: Bool

    init() {
        #if DEBUG
        fixture = ProcessInfo.processInfo.arguments.contains("--ui-testing")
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
        #else
        fixture = false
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
            notice = "Не удалось прочитать сохранённые данные. Изменения не сохранятся, а напоминания не будут обновлены."
        }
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
        var next = settings
        change(&next)
        next = next.normalized()
        guard persist(contests: contests, settings: next, date: lastRefreshed) else { return }
        settings = next
        updateNotifications()
    }

    func toggleSkipped(_ contest: Contest) {
        changeSettings {
            if $0.skippedIDs.remove(contest.id) == nil {
                $0.skippedIDs.insert(contest.id)
            }
        }
    }

    func activate() async {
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
            let didSave = persist(contests: fetched, settings: settings, date: date)
            contests = fetched
            lastRefreshed = date
            refreshFailed = false
            if didSave { updateNotifications() }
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
    func updateNotifications() {
        guard !fixture, storageAvailable else { return }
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
            let preferences = settings
            let status = await scheduler.authorizationStatus()
            var failed = false
            do {
                _ = try await scheduler.reconcile(
                    contests: snapshot, settings: preferences, now: Date(), calendar: .current
                )
            } catch {
                failed = true
            }
            if revision == planRevision {
                authorization = status
                planFailed = failed
                return
            }
        }
    }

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
