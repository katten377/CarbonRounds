import SwiftUI
import UIKit
import CarbonRoundsCore

struct SettingsScreen: View {
    @ObservedObject var model: RoundsModel
    let theme: CarbonTheme
    @Environment(\.openURL) private var openURL
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var editMinutes = false
    @State private var confirmStorageReset = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let notice = model.notice {
                    NoticeRow(message: notice, theme: theme, dismiss: model.dismissNotice)
                }

                if !model.storageAvailable {
                    settingsPanel {
                        Text("Хранилище недоступно. Настройки не изменятся, пока данные не восстановлены.")
                            .foregroundStyle(theme.quiet)
                        Button("Повторить чтение") { Task { await model.retryStorage() } }
                            .buttonStyle(CarbonButtonStyle(fill: theme.raised, foreground: theme.text, border: theme.stroke))
                        Button("Создать новое хранилище") { confirmStorageReset = true }
                            .buttonStyle(CarbonButtonStyle(fill: theme.negativeSurface, foreground: theme.negative, border: nil))
                    }
                }
                if model.notificationPlanLimited {
                    Text("Не все напоминания помещаются в лимит iOS. Сократите число интервалов или откройте приложение позже для обновления.")
                        .font(.footnote).foregroundStyle(theme.quiet)
                }
                heading("Тема")
                themeButtons
                settingsPanel {
                    accentMenu
                }

                heading("Напоминания")
                settingsPanel {
                    Toggle("Уведомления", isOn: Binding(
                        get: { model.settings.notificationsEnabled },
                        set: { value in model.changeSettings { $0.notificationsEnabled = value } }
                    ))
                    .font(.body.weight(.medium))
                    .accessibilityIdentifier("notifications.enabled")
                    .tint(theme.action)

                    if !model.settings.notificationsEnabled && model.liveActivityStatus == .blocked {
                        separator
                        liveActivityStatus
                    }
                    if model.settings.notificationsEnabled {
                        separator
                        permissionBlock
                        separator

                        Toggle("Отсчёт на экране блокировки", isOn: Binding(
                            get: { model.settings.liveActivityEnabled },
                            set: { value in model.changeSettings { $0.liveActivityEnabled = value } }
                        ))
                        .accessibilityIdentifier("liveactivity.enabled")
                        .tint(theme.action)
                        Text(liveActivityExplanation)
                            .foregroundStyle(theme.quiet)
                            .font(.footnote)
                            .fixedSize(horizontal: false, vertical: true)
                        if model.settings.liveActivityEnabled || model.liveActivityStatus == .blocked {
                            liveActivityStatus
                        }

                        separator
                        Button {
                            editMinutes = true
                        } label: {
                            valueRow("За сколько минут", remindersLabel)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("За сколько минут")
                        .accessibilityValue(remindersLabel)
                        .accessibilityIdentifier("reminders.edit")

                        separator
                        Toggle("Утренняя сводка", isOn: Binding(
                            get: { model.settings.digestEnabled },
                            set: { value in model.changeSettings { $0.digestEnabled = value } }
                        ))
                        .accessibilityIdentifier("digest.enabled")
                        .tint(theme.action)

                        if model.settings.digestEnabled {
                            DatePicker("Время сводки", selection: digestTime, displayedComponents: .hourAndMinute)
                                .environment(\.locale, Locale(identifier: "ru_RU"))
                                .environment(\.calendar, digestCalendar)
                                .environment(\.timeZone, digestCalendar.timeZone)
                                .datePickerStyle(.compact)
                                .accessibilityIdentifier("digest.time")
                        }
                        Text("Сводка приходит только в дни с непропущенными турами.")
                            .font(.footnote)
                            .foregroundStyle(theme.quiet)
                            .fixedSize(horizontal: false, vertical: true)

                        separator
                        Button {
                            Task { await model.testNotification() }
                        } label: {
                            Text("Тест уведомлений")
                        }
                        .buttonStyle(CarbonButtonStyle(
                            fill: theme.raised, foreground: theme.text, border: theme.stroke
                        ))
                        .disabled(!model.authorization.allowsScheduling)
                        .opacity(model.authorization.allowsScheduling ? 1 : 0.6)
                        .accessibilityIdentifier("notifications.test")
                    }
                }

                Text("iOS доставляет уже запланированные напоминания. Чтобы узнать об изменениях на Codeforces, откройте приложение. Фокусирование и настройки iOS могут задержать или скрыть баннер.")
                    .font(.footnote)
                    .foregroundStyle(theme.quiet)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 2)

