import SwiftUI

struct HomeSectionTitle: View {
    let title: LocalizedStringKey
    @Environment(\.pbPalette) private var palette

    var body: some View {
        Text(title)
            .accessibilityAddTraits(.isHeader)
            .font(.title3.weight(.bold))
            .foregroundStyle(palette.onSurface)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The room and game cards' glass: Liquid Glass on iOS 26, like the toolbar pills; before
/// that the site's (theme.css --glass) drawn, a faint sheen and a rim lit along the top in
/// place of a hairline. A modifier rather than an inline `if #available` so the SDK-17
/// build compiles.
struct CardGlass: ViewModifier {
    @Environment(\.pbPalette) private var palette

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular.tint(palette.cardGlassTint).interactive(), in: shape)
        } else {
            content
                .background(LinearGradient(colors: palette.glass, startPoint: .top, endPoint: .bottom), in: shape)
                .overlay {
                    shape.strokeBorder(LinearGradient(stops: [
                        .init(color: palette.glassRim[0], location: 0),
                        .init(color: palette.glassRim[1], location: 0.3),
                        .init(color: palette.glassRim[2], location: 1),
                    ], startPoint: .top, endPoint: .bottom), lineWidth: 1)
                }
        }
    }
}

/// Interactive glass gives its own press feedback on iOS 26; the card's spring scale is
/// the cue before that. A modifier rather than an inline `if #available` so the SDK-17
/// build compiles.
struct GlassCardPress: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.buttonStyle(.plain)
        } else {
            content.buttonStyle(PressableCardButtonStyle())
        }
    }
}
