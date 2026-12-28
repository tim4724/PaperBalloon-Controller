import Foundation

enum GameHostJS {
    /// Document-start user script (all frames): defines
    /// `window.PaperBalloonHost` with the player's name, `supportsRoomLost()` and bridge methods
    /// posting `{type, value}` to `window.webkit.messageHandlers.pbHost`, and polyfills
    /// `navigator.vibrate` over the same channel (CONTRACT.md §11) — WebKit ships no
    /// Vibration API, which is why a game's haptics are silent on iOS but not on
    /// Android. Idempotent — the shim must exist on every page load/navigation, but
    /// never redefine an already-installed bridge.
    ///
    /// `setBackMode` and `setOrientation` narrow to their legal keywords here, so the
    /// native side sees the contract's strict comparison (Android narrows in its bridge
    /// methods) rather than JS truthiness.
    /// `vibrate` likewise normalizes to the spec's millisecond array and returns the
    /// spec's boolean, so a page sees the same shape and return type as the real API.
    ///
    /// `name` is baked in — WebKit has no synchronous page→app call — so the host
    /// rebuilds this script after a rename. Every `editName()` reaches the launcher and
    /// gets its own Promise; the launcher answers them in order through
    /// `__pbNameResult(name | null)`, which also updates `name` in place.
    static func bridgeShim(name: String) -> String {
        """
    (function () {
      if (window.PaperBalloonHost) { return; }
      var name = \(jsString(name));
      var waiting = [];
      window.__pbNameResult = function (result) {
        var done = waiting.shift();
        if (typeof result === 'string') { name = result; }
        if (done) { done(typeof result === 'string' ? result : null); }
      };
      function post(type, value) {
        try {
          window.webkit.messageHandlers.pbHost.postMessage({
            type: type,
            value: value == null ? null : String(value)
          });
        } catch (e) {}
      }
      window.PaperBalloonHost = {
        get name() { return name; },
        editName: function () {
          return new Promise(function (resolve) {
            waiting.push(resolve);
            post('editName', null);
          });
        },
        supportsRoomLost: function () { return true; },
        gameEnded: function (reason) { post('gameEnded', reason); },
        leave: function () { post('leave', null); },
        setBackMode: function (mode) {
          post('setBackMode', mode === 'page' || mode === 'leave' ? mode : 'off');
        },
        setOrientation: function (mode) {
          post('setOrientation', mode === 'landscape' ? 'landscape' : 'portrait');
        },
        haptic: function (primitive, scale) {
          // Android's typed JS bridge turns a non-number into 0 but passes NaN through;
          // mirror it so the same call plays (or doesn't) on both.
          post('haptic', String(primitive) + ',' + (typeof scale === 'number' ? scale : 0));
        },
        hapticComposition: function (steps) {
          // A §12 sequence flattened to `primitive,scale,delay;…`; a non-array is nothing.
          // The native side is authoritative and re-checks every field — keep the step
          // cap in step with parseHapticComposition.
          if (!Array.isArray(steps)) { return; }
          post('hapticComposition', steps.slice(0, 32).map(function (s) {
            s = s || {};
            return String(s.primitive) + ',' + (typeof s.scale === 'number' ? s.scale : 0) +
              ',' + (typeof s.delay === 'number' ? s.delay : 0);
          }).join(';'));
        }
      };
      try {
        navigator.vibrate = function (pattern) {
          var list = Array.isArray(pattern) ? pattern : [pattern];
          var out = [];
          // Entry count and per-entry milliseconds mirror parseVibrationPattern's caps
          // (CONTRACT.md §11). Two languages, no shared constant: the native side is
          // authoritative and re-checks everything — keep these in step with it.
          for (var i = 0; i < list.length && i < 128; i++) {
            var ms = Math.round(Number(list[i]));
            if (!isFinite(ms) || ms < 0) { return false; }
            out.push(Math.min(ms, 5000));
          }
          post('vibrate', out.join(','));
          return true;
        };
      } catch (e) {}
    })();
    """
    }

    /// Document-start user script (main frame only): posts one `__firstFrame` after
    /// DOMContentLoaded plus two rAF turns — i.e. once the compositor has actually
    /// produced a frame with the page's content. Drives the "Joining…" cover fade
    /// (WKWebView has no native first-paint callback). DOMContentLoaded, not load: a
    /// hanging subresource must not keep the cover up after the UI has rendered. The
    /// handler reference is captured before any page code runs, so a page clobbering
    /// `window.webkit` can't break the signal. Launcher-injected and NOT part of the
    /// contract: games never send it, and a page spoofing it merely fades the cover
    /// early.
    static let firstFrameSignal = """
    (function () {
      var handler = window.webkit.messageHandlers.pbHost;
      function signal() {
        requestAnimationFrame(function () {
          requestAnimationFrame(function () {
            try { handler.postMessage({ type: '__firstFrame' }); } catch (e) {}
          });
        });
      }
      if (document.readyState !== 'loading') { signal(); }
      else { document.addEventListener('DOMContentLoaded', signal, { once: true }); }
    })();
    """