                heading("Codeforces")
                settingsPanel {
                    Text("Регистрация проходит на официальном сайте в вашем браузере. CarbonRounds не запрашивает пароль, не регистрирует вас автоматически и не определяет статус регистрации.")
                        .font(.subheadline)
                        .foregroundStyle(theme.quiet)
                        .fixedSize(horizontal: false, vertical: true)

                    if let url = URL(string: "https://codeforces.com/enter?back=%2Fcontests") {
                        Link(destination: url) {
                            Label("Войти на Codeforces", systemImage: "arrow.up.right")
                        }
                        .buttonStyle(CarbonButtonStyle(
                            fill: theme.selected, foreground: theme.action, border: nil
                        ))
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 24)
        }
        .confirmationDialog("Восстановить хранилище?", isPresented: $confirmStorageReset, titleVisibility: .visible) {
            Button("Сохранить резервную копию и сбросить", role: .destructive) {
                Task { await model.retryStorage(reset: true) }
            }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text("Исходный файл будет сохранён отдельно. Уведомления останутся выключенными до вашего выбора.")
        }
        .sheet(isPresented: $editMinutes) {
            ReminderEditor(
                minutes: model.settings.reminderMinutes,
                theme: theme,
                onSave: { minutes in model.changeSettings { $0.reminderMinutes = minutes } }
            )
            .preferredColorScheme(model.settings.theme.preferredColorScheme)
        }
    }

    private var liveActivityExplanation: String {
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            return "На совместимых iPhone — Dynamic Island. Отсчёт ближайшего тура за 30 минут может быть запланирован на ближайшие 72 часа; возможен дополнительный системный сигнал. Обычные напоминания остаются независимыми."
        }
        #endif
        return "На совместимых iPhone — Dynamic Island. Чтобы показать отсчёт ближайшего тура, откройте приложение в последние 30 минут. Обычные напоминания остаются независимыми."
    }
    private var liveActivityMessage: String {
        switch model.liveActivityStatus {
        case .disabled: return "Отсчёт выключен."
        case .unavailable: return "Live Activities недоступны или отключены в настройках iOS."
        case .waiting: return "Ожидаем ближайший тур."
        case .pending: return "Отсчёт запланирован системой."
        case .active: return "Отсчёт активен."
        case .suppressed: return "Отсчёт для этого тура уже был создан или закрыт."
        case .blocked: return "iOS не подтвердила завершение предыдущего отсчёта. Обычные уведомления работают независимо."
        case .failed: return "Не удалось создать отсчёт. Обычные уведомления работают независимо."
        }
    }

    @ViewBuilder private var liveActivityStatus: some View {
        Text(liveActivityMessage)
            .foregroundStyle(theme.quiet)
            .font(.footnote)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier("liveactivity.status")
        if model.liveActivityStatus == .unavailable {
            systemSettingsButton
        } else if model.liveActivityStatus == .failed || model.liveActivityStatus == .blocked {
            Button("Повторить") { model.updateNotifications() }
                .buttonStyle(CarbonButtonStyle(fill: theme.raised, foreground: theme.text, border: theme.stroke))
        }
    }
    private var remindersLabel: String {
        model.settings.reminderMinutes.sorted(by: >).map(String.init).joined(separator: ", ")
    }

    private var digestCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0)!
        return calendar
    }

    private var digestTime: Binding<Date> {
        Binding(
            get: {
                digestCalendar.date(
                    bySettingHour: model.settings.digestHour,
                    minute: model.settings.digestMinute,
                    second: 0,
                    of: Date()
                ) ?? Date()
            },
            set: { time in
                let components = digestCalendar.dateComponents([.hour, .minute], from: time)
                model.changeSettings {
                    $0.digestHour = components.hour ?? 10
                    $0.digestMinute = components.minute ?? 0
                }
            }
        )
    }

    private var themeButtons: some View {
        Group {
            if dynamicTypeSize.isAccessibilitySize {
                VStack(spacing: 6) { themeChoices }
            } else {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 6) { themeChoices }
                    VStack(spacing: 6) { themeChoices }
                }
            }
        }
    }

    @ViewBuilder private var themeChoices: some View {
        ForEach([ThemeMode.system, .light, .dark], id: \.self) { choice in
            let selected = model.settings.theme == choice
            Button {
                model.changeSettings { $0.theme = choice }
            } label: {
                Text(choice.label)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .buttonStyle(CarbonButtonStyle(
                fill: selected ? theme.selected : theme.raised,
                foreground: selected ? theme.accent : theme.text,
                border: selected ? nil : theme.stroke
            ))
            .accessibilityAddTraits(selected ? .isSelected : [])
            .accessibilityIdentifier(choice == .system ? "theme.system" :
                                     choice == .dark ? "theme.dark" : "theme.light")
        }
    }

    private var accentMenu: some View {
        Menu {
            ForEach([Accent.amber, .mist, .steel, .brick, .mint], id: \.self) { accent in
                Button {
                    model.changeSettings { $0.accent = accent }
                } label: {
                    if accent == model.settings.accent {
                        Label(accent.label, systemImage: "checkmark")
                    } else {
                        Text(accent.label)
                    }
                }
            }
        } label: {
            ViewThatFits(in: .horizontal) {
                HStack {
                    Text("Акцент").foregroundStyle(theme.text)
                    Spacer(minLength: 8)
                    accentValue.fixedSize()
                }
                VStack(alignment: .leading, spacing: 6) {
                    Text("Акцент").foregroundStyle(theme.text)
                    accentValue
                }
            }
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .contentShape(Rectangle())
        }
        .accessibilityLabel("Акцент")
        .accessibilityValue(model.settings.accent.label)
        .accessibilityIdentifier("accent.menu")
    }

    private var accentValue: some View {
        HStack(spacing: 7) {
            Circle()
                .fill(theme.accent)
                .frame(width: 14, height: 14)
                .accessibilityHidden(true)
            Text(model.settings.accent.label)
                .font(.subheadline.weight(.semibold))
            Image(systemName: "chevron.up.chevron.down")
                .font(.caption.weight(.medium))
                .accessibilityHidden(true)
        }
        .foregroundStyle(theme.action)
    }

    @ViewBuilder private var permissionBlock: some View {
        switch model.authorization {
        case .notDetermined:
            Text("Разрешите iOS показывать напоминания перед турами.")
                .foregroundStyle(theme.quiet)
                .font(.footnote)
            Button {
                Task { await model.requestAuthorization() }
            } label: {
                Text("Разрешить уведомления")
            }
            .buttonStyle(CarbonButtonStyle(
                fill: theme.selected, foreground: theme.action, border: nil
            ))
            .accessibilityIdentifier("notifications.permission")
        case .denied:
            Text("Уведомления отключены в настройках iOS.")
                .foregroundStyle(theme.negative)
                .font(.footnote)
            systemSettingsButton
        case .authorized, .provisional, .ephemeral:
            HStack(alignment: .top, spacing: 7) {
                Image(systemName: "checkmark.circle")
                    .foregroundStyle(theme.action)
                    .accessibilityHidden(true)
                Text(model.authorization == .authorized
                     ? "Уведомления разрешены iOS"
                     : "iOS разрешила ограниченную доставку")
                    .font(.footnote)
                    .foregroundStyle(theme.quiet)
            }
            systemSettingsButton
        }
        if model.planFailed {
            Text("Не удалось обновить локальные напоминания.")
                .font(.footnote)
                .foregroundStyle(theme.negative)
            Button("Повторить") { model.updateNotifications() }
                .buttonStyle(CarbonButtonStyle(
                    fill: theme.raised, foreground: theme.action, border: theme.stroke
                ))
        }
    }

    private var systemSettingsButton: some View {
        Button {
            if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
        } label: {
            Text("Настройки iOS")
        }
        .buttonStyle(CarbonButtonStyle(
            fill: theme.raised, foreground: theme.text, border: theme.stroke
        ))
    }

    private func heading(_ title: String) -> some View {
        Text(title)
            .font(.headline)
            .accessibilityAddTraits(.isHeader)
            .padding(.top, 5)
    }

    private func settingsPanel<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 11, content: content)
            .padding(14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(theme.paper, in: RoundedRectangle(cornerRadius: 16))
            .overlay {
                RoundedRectangle(cornerRadius: 16).strokeBorder(theme.stroke, lineWidth: 1)
            }
    }

    private var separator: some View { Rectangle().fill(theme.stroke).frame(height: 1) }

    private func valueRow(_ title: String, _ detail: String) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack {
                Text(title)
                Spacer(minLength: 8)
                valueLabel(detail).fixedSize()
            }
            VStack(alignment: .leading, spacing: 5) {
                Text(title)
                valueLabel(detail)
            }
        }
        .foregroundStyle(theme.text)
        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
        .contentShape(Rectangle())
    }

    private func valueLabel(_ value: String) -> some View {
        HStack(spacing: 6) {
            Text(value)
                .font(.subheadline.weight(.semibold))
                .monospacedDigit()
                .fixedSize(horizontal: false, vertical: true)
            Image(systemName: "chevron.right")
                .font(.caption.weight(.medium))
                .accessibilityHidden(true)
        }
        .foregroundStyle(theme.action)
    }
}

