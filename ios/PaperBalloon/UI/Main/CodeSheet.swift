import Observation
import SwiftUI

// MARK: - CodeSheet

/// A code entry in progress, shared by the sheet and the screen resolving its code: a
/// class the sheet observes, since a sheet's content doesn't track its presenter's state.
@MainActor @Observable final class CodeEntry: Identifiable {
    var loading = false
    var error: String?
}

/// Six boxes share one text field. The sixth character submits the code. A full
/// pasted code replaces partial input after trimming, and a pasted link works like
/// a scan. Invalid or overlong edits nudge the row and preserve the previous input.
/// While loading, the field keeps focus and ignores edits. A relay error shakes
/// and clears the row for another attempt.
struct CodeSheet: View {
    let entry: CodeEntry
    let onSubmit: (String) -> Void

    /// The field's text, which shows a rejected edit for a frame before `accept` undoes it.
    @State private var code = ""
    /// What the boxes show: only what `accept` let through.
    @State private var shown = ""
    @State private var shakes = 0
    @State private var shakeWidth: CGFloat = 0
    @FocusState private var focused: Bool
    @Environment(\.pbPalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("Enter room code")
                .font(.title3.weight(.semibold))
                .foregroundStyle(palette.onSurface)
            boxes
            // The hint keeps its room under whatever stands in for it, so the sheet never
            // changes height.
            ZStack(alignment: .topLeading) {
                Text("Start a game on your TV or in your browser, then enter the code it shows.")
                    .opacity(entry.loading || entry.error != nil ? 0 : 1)
                if entry.loading {
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("Joining…")
                    }
                } else if let error = entry.error {
                    Text(error).foregroundStyle(palette.error)
                }
            }
            .font(.pbBodyMedium)
            .foregroundStyle(palette.onSurfaceVariant)
            .animation(.easeOut(duration: 0.2), value: entry.error)
        }
        .padding(.horizontal, 20)
        .padding(.top, 24)
        .padding(.bottom, 28)
        .onAppear { focused = true }
        .onChange(of: entry.error) { _, error in
            guard let error else { return }
            AccessibilityNotification.Announcement(error).post()
            shake(12)
            // A fresh start rather than hunting for the wrong character.
            shown = ""
            code = ""
        }
    }

    private var boxes: some View {
        HStack(spacing: 8) {
            ForEach(0..<PB.roomCodeLength, id: \.self) { i in
                CodeBox(
                    character: i < shown.count ? shown[shown.index(shown.startIndex, offsetBy: i)] : nil,
                    active: focused && !entry.loading && i == shown.count,
                    failed: entry.error != nil
                )
            }
        }
        .accessibilityHidden(true)
        // The field the boxes stand for: over them, so a tap focuses it and a long press
        // offers Paste, but drawn clear, caret and all.
        .overlay {
            TextField("", text: $code)
                .focused($focused)
                .accessibilityLabel(String(localized: "Room code"))
                // A Base58 code is not a word: ASCII layout, no capitalization,
                // correction or predictions.
                .keyboardType(.asciiCapable)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .foregroundStyle(.clear)
                .tint(.clear)
                .onChange(of: code) { _, new in accept(new) }
        }
        .keyframeAnimator(initialValue: 0.0, trigger: shakes) { row, x in
            row.offset(x: x)
        } keyframes: { _ in
            KeyframeTrack {
                for (i, x) in [-1.0, 1, -0.8, 0.8, -0.4, 0].enumerated() {
                    CubicKeyframe(x * shakeWidth, duration: i == 0 ? 0.05 : 0.07)
                }
            }
        }
    }

    private func accept(_ new: String) {
        guard new != shown else { return }
        // Keep focus and the keyboard while the directory answers.
        guard !entry.loading else { code = shown; return }
        guard let edit = roomCodeEdit(old: shown, new: new) else {
            code = shown
            shake(5)
            return
        }
        shown = edit.shown
        if new != shown { code = shown }
        entry.error = nil
        if let input = edit.submit { onSubmit(input) }
    }

    private func shake(_ width: CGFloat) {
        guard !reduceMotion else { return }
        shakeWidth = width
        shakes += 1
    }
}

/// One character's box: it pops in when typed; the next box to fill carries a blinking
/// caret.
private struct CodeBox: View {
    let character: Character?
    let active: Bool
    let failed: Bool

    @Environment(\.pbPalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        RoundedRectangle(cornerRadius: 12, style: .continuous)
            .fill(palette.surfaceContainerHighest)
            .overlay {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(failed ? palette.error : active ? palette.primary : .clear, lineWidth: 2)
            }
            .frame(height: 58)
            .overlay {
                if let character {
                    Text(String(character))
                        .font(.system(size: 28, weight: .semibold, design: .monospaced))
                        .foregroundStyle(palette.onSurface)
                        .transition(reduceMotion ? .identity : .scale(scale: 0.4).combined(with: .opacity))
                } else if active && reduceMotion {
                    Capsule().fill(palette.primary).frame(width: 2, height: 26)
                } else if active {
                    PhaseAnimator([true, false]) { on in
                        Capsule()
                            .fill(palette.primary)
                            .frame(width: 2, height: 26)
                            .opacity(on ? 1 : 0)
                    } animation: { _ in .easeInOut(duration: 0.45) }
                }
            }
            .animation(reduceMotion ? nil : .spring(response: 0.3, dampingFraction: 0.55), value: character)
            .animation(.easeOut(duration: 0.15), value: active)
            .animation(.easeOut(duration: 0.15), value: failed)
    }
}
