package games.paperballoon.controller.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R

private val DarkColors = darkColorScheme(
  primary = Cream,
  onPrimary = Ink,
  primaryContainer = PrimaryContainerDark,
  onPrimaryContainer = Cream,
  secondaryContainer = SecondaryContainerDark,
  onSecondaryContainer = Cream,
  // The Scan button.
  tertiary = Coral,
  onTertiary = Ink,
  surfaceVariant = SurfaceVariantDark,
  onSurfaceVariant = OnSurfaceVariantDark,
  outline = OutlineDark,
  outlineVariant = OutlineVariantDark,
  background = SurfaceDarkBase,
  onBackground = Cream,
  surface = SurfaceDarkBase,
  onSurface = Cream,
  inverseSurface = Cream,
  inverseOnSurface = Ink,
  surfaceDim = SurfaceDarkBase,
  // The ghost button and the chips over the sky.
  surfaceBright = Color(0xFF1D3042),
  // Night steps: under the ground, then the sheets (Low), dialogs, and the tiles on sheets.
  surfaceContainerLowest = Color(0xFF08111C),
  surfaceContainerLow = Color(0xFF121E2B),
  surfaceContainer = Color(0xFF121E2B),
  surfaceContainerHigh = Color(0xFF1D3042),
  surfaceContainerHighest = Color(0xFF2E4459),
)

private val LightColors = lightColorScheme(
  primary = Ink,
  onPrimary = Color.White,
  primaryContainer = PrimaryContainerLight,
  onPrimaryContainer = Ink,
  secondaryContainer = SecondaryContainerLight,
  onSecondaryContainer = Ink,
  tertiary = Coral,
  onTertiary = Ink,
  surfaceVariant = SurfaceVariantLight,
  onSurfaceVariant = OnSurfaceVariantLight,
  outline = OutlineLight,
  outlineVariant = OutlineVariantLight,
  background = SurfaceLightBase,
  onBackground = Ink,
  surface = SurfaceLightBase,
  onSurface = Ink,
  inverseSurface = Ink,
  inverseOnSurface = Cream,
  surfaceBright = Color.White,
  surfaceContainerLowest = Color.White,
  surfaceContainerLow = Color.White,
  surfaceContainer = Color(0xFFEFF6F4),
  surfaceContainerHigh = Color.White,
  surfaceContainerHighest = Color(0xFFE2EDEF),
)

/**
 * Whether this is the night palette. Keyed on the scheme in force rather than the
 * system setting, so a forced palette gets the right tokens.
 */
val ColorScheme.isDark: Boolean
  get() = background.luminance() < 0.5f

val ColorScheme.sky: List<Color>
  get() = if (isDark) SkyNight else SkyLight
val ColorScheme.hills: List<Color>
  get() = if (isDark) HillsNight else HillsLight
val ColorScheme.orb: Color
  get() = if (isDark) Moon else Sun

/**
 * The display face, for the app's title, headings and game names only: Outfit, the site's,
 * cut to one weight. Scripts it lacks fall back to the system's.
 */
val DisplayFont = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold))

// The language's radii: 20 for tiles and media, 24 for cards, 28 for sheets; buttons and
// fields are pills (M3's default button shape already).
val CardShape = RoundedCornerShape(24.dp)
private val AppShapes = Shapes(
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Standard Material 3 theming: follows the system light/dark setting; both
 * schemes are the brand palette (see Color.kt). The type scale is stock Material 3; only
 * titles and names take the [DisplayFont].
 */
@Composable
fun PaperBalloonTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColors else LightColors,
    shapes = AppShapes,
    content = content,
  )
}
