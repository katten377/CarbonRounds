import ActivityKit
import SwiftUI
import WidgetKit

@main
struct CarbonRoundsWidgets: WidgetBundle {
    var body: some Widget { RoundLiveActivity() }
}

struct RoundLiveActivity: Widget {
    private let accent = Color(red: 245/255.0, green: 228/255.0, blue: 76/255.0)
    private let graphite = Color(red: 25/255.0, green: 27/255.0, blue: 30/255.0)
    private let ink = Color(red: 216/255.0, green: 218/255.0, blue: 222/255.0)

    @ViewBuilder private func timer(_ context: ActivityViewContext<RoundActivityAttributes>) -> some View {
        if context.isStale || Date() >= context.state.start {
            Text("Старт").accessibilityLabel("Время начала по расписанию наступило")
        } else {
            Text(timerInterval: context.state.start.addingTimeInterval(-1800)...context.state.start,
                 countsDown: true, showsHours: false)
                .monospacedDigit()
        }
    }

    private var mark: some View {
        HStack(alignment: .bottom, spacing: 2) {
            ForEach([8.0, 14.0, 11.0], id: \.self) { height in
                RoundedRectangle(cornerRadius: 1.5).fill(accent).frame(width: 4, height: height)
            }
        }
        .accessibilityHidden(true)
    }

    var body: some WidgetConfiguration {
        ActivityConfiguration(for: RoundActivityAttributes.self) { context in
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    mark
                    Text("Туры Codeforces").font(.caption.weight(.semibold))
                    Spacer(minLength: 4)
                    timer(context).font(.title3.weight(.bold)).foregroundStyle(accent)
                }
                Text(context.state.title).font(.headline).lineLimit(2)
            }
            .foregroundStyle(ink)
            .padding(14)
            .activityBackgroundTint(graphite)
            .activitySystemActionForegroundColor(accent)
        } dynamicIsland: { context in
            DynamicIsland {
                DynamicIslandExpandedRegion(.leading) { mark }
                DynamicIslandExpandedRegion(.trailing) {
                    timer(context).font(.headline.weight(.bold)).foregroundStyle(accent)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    Text(context.state.title).font(.subheadline).lineLimit(2)
                }
            } compactLeading: {
                mark
            } compactTrailing: {
                timer(context).font(.caption2.weight(.semibold)).foregroundStyle(accent)
            } minimal: {
                mark
            }
            .keylineTint(accent)
        }
    }
}
