package games.paperballoon.controller.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

// The Paper Balloon design language (site assets/theme.css ⇄ this file ⇄ iOS PBTheme.swift)
// mapped onto M3 roles. A landscape cut from paper: a sky with a sun over hills by day, a
// moon by night, every shape one flat colour. Cards and sheets are neutral, so the games'
// own art brings the colour. Coral fills Scan and nothing else. Interactive controls stay
// the platform's own (the secondary button is M3's tonal button).
val Ink = Color(0xFF10263B)
val Cream = Color(0xFFFFFAF0)
val Coral = Color(0xFFFF7A59)

val PrimaryContainerLight = Color(0xFFEFF6F4)
val PrimaryContainerDark = Color(0xFF26384A)

// Tonal-button fill: a step past the tags' and tiles', so it reads as a button.
val SecondaryContainerLight = Color(0xFFCBE6EA)
val SurfaceVariantLight = Color(0xFFE2EDEF)
val OnSurfaceVariantLight = Color(0xFF40566A) // muted
val OutlineLight = Color(0xFFC3D2D8) // the ghost button's line
val OutlineVariantLight = Color(0xFFDAE3E3) // line

val SecondaryContainerDark = Color(0xFF2E4459)
val SurfaceVariantDark = Color(0xFF26384A)
val OnSurfaceVariantDark = Color(0xFFCBD5DE) // muted
val OutlineDark = Color(0xFF3D5870)
val OutlineVariantDark = Color(0xFF26384A) // line

// res/values[-night]/colors.xml carries the same values for the launch window.
val SurfaceLightBase = Color(0xFFFAFCFC)
val SurfaceDarkBase = Color(0xFF090F18)

// The home sky (SkyBackdrop), zenith to horizon; the two hills behind the front one, which
// is the background's own colour; the sun, or the moon; and the balloons, biggest first, in
// the players' colours, each with the deep tone its far folds take. Read through the ColorScheme extensions in Theme.kt.
internal val SkyLight = listOf(Color(0xFF69BDEB), Color(0xFFA5DAF3), Color(0xFFE6F4F3))
internal val SkyNight = listOf(Color(0xFF08111C), Color(0xFF102A40), Color(0xFF1C4458))
internal val HillsLight = listOf(Color(0xFFBFE2E8), Color(0xFFDCEFEC))
internal val HillsNight = listOf(Color(0xFF173346), Color(0xFF0E1E2C))
internal val Sun = Color(0xFFFFE08A)
internal val Moon = Color(0xFFFFE8A0)
internal val Fleet = listOf(Coral, Color(0xFFFFC247), Color(0xFF4CC790))
internal val FleetDeep = listOf(Color(0xFFD94C2E), Color(0xFFE2961A), Color(0xFF239463))

/**
 * Black or white over [color], whichever wins on WCAG contrast — accents and
 * game-supplied colors arrive without a paired "on" color. A naive luminance > 0.5
 * split picks white on saturated mid-tones (a coral like #FF6B6B sits at ~0.33) even
 * though black reads far better there; the real black/white crossover is at luminance
 * ≈ 0.179, so compare the two contrasts instead.
 */
fun contentColorOn(color: Color): Color {
  val l = color.luminance()
  val blackContrast = (l + 0.05f) / 0.05f   // black L = 0
  val whiteContrast = 1.05f / (l + 0.05f)   // white L = 1
  return if (blackContrast >= whiteContrast) Color.Black else Color.White
}
