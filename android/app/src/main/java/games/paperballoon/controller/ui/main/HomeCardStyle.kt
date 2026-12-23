package games.paperballoon.controller.ui.main

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import games.paperballoon.controller.theme.DisplayFont

internal val CARD_PRESS_SPRING = spring<Float>(stiffness = Spring.StiffnessMediumLow)

@Composable
internal fun usesLargeText(): Boolean = LocalDensity.current.fontScale > 1.3f

@Composable
internal fun rememberPressScale(interaction: MutableInteractionSource, pressedScale: Float): State<Float> {
  val pressed by interaction.collectIsPressedAsState()
  return animateFloatAsState(
    targetValue = if (pressed) pressedScale else 1f,
    animationSpec = CARD_PRESS_SPRING,
    label = "cardPress",
  )
}

// The heading each home section opens under.
@Composable
internal fun HomeSectionTitle(text: String) {
  Text(
    text,
    Modifier.semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
    fontWeight = FontWeight.SemiBold,
    fontFamily = DisplayFont,
  )
}
