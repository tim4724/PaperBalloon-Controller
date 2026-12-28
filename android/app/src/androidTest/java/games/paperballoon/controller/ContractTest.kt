package games.paperballoon.controller

import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewCompat
import java.net.InetAddress
import java.net.ServerSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The launcher's half of CONTRACT.md, end to end, through the contract test controller
 * ([CONTRACT_PAGE]). Each test opens the page in the game host and presses the page's own
 * buttons, so every call crosses the real bridge, then asserts both ends: the page's
 * readouts and what the launcher did with its UI and window. Only the page needs network,
 * like StoreScreenshotTest's in-game step: a paperballoon.games subdomain loads verbatim
 * (JoinResolver), so no room, relay or display is involved.
 *
 * §8's local-network wait needs the permission ungranted, so it has its own class,
 * LocalNetworkGateTest.
 *
 * §4–5 assert whichever path the device's WebView takes ([legacyWebView]); CI's emulator
 * takes the legacy one (store-screenshots-android.yml).
 */
@RunWith(AndroidJUnit4::class)
class ContractTest {

  @get:Rule val compose = createEmptyComposeRule()
  @get:Rule val settings = TestDeviceSettings()

  private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

  private fun str(id: Int): String = context.getString(id)

  @Before fun seed() {
    settings.prepare()
    seedDevice()
  }

  /** Older than Chromium 136, which can't report system bars to the page (§5). */
  private fun legacyWebView() =
    (WebViewCompat.getCurrentWebViewPackage(context)?.versionName?.substringBefore('.')?.toIntOrNull() ?: 0) < 136

  /** §1–2: the page reads the launcher's name, and a rename in the launcher's sheet reaches it. */
  @Test fun renameGoesThroughTheLauncherSheet() = inGame {
    awaitText("#name", "\"$PLAYER_NAME\"")
    click("#rename")
    awaitNameSheet()
    compose.onNode(hasSetTextAction()).apply {
      performTextClearance()
      performTextInput(NEW_NAME)
      // The keyboard's Done saves too: the rising keyboard still moves the sheet, and a tap
      // on Save can miss.
      performImeAction()
    }
    awaitText("#name", "\"$NEW_NAME\"")
  }

  /** §2: back dismisses the sheet (editName resolves null) and never reaches the page,
   *  whose `leave` mode would otherwise close the game. */
  @Test fun dismissedSheetResolvesNull() = inGame {
    click("#rename")
    awaitNameSheet()
    // Aimed at the sheet's own dialog window: its text field can be in the tree before
    // that window has focus, and an untargeted pressBack then picks the activity's
    // window and waits for focus it never gets.
    Espresso.onView(isRoot()).inRoot(isDialog()).perform(ViewActions.pressBack())
    awaitLog("editName → null")
    assertTrue("left the game", hosting())
  }

  /** §3 */
  @Test fun leaveGoesHome() = inGame {
    click("#leave")
    awaitHome()
  }

  /** §3: the first exit wins, here gameEnded, so home shows its message. */
  @Test fun gameEndedBeatsALaterLeave() = inGame {
    click("#endfirst")
    awaitHome()
    compose.onNodeWithText(str(R.string.game_end_room_full)).assertIsDisplayed()
  }