private struct ReminderEditor: View {
    let theme: CarbonTheme
    var onSave: ([Int]) -> Void
    @State private var input: String
    @State private var validationError = false
    @FocusState private var inputFocused: Bool
    @Environment(\.dismiss) private var dismiss

    init(minutes: [Int], theme: CarbonTheme, onSave: @escaping ([Int]) -> Void) {
        self.theme = theme
        self.onSave = onSave
        _input = State(initialValue: minutes.sorted(by: >).map(String.init).joined(separator: ", "))
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("За сколько минут напомнить")
                    .font(.title2.weight(.bold))
                    .foregroundStyle(theme.text)
                    .accessibilityAddTraits(.isHeader)
                Text("От 1 до 10 080 минут. Разделяйте значения запятыми, например: 60, 30, 10.")
                    .font(.subheadline)
                    .foregroundStyle(theme.quiet)
                HStack(alignment: .top, spacing: 2) {
                    TextField("30, 10", text: $input, axis: .vertical)
                        .keyboardType(.numbersAndPunctuation)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .lineLimit(1...4)
                        .font(.body.monospacedDigit())
                        .padding(.leading, 12)
                        .padding(.vertical, 12)
                        .foregroundStyle(theme.text)
                        .focused($inputFocused)
                        .accessibilityLabel("Интервалы в минутах")
                        .accessibilityIdentifier("reminders.input")
                    Button {
                        input = ""
                        validationError = false
                        inputFocused = true
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(theme.quiet)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .disabled(input.isEmpty)
                    .opacity(input.isEmpty ? 0.4 : 1)
                    .accessibilityLabel("Очистить интервалы")
                    .accessibilityIdentifier("reminders.clear")
                }
                .background(theme.raised, in: RoundedRectangle(cornerRadius: 12))
                .overlay {
                    RoundedRectangle(cornerRadius: 12)
                        .strokeBorder(validationError ? theme.negative : theme.stroke, lineWidth: 1)
                        .allowsHitTesting(false)
                }
                if validationError {
                    Text("Введите положительные целые числа от 1 до 10 080.")
                        .font(.footnote)
                        .foregroundStyle(theme.negative)
                        .accessibilityIdentifier("reminders.error")
                }
                Button("Сохранить") { save() }
                    .buttonStyle(CarbonButtonStyle(fill: theme.selected, foreground: theme.action, border: nil))
                    .accessibilityIdentifier("reminders.save")
                Button("Отмена") { dismiss() }
                    .buttonStyle(CarbonButtonStyle(fill: theme.raised, foreground: theme.text, border: nil))
            }
            .padding(20)
        }
        .background(theme.canvas.ignoresSafeArea())
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .tint(theme.action)
    }

    private func save() {
        let tokens = input.split { $0 == "," || $0 == ";" || $0.isWhitespace }
        let minutes = tokens.compactMap { Int($0) }
        guard !tokens.isEmpty,
              tokens.count == minutes.count,
              minutes.allSatisfy({ (1...10_080).contains($0) }) else {
            validationError = true
            return
        }
        onSave(Array(Set(minutes)).sorted(by: >))
        dismiss()
    }
}
