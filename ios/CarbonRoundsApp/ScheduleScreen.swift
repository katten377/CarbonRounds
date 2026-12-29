import SwiftUI
import CarbonRoundsCore

struct ScheduleScreen: View {
    @ObservedObject var model: RoundsModel
    let theme: CarbonTheme
    let openSettings: () -> Void

    var body: some View {
        TimelineView(.periodic(from: .now, by: 5)) { timeline in
            let now = timeline.date
            let groups = ContestSchedule.groups(contests: model.contests, now: now, calendar: .current)
            let nextID = groups.lazy.flatMap(\.contests).first {
                $0.startDate != nil && !model.settings.skippedIDs.contains($0.id)
            }?.id

            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    if model.refreshFailed || model.lastRefreshed.map({ now.timeIntervalSince($0) > 7200 }) == true {
                        status(model.lastRefreshed.map {
                            "Расписание на \(carbonDate($0, "d MMM, HH:mm")). Возможны изменения."
                        } ?? "Не удалось загрузить туры. Проверьте интернет и обновите расписание.")
                    }
                    if !model.settings.notificationsEnabled || !model.authorization.allowsScheduling {
                        Button(action: openSettings) {
                            Label("Уведомления выключены", systemImage: "bell.slash")
                        }
                        .buttonStyle(CarbonButtonStyle(
                            fill: theme.raised, foreground: theme.text, border: theme.stroke
                        ))
                        .accessibilityIdentifier("schedule.notifications")
                    } else if model.planFailed {
                        status("Не удалось обновить напоминания. Откройте настройки и повторите попытку.")
                    }

                    if model.notificationPlanLimited {
                        status("iOS запланировала только часть напоминаний из-за системного лимита. Откройте настройки, чтобы выбрать интервалы.")
                    }
                    if let notice = model.notice {
                        NoticeRow(message: notice, theme: theme, dismiss: model.dismissNotice)
                    }

                    if groups.isEmpty && !model.refreshFailed {
                        Text(model.isRefreshing || model.lastRefreshed == nil
                             ? "Загружаем расписание…" : "Пока нет предстоящих туров")
                            .font(.body.weight(.medium))
                            .foregroundStyle(theme.quiet)
                            .padding(.vertical, 30)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .accessibilityIdentifier("schedule.empty")
                    }

                    ForEach(groups) { group in
                        Text(groupLabel(group.date, now: now))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(group.date.map {
                                Calendar.current.isDate($0, inSameDayAs: now)
                            } == true ? theme.action : theme.quiet)
                            .accessibilityAddTraits(.isHeader)
                            .padding(.top, 12)
                            .padding(.leading, 2)

                        ForEach(group.contests, id: \.id) { contest in
                            ContestCard(
                                contest: contest,
                                muted: model.settings.skippedIDs.contains(contest.id),
                                showCountdown: contest.id == nextID,
                                theme: theme,
                                toggleSkipped: { model.toggleSkipped(contest) }
                            )
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 24)
            }
            .refreshable { await model.refresh() }
            .accessibilityIdentifier("schedule.list")
        }
    }

    private func status(_ title: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: "info.circle")
                .foregroundStyle(theme.action)
                .accessibilityHidden(true)
            Text(title)
                .font(.footnote)
                .foregroundStyle(theme.quiet)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(theme.paper, in: RoundedRectangle(cornerRadius: 12))
    }

    private func groupLabel(_ date: Date?, now: Date) -> String {
        guard let date else { return "Дата уточняется" }
        let calendar = Calendar.current
        let first: String
        if calendar.isDate(date, inSameDayAs: now) {
            first = "Сегодня"
        } else if let tomorrow = calendar.date(byAdding: .day, value: 1, to: now),
                  calendar.isDate(date, inSameDayAs: tomorrow) {
            first = "Завтра"
        } else {
            let weekday = carbonDate(date, "EEEE")
            first = String(weekday.prefix(1)).uppercased(with: Locale(identifier: "ru_RU"))
                + String(weekday.dropFirst())
        }
        return first + ", " + carbonDate(date, "d MMMM")
    }
}

private struct ContestCard: View {
    let contest: Contest
    let muted: Bool
    let showCountdown: Bool
    let theme: CarbonTheme
    let toggleSkipped: () -> Void
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Link(destination: contest.contestURL) {
                Text(contest.name)
                    .font(.title3.weight(.semibold))
                    .multilineTextAlignment(.leading)
                    .foregroundStyle(muted ? theme.quiet : theme.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .accessibilityIdentifier("contest.\(contest.id).title")
            .accessibilityHint("Открыть страницу тура на Codeforces")

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 7) {
                    startText.fixedSize()
                    Text("·").foregroundStyle(theme.quiet)
                    durationText.fixedSize()
                    if muted { mutedLabel.fixedSize() }
                    Spacer(minLength: 0)
                }
                VStack(alignment: .leading, spacing: 4) {
                    startText
                    durationText
                    if muted { mutedLabel }
                }
            }

