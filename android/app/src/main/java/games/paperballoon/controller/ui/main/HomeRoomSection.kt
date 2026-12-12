package games.paperballoon.controller.ui.main

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.HomeRooms
import games.paperballoon.controller.data.JoinOutcome
import games.paperballoon.controller.data.NearbyRoom
import games.paperballoon.controller.data.RecentRoom
import games.paperballoon.controller.theme.PaperBalloonTheme
import games.paperballoon.controller.theme.ghost
import games.paperballoon.controller.theme.ghostLine
import games.paperballoon.controller.theme.glass
import games.paperballoon.controller.theme.glassRim
import games.paperballoon.controller.ui.components.GameIcon
import games.paperballoon.controller.ui.components.SunsetButton
import games.paperballoon.controller.ui.components.deviceName
import games.paperballoon.controller.ui.preview.CardSamples

@Composable
internal fun HomeRoomSection(
  home: HomeRooms,
  rejoin: RecentRoom?,
  nearbyState: NearbyStatus,
  wide: Boolean,
  onAsk: () -> Unit,
  onOpenSettings: () -> Unit,
  gameEndBanner: String?,
  onDismissGameEndBanner: () -> Unit,
  onRejoin: (RecentRoom) -> Unit,
  onJoin: (JoinOutcome.Success) -> Unit,
) {
  GameEndBanner(message = gameEndBanner, onDismiss = onDismissGameEndBanner)
  // Always offer permission or settings, even alongside a rejoin card.
  val nearby = home.nearby
  val offering = nearbyState == NearbyStatus.Ask || nearbyState == NearbyStatus.Denied
  val slot = RoomSlot(
    rejoin = rejoin,
    rejoinAdvert = home.rejoinAdvert,
    nearby = nearby,
    status = nearbyState.takeIf { offering || (nearby.isEmpty() && rejoin == null) },
  )
  // The room slot moves as ONE: a room arriving crossfades the whole slot from
  // "Searching…" to heading-and-card while its height follows on the same clock —
  // pieces animating on their own clocks showed up and went away in a jumble.
  // Keyed on what is shown, not the data: a poll re-reading the same room updates
  // in place, and the exiting content keeps the state it was drawn with.
  AnimatedContent(
    targetState = slot,
    contentKey = { it.hasRooms to it.status },
    transitionSpec = {
      (fadeIn(tween(SLOT_MS)) togetherWith fadeOut(tween(SLOT_MS)))
        .using(SizeTransform(clip = false) { _, _ -> tween(SLOT_MS) })
    },
    contentAlignment = Alignment.TopStart,
    label = "roomSlot",
    // A poster wide beside the grid: half of it, less half the gutter.
    modifier = if (wide) Modifier.fillMaxWidth(0.5f).padding(end = 8.dp) else Modifier,
  ) { s ->
    // A second room joining the first changes the size without a key change.
    Column(
      Modifier.fillMaxWidth().animateContentSize(tween(SLOT_MS)),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Heads rooms only: the ask and the status lines speak for themselves, and a
      // heading over "No rooms found" would announce a section with nothing in it.
      if (s.hasRooms) HomeSectionTitle(stringResource(R.string.nearby_title))
      s.rejoin?.let { room ->
        RejoinCard(room, s.rejoinAdvert, primary = true) { onRejoin(room) }
      }
      s.status?.let { NearbyStatusCard(it, onAsk, onOpenSettings) }
      s.nearby.forEachIndexed { i, room ->
        NearbyCard(room, primary = s.rejoin == null && i == 0) { onJoin(room.target) }
      }
    }
  }
}

