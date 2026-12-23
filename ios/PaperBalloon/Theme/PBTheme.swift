import SwiftUI
import UIKit

// MARK: - Hex color init

extension Color {
    /// Opaque sRGB color from a 0xRRGGBB literal.
    init(pbHex: UInt32) {
        self.init(
            .sRGB,
            red: Double((pbHex >> 16) & 0xFF) / 255.0,
            green: Double((pbHex >> 8) & 0xFF) / 255.0,
            blue: Double(pbHex & 0xFF) / 255.0,
            opacity: 1.0
        )
    }
}

// MARK: - Palette

/// The Paper Balloon design language (site assets/theme.css ⇄ Android theme/Color.kt +
/// Theme.kt ⇄ this file) mapped onto Material 3 roles, plus the tokens that have no M3
/// role; must stay value-identical to the Android theme, minus the roles only Android's
/// Material components read. A landscape cut from paper: a sky with a sun over hills by
/// day, a moon by night, every shape one flat colour. Cards and sheets are neutral, so the
/// games' own art brings the colour. Coral fills Scan and nothing else. Interactive controls stay the platform's own. Members
/// are `var` only so the copy helpers can mutate a copy.
struct PBPalette: Equatable {
    var primary, onPrimary: Color
    var background, onBackground, surface, onSurface: Color
    var surfaceVariant, onSurfaceVariant, surfaceContainerHighest: Color
    var error, inverseSurface, inverseOnSurface: Color
    /// The Scan button.
    var action, onAction: Color
    /// The fill of the cards and sheets, and the cards' hairline.
    var sheet, line: Color
    /// The ghost button's fill and 1.5pt line.
    var ghost, ghostLine: Color
    /// The home sky (SkyBackdrop), zenith to horizon.
    var sky: [Color]
    /// The two hills behind the front one, which is the background's own colour.
    var hills: [Color]
    /// The sun, or the moon.
    var orb: Color
    /// The balloons, biggest first, in the players' colours, each with the deep tone its far
    /// folds take.
    static let fleet = [Color(pbHex: 0xFF7A59), Color(pbHex: 0xFFC247), Color(pbHex: 0x4CC790)]
    static let fleetDeep = [Color(pbHex: 0xD94C2E), Color(pbHex: 0xE2961A), Color(pbHex: 0x239463)]

    private static let ink = Color(pbHex: 0x10263B)

    static let light = PBPalette(
        primary: ink,
        onPrimary: Color(pbHex: 0xFFFFFF),
        background: Color(pbHex: 0xFBFAF4),
        onBackground: ink,
        surface: Color(pbHex: 0xFBFAF4),
        onSurface: ink,
        surfaceVariant: Color(pbHex: 0xE2EDEF),
        onSurfaceVariant: Color(pbHex: 0x40566A),
        surfaceContainerHighest: Color(pbHex: 0xE2EDEF),
        error: Color(pbHex: 0xB3261E),
        inverseSurface: ink,
        inverseOnSurface: Color(pbHex: 0xFFFAF0),
        action: Color(pbHex: 0xFF7A59),
        onAction: ink,
        sheet: Color(pbHex: 0xFFFFFF),
        line: Color(pbHex: 0xDAE3E3),
        ghost: Color(pbHex: 0xFFFFFF),
        ghostLine: Color(pbHex: 0xC3D2D8),
        sky: [Color(pbHex: 0x69BDEB), Color(pbHex: 0xA5DAF3), Color(pbHex: 0xE6F4F3)],
        hills: [Color(pbHex: 0xBFE2E8), Color(pbHex: 0xDCEFEC)],
        orb: Color(pbHex: 0xFFE08A)
    )

