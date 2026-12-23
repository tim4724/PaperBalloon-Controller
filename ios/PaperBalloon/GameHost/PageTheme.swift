import SwiftUI
import Foundation

/// The page's own colors for the launcher's name sheet (CONTRACT.md §2).
struct SheetColors {
    let surface: Color?
    let accent: Color?
}

/// The readSheetColors result is untrusted page data: strict shape, nil on anything odd.
func parseSheetColors(_ result: Any?) -> SheetColors {
    let object = result as? [String: Any]
    return SheetColors(
        surface: parseCssRgb(object?["surface"] as? String),
        accent: parseCssRgb(object?["accent"] as? String)
    )
}

/// The ENTIRE trimmed string must match the computed-style rgb()/rgba() format, which
/// is how computed styles serialize sRGB colors. Wide-gamut serializations
/// (color(display-p3 …), lab(…)) deliberately fail, as do components > 255. Alpha is
/// deliberately dropped: the sheet surface must be opaque.
func parseCssRgb(_ value: String?) -> Color? {
    guard let match = value?.trimmingCharacters(in: .whitespacesAndNewlines)
              .wholeMatch(of: #/rgba?\((\d{1,3}), (\d{1,3}), (\d{1,3})(?:, [0-9.]+)?\)/#),
          let r = Int(match.1), let g = Int(match.2), let b = Int(match.3),
          r <= 255, g <= 255, b <= 255
    else { return nil }
    return Color(.sRGB, red: Double(r) / 255, green: Double(g) / 255, blue: Double(b) / 255)
}
