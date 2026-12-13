import WebKit

/// Warms the web engine so the first game join doesn't pay WebContent/network
/// process spawn (several hundred ms) on top of the network load. The blank view
/// is retained — dropping it immediately would let its processes die — and
/// released before the first game web view is created, since the engine (and
/// WebKit's process cache) stays warm from then on. Mirrors Android's
/// WebViewWarmer (ui/game/WebViewWarmer.kt).
@MainActor enum WebViewWarmer {
    private static var warmed: WKWebView?
    private static var retired = false

    /// Called post-launch, off the first-frame path (RootView.task).
    static func warmUp() {
        guard warmed == nil, !retired else { return }
        let webView = WKWebView(frame: .zero)
        webView.loadHTMLString("", baseURL: nil)
        warmed = webView
    }

    /// A game web view is about to be created — reclaim the blank view's memory for good.
    static func retire() {
        retired = true
        warmed = nil
    }
}