    static let dark = PBPalette(
        primary: Color(pbHex: 0xFFFAF0),
        onPrimary: ink,
        background: Color(pbHex: 0x0D1722),
        onBackground: Color(pbHex: 0xFFFAF0),
        surface: Color(pbHex: 0x0D1722),
        onSurface: Color(pbHex: 0xFFFAF0),
        surfaceVariant: Color(pbHex: 0x26384A),
        onSurfaceVariant: Color(pbHex: 0xCBD5DE),
        surfaceContainerHighest: Color(pbHex: 0x2E4459),
        error: Color(pbHex: 0xF2B8B5),
        inverseSurface: Color(pbHex: 0xFFFAF0),
        inverseOnSurface: ink,
        action: Color(pbHex: 0xFF7A59),
        onAction: ink,
        sheet: Color(pbHex: 0x152331),
        line: Color(pbHex: 0x26384A),
        ghost: Color(pbHex: 0x1D3042),
        ghostLine: Color(pbHex: 0x3D5870),
        sky: [Color(pbHex: 0x08111C), Color(pbHex: 0x102A40), Color(pbHex: 0x1C4458)],
        hills: [Color(pbHex: 0x173346), Color(pbHex: 0x112534)],
        orb: Color(pbHex: 0xFFE8A0)
    )

    /// Copy with primary = accent, onPrimary = contentColorOn(accent). (Game-host accent remap.)
    func withAccent(_ accent: Color) -> PBPalette {
        var p = self
        p.primary = accent
        p.onPrimary = contentColorOn(accent)
        return p
    }
}

// MARK: - Luminance / contrast

/// WCAG relative luminance of a color's sRGB components.
func relativeLuminance(_ color: Color) -> Double {
    var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
    let uiColor = UIColor(color)
    if !uiColor.getRed(&r, green: &g, blue: &b, alpha: &a) {
        // Not an RGB-compatible color space — convert via CGColor to sRGB.
        guard
            let space = CGColorSpace(name: CGColorSpace.sRGB),
            let converted = uiColor.cgColor.converted(to: space, intent: .defaultIntent, options: nil),
            let components = converted.components, components.count >= 3
        else { return 0 }
        r = components[0]
        g = components[1]
        b = components[2]
    }
    func linearize(_ c: CGFloat) -> Double {
        let v = min(max(Double(c), 0), 1)
        return v <= 0.04045 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
}

/// Black or white over an arbitrary background, whichever wins on WCAG contrast.
/// A naive luminance > 0.5 split picks white on saturated mid-tones (a coral like
/// #FF6B6B sits at ~0.33) even though black reads far better there — the real
/// black/white crossover is at luminance ≈ 0.179, so compare the two contrasts.
func contentColorOn(_ color: Color) -> Color {
    let l = relativeLuminance(color)
    let blackContrast = (l + 0.05) / 0.05   // black L = 0
    let whiteContrast = 1.05 / (l + 0.05)   // white L = 1
    return blackContrast >= whiteContrast ? .black : .white
}

// MARK: - Environment

private struct PBPaletteKey: EnvironmentKey {
    static let defaultValue = PBPalette.light
}

extension EnvironmentValues {
    var pbPalette: PBPalette {
        get { self[PBPaletteKey.self] }
        set { self[PBPaletteKey.self] = newValue }
    }
}

private struct PBThemedModifier: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme

    func body(content: Content) -> some View {
        let palette: PBPalette = colorScheme == .dark ? .dark : .light
        content
            .environment(\.pbPalette, palette)
            // Ink chrome accent for every system control (buttons, alerts, cursors);
            // coral is applied per-CTA, never as the global tint.
            .tint(palette.primary)
    }
}

extension View {
    /// Injects `\.pbPalette` from the current system color scheme. Applied once at RootView.
    func pbThemed() -> some View {
        modifier(PBThemedModifier())
    }
}

// MARK: - Typography (Dynamic Type text styles; M3-role names kept at call sites)

/// Outfit, the site's display face, cut to one weight (Resources/outfit_semibold.ttf).
let pbDisplayFace = "Outfit-SemiBold"

extension Font {
    /// The display face, for the app's title, headings and game names only. Scripts it
    /// lacks fall back to the system's.
    static func pbDisplay(_ size: CGFloat, relativeTo style: TextStyle) -> Font {
        .custom(pbDisplayFace, size: size, relativeTo: style)
    }

    static let pbTitleMedium = Font.headline
    static let pbBodyLarge = Font.body
    static let pbBodyMedium = Font.subheadline
    static let pbLabelLarge = Font.subheadline.weight(.medium)
    static let pbLabelMedium = Font.footnote.weight(.medium)
}
