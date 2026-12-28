import WebKit

extension GameWebView {
    /// The bridge must exist before load or the page won't see it.
    static func installUserScripts(in controller: WKUserContentController, name: String) {
        controller.addUserScript(
            WKUserScript(source: GameHostJS.bridgeShim(name: name), injectionTime: .atDocumentStart, forMainFrameOnly: false)
        )
        controller.addUserScript(
            WKUserScript(source: GameHostJS.firstFrameSignal, injectionTime: .atDocumentStart, forMainFrameOnly: true)
        )
    }
}

extension GameWebView.Coordinator: WKScriptMessageHandler {
    /// The game→launcher half of the contract. All arguments are untrusted page input.
    func userContentController(_ userContentController: WKUserContentController,
                               didReceive message: WKScriptMessage) {
        guard message.name == "pbHost",
              let body = message.body as? [String: Any],
              let type = body["type"] as? String
        else { return }
        switch type {
        case "__firstFrame":
            // Launcher-injected (firstFrameSignal), not a contract message: the
            // page's first composited frame is up — fade the "Joining…" cover.
            parent.onLoaded()
        case "gameEnded":
            guard !didEnd else { return }
            didEnd = true
            parent.onGameEnd(body["value"] as? String)  // null tolerated → generic message
        case "leave":
            // The page's own close (§3). Shares gameEnded's fire-once latch:
            // whichever comes first exits, the other is ignored.
            guard !didEnd else { return }
            didEnd = true
            parent.onLeave()
        case "setBackMode":
            // Not fire-once: games switch repeatedly (a dialog opening and closing).
            // The shim already narrowed it to the three modes; a non-string is off.
            parent.onBackMode((body["value"] as? String) ?? "off")
        case "editName":
            // Not fire-once: the player may rename any number of times.
            hostedWebView?.evaluateJavaScript(GameHostJS.readSheetColors) { [weak self] result, _ in
                self?.parent.onEditName(parseSheetColors(result))
            }
        case "__scheme":
            // Launcher-injected (watchPageScheme), not a contract message.
            parent.onSchemeChanged((body["value"] as? String) == "true")
        case "vibrate":
            // Not fire-once, and the highest-rate message on the bridge — a
            // controller buzzes on nearly every tap.
            haptics.play(parseVibrationPattern(body["value"] as? String))
        case "haptic":
            // Same rate as vibrate — the §12 path for the same taps.
            if let haptic = parseHaptic(body["value"] as? String) {
                haptics.play(haptic.primitive, scale: haptic.scale)
            }
        case "hapticComposition":
            // §12's timed sequence; a held control re-issues one every second or
            // so. Empty is the contract's stop; a sequence with no valid step plays
            // nothing and leaves the current haptic alone, like an unknown name above.
            let value = body["value"] as? String ?? ""
            if value.isEmpty { haptics.stop() } else { haptics.play(parseHapticComposition(value)) }
        case "setOrientation":
            // Not fire-once: a game may run its lobby portrait and its match
            // landscape. The shim already narrowed to the two legal keywords.
            orientationAsked = true
            parent.onLandscape((body["value"] as? String) == "landscape")
        default:
            break
        }
    }
}

/// Maps the untrusted, web-supplied session-end reason to player-facing copy.
/// Unknown values must be tolerated, never crash/ignore.
func gameEndMessage(_ reason: String?) -> String {
    switch reason {
    case "room_not_found": return String(localized: "Room not found")
    case "room_lost": return String(localized: "Connection lost. Scan your QR code on the big screen to rejoin.")
    case "game_full": return String(localized: "Room is full")
    case "replaced": return String(localized: "You joined from another device")
    default: return String(localized: "The party ended")
    }
}

/// Bridge input is untrusted page data, and the shim's own clamping is no guarantee —
/// a page can post to `pbHost` directly. Comma-separated milliseconds, alternating
/// vibrate/pause (the Vibration API's pattern shape); empty is its cancel call.
/// A malformed entry keeps the valid prefix rather than dropping the buzz entirely.
/// Both the entry count and the total run time are capped: nothing a page sends may
/// leave the phone shaking after the tap that caused it. The entry cap is above
/// Chromium's 99, so no pattern Android's WebView plays is cut short here by its length.
func parseVibrationPattern(_ csv: String?) -> [Int] {
    guard let csv, !csv.isEmpty, csv.utf16.count <= 1024 else { return [] }
    var pattern: [Int] = []
    var total = 0
    for field in csv.split(separator: ",", omittingEmptySubsequences: false) {
        guard pattern.count < 128, total < 5000, let milliseconds = Int(field), milliseconds >= 0
        else { break }
        let clamped = min(milliseconds, 5000 - total)
        pattern.append(clamped)
        total += clamped
    }
    return pattern
}

/// `PaperBalloonHost.haptic(primitive, scale)` as the shim posts it: `<primitive>,<scale>`.
/// Untrusted like the rest: an unknown primitive or a NaN/infinite scale plays nothing,
/// and the scale is clamped to 0–1 (CONTRACT.md §12).
func parseHaptic(_ value: String?) -> (primitive: HapticPrimitive, scale: Double)? {
    guard let value, value.utf16.count <= 64 else { return nil }
    let fields = value.split(separator: ",", omittingEmptySubsequences: false)
    guard fields.count == 2, let primitive = HapticPrimitive(rawValue: String(fields[0])),
          let scale = Double(fields[1]), scale.isFinite
    else { return nil }
    return (primitive, min(max(scale, 0), 1))
}

/// `PaperBalloonHost.hapticComposition(steps)` as the shim posts it: `primitive,scale,delay;…`.
/// Untrusted like a §11 pattern: the valid prefix plays, and both the step count and the
/// run time (rests plus the primitives' own lengths) are capped, so nothing a page sends
/// leaves the phone shaking after the tap that caused it. Mirrors
/// `GameHaptics.parseComposition` on Android, down to the whole-millisecond clock, so the
/// same sequence is cut at the same step on both.
func parseHapticComposition(_ value: String?) -> [HapticStep] {
    guard let value, !value.isEmpty, value.utf16.count <= 2048 else { return [] }
    var steps: [HapticStep] = []
    var runMillis = 0
    for field in value.split(separator: ";", omittingEmptySubsequences: false) {
        guard steps.count < 32 else { break }
        let parts = field.split(separator: ",", omittingEmptySubsequences: false)
        // The range check comes before the Int conversion, which traps out of range.
        guard parts.count == 3, let primitive = HapticPrimitive(rawValue: String(parts[0])),
              let scale = Double(parts[1]), scale.isFinite,
              let delay = Double(parts[2]), delay >= 0, delay <= 5000
        else { break }
        let delayMillis = Int(delay.rounded())
        runMillis += delayMillis + Int((primitive.duration * 1000).rounded())
        guard runMillis <= 5000 else { break }
        steps.append(HapticStep(primitive: primitive, scale: min(max(scale, 0), 1),
                                delay: TimeInterval(delayMillis) / 1000))
    }
    return steps
}
