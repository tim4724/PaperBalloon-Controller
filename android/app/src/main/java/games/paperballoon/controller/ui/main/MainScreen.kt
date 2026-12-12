package games.paperballoon.controller.ui.main

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import games.paperballoon.controller.R
import games.paperballoon.controller.data.Game
import games.paperballoon.controller.data.JoinOutcome
import games.paperballoon.controller.data.ManifestStore
import games.paperballoon.controller.data.NearbyAdvert
import games.paperballoon.controller.data.Profile
import games.paperballoon.controller.data.ProfileStore
import games.paperballoon.controller.data.ROOM_POLL_MS
import games.paperballoon.controller.data.clearLocalNetworkAsked
import games.paperballoon.controller.data.homeRooms
import games.paperballoon.controller.data.lanAvailable
import games.paperballoon.controller.data.localNetworkPermanentlyDenied
import games.paperballoon.controller.data.localNetworkPermissionGranted
import games.paperballoon.controller.data.markLocalNetworkAsked
import games.paperballoon.controller.data.nearbyAdverts
import games.paperballoon.controller.data.nearbyOptedIn
import games.paperballoon.controller.data.setNearbyOptedIn
import games.paperballoon.controller.theme.frosted
import games.paperballoon.controller.ui.components.BarIcons
import games.paperballoon.controller.ui.components.JoinButtons
import games.paperballoon.controller.ui.components.JoiningCover
import games.paperballoon.controller.ui.components.PlayerChip
import games.paperballoon.controller.ui.components.findActivity
import games.paperballoon.controller.ui.components.stableScreenInsets
import kotlin.math.ceil
import kotlin.math.roundToInt
import games.paperballoon.controller.data.resolveJoin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
  modifier: Modifier = Modifier,
  deepLink: String? = null,
  consumeDeepLink: (String) -> Boolean = { true },
  onJoin: (JoinOutcome.Success) -> Boolean = { false },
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
  // Every input supersedes the previous join, including a code submitted from the sheet.
  var joinJob by remember { mutableStateOf<Job?>(null) }
  // A join being resolved outside the code sheet (which shows its own progress): the
  // directory probe a scan or App Link takes can cost a round trip.
  var joining by remember { mutableStateOf(false) }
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
  val poll = remember { HomeRoomPoll() }
  LaunchedEffect(lifecycleOwner) {
    lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
      try {
        launch { snapshotFlow { adverts }.collect { poll.update(it, this) } }
        while (true) {
          delay(ROOM_POLL_MS)
          poll.update(adverts, this)
        }
      } finally {
        poll.stop()
      }
    }
  }
  val rejoin = poll.rejoin
  val home by remember(poll, games) { derivedStateOf { homeRooms(poll.rooms(games), poll.rejoin) } }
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

  // Navigation remembers the room when it accepts the join. Closing the scanner
  // here brings the player back to home when they leave the game.
  fun launchJoin(target: JoinOutcome.Success) {
    joinJob?.cancel()
    joining = false
    if (onJoin(target)) {
      haptics.performHapticFeedback(HapticFeedbackType.Confirm)
      showScanner = false
    }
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

  // Typed codes, scans, App Links and rejoin taps carry raw input. Nearby cards
  // already have the relay's answer and pass their target straight to launchJoin.
  fun resolveAndJoin(raw: String, fromCodeSheet: Boolean = false) {
    joinJob?.cancel()
    joining = !fromCodeSheet
    codeLoading = fromCodeSheet
    codeError = null
    if (!fromCodeSheet) showCodeEntry = false
    joinJob = scope.launch {
      val outcome = resolveJoin(raw, games)
      ensureActive()
      joining = false
      codeLoading = false
      when (outcome) {
        is JoinOutcome.Success -> {
          showCodeEntry = false
          launchJoin(outcome)
        }
        is JoinOutcome.Failure -> if (fromCodeSheet) {
          haptics.performHapticFeedback(HapticFeedbackType.Reject)
          codeError = resources.getString(outcome.messageRes)
        } else {
          fail(outcome.messageRes)
        }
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
    if (deepLink != null && consumeDeepLink(deepLink)) resolveAndJoin(deepLink)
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
      val slowList = rememberSlowList(scroll, band)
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
          val nearbyState = when {
            discoveryLocked -> NearbyStatus.Denied
            !canDiscover -> NearbyStatus.Ask
            !hasLan -> NearbyStatus.NoWifi
            searchSettled -> NearbyStatus.None
            else -> NearbyStatus.Searching
          }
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
          HomeRoomSection(
            home, rejoin, nearbyState, wide, onAsk, onOpenSettings,
            gameEndBanner = gameEndBanner,
            onDismissGameEndBanner = onDismissGameEndBanner,
            onRejoin = { resolveAndJoin(it.joinUrl) },
            onJoin = ::launchJoin,
          )
          GameCatalog(
            games, underBar, slowList, grid = wide,
            modifier = Modifier.padding(top = 20.dp),
            onOpen = { infoSheets += InfoSheet(it) },
          )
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
        if (codeLoading) joinJob?.cancel()
        codeLoading = false
      },
      onDismiss = {
        showCodeEntry = false
        codeError = null
      },
      onSubmit = { code -> resolveAndJoin(code, fromCodeSheet = true) },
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
