package games.paperballoon.controller.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.PLATFORM_ANDROID_TV
import games.paperballoon.controller.data.PLATFORM_TVOS
import games.paperballoon.controller.data.PLATFORM_WEB

// The tappable player identity in the home header: a pill over the sky, where iOS has its
// glass toolbar chip.
@Composable
fun PlayerChip(name: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Surface(
    onClick = onClick,
    modifier = modifier,
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceBright,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Row(
      Modifier.heightIn(min = 44.dp).padding(start = 8.dp, end = if (name == null) 8.dp else 16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        Icons.Filled.AccountCircle,
        contentDescription = if (name == null) stringResource(R.string.name) else null,
        Modifier.size(28.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (name != null) {
        Text(
          name,
          style = MaterialTheme.typography.bodyLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/**
 * Cover art or, when a game has none yet, its accent as a soft gradient. The
 * accent is the one place a game's own branding shows outside the WebView.
 */
@Composable
fun GameArt(game: Game, modifier: Modifier = Modifier) = GameArt(game, rememberArt(game.art), modifier)

/** [GameArt] with the art already in hand, for a caller that needs the [Art] itself too. */
@Composable
fun GameArt(game: Game, art: Art?, modifier: Modifier = Modifier) {
  Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
    if (art != null) {
      Image(art.image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
      Box(
        Modifier.fillMaxSize().background(
          Brush.linearGradient(listOf(game.accentColor.copy(alpha = 0.50f), game.accentColor.copy(alpha = 0.14f))),
        ),
      )
    }
  }
}

/**
 * The display's name for a `pbp` platform code, rendered by the launcher and never by
 * the wire, so the wording stays localized and consistent. Null when the URL declared
 * nothing usable.
 */
@Composable
fun deviceName(platform: String?): String? = when (platform) {
  PLATFORM_TVOS -> stringResource(R.string.device_apple_tv)
  PLATFORM_ANDROID_TV -> stringResource(R.string.device_android_tv)
  PLATFORM_WEB -> stringResource(R.string.device_web)
  else -> null
}

/**
 * A game's square brand mark — the manifest `icon`, not the 16:9 cover (a poster crop is
 * unreadable this small). Falls back to the TV glyph for a game with no icon, or an
 * advert that resolved to an unknown launcher subdomain. The mark fills the tile and is
 * clipped to it: icons ship in their own app-icon frame (rounded square, own backdrop),
 * so a plate underneath would only show as a ring around a frame.
 */
@Composable
fun GameIcon(icon: String?, size: Dp = 48.dp) {
  val bitmap = rememberArt(icon)?.image
  if (bitmap != null) {
    Image(
      bitmap,
      contentDescription = null,
      Modifier.size(size).clip(RoundedCornerShape(size / 4)),
      contentScale = ContentScale.Fit,
    )
  } else {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
      Icon(painterResource(R.drawable.ic_tv), contentDescription = null, Modifier.size(size * 0.7f))
    }
  }
}

/** A white icon on a constant dark puck, so a control over live video reads on any frame. */
@Composable
fun PuckButton(onClick: () -> Unit, modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
  IconButton(onClick, modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape), content = icon)
}

/** Numbered instruction row. */
@Composable
private fun StepRow(n: Int, text: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Box(
      // Quiet, so Scan is the sheet's one solid button.
      Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        "$n",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    Text(text, style = MaterialTheme.typography.bodyLarge)
  }
}

/**
 * The two-step "start on your TV, then scan" how-to for a playable game's info sheet —
 * the app is the controller, so a first-timer who taps the card learns they need
 * the game running on a big screen first.
 */
@Composable
fun PlaySteps(game: Game) {
  Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    // Deliberately path-free ("start it", not "open the app / the site") — where
    // the game runs is the platform-chip row's job (PlatformChips).
    StepRow(1, stringResource(R.string.play_step_start, game.name))
    StepRow(2, stringResource(R.string.play_step_scan))
  }
}

/**
 * The two join actions in one row: scan, and the keyboard for a typed code. The home dock
 * and a playable game's info sheet, so joining looks the same wherever it's offered.
 */
@Composable
fun JoinButtons(onScan: () -> Unit, onEnterCode: () -> Unit, modifier: Modifier = Modifier) {
  Row(
    modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    ScanButton(onScan, Modifier.weight(1f))
    // The ghost button: a pale fill with a 1.5dp line, as a circle.
    OutlinedIconButton(
      onClick = onEnterCode,
      modifier = Modifier.size(56.dp),
      colors = IconButtonDefaults.outlinedIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
      border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
    ) {
      Icon(
        painterResource(R.drawable.ic_keyboard),
        contentDescription = stringResource(R.string.enter_code_manually),
        Modifier.size(24.dp),
      )
    }
  }
}

/** The one primary action: scan. The lead of JoinButtons. */
@Composable
private fun ScanButton(onScan: () -> Unit, modifier: Modifier = Modifier) {
  Button(
    onClick = onScan,
    modifier = modifier.heightIn(min = 56.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = MaterialTheme.colorScheme.tertiary,
      contentColor = MaterialTheme.colorScheme.onTertiary,
    ),
  ) {
    Icon(painterResource(R.drawable.ic_qr_scan), contentDescription = null, Modifier.size(22.dp))
    Spacer(Modifier.width(10.dp))
    Text(stringResource(R.string.scan_code), style = MaterialTheme.typography.titleMedium)
  }
}

/**
 * A quiet pill beside a game's name: Beta or Coming soon. A live game has no tag at all. Used by the home cards.
 */
@Composable
fun StatusTag(game: Game) {
  if (game.isPlayable && !game.isBeta) return
  val scheme = MaterialTheme.colorScheme
  Text(
    stringResource(if (game.isBeta) R.string.status_beta else R.string.status_coming_soon),
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = scheme.onSurface,
    modifier = Modifier.clip(CircleShape).background(scheme.surfaceVariant).padding(horizontal = 10.dp, vertical = 4.dp),
  )
}
