package games.paperballoon.controller.ui.game

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import games.paperballoon.controller.ui.components.denyLocalFileAccess
import games.paperballoon.controller.ui.components.gestureNavEnabled

/** Own the native surface for one renderer lifetime. The screen owns the
 * surrounding controls and decides when to replace a dead renderer. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun GameWebView(
  joinUrl: String,
  bridge: GameBridge,
  navigation: WebViewClient,
  backMode: () -> BackMode,
  onCreated: (WebView) -> Unit,
  onTitle: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val surfaceArgb = MaterialTheme.colorScheme.surface.toArgb()
  AndroidView(
    modifier = modifier,
    // Compose detaches the view before release, including a renderer-death swap.
    onRelease = { it.destroy() },
    factory = { ctx ->
      // Never expose a player's live game socket to chrome://inspect in production.
      val debuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
      WebView.setWebContentsDebuggingEnabled(debuggable)
      WebView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true                  // the controller persists via localStorage
        settings.mediaPlaybackRequiresUserGesture = false
        // Harden: the remote controller has no business touching local files.
        denyLocalFileAccess()
        // Match the join cover while the page is blank — kills the flash.
        setBackgroundColor(surfaceArgb)
        applyPageInsets(backMode)
        webViewClient = navigation
        webChromeClient = GameChromeClient(onTitle)
        keepScreenOn = true
        addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> v.applyGestureExclusion(backMode()) }
        bridge.install(this)
        loadUrl(joinUrl)
        onCreated(this)
      }
    },
    update = { it.applyGestureExclusion(backMode()) },
  )
}

// Read the current mode both on layout (rotation) and on mode changes.
private fun View.applyGestureExclusion(mode: BackMode) {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
  systemGestureExclusionRects =
    if (mode != BackMode.OFF) emptyList() else listOf(Rect(0, 0, width, height))
}

private fun WebView.applyPageInsets(backMode: () -> BackMode) {
  // A transient navigation bar and the native name sheet's keyboard should
  // leave the underlying controller at its original size. Forward the page's
  // own keyboard and all other insets through to env(safe-area-inset-*).
  ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
    val nav = WindowInsetsCompat.Type.navigationBars()
    val ime = WindowInsetsCompat.Type.ime()
    val pageInsets = WindowInsetsCompat.Builder(insets).apply {
      val landscape = v.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
      if (!hostShowsNavBar(backMode() != BackMode.OFF, landscape, gestureNavEnabled(v.context))) {
        setInsets(nav, Insets.NONE)
      }
      if (!(v.hasWindowFocus() && v.onCheckIsTextEditor())) {
        setInsets(ime, Insets.NONE)
        setVisible(ime, false)
      }
    }.build()
    ViewCompat.onApplyWindowInsets(v, pageInsets)
  }
}

private class GameChromeClient(private val onTitle: (String) -> Unit) : WebChromeClient() {
  override fun onReceivedTitle(view: WebView?, title: String?) {
    title?.let(onTitle)
  }

  // JS dialogs are answered silently, matching iOS (which has no dialog
  // chrome at all without a WKUIDelegate): the launcher never shows UI the
  // page conjured, and a looping alert() must not wedge the shell.
  override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult) =
    true.also { result.confirm() }

  override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult) =
    true.also { result.cancel() }

  override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult) =
    true.also { result.cancel() }

  override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult) =
    true.also { result.confirm() }
}
