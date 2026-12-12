import SwiftUI
import WebKit
import UIKit

/// Hosts a game's remote controller as a TOP-LEVEL web view (the game's
/// `frame-ancestors` CSP doesn't apply) with the navigation allow-list as the
/// client-side trust boundary — the join URL can originate from an untrusted
/// relay lookup.
struct GameWebView: UIViewRepresentable {
    let joinUrl: String
    let allowedDomains: [String]       // already lowercased, includes PB.launcherHost
    let onLoaded: () -> Void           // first painted frame (the injected __firstFrame signal)
    let onGameEnd: (String?) -> Void   // fire-once
    let onLeave: () -> Void            // the page's close (§3)
    let onEditName: (SheetColors) -> Void  // the page asked for the name sheet (§2), in its colors
    let playerName: String             // PaperBalloonHost.name, baked into the bridge shim (§1)
    let nameResult: NameResult?        // settles the page's editName() Promise (§2)
    let onLandscape: (Bool) -> Void    // the orientation the page is asking for (§10)
    let onBackMode: (String) -> Void   // where a back goes: "off", "page" or "leave" (§9)
    let onRendererGone: () -> Void     // web-content process died — re-issue the load
    @Binding var failed: Bool          // main-doc load failed — drives the retry overlay
    let reloadToken: Int               // bumped by Retry → re-issue the join request
    let onSchemeChanged: (Bool) -> Void  // is the page dark, per its color-scheme meta (§4)
    let onNavigationStart: () -> Void  // a new main-frame document is on its way

    func makeCoordinator() -> Coordinator {
        Coordinator(parent: self)
    }

