import SwiftUI
import UIKit
import UserNotifications
import CarbonRoundsCore

@main
@MainActor
struct CarbonRoundsApp: App {
    @UIApplicationDelegateAdaptor(ForegroundNotifications.self) private var notifications
    @StateObject private var model = RoundsModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RoundsRoot(model: model)
                .preferredColorScheme(model.settings.theme.preferredColorScheme)
                .task(id: scenePhase) {
                    guard scenePhase == .active else { model.deactivate(); return }
                    await model.activate()
                    while !Task.isCancelled {
                        do { try await Task.sleep(for: .seconds(300)) }
                        catch { return }
                        await model.refreshIfDue()
                    }
                }
                .task(id: scenePhase) {
                    guard scenePhase == .active else { return }
                    await model.observeLiveActivityAuthorization()
                }
                .onReceive(NotificationCenter.default.publisher(
                    for: UIApplication.significantTimeChangeNotification
                )) { _ in
                    model.updateNotifications()
                }
                .onReceive(NotificationCenter.default.publisher(for: .NSSystemTimeZoneDidChange)) { _ in
                    model.updateNotifications()
                }
        }
    }
}

private enum Screen {
    case rounds, settings
}

struct RoundsRoot: View {
    @ObservedObject var model: RoundsModel
    @Environment(\.colorScheme) private var scheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var screen: Screen = .rounds

    private var theme: CarbonTheme { CarbonTheme(scheme: scheme, accent: model.settings.accent) }

    var body: some View {
        VStack(spacing: 0) {
            header
            #if DEBUG
            if model.liveActivityQAEnabled { liveActivityQAPanel }
            #endif
            if screen == .rounds {
                ScheduleScreen(model: model, theme: theme, openSettings: { screen = .settings })
            } else {
                SettingsScreen(model: model, theme: theme)
            }
            tabBar
        }
        .background(theme.canvas.ignoresSafeArea())
        .foregroundStyle(theme.text)
        .tint(theme.action)
    }

    #if DEBUG
    private var liveActivityQAPanel: some View {
        VStack(spacing: 5) {
            Text(model.liveActivityQAStatus)
                .accessibilityIdentifier("liveactivity.qa.status")
            HStack {
                Button("Pending") { Task { await model.runLiveActivityQA(.pending) } }
                    .accessibilityIdentifier("liveactivity.qa.pending")
                Button("Immediate") { Task { await model.runLiveActivityQA(.immediate) } }
                    .accessibilityIdentifier("liveactivity.qa.immediate")
                Button("Cancel") { Task { await model.runLiveActivityQA(.cancel) } }
                    .accessibilityIdentifier("liveactivity.qa.cancel")
            }
        }
        .padding(8)
    }
    #endif
    private var header: some View {
        HStack(spacing: 9) {
            CarbonMark()
                .fill(theme.accent)
                .frame(width: 29, height: 29)
                .accessibilityHidden(true)
            Text(screen == .rounds ? "Туры" : "Настройки")
                .font(.title2.weight(.bold))
                .accessibilityAddTraits(.isHeader)
            Spacer(minLength: 4)
            if screen == .rounds {
                Button {
                    Task { await model.refresh() }
                } label: {
                    ZStack {
                        if model.isRefreshing {
                            ProgressView().tint(theme.action)
                        } else {
                            Image(systemName: "arrow.clockwise")
                                .font(.system(size: 20, weight: .semibold))
                                .foregroundStyle(theme.action)
                        }
                    }
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(model.isRefreshing)
                .accessibilityLabel(model.isRefreshing ? "Обновление расписания" : "Обновить расписание")
                .accessibilityIdentifier("schedule.refresh")
            }
        }
        .padding(.leading, 14)
        .padding(.trailing, 10)
        .frame(minHeight: 54)
    }

    private var tabBar: some View {
        VStack(spacing: 0) {
            Rectangle().fill(theme.stroke).frame(height: 1)
            HStack(spacing: 8) {
                tab("Туры", screen: .rounds, identifier: "tab.rounds")
                tab("Настройки", screen: .settings, identifier: "tab.settings")
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
        }
        .background(theme.paper.ignoresSafeArea(edges: .bottom))
    }

    private func tab(_ title: String, screen target: Screen, identifier: String) -> some View {
        let selected = screen == target
        return Button {
            if reduceMotion {
                screen = target
            } else {
                withAnimation(.easeOut(duration: 0.14)) { screen = target }
            }
        } label: {
            Text(title)
        }
        .buttonStyle(CarbonButtonStyle(
            fill: selected ? theme.selected : Color.clear,
            foreground: selected ? theme.accent : theme.quiet, border: nil
        ))
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityIdentifier(identifier)
    }
}


/// In the foreground use normal system banners, not a custom duplicate notification UI.
final class ForegroundNotifications: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }
}
