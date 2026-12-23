package games.paperballoon.controller.ui.legal

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import games.paperballoon.controller.data.LAUNCHER_HOST
import games.paperballoon.controller.ui.components.BackScaffold
import games.paperballoon.controller.ui.components.ServerUnreachableRetry
import games.paperballoon.controller.ui.components.denyLocalFileAccess
import games.paperballoon.controller.ui.components.shouldRetryDocument

// The nav bar already shows the title, so hide what the page has of its own: a legal page's
// <h1> (e.g. "DATENSCHUTZERKLÄRUNG"), and the contact page's header and footer around its
// form, whose spacing goes with them. Injected at document-start (below) so they never flash
// before they're hidden.
//
// The page ships a strict CSP (style-src 'self'), so an injected inline <style>
// element is rejected by the browser and never applies. A constructable
// stylesheet is a pure CSSOM object — exempt from CSP — and still covers nodes
// added after injection. Older WebViews without it fall back to setting the
// style directly on each node via the CSSOM (also CSP-exempt), as the page parses.
private const val HIDE_CHROME_JS = """
  (function () {
    if (window.__cgHideChrome) return;
    window.__cgHideChrome = true;
    var CHROME = '.legal-shell > h1, .bandpage > .band, .bandpage > footer';
    try {
      if ('adoptedStyleSheets' in document && 'replaceSync' in CSSStyleSheet.prototype) {
        var sheet = new CSSStyleSheet();
        sheet.replaceSync(CHROME + '{display:none !important;}' +
          '.bandpage > main{padding-top:32px !important;padding-bottom:32px !important;}');
        document.adoptedStyleSheets = document.adoptedStyleSheets.concat(sheet);
        return;
      }
    } catch (e) { /* fall through */ }
    function hide() {
      var nodes = document.querySelectorAll(CHROME), i;
      for (i = 0; i < nodes.length; i++) nodes[i].style.setProperty('display', 'none', 'important');
    }
    hide();
    if (document.readyState !== 'loading') return;
    var obs = new MutationObserver(hide);
    obs.observe(document.documentElement, { childList: true, subtree: true });
    document.addEventListener('DOMContentLoaded', function () { obs.disconnect(); hide(); });
  })();
"""

// These pages are served from the launcher apex; scope the injected script to
// that origin.
private val DOC_ORIGINS = setOf("https://$LAUNCHER_HOST")

/**
 * An in-app viewer for the site's legal documents (privacy / imprint) and contact form. Kept
 * deliberately separate from the game-host WebView: there is no navigation
 * allow-list or JS bridge here — these are trusted first-party pages, loaded so
 * the documents stay reachable from within the app.
 *
 * Each screen shows exactly one page. Tapping a link to a legal doc (from the other one, or
 * from the form) opens it as its own screen ([onOpenDoc]), so the system back button
 * returns here — no in-page history to walk.
 */
@Composable
fun WebDocScreen(
  url: String,
  title: String,
  onOpenDoc: (String) -> Unit,
  onBack: () -> Unit,
) {
  var loading by remember { mutableStateOf(true) }
  // Main-document load failure (no connection / host unreachable). We show our own
  // error state over the WebView so the stock net::ERR_* page never shows.
  var failed by remember { mutableStateOf(false) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  // Opening another doc disposes this screen; keeps a half-written message until the way back.
  val pageState = rememberSaveable { Bundle() }

  BackScaffold(title = title, onBack = onBack) { innerPadding ->
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      AndroidView(
        modifier = Modifier.fillMaxSize().semantics { if (failed) hideFromAccessibility() },
        factory = { ctx ->
          WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
            // JS drives the page's i18n (localizes to the device language); without
            // it the German fallback text still renders.
            settings.javaScriptEnabled = true
            // Harden: these pages have no business touching local files.
            denyLocalFileAccess()
            // Best-effort: hide the page's own chrome before first paint. Falls
            // back to a post-load inject (brief flash) on WebViews that lack the
            // document-start feature.
            val chromeScript = if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
              WebViewCompat.addDocumentStartJavaScript(this, HIDE_CHROME_JS, DOC_ORIGINS)
            } else null
            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url.toString()
                // A tap on a link to another legal doc opens it as its own
                // screen, so the system back button returns here. (The initial page
                // load isn't routed through here.) Everything else — external references
                // (e.g. the linked data-protection authority), the site's home link, and
                // non-web schemes like mailto:/tel: (which a WebView can't render and
                // would show an error page for) — is handed to the system app.
                // Host-checked: the path alone would also match another site's /privacy.
                if (LegalLinks.legalDocUrl(target) != null) {
                  // Same doc, other language (e.g. /privacy → /en/privacy): the page's
                  // lang switch is a JS location.replace that also routes here. Load it
                  // in place rather than stacking a second screen — only the cross-link
                  // to *another* doc opens a new one. (iOS distinguishes these two by
                  // navigation type instead, so it needs no equivalent.)
                  if (LegalLinks.isImprint(target) == LegalLinks.isImprint(url) &&
                    LegalLinks.isPrivacy(target) == LegalLinks.isPrivacy(url)
                  ) return false
                  view.saveState(pageState)
                  onOpenDoc(target)
                  return true
                }
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                return true
              }
              override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                loading = true
              }
              override fun onPageFinished(view: WebView?, url: String?) {
                loading = false
                if (chromeScript == null && !failed) view?.evaluateJavascript(HIDE_CHROME_JS, null)
              }
              override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                // Only the main document counts — a failed subresource shouldn't blank
                // the page. (An HTTP 4xx/5xx arrives via onReceivedHttpError, not here.)
                if (request.isForMainFrame) failed = true
              }
              override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (shouldRetryDocument(request.isForMainFrame, errorResponse.statusCode)) failed = true
              }
              // A dead renderer would otherwise take the app down with it: the screen
              // goes, and its WebView with it.
              override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                onBack()
                return true
              }
            }
            if (pageState.isEmpty || restoreState(pageState) == null) loadUrl(url)
          }.also { webViewRef = it }
        },
        onRelease = { it.destroy() },
      )
      if (loading && !failed) {
        LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
      }
      if (failed) {
        // WebView can report a main-frame HTTP error before onPageStarted.
        // Only a deliberate retry clears it.
        ServerUnreachableRetry(onRetry = {
          failed = false
          loading = true
          webViewRef?.loadUrl(url)
        })
      }
    }
  }
}