// The game-end notice: a high-contrast strip in the rejoin slot. Auto-dismisses after
// 5s (timer in MainNavigation — it must survive this entry being disposed under a
// pushed game host); a tap or a horizontal swipe dismisses it early. Enter/exit mirror
// the rejoin card so the two stack cleanly when both are present.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GameEndBanner(message: String?, onDismiss: () -> Unit) {
  // Retain the last text so the exit animation still has content after `message` clears.
  var lastMessage by remember { mutableStateOf<String?>(null) }
  LaunchedEffect(message) {
    if (message != null) lastMessage = message
  }

  AnimatedVisibility(
    visible = message != null,
    enter = fadeIn() + scaleIn(initialScale = 0.96f),
    exit = fadeOut() + scaleOut(targetScale = 0.96f),
  ) {
    // Swipe-off is handled by the framework's SwipeToDismissBox. Its state is scoped to
    // this content, which is disposed on exit and recomposed on the next enter, so the
    // swipe resets on its own without any manual reset.
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
      if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) onDismiss()
    }
    SwipeToDismissBox(
      state = dismissState,
      backgroundContent = {},   // nothing revealed — the strip just slides away
    ) {
      Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
          .fillMaxWidth()
          .semantics { liveRegion = LiveRegionMode.Polite }
          .clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
          ) { onDismiss() },
      ) {
        Text(
          text = lastMessage.orEmpty(),
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
    }
  }
}

// One clock for the room slot's crossfade and its height.
private const val SLOT_MS = 300

// What the home's room slot shows: the rooms the player can enter, and where discovery
// stands when that needs saying.
private class RoomSlot(
  val rejoin: RecentRoom?,
  val rejoinAdvert: NearbyRoom?,
  val nearby: List<NearbyRoom>,
  val status: NearbyStatus?,
) {
  val hasRooms get() = rejoin != null || nearby.isNotEmpty()
}

/**
 * A room the player can enter right now — the one they just left, or one a display is
 * advertising. The two are the same object to a player, so they are one card; only where
 * the pieces come from differs, which is what [RejoinCard] and [NearbyCard] supply.
 *
 * The game cards' container, so the two sections read as one family. Play under the row
 * carries the sunset on the [primary] room only — the first one — so a second room doesn't
 * put a second primary on screen; the rest get the ghost button. The game's colour lives
 * on the icon and nowhere else: routing it through the card's edge or fill made every
 * HexStacker card near-CTA red (its accent is #FF6B6B beside the sunset), which both read
 * as an alert and spent the one colour that's supposed to mean "this is how you play".
 */
@Composable
private fun RoomCard(
  game: Game,
  title: String,
  roomCode: String,
  /** The display's own label ("Wohnzimmer"). Blank when nothing on the LAN names the room. */
  label: String,
  /** `pbp` — which box the room is on (§6). Null when the URL declared nothing. */
  platform: String?,
  primary: Boolean,
  onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val scale by rememberPressScale(interaction, pressedScale = 0.97f)
  val onCard = MaterialTheme.colorScheme.onSurface
  // "Wohnzimmer · Apple TV" — which box, on its own line. Either half may be missing.
  val locator = listOfNotNull(label.ifBlank { null }, deviceName(platform)).joinToString(" · ")
  // The card and its Play button perform the same action. Announce it once.
  val play = stringResource(R.string.join)
  Card(
    onClick = onClick,
    modifier = Modifier
      .fillMaxWidth()
      .semantics { onClick(label = play, action = null) }
      .graphicsLayer { scaleX = scale; scaleY = scale }
      .background(MaterialTheme.colorScheme.glass, MaterialTheme.shapes.large),
    interactionSource = interaction,
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(
      containerColor = Color.Transparent,
      contentColor = onCard,
    ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.glassRim),
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        GameIcon(game, tint = onCard)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            cardTitle(title, roomCode, onCard.copy(alpha = 0.55f)),
            style = MaterialTheme.typography.titleMedium,
            maxLines = if (usesLargeText()) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (locator.isNotBlank()) {
            Text(
              locator,
              style = MaterialTheme.typography.bodyMedium,
              color = onCard.copy(alpha = 0.72f),
              maxLines = if (usesLargeText()) Int.MAX_VALUE else 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
      PlayButton(primary, onClick)
    }
  }
}

// The room card's Play: the sunset on the primary room, the ghost button on the rest.
@Composable
private fun PlayButton(primary: Boolean, onClick: () -> Unit) {
  val label = @Composable { Text(stringResource(R.string.join), style = MaterialTheme.typography.titleMedium) }
  val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clearAndSetSemantics { }
  if (primary) {
    SunsetButton(onClick, modifier) { label() }
  } else {
    OutlinedButton(
      onClick = onClick,
      modifier = modifier,
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = MaterialTheme.colorScheme.ghost,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
      border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.ghostLine),
      content = { label() },
    )
  }
}

