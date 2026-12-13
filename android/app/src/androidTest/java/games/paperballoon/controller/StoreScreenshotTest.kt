package games.paperballoon.controller

import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import games.paperballoon.controller.data.GamesManifest
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Smoke test + store-screenshot capture in one pass, run once per theme (light/dark):
 * walks home → game info sheet → profile sheet → manual code entry → About, asserting
 * each screen's key content (manifest load, live/soon status, name gating, version
 * label), then deep-links into the HexStacker controller's `?scenario=playing` preview
 * (the game's own gallery harness, shipped in its production bundle — renders the
 * in-game touchpad with a stubbed connection, no live room needed). One full-device
 * PNG per stop goes to shared storage (`Pictures/paperballoon-screenshots`, via
 * MediaStore so no storage permission is needed).
 *
 * Shared storage outlives the automatic post-test uninstall, so CI simply
 * `adb pull /sdcard/Pictures/paperballoon-screenshots` afterwards (and `rm -rf`s the
 * directory beforehand — MediaStore dedupes names as "x (1).png" across runs). The
 * flow deliberately avoids the QR scanner (camera) and never talks to a live relay —
 * only the in-game step needs network, to fetch the controller page itself.
 */
@RunWith(AndroidJUnit4::class)
class StoreScreenshotTest {

  @get:Rule val compose = createEmptyComposeRule()
  @get:Rule val settings = TestDeviceSettings()

  private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
  private val appContext get() = instrumentation.targetContext

  private fun str(id: Int, vararg args: Any): String = appContext.getString(id, *args)

  @Before fun seed() {
    // A cached or freshly downloaded catalog can mask a broken offline install.
    assertTrue("Missing or invalid bundled manifest", GamesManifest.loadBundled(appContext).isNotEmpty())
    settings.prepare(screenshots = true)
    seedDevice()
  }

  @Test fun lightMode() = captureAll(dark = false)

  @Test fun darkMode() = captureAll(dark = true)

  private fun captureAll(dark: Boolean) {
    val suffix = if (dark) "dark" else "light"
    // Set the theme BEFORE launching — no recreate races (the activity handles uiMode
    // via configChanges, but a pre-launch flip sidesteps the question entirely).
    shell("cmd uimode night " + if (dark) "yes" else "no")
    Thread.sleep(1_000)
    // Per pass, not in the CI script: the uimode flip knocks SystemUI out of demo mode.
    applyDemoStatusBar()
    val home = Intent(appContext, MainActivity::class.java).putExtra("uitest.holdSearch", true)
    ActivityScenario.launch<MainActivity>(home).use { walkHomeFlow(suffix) }
    // Once: a game page draws itself the same in either theme.
    if (!dark) {
      // Fonts and the touchpad canvas; Tiny Track's 3D car previews take longer.
      compose.inGamePage(IN_GAME_URL) {
        Thread.sleep(1_000)
        screenshot("06-in-game")
      }
      compose.inGamePage(TINY_TRACK_URL, landscape = true) {
        Thread.sleep(2_000)
        screenshot("07-tinytrack")
      }
    }
  }

