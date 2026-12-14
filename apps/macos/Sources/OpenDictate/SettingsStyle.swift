import AppKit
import SwiftUI

/// The only spacing values settings use. Gaps between groups exceed gaps inside them.
enum Space {
    static let xxs: CGFloat = 4
    static let xs: CGFloat = 8
    static let sm: CGFloat = 12
    static let md: CGFloat = 16
    static let lg: CGFloat = 24
    static let xl: CGFloat = 32
}

/// Surfaces chosen from the Tailwind CSS palette, stepping up in lightness at each layer:
/// sidebar < page < card < field. Light mode uses neutral Gray; dark mode uses achromatic Neutral.
enum Surface {
    static let sidebar = Tailwind.adaptive(light: Tailwind.Gray.s200, dark: Tailwind.Neutral.s950)
    static let page = Tailwind.adaptive(light: Tailwind.Gray.s100, dark: Tailwind.Neutral.s900)
    static let card = Tailwind.adaptive(light: Tailwind.Gray.s50, dark: Tailwind.Neutral.s800)
    /// Inputs are the lightest layer in both themes, separated from cards by surface lightness,
    /// border and inset shadow.
    static let field = Tailwind.adaptive(light: Tailwind.white, dark: Tailwind.Neutral.s700)
    static let fieldBorder = Tailwind.adaptive(light: Tailwind.Gray.s300, dark: Tailwind.Neutral.s600)
    static let hairline = Color.primary.opacity(0.08)
    static let selection = Color.primary.opacity(0.08)
    /// Accessible accent pill tint and ink for status tags such as rule matches.
    static let matchBadgeText = Tailwind.adaptive(light: Tailwind.Blue.s700, dark: Tailwind.Blue.s300)
    static let matchBadgeFill = Tailwind.adaptive(light: Tailwind.Blue.s100, dark: Tailwind.Blue.s950)
}

/// Labels of disabled controls. macOS fades them nearly into the bezel (about 1.9:1); these reach
/// 3:1, the WCAG minimum for interface components, and stay dimmer than enabled labels. The dark
/// value also clears macOS 15, whose dark disabled bezel is lighter than later versions draw it.
enum ControlText {
    static let disabledNSColor = Tailwind.adaptiveNSColor(light: Tailwind.Neutral.s500, dark: Tailwind.Neutral.s400)
    static let disabled = Color(nsColor: disabledNSColor)
}

/// A system button whose disabled label stays readable. Enabled buttons are left to the base style,
/// keeping default and destructive appearance, keyboard shortcuts and control sizes native.
struct LegibleButtonStyle<Base: PrimitiveButtonStyle>: PrimitiveButtonStyle {
    let base: Base

    func makeBody(configuration: Configuration) -> some View {
        LegibleButton(configuration: configuration).buttonStyle(base)
    }

    private struct LegibleButton: View {
        let configuration: Configuration
        @Environment(\.isEnabled) private var isEnabled

        var body: some View {
            if isEnabled {
                Button(configuration)
            } else {
                Button(role: configuration.role, action: configuration.trigger) {
                    configuration.label.foregroundStyle(ControlText.disabled)
                }
            }
        }
    }
}

extension PrimitiveButtonStyle where Self == LegibleButtonStyle<DefaultButtonStyle> {
    /// The app-wide button style: the system default with readable disabled labels.
    static var legible: Self { .init(base: .automatic) }
}

extension PrimitiveButtonStyle where Self == LegibleButtonStyle<BorderlessButtonStyle> {
    static var legibleBorderless: Self { .init(base: .borderless) }
}

/// Page title and one line of context. The title names the page; the subtitle stays secondary.
/// An optional page action sits beside the title, leaving the subtitle the full width.
struct PageHeader<Action: View>: View {
    let title: String
    var subtitle: String?
    @ViewBuilder var action: Action

    var body: some View {
        VStack(alignment: .leading, spacing: Space.xxs) {
            HStack(alignment: .firstTextBaseline, spacing: Space.md) {
                Text(title).font(.system(size: 22, weight: .semibold)).accessibilityAddTraits(.isHeader)
                Spacer(minLength: 0)
                action
            }
            if let subtitle {
                Text(subtitle).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

extension PageHeader where Action == EmptyView {
    init(title: String, subtitle: String? = nil) {
        self.init(title: title, subtitle: subtitle) { EmptyView() }
    }
}

/// A labelled group of related rows on a raised card, with optional helper text below.
struct SettingsSection<Content: View>: View {
    var title: String?
    var footer: String?
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: Space.xs) {
            if let title {
                Text(title).font(.system(size: 13, weight: .semibold)).foregroundStyle(.secondary)
                    .accessibilityAddTraits(.isHeader)
            }
            SettingsCard { content }
            if let footer {
                Text(footer).font(.caption).foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }
}

struct SettingsCard<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .background {
                // Rasterize only the card backdrop and shadow through Metal so offscreen AppKit captures
                // (`cacheDisplay`) keep the downward shadow direction instead of flipping `y` upward.
                RoundedRectangle(cornerRadius: 10)
                    .fill(Surface.card)
                    .shadow(color: .black.opacity(0.04), radius: 1, y: 1)
                    .padding(4)
                    .drawingGroup()
                    .padding(-4)
            }
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(Surface.hairline))
    }
}

/// A label with optional detail on the leading side and its control on the trailing side.
struct SettingsRow<Accessory: View>: View {
    let title: String
    var detail: String?
    @ViewBuilder var accessory: Accessory

