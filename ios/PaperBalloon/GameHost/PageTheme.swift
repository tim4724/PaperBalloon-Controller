import SwiftUI
import Foundation

/// The page's own colors for the launcher's name sheet (CONTRACT.md §2).
struct SheetColors {
    var surface: Color? = nil
    var accent: Color? = nil
}

/// The readSheetColors result is untrusted page data: strict shape, nil on anything odd.
func parseSheetColors(_ result: Any?) -> SheetColors {
    let object = result as? [String: Any]
    return SheetColors(
        surface: parseCssRgb(object?["surface"] as? String),
        accent: parseCssRgb(object?["accent"] as? String)
    )
}

// Computed styles serialize sRGB colors as rgb(r, g, b) / rgba(r, g, b, a).
// Wide-gamut serializations (color(display-p3 …), lab(…)) deliberately fail.
private let cssRgbRegex = try! NSRegularExpression(
    pattern: "^rgba?\\((\\d{1,3}), (\\d{1,3}), (\\d{1,3})(?:, [0-9.]+)?\\)$"
)

/// The ENTIRE trimmed string must match the computed-style rgb()/rgba() format
/// (single space after commas). Components > 255 → nil. Alpha is deliberately
/// dropped: the sheet surface must be opaque.
func parseCssRgb(_ value: String?) -> Color? {
    guard let value else { return nil }
    let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
    let fullRange = NSRange(trimmed.startIndex..., in: trimmed)
    guard let match = cssRgbRegex.firstMatch(in: trimmed, options: [], range: fullRange),
          match.range == fullRange
    else { return nil }

    func component(_ index: Int) -> Int? {
        guard let range = Range(match.range(at: index), in: trimmed) else { return nil }
        return Int(trimmed[range])
    }

    guard let r = component(1), let g = component(2), let b = component(3),
          r <= 255, g <= 255, b <= 255
    else { return nil }
    return Color(.sRGB, red: Double(r) / 255.0, green: Double(g) / 255.0, blue: Double(b) / 255.0, opacity: 1.0)
}
