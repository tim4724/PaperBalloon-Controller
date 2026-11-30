package games.paperballoon.controller.baselineprofile

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val PACKAGE = "games.paperballoon.controller"

/** The contract test controller: any build loads it by App Link, with no room behind it. */
private const val CONTRACT_PAGE = "https://test.paperballoon.games/PBTEST"

private const val RELAY = "wss://ws.paperballoon.games"

/**
 * Records the launcher's hot paths for the baseline profile: cold start to the home
 * catalog with a nearby room's card, the sheets most sessions open — a game's info sheet
 * (trailer), and the two keyboard sheets: the name sheet every player fills in first and
 * the room-code sheet — a game opened by App Link, as a scanned QR code opens one, a
 * scroll through the posters, then home by night. That covers Activity/Compose init,
 * manifest parse, sky + catalog composition, art decode, nearby discovery and the relay
 * lookup, the sheets and the game host, leaving out only the scanner (hardware).
 *
 * Every step fails the run when it doesn't happen: a step that silently did nothing would
 * just drop its code from the profile, as the name sheet's once was.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

  @get:Rule
  val rule = BaselineProfileRule()

  private val shell = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

  private lateinit var nightMode: String

  /** The journey flips the system theme; the device gets its own back afterwards. */
  @Before
  fun saveNightMode() {
    nightMode = shell.executeShellCommand("cmd uimode night").substringAfter(": ").trim()
  }

  @After
  fun restoreNightMode() {
    shell.executeShellCommand("cmd uimode night $nightMode")
  }

  /**
   * Startup profile (feeds dexLayoutOptimization): launch-to-first-frame ONLY, no
   * scroll — dex layout should cluster exactly the classes cold start touches, and
   * a broader journey would dilute that. Merged with [generate]'s output; the
   * journey's rules still land in the baseline profile for AOT.
   */
  @Test
  fun startup() {
    rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
      prepareApp()
      pressHome()
      startActivityAndWait()
    }
  }

  @Test
  fun generate() = FakeRoom(shell).use { room ->
    // At most five rounds, not until stable: later rounds only add stray library rules,
    // within the variation between two full runs, at the whole journey's cost each.
    rule.collect(packageName = PACKAGE, maxIterations = 5) {
      prepareApp()
      room.advertise()
      // By day first, so the night pass at the end covers the other theme whatever the
      // device is set to.
      device.executeShellCommand("cmd uimode night no")
      pressHome()
      startActivityAndWait()
      // The catalog's HexStacker card, by its description: the nearby room (a HexStacker
      // one) shows the name as text too, and pushes the card's own title under the dock.
      val hexStacker = By.desc("HexStacker")
      device.await(hexStacker, 10_000)

      // The nearby room's card, by the code the relay gave it, once discovery and the relay
      // lookup have placed it. Settle before the next tap: the card's arrival shifts the catalog.
      device.await(By.textContains(room.code), 15_000)
      device.waitForIdle()

      // Game info sheet, long enough for the trailer to start playing.
      val scanStep = By.text("Scan the room code it shows.")
      device.await(hexStacker).click()
      device.await(scanStep)
      Thread.sleep(3_000)
      device.pressBack()
      device.awaitGone(scanStep)

      // Name sheet: the player chip beside About, whatever name it shows.
      val about = device.await(By.desc("About")).visibleBounds
      device.findObjects(By.clickable(true))
        .first { it.visibleBounds.right < about.left && it.visibleBounds.centerY() in about.top..about.bottom }
        .click()
      val save = By.text("Save")
      device.await(save)
      device.waitForIdle()
      device.await(By.clazz("android.widget.EditText")).text = "Player"
      device.await(save).click()
      device.awaitGone(save)
      device.waitForIdle()

      // Room-code sheet: the keyboard button beside Scan code. Settle first so the sheet
      // and keyboard animations are recorded; Back may only drop the IME first, so press
      // until the sheet is gone.
      val hint = By.text("Start a game on your TV or in your browser, then enter the code it shows.")
      device.await(By.desc("Enter code manually")).click()
      device.await(hint)
      device.waitForIdle()
      repeat(2) {
        if (device.hasObject(hint)) {
          device.pressBack()
          device.waitForIdle()
        }
      }
      device.awaitGone(hint)

      // A game, opened by App Link the way a scanned QR code opens one. The test page
      // shows "launcher shell" once its script has found the bridge; Back leaves a game
      // by default (CONTRACT §9).
      device.executeShellCommand(
        "am start -a android.intent.action.VIEW -d $CONTRACT_PAGE -n $PACKAGE/.MainActivity",
      )
      device.await(By.text("launcher shell"), 30_000)
      device.pressBack()
      device.await(hexStacker, 10_000)

      // Scroll the catalog down and back, which exercises art decode + draw. Two flings
      // each way, so the second hits the end and bounces (RubberBand) however long nearby
      // rooms make the list. Late: a tap on a list still settling from a swipe only stops
      // it, so the sheets above, which open from taps on the list, would sometimes not open.
      val w = device.displayWidth
      val h = device.displayHeight
      repeat(2) {
        device.swipe(w / 2, h * 3 / 4, w / 2, h / 4, 20)
        device.waitForIdle()
      }
      repeat(2) {
        device.swipe(w / 2, h / 4, w / 2, h * 3 / 4, 20)
        device.waitForIdle()
      }

      // Night: the flip recomposes home in the night palette, under the night sky.
      device.executeShellCommand("cmd uimode night yes")
      Thread.sleep(3_000)
      room.withdraw()
    }
  }

  /**
   * English, so the journey's text selectors match whatever locale the emulator runs;
   * Local Network granted, so home takes the discovery path most sessions take rather
   * than showing the one-time ask.
   */
  private fun MacrobenchmarkScope.prepareApp() {
    device.executeShellCommand("cmd locale set-app-locales $PACKAGE --locales en-US")
    device.executeShellCommand("pm grant $PACKAGE android.permission.ACCESS_LOCAL_NETWORK")
  }
}

