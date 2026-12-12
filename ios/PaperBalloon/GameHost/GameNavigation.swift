import UIKit
import WebKit

enum GameNavigation: String {
    case load, external, block
}

/// Only a player-initiated top-level web link may leave the controller for the browser.
func gameNavigation(_ url: URL, allowedDomains: [String], tappedMainFrame: Bool) -> GameNavigation {
    let scheme = url.scheme?.lowercased()
    guard scheme == "https" || scheme == "http" else { return .block }
    if scheme == "https", allowedDomains.contains(where: { hostInDomain(url.host, $0) }) { return .load }
    #if DEBUG
    if isPrivateHost(url.host) { return .load }
    #endif
    return tappedMainFrame ? .external : .block
}

/// A navigation cancelled on purpose — external links and the cross-doc push cancel in
/// decidePolicyFor, which surfaces in didFail as NSURLErrorCancelled or WebKit's
/// frame-load-interrupted (102). Not a real load failure, so both web hosts ignore it.
func isDeliberateNavigationCancellation(_ error: Error) -> Bool {
    let ns = error as NSError
    if ns.domain == NSURLErrorDomain, ns.code == NSURLErrorCancelled { return true }
    if ns.domain == "WebKitErrorDomain", ns.code == 102 { return true }
    return false
}

extension GameWebView.Coordinator: WKNavigationDelegate {
    func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = navigationAction.request.url else {
            decisionHandler(.cancel)
            return
        }
        if isTearingDown, url.absoluteString == "about:blank" {
            decisionHandler(.allow)
            return
        }
        let tapped = navigationAction.navigationType == .linkActivated
            && navigationAction.targetFrame?.isMainFrame != false
        let action = gameNavigation(url, allowedDomains: parent.allowedDomains, tappedMainFrame: tapped)
        decisionHandler(action == .load ? .allow : .cancel)
        if action == .external { UIApplication.shared.open(url) }
    }

    /// The main document failed to load at the network level — no connection, host
    /// unreachable, DNS/TLS/timeout. (An HTTP 4xx/5xx is a *successful* navigation
    /// to WebKit; the response check below catches those.) Provisional = the initial
    /// connection never committed (the offline-at-join case); the plain didFail = a
    /// committed load dropped. Both surface the retry cover rather than leave a dead
    /// spinner up.
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!,
                 withError error: Error) {
        reportLoadFailure(error)
    }

    /// The §10 orientation may not outlive the page that asked for it, but it is only
    /// re-armed for the verdict here — the device HOLDS what it has until the incoming
    /// document has had its say (didFinish below, or the failure path). Reverting here
    /// instead rotates the phone to portrait for the length of a page load and straight
    /// back again the moment the new page's §10 call lands — which is every self-reload
    /// a landscape game does. Main frame only, and not fired for same-document
    /// navigations, so a page that pushes history mid-session keeps it.
    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
        orientationAsked = false
        parent.onNavigationStart()
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        reportLoadFailure(error)
    }

    /// The web-content process died (OOM kill while backgrounded, or a crash).
    /// Recover on our own rather than parking on the retry cover: the fix is a
    /// reload, the player asked for nothing, and Android already re-creates its
    /// WebView and re-issues the join here. Without this the player would face a
    /// blank page whose join cover already faded.
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        guard !isTearingDown, !didEnd else { return }
        parent.onRendererGone()
    }

    /// The MAIN document came back as an HTTP error (404, 500, 502…). WebKit counts
    /// that as a successful load and shows the server's error page — which has no
    /// close, and with no launcher chrome over the game would strand the player. It
    /// gets the same retry cover, with its close, as a lost connection. A failing
    /// favicon, script or image is the page's own business.
    func webView(_ webView: WKWebView, decidePolicyFor navigationResponse: WKNavigationResponse,
                 decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        if let http = navigationResponse.response as? HTTPURLResponse,
           shouldRetryDocument(mainFrame: navigationResponse.isForMainFrame, status: http.statusCode) {
            showRetry()
        }
        decisionHandler(.allow)
    }

    private func reportLoadFailure(_ error: Error) {
        if isDeliberateNavigationCancellation(error) { return }
        showRetry()
    }

    private func showRetry() {
        // Ignore our own teardown and a game already ended.
        guard !isTearingDown, !didEnd else { return }
        // Nothing is going to ask now — the held orientation would otherwise strand
        // the retry cover sideways with no page behind it.
        if !orientationAsked { parent.onLandscape(false) }
        // Not terminal — surface the in-place retry overlay; Retry re-issues the load.
        DispatchQueue.main.async { self.parent.failed = true }
    }

    /// Every page finish: re-install the color-scheme observer (idempotent).
    /// Deliberately does NOT touch the cover: its fade is driven solely by the
    /// injected __firstFrame signal, because didFinish means "loaded" and can
    /// precede first paint by seconds on a cold start. No time-based fallback
    /// either — one fading the cover before content exists is the bug, not a
    /// safety net (a stalled page keeps the honest spinner, and the cover's own close
    /// stays available; load failures surface the retry cover
    /// through the error callbacks). The page's <title> needs nothing here — the
    /// KVO observer set up in makeUIView tracks it continuously.
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        // The §10 verdict for this document: a page that has said nothing by the time
        // it is loaded gets the launcher's portrait. A LATER call still rotates — §10
        // supports deciding once the socket connects — this only closes the window
        // where a silent page could inherit its predecessor's landscape.
        if !isTearingDown, !orientationAsked { parent.onLandscape(false) }
        webView.evaluateJavaScript(GameHostJS.watchPageScheme, completionHandler: nil)
    }
}

