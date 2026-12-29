import SwiftUI
import CarbonRoundsCore

/// Semantic colors are identical to the Android CarbonPalette (1.6.6).
struct CarbonTheme {
    let dark: Bool
    let accent: Color
    let selected: Color
    let action: Color
    let canvas: Color
    let paper: Color
    let deep: Color
    let raised: Color
    let stroke: Color
    let text: Color
    let quiet: Color
    let negative: Color
    let negativeSurface: Color

    init(scheme: ColorScheme, accent key: Accent) {
        dark = scheme == .dark
        func pair(_ darkValue: UInt32, _ lightValue: UInt32) -> Color {
            Color(carbonRGB: scheme == .dark ? darkValue : lightValue)
        }
        canvas = pair(0x101113, 0xEEEfed)
        paper = pair(0x191B1E, 0xFBFBFA)
        deep = pair(0x151619, 0xF2F3F0)
        raised = pair(0x202328, 0xE8EAE6)
        stroke = pair(0x303338, 0xCBD0CB)
        text = pair(0xD8DADE, 0x232729)
        quiet = pair(0xB6BBC3, 0x545E62)
        negative = pair(0xFFA5A1, 0xA43038)
        negativeSurface = pair(0x351C20, 0xFFE6E5)
        switch key {
        case .amber:
            accent = pair(0xF5E44C, 0x74561D)
            selected = pair(0x35331E, 0xEEE6D4)
        case .mist:
            accent = pair(0xB89AE7, 0x644E7A)
            selected = pair(0x3A2A4D, 0xEBE4F0)
        case .steel:
            accent = pair(0x8DBCE9, 0x315C7E)
            selected = pair(0x23364A, 0xE1EBF3)
        case .brick:
            accent = pair(0xF0A08D, 0x8D3F37)
            selected = pair(0x422B2A, 0xF1DFDB)
        case .mint:
            accent = pair(0x9AD5CC, 0x28665E)
            selected = pair(0x243B38, 0xDCECE8)
        }
        action = key == .amber && scheme == .dark ? Color(carbonRGB: 0xE0D45D) : accent
    }
}

private extension Color {
    init(carbonRGB hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 255) / 255,
            green: Double((hex >> 8) & 255) / 255,
            blue: Double(hex & 255) / 255
        )
    }
}

extension ThemeMode {
    var label: String {
        switch self {
        case .system: return "Система"
        case .light: return "Светлая"
        case .dark: return "Тёмная"
        }
    }

    var preferredColorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

extension Accent {
    var label: String {
        switch self {
        case .amber: return "Янтарь"
        case .mist: return "Аметист"
        case .steel: return "Сталь"
        case .brick: return "Кирпичный"
        case .mint: return "Мята"
        }
    }
}

/// The same three-bar mark as the Android icon, without a second logo.
struct CarbonMark: Shape {
    func path(in rect: CGRect) -> Path {
        let scale = min(rect.width, rect.height) / 32
        let x = rect.midX - 16 * scale
        let y = rect.midY - 16 * scale
        let bars: [(CGFloat, CGFloat)] = [(5.2, 12.4), (13.1, 6.8), (21, 10.2)]
        var path = Path()
        for (left, top) in bars {
            path.addRoundedRect(
                in: CGRect(x: x + left * scale, y: y + top * scale,
                           width: 5.8 * scale, height: (25.2 - top) * scale),
                cornerSize: CGSize(width: 1.2 * scale, height: 1.2 * scale)
            )
        }
        return path
    }
}

struct CarbonButtonStyle: ButtonStyle {
    let fill: Color
    let foreground: Color
    let border: Color?
    var stretch = true

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.weight(.semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(foreground)
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .frame(maxWidth: stretch ? .infinity : nil, minHeight: 44)
            .background(fill, in: RoundedRectangle(cornerRadius: 12))
            .overlay {
                if let border {
                    RoundedRectangle(cornerRadius: 12)
                        .strokeBorder(border, lineWidth: 1)
                }
            }
            .opacity(configuration.isPressed ? 0.72 : 1)
            .contentShape(RoundedRectangle(cornerRadius: 12))
    }
}