  private fun walkHomeFlow(suffix: String) {
    // ---- Home: catalog, tags, join dock, profile chip ----
    waitForText("HexStacker")
    compose.onNodeWithText(str(R.string.nearby_searching)).assertIsDisplayed()
    screenshot("01-home-$suffix")
    compose.onNodeWithText(str(R.string.app_name)).assertIsDisplayed()
    compose.onNodeWithText("HexStacker").assertIsDisplayed()
    compose.onNodeWithText("Tiny Track").assertExists()
    compose.onNodeWithText("Powder").assertExists()
    compose.onNodeWithText(str(R.string.status_beta)).assertExists()
    compose.onAllNodesWithText(str(R.string.status_coming_soon)).assertCountEquals(1)
    compose.onNodeWithText(str(R.string.games_title)).assertIsDisplayed()
    compose.onNodeWithText(str(R.string.scan_code)).assertIsDisplayed()
    compose.onNodeWithText(PLAYER_NAME).assertIsDisplayed()

    // ---- Game info sheet: manifest copy + join actions for the live game ----
    compose.onNodeWithText("HexStacker").performClick()
    // Waits key on the sheet's own copy: the home card shows the players count too.
    waitForText(str(R.string.play_step_scan))
    // The numeric players chip, rendered from the manifest counts (HexStacker is 1–8).
    compose.onAllNodesWithText(PLAYERS_RANGE).onFirst().assertExists()
    // The sheet carries the same join row as the home dock behind it: Scan code as text,
    // the manual entry as a keyboard icon — two of each.
    compose.onAllNodesWithText(str(R.string.scan_code)).assertCountEquals(2)
    compose.onAllNodesWithContentDescription(str(R.string.enter_code_manually)).assertCountEquals(2)
    // Give the muted gameplay trailer time to download (first locale only — it's
    // cached after) and render real frames; cover art shows if it isn't ready.
    Thread.sleep(4_000)
    screenshot("02-game-info-$suffix")
    Espresso.pressBack()
    waitForTextGone(str(R.string.play_step_scan))

    // ---- Profile sheet: blank-name gating + persistence round-trip ----
    compose.onNodeWithText(PLAYER_NAME).performClick()
    waitForText(str(R.string.name))
    compose.onNodeWithContentDescription(str(R.string.random_name)).assertIsDisplayed()
    val nameField = compose.onNode(hasSetTextAction())
    nameField.performTextClearance()
    compose.onNodeWithText(str(R.string.save)).assertIsNotEnabled()
    nameField.performTextInput(PLAYER_NAME)
    compose.onNodeWithText(str(R.string.save)).assertIsEnabled()
    awaitKeyboard()
    screenshot("03-profile-$suffix")
    compose.onNodeWithText(str(R.string.save)).performClick()
    waitForTextGone(str(R.string.save))
    compose.onNodeWithText(PLAYER_NAME).assertIsDisplayed()

    // ---- Manual code entry: one character short, as the sixth submits (no relay dependency) ----
    compose.onNodeWithContentDescription(str(R.string.enter_code_manually)).performClick()
    waitForText(str(R.string.enter_room_code))
    compose.onNode(hasSetTextAction()).performTextInput(ROOM_CODE.dropLast(1))
    compose.onNodeWithText(str(R.string.code_hint)).assertIsDisplayed()
    // Still deterministic after the discovery grace period and on networks with live rooms.
    compose.onNodeWithText(str(R.string.nearby_searching)).assertExists()
    awaitKeyboard()
    screenshot("04-enter-code-$suffix")
    Espresso.closeSoftKeyboard()
    Espresso.pressBack()
    waitForTextGone(str(R.string.enter_room_code))

    // ---- About: legal hub reachable, version label present ----
    compose.onNodeWithContentDescription(str(R.string.about)).performClick()
    waitForText(str(R.string.privacy_policy))
    compose.onNodeWithText(str(R.string.imprint)).assertIsDisplayed()
    compose.onNodeWithText(str(R.string.open_source_licenses)).assertIsDisplayed()
    compose.onNodeWithText(str(R.string.version_label, BuildConfig.VERSION_NAME)).assertIsDisplayed()
    screenshot("05-about-$suffix")
  }

  private fun awaitKeyboard() {
    // Compose can inject text even if Android dropped the request to show the IME.
    // The editor lives in a dialog, so inspect the focused window, not the activity.
    if (Build.VERSION.SDK_INT < 29 || appContext.resources.configuration.keyboard != Configuration.KEYBOARD_NOKEYS) return
    compose.waitUntil(5_000) {
      compose.runOnUiThread {
        WindowInspector.getGlobalWindowViews().any { view ->
          view.hasWindowFocus() && ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true
        }
      }
    }
  }

  private fun waitForText(text: String) {
    compose.waitUntil(timeoutMillis = 10_000) {
      compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForTextGone(text: String) {
    compose.waitUntil(timeoutMillis = 10_000) {
      compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
    }
  }

  private fun screenshot(name: String) = compose.screenshot(SHOT_DIR, name)

  private companion object {
    const val ROOM_CODE = "A3KX9p"
    const val SHOT_DIR = "paperballoon-screenshots"
    // HexStacker's players chip (Game.playersRange over the manifest counts) — numerals
    // and an en dash, so it reads the same in every locale.
    const val PLAYERS_RANGE = "1–8"

    // The controller's own gallery/test harness (ControllerTestHarness.js, shipped in
    // the production bundle): renders the playing screen with a stubbed connection.
    const val IN_GAME_URL =
      "https://hexstacker.com/$ROOM_CODE?scenario=playing&name=$PLAYER_NAME&color=0"
    // Tiny Track's own harness (TestHarness.js): the lobby's car picker, landscape-only.
    const val TINY_TRACK_URL =
      "https://tinytrack.paperballoon.games/$ROOM_CODE?scenario=lobby-host&color=0"
  }
}