extension GameWebView.Coordinator: WKUIDelegate {
    /// No popups: a target=_blank / window.open navigation loads in THIS web view
    /// (vetted by the same decidePolicyFor allow-list), matching Android's
    /// single-window WebView instead of silently discarding the click.
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for navigationAction: WKNavigationAction,
                 windowFeatures: WKWindowFeatures) -> WKWebView? {
        if navigationAction.targetFrame == nil {
            webView.load(navigationAction.request)
        }
        return nil
    }

    /// Tilt controls. `DeviceOrientationEvent.requestPermission()` inside a
    /// WKWebView is answered by the HOST app, not by WebKit: with this delegate
    /// method unimplemented the request is denied without ever showing a dialog,
    /// so a game asking for the sensor concludes the phone hasn't got one.
    ///
    /// Granted rather than prompted, for the same reason the launcher adds no gate
    /// of its own anywhere else: Android's WebView hands the page orientation with
    /// no permission at all, and a phone whose entire job is to be a controller
    /// asking twice — once to join, once to tilt — is friction the games would have
    /// to design around on one platform only. The origin still has to be on the
    /// navigation allow-list (that is the trust boundary here), and WebKit requires
    /// the page to ask from a user gesture, so the sensor never opens unasked.
    func webView(_ webView: WKWebView,
                 requestDeviceOrientationAndMotionPermissionFor origin: WKSecurityOrigin,
                 initiatedByFrame frame: WKFrameInfo,
                 decisionHandler: @escaping (WKPermissionDecision) -> Void) {
        let allowed = parent.allowedDomains.contains { hostInDomain(origin.host, $0) }
        decisionHandler(allowed ? .grant : .deny)
    }

    /// A page gets no camera or microphone, as on Android, whose WebView denies by
    /// default. Unanswered, WebKit would raise its own prompt on the scanner's
    /// camera permission.
    func webView(_ webView: WKWebView,
                 requestMediaCapturePermissionFor origin: WKSecurityOrigin,
                 initiatedByFrame frame: WKFrameInfo,
                 type: WKMediaCaptureType,
                 decisionHandler: @escaping (WKPermissionDecision) -> Void) {
        decisionHandler(.deny)
    }
}
