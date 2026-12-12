package games.paperballoon.controller.ui.game

import androidx.compose.ui.graphics.Color
import org.json.JSONObject

/** The page's own colors for the launcher's name sheet (CONTRACT.md §2). */
internal data class SheetColors(val surface: Color? = null, val accent: Color? = null)

// Computed styles serialize sRGB colors as rgb(r, g, b) / rgba(r, g, b, a).
// Wide-gamut serializations (color(display-p3 …), lab(…)) deliberately fail.
private val CSS_RGB = Regex("""rgba?\((\d{1,3}), (\d{1,3}), (\d{1,3})(?:, [0-9.]+)?\)""")

/** The script's result is untrusted page data: strict shape, fallback on anything odd. */
internal fun parseSheetColors(json: String?): SheetColors = runCatching {
  val obj = JSONObject(json.orEmpty())
  SheetColors(parseCssRgb(obj.optString("surface")), parseCssRgb(obj.optString("accent")))
}.getOrDefault(SheetColors())

private fun parseCssRgb(value: String): Color? {
  val match = CSS_RGB.matchEntire(value.trim()) ?: return null
  val (r, g, b) = match.destructured.toList().map { it.toInt() }
  if (r > 255 || g > 255 || b > 255) return null
  // Alpha is deliberately dropped: the sheet surface must be opaque.
  return Color(r, g, b)
}