/**
 * The room just left: its title comes from the controller page itself once captured, so
 * it beats the manifest's curated name.
 *
 * [advert] is the same room as the LAN is currently advertising it, when it still is
 * (`HomeRooms.rejoinAdvert`) — the only source of the room's own NAME, and the freshest
 * source of its platform. Never the only source of that, though: an advertisement is
 * transient — a browser room is advertised only by the phones in it, so it stops naming
 * its box moments after this one leaves — so the platform lives on the room itself.
 */
@Composable
private fun RejoinCard(room: RecentRoom, advert: NearbyRoom? = null, primary: Boolean, onClick: () -> Unit) = RoomCard(
  game = room.game,
  title = room.title ?: room.game.name,
  roomCode = room.roomCode,
  label = advert?.label.orEmpty(),
  platform = advert?.platform ?: room.platform,
  primary = primary,
  onClick = onClick,
)

/** A room a display on this network is advertising (contract §8). */
@Composable
private fun NearbyCard(room: NearbyRoom, primary: Boolean, onClick: () -> Unit) = RoomCard(
  game = room.game,
  title = room.game.name,
  roomCode = room.roomCode,
  label = room.label,
  platform = room.platform,
  primary = primary,
  onClick = onClick,
)

// "HexStacker A3KX9p" — the room code sits with the thing it belongs to, demoted in
// color so the name still leads. One annotated string, so a long name truncates the
// pair as a unit.
private fun cardTitle(name: String, roomCode: String, codeColor: Color) = buildAnnotatedString {
  append(name)
  if (roomCode.isNotBlank()) {
    withStyle(SpanStyle(color = codeColor)) {
      append("  ")
      append(roomCode)
    }
  }
}

// Where discovery currently stands, when it has no room to show for it.
internal enum class NearbyStatus {
  // Not granted yet.
  Ask,
  Searching,
  None,
  // Opted in, but no Wi-Fi/Ethernet is up — nothing local to search, so the slot says
  // how to fix that instead of claiming a search happened.
  NoWifi,
  // Refused until the system stopped prompting, which is unrecoverable in-app.
  Denied,
}

// What the TV slot shows when there are no rooms to show.
//
// Ask and denied are one design: a muted info line in the OS's own permission-education
// formula — "To [what you want], allow [the toggle by its system name]" — goal first,
// then the concrete thing to flip, over a button that carries only the verb —
// ask the system, or open Settings once that's the one place that can still answer. Only
// the verb changes between the two. The info line wears the toggle's own system icon —
// the mark the system dialog and the Settings row show — in the muted-status layout, so
// every state of the slot is one icon-plus-line; the button stays bare-verb tonal (56dp,
// like the scan pill). Tonal, not the sunset: this is one-time setup that vanishes for
// good once granted, and it must not outshout the scan CTA you use every session.
//
// Once granted, searching, not-found and the off-Wi-Fi hint collapse to a muted line — an
// idle home screen shouldn't carry a box announcing that a TV simply isn't switched on.
@Composable
private fun NearbyStatusCard(state: NearbyStatus, onAsk: () -> Unit, onOpenSettings: () -> Unit) {
  if (state == NearbyStatus.Ask || state == NearbyStatus.Denied) {
    val denied = state == NearbyStatus.Denied
    Column(Modifier.fillMaxWidth()) {
      // The toggle's name is bolded rather than quoted; it lives in its own resource
      // (nearby_perm) so the bold span survives translation-driven word order.
      val perm = stringResource(R.string.nearby_perm)
      val hint = stringResource(R.string.nearby_hint, perm)
      StatusLine(
        buildAnnotatedString {
          append(hint)
          val at = hint.indexOf(perm)
          if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), at, at + perm.length)
        },
        icon = R.drawable.ic_nearby_devices,
      )
      Spacer(Modifier.height(8.dp))
      FilledTonalButton(
        onClick = if (denied) onOpenSettings else onAsk,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
      ) {
        Text(
          stringResource(if (denied) R.string.nearby_denied else R.string.nearby_allow),
          style = MaterialTheme.typography.titleMedium,
        )
      }
    }
    return
  }
  StatusLine(
    AnnotatedString(
      stringResource(
        when (state) {
          NearbyStatus.Searching -> R.string.nearby_searching
          NearbyStatus.NoWifi -> R.string.nearby_no_wifi
          else -> R.string.nearby_none
        },
      ),
    ),
    icon = if (state == NearbyStatus.NoWifi) R.drawable.ic_wifi_off else R.drawable.ic_nearby,
    showsProgress = state == NearbyStatus.Searching,
  )
}

