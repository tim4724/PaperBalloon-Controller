import SwiftUI
import WebKit
import UIKit

/// An in-app viewer for the site's legal documents (privacy / imprint) and contact form.
/// Deliberately separate from `GameWebView`: no navigation allow-list and no JS
/// bridge — these are trusted first-party pages, loaded so the documents stay
/// reachable from within the app.
///
/// Each screen shows exactly one page. Tapping a link to a legal doc (from the other one,
/// or from the form) opens it as its own pushed screen (`onOpenDoc`), so the standard
/// system Back button and swipe just work — no custom back handling.
struct WebDocScreen: View {
    let url: String
    let onOpenDoc: (String) -> Void

    @Environment(\.pbPalette) private var palette
    @State private var isLoading = true
    // Main-document load failure (no connection / host unreachable). Retry bumps a
    // token the representable observes to re-issue the request.
    @State private var failed = false
    @State private var reloadToken = 0

    var body: some View {
        ZStack {
            // The screen chrome uses the same surface as home/About (and as the
            // hosted page itself), so nothing shows the stock WKWebView white.
            palette.background.ignoresSafeArea()
            WebDocView(url: url, surface: UIColor(palette.background), isLoading: $isLoading,
                       failed: $failed, reloadToken: reloadToken, onOpenDoc: onOpenDoc)
                .ignoresSafeArea(.container, edges: .bottom)
                .accessibilityHidden(failed)
            if isLoading && !failed {
                ProgressView()
            }
            if failed {
                RetryCover(background: palette.background, foreground: palette.onBackground) {
                    reloadToken += 1
                }
            }
        }
        .navigationTitle(PB.legalTitle(for: URL(string: url)) ?? String(localized: "Send feedback"))
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct WebDocView: UIViewRepresentable {
    let url: String
    let surface: UIColor
    @Binding var isLoading: Bool
    @Binding var failed: Bool
    let reloadToken: Int
    let onOpenDoc: (String) -> Void

    #if DEBUG
    // The UI test controls only the port of a loopback HTTP fixture.
    private static let testPrivacyURL: URL? = {
        guard UITestSession.current != nil,
              let port = UInt16(exactly: UserDefaults.standard.integer(forKey: "uitest.privacyPort")),
              port > 0 else { return nil }
        return URL(string: "http://127.0.0.1:\(port)/privacy")
    }()
    #endif

    private var requestURL: URL? {
        #if DEBUG
        if url == PB.privacyURL, let fixture = Self.testPrivacyURL { return fixture }
        #endif
        return URL(string: url)
    }

    // The nav bar already shows the title, so hide what the page has of its own: a legal
    // page's <h1> (e.g. "DATENSCHUTZERKLÄRUNG"), and the contact page's header and footer
    // around its form, whose spacing goes with them. Injected at document-start so they never
    // flash before they're hidden.
    //
    // The page ships a strict CSP (style-src 'self'), so an injected inline <style>
    // element is rejected by the browser and never applies. A constructable
    // stylesheet is a pure CSSOM object — exempt from CSP — and still covers nodes
    // added after injection.
    private static let hideChromeJS = """
    (function () {
      var sheet = new CSSStyleSheet();
      sheet.replaceSync('.legal-shell > h1, .bandpage > .band, .bandpage > footer{display:none !important;}' +
        '.bandpage > main{padding-top:32px !important;padding-bottom:32px !important;}');
      document.adoptedStyleSheets = document.adoptedStyleSheets.concat(sheet);
    })();
    """

    func makeCoordinator() -> Coordinator {
        Coordinator(page: requestURL, isLoading: $isLoading, failed: $failed, onOpenDoc: onOpenDoc)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.userContentController.addUserScript(
            WKUserScript(source: Self.hideChromeJS, injectionTime: .atDocumentStart, forMainFrameOnly: true)
        )

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        // Match the app surface while the page is blank — kills the white flash and
        // the slight seam against the page background.
        webView.isOpaque = false
        webView.backgroundColor = surface
        webView.scrollView.backgroundColor = surface
        if let requestURL {
            webView.load(URLRequest(url: requestURL))
        }
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        // A Retry tap bumps reloadToken; re-issue the original request (reload() is a
        // no-op when the prior navigation never committed, e.g. offline at first load).
        if reloadToken != context.coordinator.lastReloadToken {
            context.coordinator.lastReloadToken = reloadToken
            if let requestURL {
                uiView.load(URLRequest(url: requestURL))
            }
        }
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        private let page: URL?
        private let isLoading: Binding<Bool>
        private let failed: Binding<Bool>
        private let onOpenDoc: (String) -> Void
        var lastReloadToken = 0

        init(page: URL?, isLoading: Binding<Bool>, failed: Binding<Bool>, onOpenDoc: @escaping (String) -> Void) {
            self.page = page
            self.isLoading = isLoading
            self.failed = failed
            self.onOpenDoc = onOpenDoc
        }

        // Dispatch async so we never mutate SwiftUI state during a view update.
        private func setLoading(_ value: Bool) {
            DispatchQueue.main.async { self.isLoading.wrappedValue = value }
        }

        private func setFailed(_ value: Bool) {
            DispatchQueue.main.async { self.failed.wrappedValue = value }
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let target = navigationAction.request.url else {
                decisionHandler(.allow)
                return
            }
            // The screen's own page, since the contact form isn't a legal doc, and the form's
            // plain post when its script didn't load.
            if navigationAction.navigationType == .other && target == page
                || navigationAction.navigationType == .formSubmitted {
                decisionHandler(.allow)
                return
            }
            // Host-checked: the path alone would also match another site's /privacy.
            if PB.legalDocUrl(target.absoluteString) != nil {
                // A tap on the cross-link to the other legal doc opens it as its own
                // pushed screen, so the system Back button returns here. The initial
                // page load (navigationType .other) just loads in place.
                if navigationAction.navigationType == .linkActivated {
                    let destination = target.absoluteString
                    DispatchQueue.main.async { self.onOpenDoc(destination) }
                    decisionHandler(.cancel)
                } else {
                    decisionHandler(.allow)
                }
            } else {
                // External references (e.g. the linked data-protection authority), the
                // site's home link, and non-web schemes like mailto:/tel: (which
                // WKWebView can't render and would surface an error page for) are handed
                // to the system app (browser/mail/dialer).
                UIApplication.shared.open(target)
                decisionHandler(.cancel)
            }
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationResponse: WKNavigationResponse,
                     decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
            if let http = navigationResponse.response as? HTTPURLResponse,
               shouldRetryDocument(mainFrame: navigationResponse.isForMainFrame, status: http.statusCode) {
                reportLoadFailure()
                decisionHandler(.cancel)
            } else {
                decisionHandler(.allow)
            }
        }

        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
            reportLoadFailure()
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            setLoading(true)
            setFailed(false)  // a fresh load (incl. Retry) clears any prior error
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            setLoading(false)
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            reportLoadFailure(error)
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            reportLoadFailure(error)
        }

        // A real load failure (offline, host unreachable, TLS/timeout) surfaces the
        // error state; a deliberately-cancelled navigation (external links, the
        // cross-doc push) is not one.
        private func reportLoadFailure(_ error: Error? = nil) {
            setLoading(false)
            if let error, isDeliberateNavigationCancellation(error) { return }
            setFailed(true)
        }
    }
}
