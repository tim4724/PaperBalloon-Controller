package games.paperballoon.controller.ui.game

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import games.paperballoon.controller.BuildConfig
import games.paperballoon.controller.data.hostInDomain
import games.paperballoon.controller.data.isPrivateHost
import games.paperballoon.controller.ui.components.shouldRetryDocument

internal enum class GameNavigation { Load, External, Block }

/** Only a player-initiated top-level web link may leave the controller for the browser. */
internal fun gameNavigation(url: Uri, allowedDomains: List<String>, tappedMainFrame: Boolean): GameNavigation {
  val scheme = url.scheme?.lowercase()
  if (scheme != "https" && scheme != "http") return GameNavigation.Block
  val host = url.host
  if (scheme == "https" && allowedDomains.any { hostInDomain(host, it) }) return GameNavigation.Load
  if (BuildConfig.DEBUG && isPrivateHost(host)) return GameNavigation.Load
  return if (tappedMainFrame) GameNavigation.External else GameNavigation.Block
}

/** Applies the navigation policy to main documents and reports load progress.
 * Subresources and relay WebSockets are handled by the browser. The JS bridge
 * is available in every frame, so controllers must only embed trusted content. */
internal class AllowListWebViewClient(
  private val allowedDomains: List<String>,
  private val onNavigationStart: () -> Unit,
  private val onLoaded: () -> Unit,
  private val onConnectionError: () -> Unit,
  private val onOffList: () -> Unit,
  private val onRenderGone: () -> Unit,
) : WebViewClient() {
  // Main-frame only, and deliberately not fired for same-document navigations —
  // a page that pushes history mid-session keeps its back mode.
  override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
    // shouldOverrideUrlLoading never sees a POST, so a cross-origin form submit is
    // caught here, where the top frame's document changes: out of the host for good.
    if (url != "about:blank" && gameNavigation(url.toUri(), allowedDomains, false) != GameNavigation.Load) {
      view.stopLoading()
      onOffList()
      return
    }
    onNavigationStart()
  }

  override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
    val action = gameNavigation(request.url, allowedDomains, request.isForMainFrame && request.hasGesture())
    if (action == GameNavigation.External) openExternally(view.context, request.url)
    return action != GameNavigation.Load
  }

  // A network-level failure of the MAIN document (no connection, DNS/connect/timeout).
  // Subresource failures are the page's own problem and ignored.
  override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
    if (request.isForMainFrame) onConnectionError()
  }

  // The MAIN document came back as an HTTP error (404, 500, 502…). The server's error
  // page has no close, and with no launcher chrome over the game it would strand the
  // player — so it gets the same retry cover, with its close, as a lost connection. A
  // failing favicon, script or image is the page's own business, same as above.
  override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
    if (shouldRetryDocument(request.isForMainFrame, errorResponse.statusCode)) onConnectionError()
  }

  // The renderer died (OOM kill while backgrounded, or a crash) — returning false
  // here would take the whole app down with it. The WebView instance can't be reused
  // after this; the host swaps in a fresh one and re-issues the join.
  override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
    onRenderGone()
    return true
  }

  // Also lifts the cover on a WebView without document-start scripts, so without
  // PAGE_READY_JS. Deliberately no time-based fallback — fading the cover before content
  // exists is the bug, not a safety net (a stalled page keeps the honest spinner and Leave
  // stays available; load failures surface the retry cover via onReceivedError).
  override fun onPageFinished(view: WebView, url: String) = view.whenDrawn(onLoaded)

  private fun openExternally(context: Context, uri: Uri) {
    try {
      context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
      // No handler for web links. Keep the player in the game.
    } catch (_: SecurityException) {
      // The selected browser cannot be launched by this app.
    }
  }
}

/**
 * Runs [block] once the page's current DOM has been rendered. The page can paint noticeably
 * after its DOM is ready or loaded (seconds, on a cold start); fading the cover on the event
 * itself used to reveal a blank WebView.
 */
internal fun WebView.whenDrawn(block: () -> Unit) =
  postVisualStateCallback(0, object : WebView.VisualStateCallback() {
    override fun onComplete(requestId: Long) = block()
  })