// The slot's one muted voice — the button's metrics (22dp glyph, titleMedium) so the slot
// doesn't change scale as it moves between offering and reporting; only the muted color
// says "status". Mirrors iOS `statusLine`.
@Composable
private fun StatusLine(text: AnnotatedString, @DrawableRes icon: Int, showsProgress: Boolean = false) {
  Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (showsProgress) {
      CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
    } else {
      Icon(
        painterResource(icon),
        contentDescription = null,
        Modifier.size(22.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Text(
      text,
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

// ---------------------------------------------------------------------------
// Previews
//
// The home screen's room-card states in one strip, fed by CardSamples so the ones that
// otherwise need a live room — an Android TV display, a game with no manifest icon, a
// name long enough to truncate — are reachable while editing. The cards are theme
// chrome, so the light/dark pair is checking that they adapt rather than sitting as a
// slab. Mirrored by iOS `HomeRoomSection.swift`; a card change wants both.
//
// GameIcon decodes from assets, which the IDE renderer supplies; a remote-only icon has
// no cache here and falls back to the TV glyph.
// ---------------------------------------------------------------------------

@Preview(name = "Nearby — light", showBackground = true, widthDp = 400)
@Preview(name = "Nearby — dark", showBackground = true, widthDp = 400, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun NearbyCardsPreview() {
  PreviewStrip {
    NearbyStatusCard(NearbyStatus.Ask, onAsk = {}, onOpenSettings = {})
    NearbyStatusCard(NearbyStatus.Searching, onAsk = {}, onOpenSettings = {})
    NearbyStatusCard(NearbyStatus.None, onAsk = {}, onOpenSettings = {})
    NearbyStatusCard(NearbyStatus.Denied, onAsk = {}, onOpenSettings = {})
    NearbyCard(CardSamples.nearbyFull, primary = true) {}
    NearbyCard(CardSamples.nearbyDeviceOnly, primary = false) {}
    NearbyCard(CardSamples.nearbyLabelOnly, primary = false) {}
    NearbyCard(CardSamples.nearbyBare, primary = false) {}
    NearbyCard(CardSamples.nearbyAndroidTv, primary = false) {}
    NearbyCard(CardSamples.nearbyIconless, primary = false) {}
    NearbyCard(CardSamples.nearbyLongName, primary = false) {}
  }
}

@Preview(name = "Rejoin — light", showBackground = true, widthDp = 400)
@Preview(name = "Rejoin — dark", showBackground = true, widthDp = 400, uiMode = UI_MODE_NIGHT_YES)
@Composable
private fun RejoinCardsPreview() {
  PreviewStrip {
    RejoinCard(CardSamples.rejoinPlain, primary = true) {}
    RejoinCard(CardSamples.rejoinIconless, primary = false) {}
    RejoinCard(CardSamples.rejoinPageTitle, primary = false) {}
    RejoinCard(CardSamples.rejoinNoCode, primary = false) {}
    RejoinCard(CardSamples.rejoinWithDevice, primary = false) {}
    // The room's display is still advertising: its name joins the locator, and its
    // relay-declared platform stands in for a remembered URL that named no box.
    RejoinCard(CardSamples.rejoinPlain, CardSamples.nearbyFull, primary = false) {}
    RejoinCard(CardSamples.rejoinWeb, primary = false) {}
  }
}

// Home's own card spacing and padding, so the previews show the gaps the real screen has.
@Composable
private fun PreviewStrip(content: @Composable ColumnScope.() -> Unit) {
  PaperBalloonTheme {
    Surface {
      Column(
        Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
      )
    }
  }
}
