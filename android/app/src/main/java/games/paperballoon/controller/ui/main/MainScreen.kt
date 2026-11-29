package games.paperballoon.controller.ui.main

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.annotation.DrawableRes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.ManifestStore
import games.paperballoon.controller.data.JoinOutcome
import games.paperballoon.controller.data.AdvertLinger
import games.paperballoon.controller.data.NearbyAdvert
import games.paperballoon.controller.data.NearbyRoom
import games.paperballoon.controller.data.distinctAdverts
import games.paperballoon.controller.data.nearbyAdverts
import games.paperballoon.controller.data.homeRooms
import games.paperballoon.controller.data.lanAvailable
import games.paperballoon.controller.data.nearbyRoom
import games.paperballoon.controller.data.clearLocalNetworkAsked
import games.paperballoon.controller.data.localNetworkPermanentlyDenied
import games.paperballoon.controller.data.localNetworkPermissionGranted
import games.paperballoon.controller.data.markLocalNetworkAsked
import games.paperballoon.controller.data.nearbyOptedIn
import games.paperballoon.controller.data.setNearbyOptedIn
import games.paperballoon.controller.data.Profile
import games.paperballoon.controller.data.ProfileStore
import games.paperballoon.controller.data.RecentRoom
import games.paperballoon.controller.data.RecentRoomStore
import games.paperballoon.controller.data.ROOM_POLL_MS
import games.paperballoon.controller.data.RoomDirectory
import games.paperballoon.controller.data.RoomLookup
import games.paperballoon.controller.data.resolveJoin
import games.paperballoon.controller.data.validRoomCode
import androidx.compose.ui.tooling.preview.Preview
import games.paperballoon.controller.theme.PaperBalloonTheme
import games.paperballoon.controller.theme.FleetDusk
import games.paperballoon.controller.theme.FleetDuskNight
import games.paperballoon.controller.theme.FleetGold
import games.paperballoon.controller.theme.FleetSea
import games.paperballoon.controller.theme.FleetSunset
import games.paperballoon.controller.theme.FleetSunsetNight
import games.paperballoon.controller.theme.SkyLight
import games.paperballoon.controller.theme.SkyNight
import games.paperballoon.controller.theme.glass
import games.paperballoon.controller.theme.glassRim
import games.paperballoon.controller.theme.frosted
import games.paperballoon.controller.theme.ghost
import games.paperballoon.controller.theme.ghostLine
import games.paperballoon.controller.theme.isDark
import games.paperballoon.controller.ui.preview.CardSamples
import games.paperballoon.controller.R
import games.paperballoon.controller.ui.components.ART_LUMINANCE_ROWS
import games.paperballoon.controller.ui.components.Art
import games.paperballoon.controller.ui.components.BarIcons
import games.paperballoon.controller.ui.components.GameArt
import games.paperballoon.controller.ui.components.GameIcon
import games.paperballoon.controller.ui.components.rememberArt
import games.paperballoon.controller.ui.components.deviceName
import games.paperballoon.controller.ui.components.findActivity
import games.paperballoon.controller.ui.components.JoinButtons
import games.paperballoon.controller.ui.components.SunsetButton
import games.paperballoon.controller.ui.components.JoiningCover
import games.paperballoon.controller.ui.components.PlayerChip
import games.paperballoon.controller.ui.components.StatusTag
import games.paperballoon.controller.ui.components.stableScreenInsets
import games.paperballoon.controller.ui.game.GameHaptics
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
  modifier: Modifier = Modifier,
  deepLink: String? = null,
  onDeepLinkConsumed: () -> Unit = {},
  onJoin: (joinUrl: String, title: String, allowedHosts: List<String>) -> Unit = { _, _, _ -> },
  onOpenLegalDoc: (url: String) -> Unit = {},
  onOpenAbout: () -> Unit = {},
  // Set when a game reports it ended and the host popped back here — shown as a banner
  // in the rejoin slot. Cleared on dismiss (auto after a few seconds, or tap/swipe).
  gameEndBanner: String? = null,
  onDismissGameEndBanner: () -> Unit = {},
  onBarIcons: (BarIcons) -> Unit = {},
) {
  val context = LocalContext.current
  // Home goes two posters across when the window is wider than tall and 600dp or more
  // across, where Android 16+ ignores the portrait request (a tablet, a foldable held
  // open) — not a phone's half of split-screen, wider than tall but a phone's width. iOS
  // matches on the open iPhone Duo.
  val configuration = LocalConfiguration.current
  val wide = configuration.screenWidthDp >= 600 && configuration.screenWidthDp > configuration.screenHeightDp
  // Config-aware resources for string lookups in callbacks (context.getString on
  // LocalContext.current is flagged by lint as not tracking config changes).
  val resources = LocalResources.current
  val scope = rememberCoroutineScope()
  val haptics = LocalHapticFeedback.current
  val lifecycleOwner = LocalLifecycleOwner.current
  // Seeded synchronously (cached fetch, else bundled); the once-per-launch
  // refresh (MainNavigation) updates it live when the served manifest differs.
  val games by ManifestStore.games(context).collectAsState()
  var profile by remember { mutableStateOf(ProfileStore.load(context)) }
  var showProfile by remember { mutableStateOf(false) }
  var showScanner by remember { mutableStateOf(false) }
  var showCodeEntry by remember { mutableStateOf(false) }
  var codeLoading by remember { mutableStateOf(false) }
  var codeError by remember { mutableStateOf<String?>(null) }
  // The code being resolved: a sheet closed while it resolves cancels it, so a dismissed
  // code never pulls the player into a game.
  var codeJob by remember { mutableStateOf<Job?>(null) }
  // A join being resolved outside the code sheet (which shows its own progress): the
  // directory probe a scan or App Link takes can cost a round trip.
  var joining by remember { mutableStateOf(false) }
  var rejoin by remember { mutableStateOf<RecentRoom?>(null) }
  // Newest last: a closing sheet lets taps through (AppSheet), so a card tapped while
  // one slides away opens the next sheet over it.
  var infoSheets by remember { mutableStateOf(listOf<InfoSheet>()) }
  // Rooms advertised on the LAN by native display apps (contract §8). Resolved against
  // `games` on every change, so a manifest refresh re-admits (or drops) an advert
  // without restarting discovery.
  var adverts by remember { mutableStateOf<List<NearbyAdvert>>(emptyList()) }
  // Opt-in gates discovery: ungranted → the nearby slot's "Allow" button, granted →
  // discovery runs on every later launch and the rooms are simply there. On API 37+
  // the permission is the opt-in memory; below enforcement a stored flag stands in
  // (see nearbyOptedIn). No prompt at first launch; the user asks for it once.
  var canDiscover by remember { mutableStateOf(nearbyOptedIn(context)) }
  // …unless the ask has been refused into a lock, at which point the button would be a
  // control that does nothing (see localNetworkPermanentlyDenied).
  var discoveryLocked by remember {
    mutableStateOf(localNetworkPermanentlyDenied(context, context.findActivity()))
  }
  // Re-read both from the system, and drop the asked-once record while the permission is
  // held — see clearLocalNetworkAsked for why a grant has to forget it.
  fun refreshDiscovery() {
    canDiscover = nearbyOptedIn(context)
    if (localNetworkPermissionGranted(context)) clearLocalNetworkAsked(context)
    discoveryLocked = localNetworkPermanentlyDenied(context, context.findActivity())
  }
  val localNetworkPermission = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) { refreshDiscovery() }
  // Coming back from Settings after a grant there — no callback fires, so re-probe. This
  // is also what makes a hand-edited permission take effect without a relaunch. (A revoke
  // arrives as a process kill instead, so the initializers above cover that direction.)
  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshDiscovery() }
  // A card is offered only while the relay vouches for its room: the rejoin card for the
  // room the player just left, a nearby card for each one advertised on the LAN. Both
  // promise "you can enter this", so each tick asks the relay once per room code — codes
  // are global, so one answer serves both cards — and both notice together when a room
  // dies or fills. The answer also supplies a nearby card's join URL and `pbp`.
  // Lifecycle-gated — no polling while backgrounded.
  val resolved = remember { mutableStateMapOf<String, NearbyRoom>() }
  // A record that stops appearing doesn't end a room — only the relay does, and a held
  // room keeps being probed until it answers (see AdvertLinger).
  val linger = remember { AdvertLinger() }
  LaunchedEffect(adverts, games) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        // Re-read the saved room EVERY tick — never capture it once. A game that ended
        // with room_not_found clears the store from under this poll; the next tick must
        // drop the card, not re-show the dead room off a stale captured value. No code
        // (a scanned URL that surfaced none) leaves nothing to ask about.
        val recent = RecentRoomStore.current()?.takeIf { it.roomCode.isNotBlank() }
        // One probe per ROOM, not per record: a room announced by its display and by
        // every phone in it is still one code.
        val held = linger.hold(distinctAdverts(adverts)).filter { validRoomCode(it.code) }
        val codes = (held.map { it.code } + listOfNotNull(recent?.roomCode)).distinct()
        val lookups = coroutineScope { codes.map { async { it to RoomDirectory.lookup(it) } }.awaitAll() }.toMap()

        resolved.keys.retainAll(held.map { it.code }.toSet())
        for (advert in held) {
          val room = nearbyRoom(advert, lookups.getValue(advert.code), games)
          if (room == null) resolved.remove(advert.code) else resolved[advert.code] = room
        }

        rejoin = when (val lookup = recent?.let { lookups.getValue(it.roomCode) }) {
          // Not when it reads FULL, like a nearby card: there's no seat to offer one tap
          // into. The room stays remembered, though, so the card is back once one frees.
          // Unlike a nearby card it needs no usable template: it loads the URL the player
          // joined with. The template still names the room's box when nothing on the LAN
          // is advertising it — re-read the slot to pick that up.
          is RoomLookup.Found -> if (lookup.isFull) null else {
            RecentRoomStore.putPlatform(lookup.url)
            RecentRoomStore.current() ?: recent
          }
          // Only an ANSWER ends it for good: a 404 forgets the room…
          RoomLookup.NotFound -> {
            RecentRoomStore.clear()
            null
          }
          // …while an unreachable relay just means we can't vouch for the offer right
          // now, so the room stays remembered and the next tick asks again.
          RoomLookup.Error, null -> null
        }
        delay(ROOM_POLL_MS)
      }
    }
  }
  // The rejoin room's own advertisement folds INTO the rejoin card, name and all, rather
  // than standing up a second card for the room the player is already being offered.
  val home = remember(resolved.toMap(), rejoin) { homeRooms(resolved.values.toList(), rejoin) }
  val nearby = home.nearby
  // Whether a network mDNS could traverse — Wi-Fi or Ethernet — is up at all. Only picks
  // the status line's wording — discovery keeps running regardless (see lanAvailable on
  // the hotspot case).
  var hasLan by remember { mutableStateOf(true) }
  LaunchedEffect(Unit) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      lanAvailable(context).collect { hasLan = it }
    }
  }
  // mDNS discovery never "completes" — it just keeps listening — so a spinner would spin
  // forever with the TV off. Settle to a plain "not found" after a grace period. Keyed on
  // hasLan too: Wi-Fi coming back restarts the grace period, so the slot reads
  // "Searching…" again instead of a stale instant "No rooms found".
  var searchSettled by remember { mutableStateOf(false) }
  LaunchedEffect(canDiscover, hasLan) {
    searchSettled = false
    if (canDiscover) {
      delay(8_000)
      searchSettled = true
    }
  }

  // Every successful join funnels through here: remember the room for one-tap
  // rejoin and open the game host. Closes the scanner too, so leaving the game
  // lands back on home, not on a live camera.
  fun launchJoin(target: JoinOutcome.Success) {
    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    showScanner = false
    RecentRoomStore.remember(target.game, target.joinUrl, target.roomCode)
    onJoin(target.joinUrl, target.game.name, target.game.hosts)
  }

  // Every failure surface — a bad link, a dead room — pairs the toast with a
  // rejection buzz, mirroring iOS's error haptic.
  fun fail(messageRes: Int) {
    haptics.performHapticFeedback(HapticFeedbackType.Reject)
    Toast.makeText(context, resources.getString(messageRes), Toast.LENGTH_SHORT).show()
  }

  fun openCodeEntry() {
    codeError = null
    showCodeEntry = true
  }

  // Scan, App Link, rejoin and nearby taps all land here. [resolveJoin] only touches the
  // network for an origin-less input (a bare code or a paperballoon.games/<code> link) — a URL
  // that names its own controller resolves offline, so a rejoin tap stays instant.
  fun resolveAndJoin(raw: String) {
    scope.launch {
      joining = true
      val r = resolveJoin(raw, games)
      joining = false
      when (r) {
        is JoinOutcome.Success -> launchJoin(r)
        is JoinOutcome.Failure -> fail(r.messageRes)
      }
    }
  }

  // Browse for nearby rooms only while home is STARTED and the permission is held —
  // cancelling the collection stops discovery and drops the multicast lock, so nothing
  // runs in the background or behind the game host.
  LaunchedEffect(canDiscover) {
    if (!canDiscover) {
      adverts = emptyList()
      return@LaunchedEffect
    }
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      try {
        nearbyAdverts(context).collect { adverts = it }
      } finally {
        adverts = emptyList()
      }
    }
  }

  // An incoming App Link joins like a scan.
  LaunchedEffect(deepLink) {
    if (deepLink != null) {
      resolveAndJoin(deepLink)
      onDeepLinkConsumed()
    }
  }

  // The status bar is fully transparent and its icons follow what's under them. Posters
  // scroll under it, so each GameCard reports whether its art is light where the bar's
  // icon row crosses it (keyed by game; cleared while it's elsewhere) — with no poster
  // there the theme's background is under the bar. The scanner is a dark surface over
  // everything.
  val underBar = remember { mutableStateMapOf<String, Boolean>() }
  val themeLight = !isSystemInDarkTheme()
  val lightStatus by remember(themeLight) {
    derivedStateOf { underBar.values.firstOrNull() ?: themeLight }
  }
  // The joining cover is the theme's surface, whatever poster sits under the status bar.
  val bars = BarIcons(
    lightStatus = (if (joining) themeLight else lightStatus) && !showScanner,
    lightNav = themeLight && !showScanner,
  )
  SideEffect { onBarIcons(bars) }

  // Games scroll the full screen; the dock floats over the list at the bottom.
  // The trailing Spacer, sized off the dock's measured height, keeps the last
  // poster reachable. The scanner overlay sits in the same root Box but OUTSIDE
  // the inset padding — the camera runs edge to edge and pads its own controls.
  var dockHeightPx by remember { mutableStateOf(0) }
  Box(modifier.fillMaxSize()) {
    // The fleet flies behind the list, which takes every touch first: taps are watched
    // on the container, after everything in front has had its turn, and the sky decides
    // whether one landed on a balloon.
    val skyTaps = remember { MutableSharedFlow<Offset>(extraBufferCapacity = 1) }
    // Only the horizontal (cutout) inset pads the container. The status bar and nav
    // bar are applied INSIDE the scroll (top spacer + card bottom inset) so the
    // catalog scrolls edge to edge UNDER the transparent bars instead of being
    // clipped in a box below them.
    Box(
      Modifier
        .fillMaxSize()
        .windowInsetsPadding(stableScreenInsets.only(WindowInsetsSides.Horizontal))
        .pointerInput(Unit) {
          awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            waitForUpOrCancellation(PointerEventPass.Final)?.let { skyTaps.tryEmit(it.position) }
          }
        },
    ) {
      val scroll = rememberScrollState()
      // iOS's band at the ends rather than a stretch, so a pull-down shows the sky above.
      val band = rememberRubberBand()
      SkyBackdrop(
        scrolled = { scroll.value - band.offset },
        taps = skyTaps,
        // Still while anything covers it: the camera above all, which a weak phone needs
        // every cycle for, and a sheet's trailer.
        moving = !showScanner && !joining && infoSheets.isEmpty() && !showProfile && !showCodeEntry,
      )
      // The list is drawn through a layer so the dock's panel can draw it again, blurred.
      val listLayer = if (Build.VERSION.SDK_INT >= 31) rememberGraphicsLayer() else null
      Column(
        Modifier
          .fillMaxSize()
          .onSizeChanged { band.extent = it.height.toFloat() }
          .then(if (listLayer == null) Modifier else Modifier.drawWithContent {
            listLayer.record { this@drawWithContent.drawContent() }
            drawLayer(listLayer)
          })
          .verticalScroll(scroll, overscrollEffect = band)
          .offset { IntOffset(0, band.offset.roundToInt()) },
      ) {
        // Clears the status bar so the header starts below it, but scrolls away with
        // the content — posters slide under the transparent bar, not into a hard cut.
        Spacer(Modifier.windowInsetsTopHeight(stableScreenInsets))
        HomeTopBar(profile = profile, onEditProfile = { showProfile = true }, onOpenAbout = onOpenAbout)
        // One rhythm for the whole stack: the banner, every room card and every poster
        // are cards in a single list, so they all sit 12dp apart. The two sections, rooms
        // you can enter and the catalog, each open under a heading with room above it.
        Column(
          Modifier
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // The game-end notice sits at the top of the content, above the rejoin card
          // (which is only present when the room is still alive). A high-contrast strip
          // rather than a bottom snackbar — the player was returned here, so the notice
          // needs to land where their eye already is.
          GameEndBanner(message = gameEndBanner, onDismiss = onDismissGameEndBanner)
          // "Searching…" / "No rooms found" are claims about having looked and come up
          // empty — false while a room card is already on screen, rejoin included. The
          // ask is an offer rather than a claim, so it stays regardless: hiding it behind
          // a rejoin card would make discovery invisible for the rest of the session. So
          // does the denied button, which is the same offer by another route.
          val nearbyState = when {
            discoveryLocked -> NearbyStatus.Denied
            !canDiscover -> NearbyStatus.Ask
            !hasLan -> NearbyStatus.NoWifi
            searchSettled -> NearbyStatus.None
            else -> NearbyStatus.Searching
          }
          val offering = nearbyState == NearbyStatus.Ask || nearbyState == NearbyStatus.Denied
          val onAsk = {
            if (Build.VERSION.SDK_INT >= 37) {
              markLocalNetworkAsked(context)
              localNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            } else {
              // No permission to ask for below enforcement — the tap is the grant.
              setNearbyOptedIn(context)
              refreshDiscovery()
            }
          }
          val onOpenSettings = {
            context.startActivity(
              Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
              ),
            )
          }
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
              if (s.hasRooms) SectionTitle(stringResource(R.string.nearby_title))
              s.rejoin?.let { room ->
                RejoinCard(room, s.rejoinAdvert, primary = true) { resolveAndJoin(room.joinUrl) }
              }
              s.status?.let { NearbyStatusCard(it, onAsk, onOpenSettings) }
              s.nearby.forEachIndexed { i, room ->
                NearbyCard(room, primary = s.rejoin == null && i == 0) { launchJoin(room.target) }
              }
            }
          }
          GamesSection(games, underBar, grid = wide, Modifier.padding(top = 20.dp), onOpen = { infoSheets += InfoSheet(it) })
          Spacer(Modifier.height(with(LocalDensity.current) { dockHeightPx.toDp() } + 28.dp))
        }
      }
      // The list frosts under a panel behind the dock; the list's trailing spacer keeps the
      // last card reachable.
      val bottomInset = with(LocalDensity.current) { stableScreenInsets.getBottom(this).toDp() }
      DockPanel(
        list = listLayer,
        scrolled = { scroll.value - band.offset },
        modifier = Modifier.align(Alignment.BottomCenter).height(bottomInset + 12.dp + 56.dp + DOCK_PANEL_ABOVE),
      )
      JoinButtons(
        onScan = { showScanner = true },
        onEnterCode = { openCodeEntry() },
        modifier = Modifier
          .align(Alignment.BottomCenter)
          // About a phone's width on a wide screen, as on iOS.
          .then(if (wide) Modifier.widthIn(max = WIDE_DOCK_WIDTH + 32.dp) else Modifier)
          // Measured OUTSIDE the margins + nav-bar inset so the spacer clears the
          // whole dock.
          .onGloballyPositioned { dockHeightPx = it.size.height }
          // The container no longer reserves the nav bar; lift the dock above it here.
          .windowInsetsPadding(stableScreenInsets.only(WindowInsetsSides.Bottom))
          .padding(horizontal = 16.dp)
          .padding(bottom = 12.dp),
      )
    }
    if (showScanner) {
      ScanScreen(
        games = games,
        // The scanner only vouches for the payload's shape; which room it names is the
        // directory's call, so hand back the raw value and resolve it like any other input.
        onCode = { showScanner = false; resolveAndJoin(it) },
        // A scanned legal-page QR: close the camera and open the doc viewer, with
        // the same confirm haptic as a successful join scan.
        onOpenLegalDoc = { url ->
          haptics.performHapticFeedback(HapticFeedbackType.Confirm)
          showScanner = false
          onOpenLegalDoc(url)
        },
        // Close the camera too: left running behind the dialog it would keep
        // decoding and could join mid-keystroke off a QR still in frame.
        onEnterCode = { showScanner = false; openCodeEntry() },
        onClose = { showScanner = false },
      )
    }
    // The same cover the game host shows while the controller paints, so a join is ONE
    // loading screen from tap to page: this one names no game because resolving is what
    // discovers which one, and the host's picks up the name.
    AnimatedVisibility(visible = joining, enter = fadeIn(), exit = fadeOut(tween(300))) {
      JoiningCover(stringResource(R.string.joining))
    }
  }

  if (showProfile) {
    ProfileSheet(
      initial = profile,
      onDismiss = { showProfile = false },
      onSave = { saved ->
        ProfileStore.save(context, saved)
        profile = saved
        showProfile = false
      },
    )
  }

  if (showCodeEntry) {
    CodeSheet(
      loading = codeLoading,
      error = codeError,
      onEdit = { codeError = null },
      // A sheet closed while its code resolves was a change of mind: the code doesn't join,
      // even if the answer lands during the slide-out.
      onClosing = {
        codeJob?.cancel()
        codeLoading = false
      },
      onDismiss = {
        showCodeEntry = false
        codeError = null
      },
      onSubmit = { code ->
        codeError = null
        codeLoading = true
        codeJob = scope.launch {
          val outcome = resolveJoin(code, games)
          codeLoading = false
          when (outcome) {
            is JoinOutcome.Success -> {
              showCodeEntry = false
              launchJoin(outcome)
            }
            is JoinOutcome.Failure -> {
              haptics.performHapticFeedback(HapticFeedbackType.Reject)
              codeError = resources.getString(outcome.messageRes)
            }
          }
        }
      },
    )
  }

  for (sheet in infoSheets) key(sheet) {
    GameInfoSheet(
      game = sheet.game,
      wide = wide,
      onDismiss = { infoSheets -= sheet },
      onScan = { infoSheets = emptyList(); showScanner = true },
      onEnterCode = { infoSheets = emptyList(); openCodeEntry() },
    )
  }
}