    var body: some View {
        HStack(alignment: .center, spacing: Space.md) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).fixedSize(horizontal: false, vertical: true)
                if let detail {
                    Text(detail).font(.caption).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                }
            }
            Spacer(minLength: Space.md)
            accessory
        }.settingsRowPadding()
    }
}

/// Low-contrast 1 pt separator using `Surface.hairline` instead of macOS's bright dark-mode `Divider`.
struct HairlineDivider: View {
    var axis: Axis = .horizontal

    var body: some View {
        Rectangle()
            .fill(Surface.hairline)
            .frame(width: axis == .vertical ? 1 : nil, height: axis == .horizontal ? 1 : nil)
    }
}

/// Separates rows inside a card, inset to the row content on both sides.
struct RowDivider: View {
    var body: some View { HairlineDivider().padding(.horizontal, Space.md) }
}

/// A short status beside a row's label, such as a granted permission. A settled state stays quiet;
/// color is left for states that need action.
struct StatusLabel: View {
    let title: String

    var body: some View {
        HStack(spacing: Space.xxs) {
            Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(.secondary)
            Text(title).foregroundStyle(.secondary)
        }.font(.callout)
    }
}

/// A text input drawn on its own surface, with a focus ring in the accent color.
struct SettingsField: ViewModifier {
    var focus: FocusState<Bool>.Binding?
    @FocusState private var ownFocus: Bool

    func body(content: Content) -> some View {
        let focused = focus ?? $ownFocus
        content.textFieldStyle(.plain).focused(focused)
            .padding(.horizontal, Space.xs).padding(.vertical, 6)
            // Light comes from above: an inset field casts a small shadow along its top edge.
            .background(RoundedRectangle(cornerRadius: 6)
                .fill(Surface.field.shadow(.inner(color: .black.opacity(0.1), radius: 1, y: 1))))
            .overlay(RoundedRectangle(cornerRadius: 6).strokeBorder(Surface.fieldBorder))
            .overlay(RoundedRectangle(cornerRadius: 6).inset(by: -1)
                .strokeBorder(Color.accentColor.opacity(focused.wrappedValue ? 0.6 : 0), lineWidth: 3))
    }
}

/// A search input on the standard inset field surface, with a quiet leading icon and clear control.
/// Sits alongside full-width cards on the page, so it matches their 10 pt corner radius.
struct SettingsSearchField: View {
    let placeholder: String
    @Binding var text: String
    let clearLabel: String
    var focus: FocusState<Bool>.Binding?
    var onSubmit: (() -> Void)?
    @FocusState private var ownFocus: Bool
    private static let cornerRadius: CGFloat = 10

    var body: some View {
        let focused = focus ?? $ownFocus
        HStack(spacing: Space.xs) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(.secondary)
                .accessibilityHidden(true)
            TextField(placeholder, text: $text)
                .textFieldStyle(.plain)
                .focused(focused)
                .onSubmit { onSubmit?() }
                .onExitCommand { if !text.isEmpty { text = "" } }
            if !text.isEmpty {
                Button { text = "" } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 12))
                        .foregroundStyle(.secondary)
                }
                .buttonStyle(.plain)
                .help(clearLabel)
                .accessibilityLabel(clearLabel)
            }
        }
        .padding(.horizontal, Space.sm).padding(.vertical, 7)
        .background(RoundedRectangle(cornerRadius: Self.cornerRadius)
            .fill(Surface.field.shadow(.inner(color: .black.opacity(0.1), radius: 1, y: 1))))
        .overlay(RoundedRectangle(cornerRadius: Self.cornerRadius).strokeBorder(Surface.fieldBorder))
        .overlay(RoundedRectangle(cornerRadius: Self.cornerRadius).inset(by: -1)
            .strokeBorder(Color.accentColor.opacity(focused.wrappedValue ? 0.6 : 0), lineWidth: 3))
    }
}

extension View {
    func settingsField(focus: FocusState<Bool>.Binding? = nil) -> some View {
        modifier(SettingsField(focus: focus))
    }

    func settingsRowPadding() -> some View {
        padding(.horizontal, Space.md).padding(.vertical, Space.sm).frame(minHeight: 44)
    }
}