private fun UiDevice.await(selector: BySelector, timeout: Long = 5_000): UiObject2 =
  checkNotNull(wait(Until.findObject(selector), timeout)) { "Never showed: $selector" }

private fun UiDevice.awaitGone(selector: BySelector, timeout: Long = 5_000) =
  check(wait(Until.gone(selector), timeout) == true) { "Never went away: $selector" }

/**
 * A display's room on the LAN, stood up the way tools/fake_room.py does: a real room on
 * the relay, since home drops an advertised code the relay doesn't know, advertised over
 * NSD from this process. An emulator sees no multicast from the host, but the device's
 * own adverts reach its discovery. The room lives as long as the socket: the relay pings,
 * and OkHttp answers.
 */
private class FakeRoom(shell: UiDevice) : AutoCloseable {
  private val context = InstrumentationRegistry.getInstrumentation().context
  private val nsd = context.getSystemService(NsdManager::class.java)
  private val socket: WebSocket
  val code: String
  private val info: NsdServiceInfo
  private var advert: NsdManager.RegistrationListener? = null

  init {
    // Below API 37 home asks before it looks for rooms (a stored opt-in, not the permission).
    check(Build.VERSION.SDK_INT >= 37) { "The nearby room needs API 37+: below it, home asks first" }
    // Advertising is local-network traffic too (Android 17).
    shell.executeShellCommand("pm grant ${context.packageName} android.permission.ACCESS_LOCAL_NETWORK")
    val created = CompletableFuture<String>()
    // No read timeout, like Tiny Track's display client: the socket stays quiet for
    // minutes but for the relay's pings.
    socket = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build().newWebSocket(
      Request.Builder().url(RELAY).build(),
      object : WebSocketListener() {
        override fun onMessage(webSocket: WebSocket, text: String) {
          val msg = JSONObject(text)
          when (msg.getString("type")) {
            "created" -> created.complete(msg.getString("room"))
            "error" -> created.completeExceptionally(IllegalStateException("Relay refused the room: $text"))
          }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          created.completeExceptionally(t)
        }
      },
    )
    socket.send(
      JSONObject()
        .put("type", "create")
        .put("clientId", "baseline-profile-${UUID.randomUUID()}")
        .put("maxClients", 9)
        // As an Apple TV display sends it (fake_room.py's template).
        .put("url", "https://main.hexstacker.com/{room}?pbp=tvos#{instance}")
        .toString(),
    )
    code = created.get(15, TimeUnit.SECONDS)
    info = NsdServiceInfo().apply {
      serviceName = "Living Room · Paper Balloon"
      serviceType = "_paperballoon._tcp"
      port = 9
      setAttribute("c", code)
    }
  }

  /**
   * Announces the room, once per launch, until [withdraw] at the launch's end. Discovery
   * here hears of the device's own advert only from the announcement at registration, so
   * one advert for the whole run drops out of its cache after a few minutes, card and all.
   */
  fun advertise() {
    advert = object : NsdManager.RegistrationListener {
      override fun onServiceRegistered(info: NsdServiceInfo) = Unit
      override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
      override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
      override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }.also { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, it) }
  }

  fun withdraw() {
    advert?.let(nsd::unregisterService)
    advert = null
  }

  override fun close() {
    withdraw()
    socket.send("""{"type":"close_room"}""")
    socket.close(1000, null)
  }
}