            if showCountdown, let date = contest.startDate {
                CountdownRow(start: date, theme: theme)
            }

            if dynamicTypeSize.isAccessibilitySize {
                VStack(spacing: 8) {
                    registration
                    skipButton
                }
            } else {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 10) {
                        registration
                        skipButton
                    }
                    VStack(spacing: 8) {
                        registration
                        skipButton
                    }
                }
            }
        }
        .padding(15)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(muted ? theme.canvas : theme.paper, in: RoundedRectangle(cornerRadius: 18))
        .overlay {
            RoundedRectangle(cornerRadius: 18).strokeBorder(theme.stroke, lineWidth: 1)
        }
    }

    private var startText: some View {
        Text(contest.startDate.map { carbonDate($0, "HH:mm") } ?? "Время уточняется")
            .font(.subheadline.weight(.semibold))
            .monospacedDigit()
            .foregroundStyle(muted ? theme.quiet : theme.text)
    }

    private var durationText: some View {
        Text(durationLabel(contest.durationSeconds))
            .font(.subheadline)
            .foregroundStyle(theme.quiet)
    }

    private var mutedLabel: some View {
        Text("Пропущен")
            .font(.caption.weight(.medium))
            .foregroundStyle(theme.quiet)
    }

    private var registration: some View {
        Link(destination: contest.registrationURL) {
            HStack(spacing: 4) {
                Text(muted ? "Тур пропущен" : "Регистрация")
                    .fixedSize(horizontal: false, vertical: true)
                if !muted {
                    Image(systemName: "arrow.up.right")
                        .font(.caption.weight(.semibold))
                        .accessibilityHidden(true)
                }
            }
        }
        .buttonStyle(CarbonButtonStyle(fill: theme.raised,
                                       foreground: muted ? theme.quiet : theme.text, border: nil))
        .disabled(muted)
        .accessibilityHint("Открывает официальный сайт. Состояние регистрации не проверяется приложением.")
        .accessibilityIdentifier("contest.\(contest.id).registration")
    }

    private var skipButton: some View {
        Button(action: toggleSkipped) {
            Text(muted ? "Вернуть" : "Пропустить")
                .fixedSize(horizontal: false, vertical: true)
        }
        .buttonStyle(CarbonButtonStyle(
            fill: muted ? theme.selected : theme.negativeSurface,
            foreground: muted ? theme.action : theme.negative, border: nil
        ))
        .accessibilityLabel((muted ? "Вернуть тур " : "Пропустить тур ") + contest.name)
        .accessibilityHint(muted ? "Возвращает предстоящие напоминания" : "Отключает напоминания для тура")
        .accessibilityIdentifier("contest.\(contest.id).skip")
    }
}

private struct CountdownRow: View {
    let start: Date
    let theme: CarbonTheme

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { timeline in
            let remaining = max(0, Int(ceil(start.timeIntervalSince(timeline.date))))
            let days = remaining / 86400
            let time = String(format: "%02d:%02d:%02d",
                              remaining / 3600 % 24, remaining / 60 % 60, remaining % 60)
            let display = (days > 0 ? "\(days)д " : "") + time
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) {
                    label
                    Spacer(minLength: 0)
                    timer(display).fixedSize()
                }
                VStack(alignment: .leading, spacing: 2) {
                    label
                    timer(display)
                }
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("До старта")
            .accessibilityValue(display)
            .accessibilityIdentifier("countdown")
        }
    }

    private var label: some View {
        Text("До старта")
            .font(.subheadline)
            .foregroundStyle(theme.quiet)
    }

    private func timer(_ value: String) -> some View {
        Text(value)
            .font(.system(.title2, design: .monospaced).weight(.bold))
            .monospacedDigit()
            .foregroundStyle(theme.accent)
            .lineLimit(1)
            .minimumScaleFactor(0.65)
            .contentTransition(.identity)
    }
}

struct NoticeRow: View {
    let message: String
    let theme: CarbonTheme
    let dismiss: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            Text(message)
                .font(.footnote)
                .foregroundStyle(theme.quiet)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button(action: dismiss) {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .semibold))
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .foregroundStyle(theme.quiet)
            .accessibilityLabel("Закрыть сообщение")
        }
        .padding(.leading, 12)
        .background(theme.raised, in: RoundedRectangle(cornerRadius: 12))
    }
}

func carbonDate(_ date: Date, _ format: String) -> String {
    let formatter = DateFormatter()
    formatter.locale = Locale(identifier: "ru_RU")
    formatter.timeZone = .current
    formatter.dateFormat = format
    return formatter.string(from: date)
}

private func durationLabel(_ seconds: Int64) -> String {
    guard seconds > 0 else { return "Длительность уточняется" }
    let minutes = seconds / 60
    guard minutes > 0 else { return "Менее минуты" }
    let hours = minutes / 60
    let rest = minutes % 60
    return [
        hours > 0 ? "\(hours) ч" : nil,
        rest > 0 ? "\(rest) мин" : nil
    ].compactMap { $0 }.joined(separator: " ")
}
