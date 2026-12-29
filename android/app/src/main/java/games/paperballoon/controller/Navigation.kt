package games.paperballoon.controller

import android.content.pm.ActivityInfo
import androidx.core.net.toUri
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import games.paperballoon.controller.data.ManifestStore
import games.paperballoon.controller.data.ProfileStore
import games.paperballoon.controller.data.RecentRoomStore
import games.paperballoon.controller.ui.about.AboutScreen
import games.paperballoon.controller.ui.about.LicensesScreen
import games.paperballoon.controller.ui.components.BarIcons
import games.paperballoon.controller.ui.components.findActivity
import games.paperballoon.controller.ui.components.openUrl
import games.paperballoon.controller.ui.components.themeBarIcons
import games.paperballoon.controller.ui.game.GameHostScreen
import games.paperballoon.controller.ui.legal.LegalLinks
import games.paperballoon.controller.ui.legal.WebDocScreen
import games.paperballoon.controller.ui.main.HomeRoomPoll
import games.paperballoon.controller.ui.main.MainScreen
import games.paperballoon.controller.ui.main.NameScreen
import java.util.UUID
import kotlinx.coroutines.delay

@Composable
fun MainNavigation(pendingDeepLink: () -> String?, onDeepLinkConsumed: () -> Unit) {
  val deepLink = pendingDeepLink()
  // The keys are java.io.Serializable so the saved-state bundle can restore the back stack
  // without a serialization library. Every field of a key must itself be Serializable, or
  // saving the state throws.
  val backStack = rememberSaveable(
    saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() }),
  ) { mutableStateListOf<NavKey>(Main) }
  // A second tap that lands while the first push is still animating in would stack the
  // same screen twice (iOS: AppRouter.push).
  fun push(key: NavKey) {
    if (backStack.lastOrNull() != key) backStack.add(key)
  }
  // Likewise a second tap on a closing screen's back button: it would pop the screen
  // that screen uncovered, or empty the stack.
  fun pop(key: NavKey) {
    if (backStack.lastOrNull() == key) backStack.removeLastOrNull()
  }
  val context = LocalContext.current
  // Config-aware resources for string lookups in callbacks (context.getString on
  // LocalContext.current is flagged by lint as not tracking config changes).
  val resources = LocalResources.current
  // The game-end notice is set on the GameHost→Main pop and read by MainScreen, which
  // shows it as a banner in the home rejoin slot (survives the pop because it lives
  // here, above the destroyed GameHost entry).
  var gameEndBanner by remember { mutableStateOf<String?>(null) }
  // Home's room cards, kept here for the same reason: they must survive the Main entry
  // being disposed under a game host (iOS: AppRouter).
  val homeRoomPoll = remember { HomeRoomPoll() }
  // Auto-dismiss lives HERE, not in the banner composable: pushing GameHost disposes
  // the Main entry (cancelling any view-scoped timer) without clearing the state, and
  // a banner from a session the player already moved past must not greet the next
  // pop-back. Mirrors iOS, where MessageCenter owns the timer above the nav stack.
  LaunchedEffect(gameEndBanner) {
    if (gameEndBanner != null) {
      delay(5_000)
      gameEndBanner = null
    }
  }

  // The ONE writer of the bar icon appearance. Screens report the pair they want (null:
  // the theme's own) and the top entry's wish is applied here, so a screen leaving
  // restores nothing — a restore on dispose lands at the end of the pop crossfade, over
  // whatever the screen underneath asked for at its start. Keyed on the whole
  // Configuration: every configuration change re-runs MainActivity.applyEdgeToEdge,
  // which resets the icons to the theme's; Compose updates LocalConfiguration from the
  // same callback, after the activity's own, so this re-asserts on top. A
  // DisposableEffect, not a LaunchedEffect: it runs inline while changes are applied,
  // so a new top entry's first frame already carries its icons.
  var mainBars by remember { mutableStateOf<BarIcons?>(null) }
  var gameBars by remember { mutableStateOf<BarIcons?>(null) }
  val top = backStack.lastOrNull()
  val bars = when (top) {
    is Main -> mainBars
    is GameHost -> gameBars
    else -> null
  } ?: themeBarIcons(context)
  val view = LocalView.current
  val config = LocalConfiguration.current
  DisposableEffect(bars, config) {
    context.findActivity()?.window?.let { window ->
      WindowCompat.getInsetsController(window, view).run {
        isAppearanceLightStatusBars = bars.lightStatus
        isAppearanceLightNavigationBars = bars.lightNav
      }
    }
    onDispose {}
  }

  // Likewise the ONE writer of the window's orientation (CONTRACT.md §10), and of the
  // system bars coming back once no game is on top (the top host hides them itself).
  // Only the top entry's landscape wish counts, for the reason above: a leaving host's
  // restore landed over the next game's turn. SENSOR_LANDSCAPE, not a fixed side: a
  // controller held either way round must land right side up. Portrait otherwise,
  // locked — a page that hasn't asked must not rotate by accident mid-match. The turn
  // doesn't recreate the activity (configChanges), so the WebView and its relay socket
  // survive it.
  var landscapeHost by remember { mutableStateOf<GameHost?>(null) }
  val inGame = top is GameHost
  val landscape = landscapeHost != null && landscapeHost == top
  DisposableEffect(landscape) {
    context.findActivity()?.requestedOrientation =
      if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    onDispose {}
  }
  DisposableEffect(inGame) {
    if (!inGame) {
      context.findActivity()?.window?.let { window ->
        WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
      }
    }
    onDispose {}
  }

  // Pull the served manifest once per launch. Here, above the screens: a join pushes
  // the game host and disposes Main, and ManifestStore doesn't retry a cancelled fetch.
  LaunchedEffect(Unit) { ManifestStore.shared.refresh(context) }

  // An external App Link routes through MainScreen (which owns the join).
  // Pop back to Main first so it's the active entry and can handle it.
  LaunchedEffect(deepLink) {
    if (deepLink != null) {
      val leftGame = backStack.any { it is GameHost }
      while (backStack.size > 1) backStack.removeLastOrNull()
      if (leftGame) homeRoomPoll.offerRejoin()
    }
  }

  NavDisplay(
    backStack = backStack,
    // Two system backs can land before NavDisplay recomposes and stops handling back at
    // the root, and an empty stack crashes it.
    onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
    // Nav3's default predictive-back spec scales the outgoing screen to 0.7 with no
    // fade, so an edge-swipe close looked different from a button/pop close (a plain
    // fade). Override it to the same crossfade so every back animates identically.
    predictivePopTransitionSpec = {
      ContentTransform(
        fadeIn(animationSpec = tween(700)),
        fadeOut(animationSpec = tween(700)),
      )
    },
    entryProvider = entryProvider {
      entry<Main> {
        MainScreen(
          deepLink = deepLink.takeIf { top == Main },
          consumeDeepLink = { link ->
            val current = link == pendingDeepLink()
            if (current) onDeepLinkConsumed()
            current
          },
          onJoin = { target ->
            val accepted = backStack.lastOrNull() == Main && pendingDeepLink() == null
            if (accepted) {
              RecentRoomStore.remember(target.game, target.joinUrl, target.roomCode)
              push(GameHost(target.joinUrl, target.game.name, target.game.icon, target.game.hosts, UUID.randomUUID().toString()))
            }
            accepted
          },
          // A scanned privacy/imprint QR opens the in-app doc viewer over Main,
          // rather than routing the URL through the join resolver.
          onOpenLegalDoc = { url -> push(WebDoc(url)) },
          onOpenAbout = { push(About) },
          gameEndBanner = gameEndBanner,
          onDismissGameEndBanner = { gameEndBanner = null },
          onBarIcons = { mainBars = it },
          poll = homeRoomPoll,
        )
      }
      entry<About> { key ->
        AboutScreen(
          onSendFeedback = { push(WebDoc(LegalLinks.contactUrl(resources.configuration.locales[0].language))) },
          onOpenPrivacy = { push(WebDoc(LegalLinks.PRIVACY_URL)) },
          onOpenImprint = { push(WebDoc(LegalLinks.IMPRINT_URL)) },
          onOpenLicenses = { push(Licenses) },
          // The marketing site is a full website, not a legal doc, so it opens in
          // the system browser rather than the in-app WebDocScreen viewer.
          onOpenWebsite = {
            val language = resources.configuration.locales[0].language
            context.openUrl(LegalLinks.websiteUrl(language).toUri())
          },
          onBack = { pop(key) },
        )
      }
      entry<Licenses> { key ->
        LicensesScreen(onBack = { pop(key) })
      }
      entry<WebDoc> { key ->
        // The title follows the URL (re-localizing with the device language). A link to a
        // legal doc opens it as its own entry so the back button returns here.
        WebDocScreen(
          url = key.url,
          title = stringResource(
            when {
              LegalLinks.isPrivacy(key.url) -> R.string.privacy_policy
              LegalLinks.isImprint(key.url) -> R.string.imprint
              else -> R.string.send_feedback
            },
          ),
          onOpenDoc = { push(WebDoc(it)) },
          onBack = { pop(key) },
        )
      }
      entry<GameHost> { key ->
        // Every join ends up here, however it began, so this is where a player without a
        // name is asked for one. The game loads after: it joins under the name at once.
        var named by remember { mutableStateOf(ProfileStore.picked(context) != null) }
        if (!named) {
          NameScreen(
            game = key.title,
            icon = key.icon,
            onPlay = {
              ProfileStore.save(context, it)
              named = true
            },
            onBack = { pop(key) },
          )
          return@entry
        }
        GameHostScreen(
          joinUrl = key.joinUrl,
          title = key.title,
          allowedHosts = key.allowedHosts,
          onBarIcons = { gameBars = it },
          onLandscape = { if (backStack.lastOrNull() == key) landscapeHost = if (it) key else null },
          onLeave = {
            pop(key)
            homeRoomPoll.offerRejoin()
          },
          // Back home like leave(), plus a banner in the rejoin slot — the player didn't
          // choose to leave, so silence would read as a crash. (A load failure isn't a
          // session end: the host shows a retry overlay in place, not a pop.)
          onGameEnd = { reason ->
            pop(key)
            // A full room can still remember this player's slot. Clear the launcher
            // card but let the controller keep its clientId for a later join (§6).
            // Replacement keeps the card. Other ends suppress stale cards immediately.
            when (reason) {
              "game_full" -> RecentRoomStore.clear()
              "replaced" -> {}
              else -> RecentRoomStore.end()
            }
            homeRoomPoll.offerRejoin()
            gameEndBanner = resources.getString(gameEndMessage(reason))
          },
        )
      }
    },
  )
}

// Player-facing copy for the contract's session-end reasons. The string comes from
// web content (untrusted), so anything unrecognized falls back to the generic line.
internal fun gameEndMessage(reason: String?): Int = when (reason) {
  "room_not_found" -> R.string.game_end_room_not_found
  "room_lost" -> R.string.game_end_room_lost
  "game_full" -> R.string.game_end_room_full
  "replaced" -> R.string.game_end_replaced
  else -> R.string.game_end_generic
}
