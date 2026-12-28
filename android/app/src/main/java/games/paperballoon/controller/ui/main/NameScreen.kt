package games.paperballoon.controller.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Profile
import games.paperballoon.controller.theme.Fleet
import games.paperballoon.controller.theme.FleetDeep
import games.paperballoon.controller.theme.sky
import kotlinx.coroutines.flow.first

/**
 * Before the first game, type a name or roll the dice to enable Play.
 * Later renames are [ProfileSheet]'s.
 */
@Composable
internal fun NameScreen(onPlay: (Profile) -> Unit, onBack: () -> Unit) {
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

  Box(Modifier.fillMaxSize().background(Brush.verticalGradient(MaterialTheme.colorScheme.sky)).safeDrawingPadding()) {
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      val height = window.containerDpSize.height
      val compact = height < COMPACT_HEIGHT_BREAKPOINT
      if (!compact) {
        val size = minOf(height * 0.145f, 124.dp)
        Row(
          modifier = Modifier.padding(top = 36.dp, bottom = size * 0.28f),
          horizontalArrangement = Arrangement.spacedBy(20.dp),
          verticalAlignment = Alignment.Bottom,
        ) {
          Balloon(1, Modifier.height(size * 0.52f).offset(y = -size * 0.29f).rotate(-10f))
          Balloon(0, Modifier.height(size))
          Balloon(2, Modifier.height(size * 0.62f).offset(y = -size * 0.1f).rotate(10f))
        }
      }
      Column(
        Modifier.padding(top = if (compact) 12.dp else 0.dp, bottom = 12.dp)
          .widthIn(max = 420.dp).fillMaxWidth()
          .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(28.dp))
          .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!compact) {
          Text(
            stringResource(R.string.name),
            modifier = Modifier.padding(start = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        NameField(name, { name = it }, play, Modifier.fillMaxWidth().focusRequester(focus), large = true)
        Button(
          onClick = play,
          enabled = name.text.isNotBlank(),
          modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) {
          Text(stringResource(R.string.join), style = MaterialTheme.typography.titleMedium)
        }
      }
    }
    IconButton(onClick = onBack, modifier = Modifier.padding(4.dp)) {
      Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
    }
  }
}

/** A balloon, as [SkyBackdrop] paints it. */
@Composable
private fun Balloon(index: Int, modifier: Modifier) {
  Box(modifier.aspectRatio(SKY_BALLOON_ASPECT)) {
    Image(painterResource(R.drawable.sky_balloon_paper), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(Fleet[index]))
    Image(painterResource(R.drawable.sky_balloon_folds), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(FleetDeep[index]))
    Image(painterResource(R.drawable.sky_balloon), null, Modifier.fillMaxSize())
  }
}