    func makeUIView(context: Context) -> WKWebView {
        let coordinator = context.coordinator

        GameAudioSession.configureOnce()
        WebViewWarmer.retire()

        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []   // game sounds must autoplay
        config.websiteDataStore = .default()                   // localStorage parity
        // The bridge must exist before load or the page won't see it.
        Self.installUserScripts(in: config.userContentController, name: playerName)
        config.userContentController.add(coordinator, name: "pbHost")

        // Pinned to the screen edges, so its own safeAreaInsets — status bar, notch, home
        // indicator — are exactly what the page reads through env(safe-area-inset-*).
        let webView = WKWebView(frame: .zero, configuration: config)
        // WebKit's did-change-frame handler, unlike will-show/will-change, doesn't check
        // that the web view owns the keyboard, so the name sheet's keyboard would shrink
        // the page's visualViewport. The page's own fields are still covered by
        // will-change-frame.
        NotificationCenter.default.removeObserver(webView, name: UIResponder.keyboardDidChangeFrameNotification, object: nil)
        coordinator.lastNameResult = nameResult?.id
        webView.isOpaque = false
        // Match the join cover while the page is blank — kills the flash.
        let surface = UIColor { traits in
            UIColor(traits.userInterfaceStyle == .dark ? PBPalette.dark.surface : PBPalette.light.surface)
        }
        webView.backgroundColor = surface
        webView.scrollView.backgroundColor = surface
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = false
        webView.allowsBackForwardNavigationGestures = false
        // Never expose a player's live game socket to the Web Inspector in production.
        #if DEBUG
        webView.isInspectable = true
        #endif
        webView.navigationDelegate = coordinator
        webView.uiDelegate = coordinator
        // The home rejoin card follows the page's own <title> — KVO, not
        // a didFinish sample, because a controller SPA typically sets its title well
        // after the load finishes (once the relay socket connects).
        coordinator.titleObservation = webView.observe(\.title, options: [.new]) { [weak coordinator] webView, _ in
            let title = webView.title
            DispatchQueue.main.async { coordinator?.titleChanged(title) }
        }
        // Going home must drop the relay socket (iOS keeps sockets alive in the
        // out-of-process network stack) — the page's own pagehide/visibilitychange
        // handlers do the work. Android dispatches the same pagehide.
        coordinator.observeBackgrounding(of: webView)
        coordinator.observeIncomingLinks()
        if let url = URL(string: joinUrl) {
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        let coordinator = context.coordinator
        coordinator.parent = self  // always-current closures

        if let nameResult, nameResult.id != coordinator.lastNameResult {
            coordinator.lastNameResult = nameResult.id
            webView.evaluateJavaScript(GameHostJS.nameResult(nameResult.name), completionHandler: nil)
            // The shim bakes the name in, so the next page load needs a fresh one.
            if nameResult.name != nil {
                let controller = webView.configuration.userContentController
                controller.removeAllUserScripts()
                Self.installUserScripts(in: controller, name: playerName)
            }
        }

        // A Retry tap bumps reloadToken. Reload the page the controller is actually on
        // when one ever committed (parity with Android's reload()); when nothing did
        // (offline at join — reload() is a no-op there) re-issue the join request.
        if reloadToken != coordinator.lastReloadToken {
            coordinator.lastReloadToken = reloadToken
            if webView.url != nil {
                webView.reload()
            } else if let url = URL(string: joinUrl) {
                webView.load(URLRequest(url: url))
            }
        }
    }

    /// Tear the web view down so the game's WebSocket/audio fully stop the moment we pop.
    static func dismantleUIView(_ webView: WKWebView, coordinator: Coordinator) {
        coordinator.isTearingDown = true
        coordinator.titleObservation = nil
        coordinator.haptics.shutdown()
        NotificationCenter.default.removeObserver(coordinator)
        webView.stopLoading()
        webView.configuration.userContentController.removeScriptMessageHandler(forName: "pbHost")
        webView.configuration.userContentController.removeAllUserScripts()
        if let blank = URL(string: "about:blank") {
            webView.load(URLRequest(url: blank))
        }
    }

    @MainActor final class Coordinator: NSObject {
        var parent: GameWebView
        var isTearingDown = false
        var lastReloadToken = 0
        var lastNameResult: UUID?
        var titleObservation: NSKeyValueObservation?
        // Fire-once for the game-reported end — a game spamming gameEnded must pop
        // home only once. (A load failure is NOT terminal: it flips `failed` for the
        // retry overlay, so it doesn't gate on this.)
        var didEnd = false
        // Has the document now loading exercised §10? Cleared when a new main-frame
        // navigation starts — it is what lets the launcher HOLD the orientation across
        // that navigation instead of snapping back to portrait while the next page is
        // still on its way.
        var orientationAsked = false

        // The page's navigator.vibrate() and PaperBalloonHost.haptic() (CONTRACT.md §11,
        // §12). Lazy inside — no haptic engine is created until a game asks for one.
        let haptics = GameHaptics()

        // Weak: the coordinator must not extend the web view's life past dismantle.
        // Set once from makeUIView.
        private(set) weak var hostedWebView: WKWebView?
        // The SwiftUI host view the web view was lifted out of while a link hands over.
        private weak var parkedIn: UIView?

        init(parent: GameWebView) {
            self.parent = parent
        }

        /// Synthesize `pagehide` into the page when the app is backgrounded, so the
        /// game closes its relay socket (CONTRACT.md §7). On return, cover a missed
        /// visibility change only for the same document, still on screen.
        /// didEnterBackground, not willResignActive: Control Center / notification
        /// pulls and app-switcher peeks shouldn't churn the connection. The eval runs
        /// inside the background grace window, before the content process suspends.
        func observeBackgrounding(of webView: WKWebView) {
            hostedWebView = webView
            NotificationCenter.default.addObserver(
                self, selector: #selector(appDidEnterBackground),
                name: UIApplication.didEnterBackgroundNotification, object: nil
            )
            NotificationCenter.default.addObserver(
                self, selector: #selector(appDidBecomeActive),
                name: UIApplication.didBecomeActiveNotification, object: nil
            )
        }

        @objc private func appDidEnterBackground() {
            hostedWebView?.evaluateJavaScript(GameHostJS.dispatchPageHide, completionHandler: nil)
        }

        @objc private func appDidBecomeActive() {
            guard let webView = hostedWebView, webView.window != nil else { return }
            webView.evaluateJavaScript(GameHostJS.resumeIfStillVisible, completionHandler: nil)
        }

        /// Puts the page to sleep while an incoming link replaces it (SceneDelegate). Out of a
        /// window is the one state WebKit reports as hidden — `isHidden` doesn't count.
        func observeIncomingLinks() {
            NotificationCenter.default.addObserver(
                self, selector: #selector(incomingLinkWillOpen),
                name: .incomingLinkWillOpen, object: nil
            )
            NotificationCenter.default.addObserver(
                self, selector: #selector(incomingLinkDidFail),
                name: .incomingLinkDidFail, object: nil
            )
        }

        @objc private func incomingLinkWillOpen() {
            guard !isTearingDown, let webView = hostedWebView, let superview = webView.superview else { return }
            parkedIn = superview
            webView.removeFromSuperview()
        }

        @objc private func incomingLinkDidFail() {
            guard let webView = hostedWebView, let parkedIn else { return }
            parkedIn.addSubview(webView)
            self.parkedIn = nil
        }

        /// The page's own name (ground truth over the manifest) feeds the home rejoin
        /// card, so games not in the bundled manifest show a real name instead of the
        /// generic fallback.
        func titleChanged(_ raw: String?) {
            // Not a server's error page ("502 Bad Gateway"), as on Android.
            guard !isTearingDown, !parent.failed, let raw else { return }
            RecentRoomStore.putTitle(raw)
        }
    }
}
