package games.paperballoon.controller.ui.game

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.atomic.AtomicBoolean

// Bridge methods run on WebView's JS bridge thread; the callbacks touch Compose state.
private val mainHandler = Handler(Looper.getMainLooper())

/** Installed on each new WebView before its first navigation. Keep the public
 * interface separate from the launcher's own scheme, name and permission hooks. */
internal class GameBridge(
  private val lan: LanGateBridge,
  haptics: GameHaptics,
  currentName: () -> String,
  onEditName: () -> Unit,
  onPageReady: () -> Unit,
  onSchemeChanged: (Boolean) -> Unit,
  onGameEnded: (String?) -> Unit,
  onLeave: () -> Unit,
  onBackMode: (BackMode) -> Unit,
  onLandscape: (Boolean) -> Unit,
) {
  private val host = PaperBalloonHostBridge(onGameEnded, onLeave, onBackMode, onLandscape, haptics)
  private val name = NameBridge(currentName, onEditName)
  private val page = PageBridge(onPageReady)
  private val scheme = SchemeBridge(onSchemeChanged)

  fun install(view: WebView) {
    view.addJavascriptInterface(scheme, "__pbScheme")
    if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
      view.addJavascriptInterface(host, "__pbHost")
      view.addJavascriptInterface(name, "__pbName")
      view.addJavascriptInterface(page, "__pbPage")
      WebViewCompat.addDocumentStartJavaScript(view, HOST_SHIM_JS, setOf("*"))
      WebViewCompat.addDocumentStartJavaScript(view, PAGE_READY_JS, setOf("*"))
      if (!lan.isOpen()) {
        view.addJavascriptInterface(lan, "__pbLan")
        WebViewCompat.addDocumentStartJavaScript(view, LAN_GATE_JS, setOf("*"))
      }
    } else {
      // Without a document-start shim, the page must provide its own name UI.
      view.addJavascriptInterface(host, "PaperBalloonHost")
    }
  }
}

/** Backs PAGE_READY_JS, exposed as `__pbPage`: launcher-internal, never on PaperBalloonHost. */
private class PageBridge(private val onReady: () -> Unit) {
  @JavascriptInterface
  fun ready() {
    mainHandler.post { onReady() }
  }
}

/**
 * Launcher-internal, exposed as `window.__pbScheme`: fed only by the launcher's own
 * color-scheme observer (WATCH_PAGE_SCHEME_JS), kept off `PaperBalloonHost` so games never
 * see it. Not fire-once: a page may switch scheme. Typed Boolean, so anything else reads
 * false.
 */
private class SchemeBridge(private val onChanged: (Boolean) -> Unit) {
  @JavascriptInterface
  fun changed(dark: Boolean) {
    mainHandler.post { onChanged(dark) }
  }
}

/**
 * Backs `PaperBalloonHost.name` and `editName()` (CONTRACT.md §1–2), exposed as `__pbName` for
 * HOST_SHIM_JS only — never on its own, since neither member works without the wrapper.
 */
private class NameBridge(
  private val currentName: () -> String,
  private val onEditName: () -> Unit,
) {
  // Always the stored name, read when the page asks.
  @JavascriptInterface
  fun getName(): String = currentName()

  // Opens the launcher's name sheet; the shim's Promise is settled by settleName. Not
  // fire-once: the player may rename any number of times.
  @JavascriptInterface
  fun editName() {
    mainHandler.post { onEditName() }
  }
}

/**
 * Backs LAN_GATE_JS, exposed as `__pbLan` — launcher-internal, never on PaperBalloonHost.
 * isOpen is read synchronously by the page's wrapped setLocalDescription on the JS bridge
 * thread, hence the atomic; ask hops to main like the other bridges.
 */
internal class LanGateBridge(initiallyOpen: Boolean, private val onAsk: () -> Unit) {
  private val state = AtomicBoolean(initiallyOpen)

  fun open() = state.set(true)

  @JavascriptInterface
  fun isOpen(): Boolean = state.get()

  @JavascriptInterface
  fun ask() {
    mainHandler.post { onAsk() }
  }
}

/** Where a system back goes (CONTRACT.md §9). */
internal enum class BackMode { OFF, PAGE, LEAVE }

/**
 * The game→launcher half of the contract, exposed as `__pbHost` and wrapped into
 * `window.PaperBalloonHost` by HOST_SHIM_JS.
 * All arguments are untrusted page input.
 */
private class PaperBalloonHostBridge(
  private val onGameEnded: (String?) -> Unit,
  private val onLeave: () -> Unit,
  private val onBackMode: (BackMode) -> Unit,
  private val onLandscape: (Boolean) -> Unit,
  private val haptics: GameHaptics,
) {
  // A method works on WebViews that expose this object directly as well as through the shim.
  @JavascriptInterface
  fun supportsRoomLost(): Boolean = true

  // Both exits (CONTRACT.md §3) are fire-once together through the host's exit guard, so
  // a queued second call (or a game spamming one) can't pop extra nav entries.
  @JavascriptInterface
  fun gameEnded(reason: String?) {
    mainHandler.post { onGameEnded(reason) }
  }

  @JavascriptInterface
  fun leave() {
    mainHandler.post { onLeave() }
  }

  // Where a system back goes right now (CONTRACT.md §9). Not fire-once: games switch
  // repeatedly (a dialog opening and closing). Anything but the two literal modes —
  // including a non-string, which the JS bridge hands over as null — is off.
  @JavascriptInterface
  fun setBackMode(mode: String?) {
    val backMode = when (mode) {
      "page" -> BackMode.PAGE
      "leave" -> BackMode.LEAVE
      else -> BackMode.OFF
    }
    mainHandler.post { onBackMode(backMode) }
  }

  // The orientation the controller wants right now (CONTRACT.md §10). Not fire-once:
  // a game may run its lobby portrait and its match landscape. Only the literal
  // "landscape" rotates; every other value — including a non-string, which the JS
  // bridge hands over as null — means portrait.
  @JavascriptInterface
  fun setOrientation(mode: String?) {
    val wantsLandscape = mode == "landscape"
    mainHandler.post { onLandscape(wantsLandscape) }
  }

  // A named haptic primitive at a strength (CONTRACT.md §12). Not fire-once, and the
  // highest-rate call on the bridge — a controller buzzes on nearly every tap — so it
  // plays right here on the bridge thread instead of queueing behind the UI.
  @JavascriptInterface
  fun haptic(primitive: String?, scale: Double) {
    haptics.play(primitive, scale)
  }

  // A timed sequence of primitives (CONTRACT.md §12), flattened by the shim to
  // `primitive,scale,delay;…`. Empty is the contract's stop; a sequence with no valid
  // step plays nothing and, like an unknown name to haptic(), leaves the current haptic
  // alone. A held control re-issues one every second or so, so it plays on the bridge
  // thread like haptic. Not named hapticComposition: a WebView without the shim gets
  // this object as PaperBalloonHost, and must not offer a §12 call it can't honour.
  @JavascriptInterface
  fun hapticSteps(encoded: String?) {
    if (encoded.isNullOrEmpty()) haptics.stop() else haptics.play(GameHaptics.parseComposition(encoded))
  }
}
