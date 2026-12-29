package games.paperballoon.controller.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Profile
import games.paperballoon.controller.theme.DisplayFont
import games.paperballoon.controller.theme.hills
import games.paperballoon.controller.theme.isDark
import games.paperballoon.controller.theme.sky
import games.paperballoon.controller.ui.components.GameIcon
import kotlinx.coroutines.flow.first

/**
 * Before the first game: which game this is, and a name to type or roll to enable Play.
 * Later renames are [ProfileSheet]'s.
 */
@Composable
internal fun NameScreen(game: String, icon: String?, onPlay: (Profile) -> Unit, onBack: () -> Unit) {
  var name by remember { mutableStateOf(TextFieldValue()) }
  val play = { if (name.text.isNotBlank()) onPlay(Profile(name.text.trim())) }

  // Once the window has the focus: the room-code sheet's may still be closing, and Android
  // can discard a keyboard request made before then.
  val focus = remember { FocusRequester() }
  val window = LocalWindowInfo.current
  LaunchedEffect(window) {
    snapshotFlow { window.isWindowFocused }.first { it }
    focus.requestFocus()
  }

  val scheme = MaterialTheme.colorScheme
  val hills = scheme.hills + scheme.background
  val height = window.containerDpSize.height
  val compact = height < COMPACT_HEIGHT_BREAKPOINT
  Box(Modifier.fillMaxSize().background(scheme.background).imePadding()) {
    // The home screen's landscape, still: the form is the sky, and stands on the hills.
    // They hang below the content, or a short screen would scroll to show them.
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).wrapContentHeight(Alignment.Top)
        .drawBehind {
          val foot = size.height + HILLS_HEIGHT.toPx()
          drawRect(skyBrush(scheme.sky, foot), size = Size(size.width, foot))
          drawHills(hills, size.height)
        }
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
        .wrapContentWidth().widthIn(max = 420.dp)
        // With the header gone, the field stands beside the back button.
        .padding(horizontal = if (compact) 56.dp else 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if (compact) {
        Spacer(Modifier.height(12.dp))
      } else {
        // The icon takes what a keyboard, the name, the field and Play leave of the window,
        // so Play stays in view on a short phone and in large text.
        val text = with(LocalDensity.current) {
          MaterialTheme.typography.headlineLarge.lineHeight.toDp() + MaterialTheme.typography.headlineSmall.lineHeight.toDp()
        }
        val size = ((height - 464.dp - text) / 2).coerceIn(0.dp, 92.dp)
        Spacer(Modifier.height(size * 0.6f))
        if (icon != null && size >= 40.dp) {
          Box(Modifier.border(1.dp, scheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(size / 4))) {
            GameIcon(icon, size)
          }
          Spacer(Modifier.height(12.dp))
        }
        Text(
          game,
          modifier = Modifier.semantics { heading() },
          style = MaterialTheme.typography.headlineLarge.copy(fontFamily = DisplayFont),
          color = scheme.onSurface,
          textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(maxOf(size * 0.35f, 8.dp)))
      }
      NameField(name, { name = it }, play, Modifier.fillMaxWidth().focusRequester(focus), large = true)
      Spacer(Modifier.height(16.dp))
      Button(
        onClick = play,
        enabled = name.text.isNotBlank(),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        // Material's own disabled label is too faint on the sky.
        colors = ButtonDefaults.buttonColors(
          disabledContainerColor = scheme.onSurface.copy(alpha = if (scheme.isDark) 0.1f else 0.18f),
          disabledContentColor = scheme.onSurfaceVariant,
        ),
      ) {
        Text(stringResource(R.string.join), style = MaterialTheme.typography.titleMedium)
      }
      Spacer(Modifier.height(12.dp))
    }
    IconButton(onClick = onBack, modifier = Modifier.safeDrawingPadding().padding(4.dp)) {
      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
  }
}