  /** §4: the status-bar icons follow the page's color-scheme meta, live: light icons (a
   *  dark bar) over a dark page. Under a legacy WebView the bar sits on the launcher's own
   *  surface instead (§5), so it follows the system mode. */
  @Test fun colorSchemeSetsStatusBarIcons() = inGame {
    val systemLight =
      (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_YES
    fun awaitBar(pageLight: Boolean) = awaitLightStatusBar(if (legacyWebView()) systemLight else pageLight)
    awaitBar(false) // the page opens dark
    theme("light")
    awaitBar(true)
    theme("dark")
    awaitBar(false)
    theme("bare") // no meta reads as light
    awaitBar(true)
  }

  /** §5: the page covers the whole screen and env(safe-area-inset-top) is the status bar.
   *  A legacy WebView can't report the bars, so the page is kept below them and reads 0. */
  @Test fun pageCoversTheScreenWithRealInsets() = inGame {
    if (legacyWebView()) {
      awaitText("#env", "0px / 0px / 0px / 0px")
      assertTrue("page under the status bar", webViewTop() > 0)
    } else {
      compose.waitUntil(TIMEOUT) { (text("#env")?.substringBefore("px")?.toFloatOrNull() ?: 0f) > 0f }
      assertEquals("page below the screen's top", 0, webViewTop())
    }
  }

  /** §9: every page load starts at `leave`. */
  @Test fun backLeavesByDefault() = inGame {
    Espresso.pressBackUnconditionally()
    awaitHome()
  }

  /** §9: in `page` mode a back asks the page, and only a literal true keeps the player. */
  @Test fun backInPageModeAsksThePage() = inGame {
    click("[data-mode=page]")
    click("[data-back=consume]")
    Espresso.pressBackUnconditionally()
    awaitText("#backs", "1")
    compose.waitForIdle()
    assertTrue("left the game", hosting())
    click("[data-back=decline]")
    Espresso.pressBackUnconditionally()
    awaitHome()
  }

  /** §9 */
  @Test fun backOffDoesNothing() = inGame {
    click("[data-mode=off]")
    Espresso.pressBackUnconditionally()
    compose.waitForIdle()
    assertTrue("left the game", hosting())
  }

  /** §9: `off` hands the screen edges to the page — the whole of it, and again at its new
   *  size after a turn. */
  @Test fun backOffKeepsTheEdgesAcrossATurn() = inGame {
    assumeTrue("gesture exclusion needs API 29", Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
    click("[data-mode=off]")
    awaitEdgesExcluded(landscape = false)
    click("[data-orient=landscape]")
    awaitOrientation(Configuration.ORIENTATION_LANDSCAPE)
    awaitEdgesExcluded(landscape = true)
    click("[data-mode=leave]")
    compose.waitUntil(TIMEOUT) { exclusionRects().isEmpty() }
  }

  /** The navigation allow-list: a page can't take the top frame to another site. A scripted
   *  navigation has no player gesture behind it, so it doesn't open the browser either. */
  @Test fun offListNavigationIsRefused() = inGame {
    js("location.href = 'https://example.com/'")
    // Refusal has no event to wait for: watch for as long as a load would take to start.
    repeat(10) {
      Thread.sleep(150)
      assertEquals("test.paperballoon.games", js("location.host"))
    }
    assertTrue("left the game", hosting())
  }

  /** §10: only the literal 'landscape' turns; anything else is portrait again. */
  @Test fun setOrientationTurnsAndResets() = inGame {
    click("[data-orient=landscape]")
    awaitOrientation(Configuration.ORIENTATION_LANDSCAPE)
    awaitText("#orient", "landscape")
    compose.waitUntil(TIMEOUT) { !statusBarVisible() }
    click("[data-orient=nonsense]")
    awaitOrientation(Configuration.ORIENTATION_PORTRAIT)
    awaitText("#orient", "portrait")
    compose.waitUntil(TIMEOUT) { statusBarVisible() }
  }

  /** §10: Android 16+ ignores the request on a large screen; the status bar then stays. */
  @Test fun ignoredLandscapeRequestKeepsTheStatusBar() {
    assumeTrue("older versions always turn", Build.VERSION.SDK_INT >= 36)
    val override = shell("wm density").substringAfter("Override density: ", "reset").trim()
    val widthPx = context.resources.displayMetrics.run { minOf(widthPixels, heightPixels) }
    shell("wm density ${widthPx * 160 / 720}") // 720 dp wide
    try {
      inGame {
        click("[data-orient=landscape]")
        // Nothing marks a bar that stays: watch for as long as hiding it would take.
        repeat(10) {
          Thread.sleep(150)
          compose.waitForIdle()
          assertTrue("status bar hidden", statusBarVisible())
        }
        awaitOrientation(Configuration.ORIENTATION_PORTRAIT)
      }
    } finally {
      shell("wm density $override")
    }
  }

  /** An image that never arrives doesn't hold the join cover over a page that has drawn. */
  @Test fun stalledImageDoesNotHoldTheCover() {
    // Connects, as the kernel accepts for it, and never answers.
    ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { silent ->
      val html = "<title>Drawn</title><h1>Drawn</h1><img src='http://127.0.0.1:${silent.localPort}/x.png'>"
      LoopbackPage("/PBTEST", html).use { page -> compose.inGamePage(page.url) {} }
    }
  }

  private fun inGame(body: Page.() -> Unit) = compose.inContractPage { Page(it).body() }

  private inner class Page(private val scenario: ActivityScenario<MainActivity>) {

    fun js(script: String): Any? = scenario.evalJs(script)

    fun text(selector: String) = js("document.querySelector('$selector')?.textContent ?? null") as? String

    fun click(selector: String) {
      js("document.querySelector('$selector').click()")
    }

    fun theme(label: String) {
      js("[...document.querySelectorAll('#themes button')].find((b) => b.textContent === '$label').click()")
    }

    fun hosting() = withActivity { it.window.decorView.findWebView() != null }

    fun awaitText(selector: String, expected: String) =
      compose.waitUntil(TIMEOUT) { text(selector) == expected }

    fun awaitLog(line: String) = compose.waitUntil(TIMEOUT) { text("#log")?.contains(line) == true }

    fun awaitNameSheet() =
      compose.waitUntil(TIMEOUT) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }

    fun awaitHome() = compose.waitUntil(TIMEOUT) {
      !hosting() && compose.onAllNodesWithText(str(R.string.games_title)).fetchSemanticsNodes().isNotEmpty()
    }

    /** A light status bar is one with dark icons. */
    fun awaitLightStatusBar(light: Boolean) = compose.waitUntil(TIMEOUT) {
      withActivity { WindowCompat.getInsetsController(it.window, it.window.decorView).isAppearanceLightStatusBars } == light
    }

    fun webViewTop() = withActivity { activity ->
      IntArray(2).also { activity.window.decorView.findWebView()!!.getLocationOnScreen(it) }[1]
    }

    fun exclusionRects() = withActivity { it.window.decorView.findWebView()!!.systemGestureExclusionRects }

    /** One rect over the whole WebView, at the size it has in that orientation. */
    fun awaitEdgesExcluded(landscape: Boolean) = compose.waitUntil(TIMEOUT) {
      withActivity { activity ->
        val webView = activity.window.decorView.findWebView()!!
        (webView.width > webView.height) == landscape &&
          webView.systemGestureExclusionRects == listOf(Rect(0, 0, webView.width, webView.height))
      }
    }

    fun awaitOrientation(orientation: Int) =
      compose.waitUntil(TIMEOUT) { withActivity { it.resources.configuration.orientation } == orientation }

    fun statusBarVisible() = withActivity {
      ViewCompat.getRootWindowInsets(it.window.decorView)!!.isVisible(WindowInsetsCompat.Type.statusBars())
    }

    private fun <T> withActivity(block: (MainActivity) -> T): T {
      var result: Result<T>? = null
      scenario.onActivity { result = runCatching { block(it) } }
      return result!!.getOrThrow()
    }
  }

  private companion object {
    const val NEW_NAME = "Sam"
    const val TIMEOUT = 15_000L
  }
}