// Identity, not the game: the same game reopened while its sheet closes is a new sheet.
private class InfoSheet(val game: Game)

// Home chrome over the sky: the frosted name chip and About at the top right, the title
// large beneath them (iOS's large navigation title) with the fleet flying beside it.
@Composable
private fun HomeTopBar(profile: Profile, onEditProfile: () -> Unit, onOpenAbout: () -> Unit) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
    Row(
      Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // Weighted, so a long name ellipsizes rather than squeezing About out of the row.
      PlayerChip(name = profile.name, onClick = onEditProfile, modifier = Modifier.weight(1f, fill = false))
      IconButton(
        onClick = onOpenAbout,
        modifier = Modifier.size(44.dp),
        colors = IconButtonDefaults.iconButtonColors(
          containerColor = MaterialTheme.colorScheme.frosted,
          contentColor = MaterialTheme.colorScheme.onSurface,
        ),
      ) {
        Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.about), Modifier.size(22.dp))
      }
    }
    Text(
      stringResource(R.string.app_name),
      style = MaterialTheme.typography.headlineLarge,
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(top = 18.dp),
    )
    Text(
      stringResource(R.string.home_subtitle),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

private const val GAME_CARD_PRESSED_SCALE = 0.98f
private val CARD_PRESS_SPRING = spring<Float>(stiffness = Spring.StiffnessMediumLow)

@Composable
private fun rememberPressScale(interaction: MutableInteractionSource, pressedScale: Float): State<Float> {
  val pressed by interaction.collectIsPressedAsState()
  return animateFloatAsState(
    targetValue = if (pressed) pressedScale else 1f,
    animationSpec = CARD_PRESS_SPRING,
    label = "cardPress",
  )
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
  Card(
    onClick = onClick,
    modifier = Modifier
      .fillMaxWidth()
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (locator.isNotBlank()) {
            Text(
              locator,
              style = MaterialTheme.typography.bodyMedium,
              color = onCard.copy(alpha = 0.72f),
              maxLines = 1,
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
  val modifier = Modifier.fillMaxWidth().height(48.dp)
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
private enum class NearbyStatus {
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
        modifier = Modifier.fillMaxWidth().height(56.dp),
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

// The catalog: a heading, then every game — live or coming soon — as the same card, two
// across in the [grid] layout.
@Composable
private fun GamesSection(
  games: List<Game>,
  underBar: SnapshotStateMap<String, Boolean>,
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
      SectionTitle(stringResource(R.string.games_title))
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
          pair.forEach { game -> GameCard(game, underBar, posterCompositing, Modifier.weight(1f), onOpen) }
          if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
      }
    } else {
      games.forEach { game -> GameCard(game, underBar, posterCompositing, Modifier, onOpen) }
    }
  }
}

// The heading each home section opens under.
@Composable
private fun SectionTitle(text: String) {
  Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}

// Relative luminance above which the status bar's dark icons beat its white ones:
// Android's dark icons are translucent, so this sits well above the pure-black
// crossover (~0.18).
private const val ICON_FLIP_LUMINANCE = 0.4f

// The language's card: glass, the poster whole and
// untouched on top, and the name under it with its tag beside it, the player count at
// the right and where it runs below. The whole card is the tap.
@Composable
private fun GameCard(
  game: Game,
  underBar: SnapshotStateMap<String, Boolean>,
  posterCompositing: CompositingStrategy,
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
  Card(
    onClick = {
      haptics.performHapticFeedback(HapticFeedbackType.VirtualKey)
      // In a scroll container a quick tap can emit press and release in the same
      // frame. Give the accepted click its own rebound as the sheet opens.
      scope.launch {
        tapScale.snapTo(GAME_CARD_PRESSED_SCALE)
        tapScale.animateTo(1f, CARD_PRESS_SPRING)
      }
      onOpen(game)
    },
    modifier = modifier
      .fillMaxWidth()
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          StatusTag(game)
        }
        // "1–8" with the person glyph standing in for the word "players" (Game.playersRange).
        game.playersRange?.let { range ->
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(R.drawable.ic_people), contentDescription = null, Modifier.size(18.dp), tint = muted)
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
        // No weights: each place is measured at its natural width in turn, so only the
        // last (the host) is cut, and only when the row is full. Equal weights cut a host
        // that fit.
        Row(
          Modifier.padding(top = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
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
                maxLines = 1,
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

// The home sky behind the catalog, scrolling with it. One dusk: lilac at the zenith, peach
// at the horizon, fading into the paper by the first card — with flat white clouds by day;
// by night its afterglow, a faint rose low and wide at the horizon, with the clouds gone
// and the stars out. The fleet flies beside the large title: the sunset
// balloon leads, sea, gold and dusk follow. Placed in dp from the top of the screen (sky)
// or the bottom of the status bar (the fleet, which keeps station with the title) and
// from the right edge; iOS's SkyBackdrop draws the same sky around its own title.
// It is alive while it's [moving] and on screen: the balloons bob on their strings, some stars
// twinkle, and once a launch a shooting star may cross the night. A tapped balloon
// swings; tap one five times running and it slips away, and a new one inflates in its
// place. The bob and twinkle hold still with animations switched off, in Battery Saver
// and on a low-RAM phone. Above the top of the screen, for a pull-down to find, waits
// [HiddenSky].
@Composable
private fun SkyBackdrop(scrolled: () -> Float, taps: Flow<Offset>, moving: Boolean) {
  val scheme = MaterialTheme.colorScheme
  val dark = scheme.isDark
  val density = LocalDensity.current
  val statusTop = with(density) { stableScreenInsets.getTop(this).toDp() }
  // The insets arrive after the first frame; the long-lived collectors must see them.
  val fleetTop by rememberUpdatedState(statusTop)
  val context = LocalContext.current
  // Seconds of sky time, read only in the draw phase, so the motion never recomposes. It
  // runs only while the sky moves (the frame clock pauses with the activity too) and
  // carries on from where it stopped, so the fleet never jumps. It ticks every frame.
  var time by remember { mutableFloatStateOf(0f) }
  // The hidden sky's craft flies only while a pull shows it: the seconds it flew in
  // earlier pulls, and the sky time this one brought it into view.
  var craftFlown by remember { mutableFloatStateOf(0f) }
  var hiddenSkyAt by remember { mutableStateOf<Float?>(null) }
  LaunchedEffect(Unit) {
    // The next pull finds it where this one left it.
    snapshotFlow { -scrolled() > with(density) { (HIDDEN_SKY_BELOW + fleetTop + HIDDEN_SKY_LIFT).toPx() } }.collect { revealed ->
      hiddenSkyAt?.let { if (!revealed) craftFlown += time - it }
      hiddenSkyAt = if (revealed) time else null
    }
  }
  // It ticks only while something that moves is on screen: the fleet, and at night the
  // stars. Scrolled past them, a tick would redraw the whole window to show nothing new.
  val fleetReach = statusTop + SKY_FLEET_REACH
  val reach = with(density) { (if (dark) maxOf(fleetReach, SKY_STARS_REACH) else fleetReach).toPx() }
  val inView by remember(reach) { derivedStateOf { scrolled() < reach } }
  val alive = moving && inView
  LaunchedEffect(alive) {
    if (!alive || coroutineContext[MotionDurationScale]?.scaleFactor == 0f || skyHeldStill(context)) {
      return@LaunchedEffect
    }
    val origin = withInfiniteAnimationFrameNanos { it } - (time * 1e9f).toLong()
    while (true) withInfiniteAnimationFrameNanos { time = (it - origin) / 1e9f }
  }
  val shootingStar = remember { Animatable(0f) }
  val shootingFrom = remember { Offset(Random.nextFloat() * 0.4f + 0.05f, Random.nextFloat() * 100f + 20f) }
  LaunchedEffect(dark, alive) {
    // First, so a flight this effect's last run was cancelled in doesn't stay drawn.
    shootingStar.snapTo(0f)
    if (!dark || !alive || shootingStarShown) return@LaunchedEffect
    delay(Random.nextLong(SHOOTING_STAR_AFTER_MS.first, SHOOTING_STAR_AFTER_MS.last))
    shootingStarShown = true
    shootingStar.animateTo(1f, tween(SHOOTING_STAR_MS, easing = LinearEasing))
  }
  // A tap swings a balloon (degrees) and bounces it (px); a balloon can also slip away
  // (0 tied, 1 gone off the top) and be replaced by one inflating (scale).
  val swing = remember { List(SKY_FLEET.size) { Animatable(0f) } }
  val bounce = remember { List(SKY_FLEET.size) { Animatable(0f) } }
  val escape = remember { List(SKY_FLEET.size) { Animatable(0f) } }
  val inflate = remember { List(SKY_FLEET.size) { Animatable(1f) } }
  var widthPx by remember { mutableIntStateOf(0) }
  val haptics = LocalHapticFeedback.current
  val slipHaptics = remember { GameHaptics(context, touch = true) }
  LaunchedEffect(taps) {
    // The run of taps on one balloon; a tap on another starts a new one.
    var runBalloon = -1
    var runTaps = 0
    var lastTap = 0L
    taps.collect { at ->
      // A balloon's target is its whole outline, widened to a fingertip for the small ones;
      // where two overlap, the nearer middle wins.
      val (i, center) = with(density) {
        SKY_FLEET.mapIndexedNotNull { i, (width, end, y) ->
          val height = width / SKY_BALLOON_ASPECT
          val left = widthPx - (end + width).dp.toPx()
          val top = (fleetTop + y.dp).toPx() - scrolled()
          val padX = (maxOf(SKY_BALLOON_TARGET - width.dp, 0.dp) / 2).toPx()
          val padY = (maxOf(SKY_BALLOON_TARGET - height.dp, 0.dp) / 2).toPx()
          val target = Rect(left - padX, top - padY, left + width.dp.toPx() + padX, top + height.dp.toPx() + padY)
          if (target.contains(at)) i to target.center else null
        }.minByOrNull { (_, c) -> (c - at).getDistance() }
      } ?: return@collect
      // Gone off the top: nothing there to tap until its replacement starts to inflate.
      if (escape[i].isRunning || escape[i].value > 0f) return@collect
      haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
      // Pushed from the left it swings right, about its knot.
      val push = if (at.x < center.x) 1f else -1f
      launch { swing[i].animateTo(0f, spring(dampingRatio = 0.25f, stiffness = Spring.StiffnessLow), push * 140f) }
      launch {
        bounce[i].animateTo(0f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow), with(density) { -60.dp.toPx() })
      }
      val now = System.currentTimeMillis()
      runTaps = if (i == runBalloon && now - lastTap < TAP_RUN_GAP_MS) runTaps + 1 else 1
      runBalloon = i
      lastTap = now
      if (runTaps < TAPS_TO_SLIP) return@collect
      runTaps = 0
      launch {
        slipHaptics.play(GameHaptics.parseComposition(SLIP_HAPTIC))
        escape[i].animateTo(1f, tween(SLIP_RISE_MS, easing = SLIP_EASING))
        delay(SLIP_PAUSE_MS)
        inflate[i].snapTo(0f)
        escape[i].snapTo(0f)
        inflate[i].animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessLow))
      }
    }
  }
  // Moved in the draw phase (graphicsLayer reads the offset there), so scrolling never
  // recomposes it.
  Box(
    Modifier
      .fillMaxSize()
      .onSizeChanged { widthPx = it.width }
      .graphicsLayer { translationY = -scrolled() },
  ) {
    Canvas(Modifier.fillMaxSize()) {
      val paperAt = SKY_PAPER_DP.dp.toPx()
      // Past the top of the screen, as far as a pull can reach.
      val above = SKY_ABOVE.toPx()
      drawRect(if (dark) SkyNight[0] else SkyLight[0], Offset(0f, -above), Size(size.width, above))
      drawRect(
        if (dark) {
          Brush.verticalGradient(
            0f to SkyNight[0], SKY_NIGHT_MID_DP / SKY_PAPER_DP to SkyNight[1],
            SKY_NIGHT_HORIZON_DP / SKY_PAPER_DP to SkyNight[2], 1f to scheme.background, endY = paperAt,
          )
        } else {
          Brush.verticalGradient(
            0f to SkyLight[0], SKY_HORIZON_DP / SKY_PAPER_DP to SkyLight[1], 1f to scheme.background, endY = paperAt,
          )
        },
      )
      if (!dark) {
        for (cloud in SKY_CLOUDS) {
          // A puff: a rounded bar with three circles rising from it, on a 200×90 grid.
          val s = cloud.width.dp.toPx() / 200f
          val left = if (cloud.fromRight) size.width + cloud.x.dp.toPx() - cloud.width.dp.toPx() else cloud.x.dp.toPx()
          val top = cloud.y.dp.toPx()
          drawRoundRect(Color.White, Offset(left + 16 * s, top + 52 * s), Size(168 * s, 34 * s), CornerRadius(17 * s))
          drawCircle(Color.White, 30 * s, Offset(left + 62 * s, top + 54 * s))
          drawCircle(Color.White, 38 * s, Offset(left + 106 * s, top + 44 * s))
          drawCircle(Color.White, 24 * s, Offset(left + 150 * s, top + 58 * s))
        }
      }
    }
    if (dark) {
      // On a layer of their own: the twinkle redraws them every tick, and the sky under
      // them needn't be.
      Canvas(Modifier.fillMaxWidth().height(SKY_STARS_REACH).graphicsLayer()) {
        SKY_STARS.forEachIndexed { i, (x, y, r) ->
          // Every third star twinkles, each on its own slow beat.
          val alpha = if (i % 3 == 0) 0.45f + 0.3f * sin(time * TWO_PI / (2.4f + i % 4 * 0.6f) + i) else 0.75f
          drawCircle(scheme.onSurface.copy(alpha = alpha), r.dp.toPx(), Offset(x * size.width, y.dp.toPx()))
        }
        val p = shootingStar.value
        if (p > 0f && p < 1f) {
          // A streak falling right at 25°: its tail grows as it goes, and it flares and fades.
          val dir = Offset(cos(SHOOTING_STAR_ANGLE), sin(SHOOTING_STAR_ANGLE))
          val head = Offset(shootingFrom.x * size.width, shootingFrom.y.dp.toPx()) + dir * (p * 260.dp.toPx())
          val tail = head - dir * (minOf(1f, p * 3) * 90.dp.toPx())
          drawLine(
            Brush.linearGradient(listOf(Color.Transparent, scheme.onSurface.copy(alpha = sin(p * PI.toFloat()))), tail, head),
            tail,
            head,
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }
      }
    }
    val fleet = listOf(
      if (dark) FleetSunsetNight else FleetSunset,
      FleetSea,
      FleetGold,
      if (dark) FleetDuskNight else FleetDusk,
    )
    SKY_FLEET.forEachIndexed { i, (width, end, top) ->
      val brush = Brush.verticalGradient(fleet[i])
      val period = SKY_FLEET_BOB_S[i]
      Image(
        painterResource(R.drawable.sky_balloon),
        contentDescription = null,
        modifier = Modifier
          .align(Alignment.TopEnd)
          .padding(top = statusTop + top.dp, end = end.dp)
          .width(width.dp)
          .aspectRatio(SKY_BALLOON_ASPECT)
          // On a layer of its own, so its ticks redraw only it.
          .graphicsLayer()
          // Moved while drawing, not by moving its layer: Compose counts a moved layer as a
          // layout change, and re-checks the whole screen for content capture after each.
          .drawWithContent {
            // The smaller, further balloons bob less. All of it pivots on the knot.
            val knot = Offset(size.width / 2, size.height)
            var dy = sin(time * TWO_PI / period + i * 1.7f) * (width * SKY_FLEET_BOB).dp.toPx() + bounce[i].value
            // Slipping away: rising, swaying as it goes, far past the top of the screen.
            dy -= escape[i].value * (statusTop + top.dp + (width / SKY_BALLOON_ASPECT).dp + SLIP_BEYOND).toPx()
            val dx = sin(escape[i].value * 3 * PI.toFloat()) * (width * 0.2f).dp.toPx()
            withTransform({
              translate(dx, dy)
              rotate(3f * sin(time * TWO_PI / (period * 1.4f) + i) + swing[i].value, knot)
              scale(inflate[i].value, inflate[i].value, knot)
            }) {
              this@drawWithContent.drawContent()
            }
          }
          // The silhouette becomes a mask for the balloon's gradient.
          .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
          .drawWithContent {
            drawContent()
            drawRect(brush, blendMode = BlendMode.SrcIn)
          },
      )
    }
    HiddenSky(
      dark,
      craft = if (dark) NIGHT_CRAFT else DAY_CRAFT,
      flight = { craftFlown + (hiddenSkyAt?.let { time - it } ?: 0f) },
      width = { widthPx },
      lift = statusTop + HIDDEN_SKY_LIFT,
    )
  }
}

// Above the top of the screen, for a pull-down to find: a craft towing a banner just out
// of sight, flying right a little further with each pull, and above it, for a firmer
// pull, the sun by day or a crescent moon among a few more stars by night. Both start at
// the left: the chips a pull draws them past sit at the right, and the name chip grows
// with the name. Laid out from its own top, HIDDEN_SKY_ABOVE over the top of the screen
// and [lift] further. iOS: MainScreen.swift's HiddenSky.
@Composable
private fun HiddenSky(dark: Boolean, craft: SkyCraft, flight: () -> Float, width: () -> Int, lift: Dp) {
  val onSurface = MaterialTheme.colorScheme.onSurface
  Box(
    Modifier
      .fillMaxWidth()
      .height(HIDDEN_SKY_ABOVE - HIDDEN_SKY_BELOW)
      .offset(y = -HIDDEN_SKY_ABOVE - lift),
  ) {
    Canvas(Modifier.fillMaxSize()) {
      if (dark) {
        for ((x, y, r) in HIDDEN_SKY_STARS) drawCircle(onSurface.copy(alpha = 0.75f), r.dp.toPx(), Offset(x * size.width, y.dp.toPx()))
      }
      val orb = Offset(size.width * 0.13f, HIDDEN_SKY_ORB.toPx())
      if (dark) {
        // The moon: a crescent cut from a full disc.
        val r = 19.dp.toPx()
        val moon = Path.combine(
          PathOperation.Difference,
          Path().apply { addOval(Rect(orb, r)) },
          Path().apply { addOval(Rect(orb + Offset(12.dp.toPx(), -9.dp.toPx()), r)) },
        )
        drawPath(moon, onSurface)
      } else {
        drawCircle(FleetGold[1].copy(alpha = 0.25f), 33.dp.toPx(), orb)
        val r = 22.dp.toPx()
        drawCircle(Brush.verticalGradient(FleetGold.reversed(), startY = orb.y - r, endY = orb.y + r), r, orb)
      }
    }
    TowedBanner(
      craft,
      flight,
      // Moved while drawing, as the fleet is: a moved layer would count as a layout change.
      Modifier.graphicsLayer().drawWithContent {
        val t = flight()
        val room = CRAFT_ROOM.toPx()
        val flown = (CRAFT_START.toPx() + room + craft.speed.dp.toPx() * t) % (width() + room)
        translate(flown - room, (CRAFT_TOP + craft.bob(t).dp).toPx()) { this@drawWithContent.drawContent() }
      },
    )
  }
}

// The hidden sky's reach above the top of the screen, and its bottom's: a pull past that
// starts to show it. It sits higher by the status bar and the lift: iOS's bars soften the
// top of the screen, so a pull there must bring it further before it shows; Android's
// clear bars show it at once, so here it waits further up.
private val HIDDEN_SKY_ABOVE = 200.dp
private val HIDDEN_SKY_BELOW = 10.dp
private val HIDDEN_SKY_LIFT = 24.dp
// From the hidden sky's top: the craft's top edge, 26dp above its bottom, and the sun or
// moon's middle, 70 above it.
private val CRAFT_TOP = 164.dp
private val HIDDEN_SKY_ORB = 120.dp
// Where the first pull finds the craft; it flies right from there, wrapping round once it
// has left on the right, with room past the edge for any craft and its banner.
private val CRAFT_START = 18.dp
private val CRAFT_ROOM = 240.dp
// x as a fraction of the width, y and radius in dp from the hidden sky's top.
private val HIDDEN_SKY_STARS = listOf(
  Triple(0.08f, 40f, 1f), Triple(0.42f, 22f, 1.2f), Triple(0.55f, 90f, 0.9f),
  Triple(0.86f, 46f, 1.1f), Triple(0.94f, 120f, 0.8f), Triple(0.3f, 112f, 1f),
)
// Once a launch: which of each sky's craft tows the banner.
private val DAY_CRAFT = SkyCraft.entries.filter { !it.night }.random()
private val NIGHT_CRAFT = SkyCraft.entries.filter { it.night }.random()

// How far the sky reaches past the top of the screen, for a pull to show.
private val SKY_ABOVE = 1000.dp
// The sky's stops, in dp from the top of the screen: the horizon (peach), the night's
// halfway colour and its rose horizon, and where either sky has become the paper.
private const val SKY_HORIZON_DP = 220f
private const val SKY_NIGHT_MID_DP = 150f
private const val SKY_NIGHT_HORIZON_DP = 330f
private const val SKY_PAPER_DP = 520f
// x as a fraction of the width, y in dp from the top of the screen, radius dp.
private val SKY_STARS = listOf(
  Triple(0.08f, 40f, 1.2f), Triple(0.31f, 90f, 1f), Triple(0.51f, 30f, 1.3f), Triple(0.77f, 70f, 1f),
  Triple(0.92f, 150f, 1.2f), Triple(0.18f, 190f, 1f), Triple(0.64f, 210f, 1.1f), Triple(0.85f, 300f, 1f),
  Triple(0.10f, 330f, 1.2f), Triple(0.46f, 390f, 1f), Triple(0.15f, 20f, 0.8f), Triple(0.41f, 60f, 1.2f),
  Triple(0.62f, 120f, 0.9f), Triple(0.87f, 30f, 1f), Triple(0.05f, 110f, 1.3f), Triple(0.28f, 150f, 0.8f),
  Triple(0.74f, 160f, 1.1f), Triple(0.95f, 210f, 0.9f), Triple(0.38f, 230f, 1f), Triple(0.21f, 260f, 1.2f),
  Triple(0.56f, 280f, 0.8f), Triple(0.77f, 250f, 1.3f), Triple(0.08f, 370f, 0.9f), Triple(0.33f, 340f, 1.1f),
  Triple(0.67f, 350f, 0.8f), Triple(0.90f, 380f, 1.2f), Triple(0.49f, 410f, 0.9f), Triple(0.95f, 100f, 0.8f),
)
private val SKY_STARS_REACH = SKY_STARS.maxOf { (_, y, r) -> y + r }.dp
// Clouds: left dp (from the screen's right edge when fromRight), top dp from the top of
// the screen, width dp. One overflows the left edge, one drifts behind the fleet at the
// right — never behind the chips or over the status line below the title.
private class Cloud(val x: Float, val y: Float, val width: Float, val fromRight: Boolean)
private val SKY_CLOUDS = listOf(
  Cloud(-12f, 46f, 118f, fromRight = false), Cloud(-10f, 96f, 150f, fromRight = true), Cloud(118f, 24f, 54f, fromRight = false),
)
// The fleet in colour order (sunset, sea, gold, dusk): width dp, end margin dp, top dp
// below the status bar. The sunset is the biggest; the rest fly smaller and further off.
private val SKY_FLEET = listOf(
  Triple(40f, 48f, 62f), Triple(24f, 104f, 94f), Triple(15f, 20f, 56f), Triple(17f, 5f, 92f),
)
private const val SKY_BALLOON_ASPECT = 58f / 82.43f // res/drawable/sky_balloon.xml's viewport
// How far a balloon bobs either way, as a share of its width.
private const val SKY_FLEET_BOB = 0.06f
// How far below the status bar the fleet reaches at the bottom of its bob.
private val SKY_FLEET_REACH = SKY_FLEET.maxOf { (width, _, top) -> top + width / SKY_BALLOON_ASPECT + width * SKY_FLEET_BOB }.dp
// Each balloon's bob, in seconds per cycle — no two alike, so the fleet never moves as one.
private val SKY_FLEET_BOB_S = listOf(6.2f, 5.1f, 7.3f, 5.7f)
// The smallest target a balloon gets: the small ones are far narrower than a finger.
private val SKY_BALLOON_TARGET = 48.dp
private const val TAPS_TO_SLIP = 5
// A slipped balloon's rise: slow off the knot and quickening, and as far past the top of
// the screen as iOS's sky reaches, where a pull-down can show it going. The same pace as
// iOS's slipRise / slipCurve.
private const val SLIP_RISE_MS = 5000
// The moment it's gone before a new one inflates; taps on it count again from then (iOS:
// slipAway − slipRise).
private const val SLIP_PAUSE_MS = 300L
private val SLIP_EASING = CubicBezierEasing(0.55f, 0f, 1f, 1f)
private val SLIP_BEYOND = 800.dp
private const val TAP_RUN_GAP_MS = 1500L
private const val TWO_PI = 2 * PI.toFloat()
private const val SHOOTING_STAR_ANGLE = 25 * PI.toFloat() / 180
private const val SHOOTING_STAR_MS = 900
// Late enough that a quick visit never sees it, early enough that a lingering one might.
private val SHOOTING_STAR_AFTER_MS = 10_000L..40_000L
// Once a launch: a second visit to the night sky doesn't get another.
private var shootingStarShown = false
// A weak phone, or one saving power, keeps the bob and twinkle still; read when the sky
// starts moving.
private fun skyHeldStill(context: Context): Boolean =
  context.getSystemService(PowerManager::class.java).isPowerSaveMode ||
    context.getSystemService(ActivityManager::class.java).isLowRamDevice

// A balloon slipping its string swells slowly, in CONTRACT.md §12's notation.
private const val SLIP_HAPTIC = "slow_rise,0.5,0"

// The frosted panel under the dock: the list, drawn again from its layer and blurred, under
// a veil of the paper (blur alone keeps the posters saturated and reads as out-of-focus
// content, not a frosted surface). The blur is full strength right to the panel's edge, so
// there is no sharp-to-blurred crossfade to show as a double image. Below API 31 (no render
// effects) the panel is plain paper.
@Composable
private fun DockPanel(list: GraphicsLayer?, scrolled: () -> Float, modifier: Modifier) {
  val background = MaterialTheme.colorScheme.background
  val panel = modifier.fillMaxWidth()
  if (list == null) {
    Box(panel.background(background))
    return
  }
  val blur = rememberGraphicsLayer()
  Box(
    panel.drawWithCache {
      val radius = DOCK_PANEL_BLUR.toPx()
      val reach = 2 * radius
      val small = IntSize(
        ceil(size.width * DOCK_PANEL_SCALE).toInt(),
        ceil((size.height + reach) * DOCK_PANEL_SCALE).toInt(),
      )
      val smallRadius = radius * DOCK_PANEL_SCALE
      blur.renderEffect = BlurEffect(smallRadius, smallRadius, TileMode.Clamp)
      onDrawBehind {
        scrolled() // refresh the sampled list when it scrolls or springs back
        // Include the list above the panel so the blur samples real pixels at its top edge.
        val above = list.size.height - size.height - reach
        blur.record(small) {
          scale(DOCK_PANEL_SCALE, pivot = Offset.Zero) { translate(top = -above) { drawLayer(list) } }
        }
        clipRect {
          translate(top = -reach) { scale(1 / DOCK_PANEL_SCALE, pivot = Offset.Zero) { drawLayer(blur) } }
        }
        drawRect(background.copy(alpha = 0.5f))
      }
    },
  )
}

// How far the panel reaches above the buttons.
private val DOCK_PANEL_ABOVE = 8.dp

// The dock's buttons on a wide screen, margins aside: about a phone's width.
private val WIDE_DOCK_WIDTH = 520.dp
// One blur, not a progressive stack: every blur pass runs on each scroll frame.
private val DOCK_PANEL_BLUR = 8.dp
private const val DOCK_PANEL_SCALE = 0.5f

// ---------------------------------------------------------------------------
// Previews
//
// The home screen's room-card states in one strip, fed by CardSamples so the ones that
// otherwise need a live room — an Android TV display, a game with no manifest icon, a
// name long enough to truncate — are reachable while editing. The cards are theme
// chrome, so the light/dark pair is checking that they adapt rather than sitting as a
// slab. Mirrored by iOS `MainScreen.swift`; a card change wants both.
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
