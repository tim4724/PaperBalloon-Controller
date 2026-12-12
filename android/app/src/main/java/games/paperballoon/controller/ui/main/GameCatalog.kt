package games.paperballoon.controller.ui.main

import android.app.ActivityManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.theme.glass
import games.paperballoon.controller.theme.glassRim
import games.paperballoon.controller.ui.components.ART_LUMINANCE_ROWS
import games.paperballoon.controller.ui.components.Art
import games.paperballoon.controller.ui.components.GameArt
import games.paperballoon.controller.ui.components.StatusTag
import games.paperballoon.controller.ui.components.rememberArt
import games.paperballoon.controller.ui.components.stableScreenInsets
import kotlinx.coroutines.launch

private const val GAME_CARD_PRESSED_SCALE = 0.98f

// The catalog: a heading, then every game — live or coming soon — as the same card, two
// across in the [grid] layout.
@Composable
internal fun GameCatalog(
  games: List<Game>,
  underBar: SnapshotStateMap<String, Boolean>,
  slowList: SlowList,
  grid: Boolean,
  modifier: Modifier = Modifier,
  onOpen: (Game) -> Unit,
) {
  val context = LocalContext.current
  val posterCompositing = remember(context) {
    // Reuse the rasterized card in both the catalog and the blurred dock. Keep the
    // texture out of the budget on low-RAM devices and where the dock is opaque.
    if (Build.VERSION.SDK_INT >= 31 && !context.getSystemService(ActivityManager::class.java).isLowRamDevice) {
      CompositingStrategy.Offscreen
    } else {
      CompositingStrategy.Auto
    }
  }
  Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.padding(bottom = 2.dp)) {
      HomeSectionTitle(stringResource(R.string.games_title))
      // Path-free: on a TV the game is an app, on a laptop a website.
      Text(
        stringResource(R.string.join_start_game),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (grid) {
      games.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
          pair.forEach { game -> GameCard(game, underBar, posterCompositing, slowList, Modifier.weight(1f), onOpen) }
          if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
      }
    } else {
      games.forEach { game -> GameCard(game, underBar, posterCompositing, slowList, Modifier, onOpen) }
    }
  }
}

// Relative luminance above which the status bar's dark icons beat its white ones:
// Android's dark icons are translucent, so this sits well above the pure-black
// crossover (~0.18).
private const val ICON_FLIP_LUMINANCE = 0.4f

@Composable
private fun GameCard(
  game: Game,
  underBar: SnapshotStateMap<String, Boolean>,
  posterCompositing: CompositingStrategy,
  slowList: SlowList,
  modifier: Modifier,
  onOpen: (Game) -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val scale by rememberPressScale(interaction, GAME_CARD_PRESSED_SCALE)
  val tapScale = remember { Animatable(1f) }
  val scope = rememberCoroutineScope()
  val haptics = LocalHapticFeedback.current
  val art = rememberArt(game.art)
  // Whether the art is light where the status bar's icon row crosses this poster; null
  // while the bar is elsewhere (the card body is the theme's own tone) or the art hasn't
  // decoded. Decided in the positioned callback so the card only recomposes on a flip,
  // not on every scroll frame. Root coordinates are window coordinates (edge to edge),
  // so root y = 0 is the top of the screen.
  val barCenterPx = with(LocalDensity.current) { stableScreenInsets.getTop(this) / 2f }
  val latestArt by rememberUpdatedState(art)
  var lightUnderBar by remember { mutableStateOf<Boolean?>(null) }
  DisposableEffect(lightUnderBar) {
    lightUnderBar?.let { underBar[game.id] = it }
    onDispose { underBar.remove(game.id) }
  }
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val open = {
    haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
    // In a scroll container a quick tap can emit press and release in the same
    // frame. Give the accepted click its own rebound as the sheet opens.
    scope.launch {
      tapScale.snapTo(GAME_CARD_PRESSED_SCALE)
      tapScale.animateTo(1f, CARD_PRESS_SPRING)
    }
    onOpen(game)
  }
  // The slow-list tap outlives a recomposition that hands this slot another game.
  val currentOpen by rememberUpdatedState(open)
  Card(
    onClick = open,
    modifier = modifier
      .fillMaxWidth()
      .semantics { testTagsAsResourceId = true }
      .testTag("catalog-${game.id}")
      .tapThroughSlowList(slowList) { currentOpen() }
      .graphicsLayer {
        val cardScale = minOf(scale, tapScale.value)
        scaleX = cardScale
        scaleY = cardScale
        compositingStrategy = posterCompositing
      }
      .background(MaterialTheme.colorScheme.glass, MaterialTheme.shapes.large),
    interactionSource = interaction,
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(
      containerColor = Color.Transparent,
      contentColor = MaterialTheme.colorScheme.onSurface,
    ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.glassRim),
  ) {
    // 16:9 matches the screenshots — a shorter crop would slice the per-player
    // HUD chips in the corners of each quadrant.
    GameArt(
      game,
      art,
      Modifier
        .fillMaxWidth()
        .aspectRatio(16f / 9f)
        .onGloballyPositioned { coords ->
          // positionInRoot, not boundsInRoot: the latter clips to the ancestors, which
          // would fold the part scrolled off the top into the fraction.
          val top = coords.positionInRoot().y
          val height = coords.size.height
          val crossing = if (barCenterPx >= top && barCenterPx < top + height) (barCenterPx - top) / height else null
          lightUnderBar = latestArt?.let { a -> crossing?.let { posterLuminance(a, it) > ICON_FLIP_LUMINANCE } }
        },
    )
    Column(Modifier.padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            game.name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = if (usesLargeText()) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          StatusTag(game)
        }
        // "1–8" with the person glyph standing in for the word "players" (Game.playersRange).
        game.playersRange?.let { range ->
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_people), contentDescription = stringResource(R.string.players), Modifier.size(18.dp), tint = muted)
            Text(range, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = muted)
          }
        }
      }
      // Where it runs: each live TV app, then the browser host. A game with neither
      // (not out yet) has no row.
      val meta = buildList {
        TV_PLATFORMS.forEach { (id, nameRes) ->
          if (game.tvApps[id] == "live") add(R.drawable.ic_tv to stringResource(nameRes))
        }
        game.displayHost?.let { add(R.drawable.ic_globe to it) }
      }
      if (meta.isNotEmpty()) {
        FlowRow(
          Modifier.padding(top = 6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          meta.forEach { (icon, label) ->
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(painterResource(icon), contentDescription = null, Modifier.size(15.dp), tint = muted)
              Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

// How light a poster is at [fraction] of its height: what the status-bar icons sit on.
private fun posterLuminance(art: Art, fraction: Float): Float =
  art.rowLuminance[(fraction * ART_LUMINANCE_ROWS).toInt().coerceIn(0, ART_LUMINANCE_ROWS - 1)]