    /// Evaluated on UIApplication.didEnterBackground, inside the grace window
    /// before the web content process suspends (CONTRACT.md §7).
    ///
    /// Why (iOS-only quirk, no Android mirror of the underlying problem):
    /// WKWebView's networking runs in a separate system process that keeps the
    /// game's relay WebSocket alive — answering protocol-level pings — for as long
    /// as the suspended app lives, so the relay sees a connected player long after
    /// the user went home. On Android the OS freezes the whole app process and the
    /// relay times the player out. No engine fires `pagehide` on backgrounding, but
    /// games already close their socket in a `pagehide` handler (the bfcache path
    /// this event exists for), so a synthetic persisted pagehide is the
    /// standards-shaped way to say "stop now".
    ///
    /// A fast trip home and back can leave WebKit visible the whole time.
    /// Any real visibility transition takes over the reconnect from the fallback.
    static let dispatchPageHide = """
        if (document.visibilityState === 'visible') {
          window.__pbResumePending = true;
          document.addEventListener('visibilitychange', function () {
            delete window.__pbResumePending;
          }, { capture: true, once: true });
        }
        window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: true }));
        """

    static let resumeIfStillVisible = """
        if (window.__pbResumePending && document.visibilityState === 'visible') {
          document.dispatchEvent(new Event('visibilitychange', { bubbles: true }));
        }
        """

    /// Settles the page's pending `editName()` Promise (CONTRACT.md §2): the saved name, or
    /// null when the sheet was dismissed.
    static func nameResult(_ name: String?) -> String {
        "window.__pbNameResult && window.__pbNameResult(\(name.map(jsString) ?? "null"));"
    }

    /// A Swift string as a JS string literal (JSON-encoded, so quotes and escapes are safe).
    private static func jsString(_ value: String) -> String {
        String(data: (try? JSONEncoder().encode(value)) ?? Data(), encoding: .utf8) ?? "\"\""
    }

    /// Read once, when the page opens the name sheet (CONTRACT.md §2):
    /// `<meta name="theme-color">` (first one whose `media` matches) for the surface, and
    /// the CSS `accent-color` of `<html>` for the accent — `auto` (unset) reads as none.
    /// Both normalized to rgb() by computed style; CSS.supports() first, because an
    /// invalid color would fall back to the inherited one.
    static let readSheetColors = """
    (function () {
      function rgb(value) {
        if (!value || !CSS.supports('color', value)) return null;
        var probe = document.createElement('div');
        probe.style.color = value;
        document.documentElement.appendChild(probe);
        var color = getComputedStyle(probe).color;
        probe.remove();
        return color;
      }
      var metas = document.querySelectorAll('meta[name="theme-color"]');
      var meta = null;
      for (var i = 0; i < metas.length && !meta; i++) {
        var media = metas[i].getAttribute('media');
        if (!media || matchMedia(media).matches) meta = metas[i];
      }
      var accent = getComputedStyle(document.documentElement).accentColor;
      return { surface: rgb(meta && meta.getAttribute('content')),
               accent: accent === 'auto' ? null : rgb(accent) };
    })();
    """

    /// The color-scheme meta observer (CONTRACT.md §4), evaluated after each page load.
    /// Posts whether the page is dark straight to the `pbHost` handler — not through
    /// `PaperBalloonHost`, which is the games' API — immediately
    /// and on every change — head mutations via MutationObserver, plus system scheme
    /// flips (`light dark` follows the system). Pushes are deduped. No meta reads as
    /// light, the web's own default. Idempotent: re-running on a document that already
    /// has the observer re-checks and pushes only a change.
    static let watchPageScheme = """
    (function () {
      if (window.__pbSchemePush) { window.__pbSchemePush(); return; }
      var handler = window.webkit.messageHandlers.pbHost;
      var systemDark = window.matchMedia('(prefers-color-scheme: dark)');
      var last = null;
      function push() {
        var meta = document.querySelector('meta[name="color-scheme"]');
        var schemes = ((meta && meta.getAttribute('content')) || '').toLowerCase().split(/\\s+/);
        var dark = schemes.indexOf('dark') >= 0 && (schemes.indexOf('light') < 0 || systemDark.matches);
        if (dark === last) return;
        last = dark;
        handler.postMessage({ type: '__scheme', value: String(dark) });
      }
      window.__pbSchemePush = push;
      if (document.head) new MutationObserver(push).observe(document.head,
        { childList: true, subtree: true, attributes: true, attributeFilter: ['content', 'name'] });
      systemDark.addEventListener('change', push);
      push();
    })();
    """
}
