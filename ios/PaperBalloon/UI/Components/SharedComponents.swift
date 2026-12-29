import SwiftUI
import UIKit

// MARK: - ProminentGlassButton

/// A prominent action on tinted glass where the OS has it (iOS 26), matching the glass
/// close beside it; the filled button before.
struct ProminentGlassButton: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.buttonStyle(.glassProminent)
        } else {
            content.buttonStyle(.borderedProminent)
        }
    }
}

// MARK: - GlassCloseButton

/// The launcher's own close: an X on Liquid Glass on iOS 26, on a plain circle before.
struct GlassCloseButton: View {
    let label: String
    let action: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        Button(action: action) {
            let glyph = Image(systemName: "xmark")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.onSurface)
                .frame(width: 44, height: 44)
            Group {
                if #available(iOS 26.0, *) {
                    glyph.glassEffect(.regular.interactive(), in: Circle())
                } else {
                    glyph.background(Color(uiColor: .tertiarySystemFill), in: Circle())
                }
            }
            .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

// MARK: - PuckButton

/// A white glyph on a constant dark puck, so a control over live video reads on any
/// frame.
struct PuckButton: View {
    let systemName: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 44, height: 44)
                .background(Color.black.opacity(0.35), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

// MARK: - RetryCover

/// HTTP errors complete a navigation, but the main document still needs Retry.
func shouldRetryDocument(mainFrame: Bool, status: Int) -> Bool {
    mainFrame && status >= 400
}

/// Opaque "couldn't reach the server / try again" cover shown over a dead WebView
/// (host unreachable) — same copy and shape in the game host and the legal doc
/// viewer. The fill differs (a live game's surface vs the screen background), so the
/// caller passes both it and its content color; the button follows the palette accent.
struct RetryCover: View {
    let background: Color
    let foreground: Color
    let onRetry: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        ZStack {
            background.ignoresSafeArea()
            VStack(spacing: 24) {
                // Short form — the Retry button already says "try again".
                Text(String(localized: "Couldn’t reach the server."))
                    .font(.pbBodyLarge)
                    .foregroundStyle(foreground)
                    .multilineTextAlignment(.center)
                Button(action: onRetry) {
                    // The label must pair with the fill: the system's default white is
                    // invisible on the dark palette's near-white primary.
                    Text(String(localized: "Try again"))
                        .font(.pbTitleMedium)
                        .foregroundStyle(palette.onPrimary)
                }
                .modifier(ProminentGlassButton())
                .controlSize(.large)
                .tint(palette.primary)
            }
            .padding(.horizontal, 32)
        }
    }
}

// MARK: - JoiningCover

/// "Joining…" cover over a page that hasn't painted yet: home shows it while the relay
/// resolves a code, the game host while the controller loads, so one join reads as a
/// single loading screen. The fill differs (a themed game surface vs the screen
/// background), so the caller passes it and its content color — as does the message:
/// home hasn't discovered the game yet, the host names it.
struct JoiningCover: View {
    let message: String
    let background: Color
    let foreground: Color

    var body: some View {
        background
            .ignoresSafeArea()
            .overlay {
                VStack(spacing: 16) {
                    ProgressView()
                    Text(message)
                        .font(.pbBodyMedium)
                        .foregroundStyle(foreground)
                }
            }
    }
}

// MARK: - ArtCache

/// Process-wide memoized async decode of artwork, keyed by manifest art path:
/// the bundled copy when one ships (assets are flattened into the bundle root, so
/// lookup uses lastPathComponent only), else the ArtworkCache copy downloaded from
/// the manifest URL. Both lookups key on the URL/name, never on content, so a
/// changed image must ship under a new file name (see README).
@MainActor enum ArtCache {
    private static let posterCeiling = CGSize(width: 1280, height: 720)
    private static var maxPixelSize = posterCeiling
    private static var images: [String: UIImage] = [:]
    /// A cooldown for new requests. A visible placeholder never polls for artwork.
    private static var failures: [String: Date] = [:]
    private static let retryAfter: TimeInterval = 60
    private static var inFlight: [String: Task<UIImage?, Never>] = [:]

    /// Synchronous accessor: non-nil only after a successful decode has been memoized.
    static func cached(forArt path: String) -> UIImage? {
        images[path]
    }

    /// Main-actor bookkeeping lets SwiftUI read a hit synchronously. All file
    /// access and image processing stays in the shared background task.
    static func uiImage(forArt path: String) async -> UIImage? {
        if let image = images[path] { return image }
        if let failed = failures[path], Date.now.timeIntervalSince(failed) < retryAfter { return nil }
        if let task = inFlight[path] { return await task.value }
        let task = Task.detached(priority: .userInitiated) { [maxPixelSize] in
            await decode(artPath: path, maxPixelSize: maxPixelSize)
        }
        inFlight[path] = task
        let image = await task.value
        inFlight[path] = nil
        if let image {
            images[path] = image
        } else {
            failures[path] = .now
        }
        return image
    }

    /// One full screen width covers both cards and sheets on 2× phones.
    /// Round up to a 16:9 size. Keep 720p on 3× screens, including the Duo.
    static func posterLimit(width: CGFloat, scale: CGFloat) -> CGSize {
        guard scale < 3, width > 0 else { return posterCeiling }
        let units = min(posterCeiling.width / 16, ceil(width * scale / 16))
        return CGSize(width: units * 16, height: units * 9)
    }

    static func prewarm(_ games: [Game], screen: UIScreen) {
        maxPixelSize = posterLimit(width: screen.bounds.width, scale: screen.scale)
        for game in games {
            guard let art = game.art else { continue }
            Task { _ = await uiImage(forArt: art) }
        }
    }

    nonisolated private static func decode(artPath: String, maxPixelSize: CGSize) async -> UIImage? {
        if let data = bundledData(artPath: artPath) {
            return decode(data: data, maxPixelSize: maxPixelSize)
        }
        // Not shipped in this build — the served manifest introduced or
        // re-versioned it. Pull it through the URL-keyed disk cache.
        guard let url = remoteArtURL(artPath),
              let file = await ArtworkCache.fetch(url),
              let data = try? Data(contentsOf: file)
        else { return nil }
        return decode(data: data, maxPixelSize: maxPixelSize)
    }

    nonisolated private static func bundledData(artPath: String) -> Data? {
        let file = (artPath as NSString).lastPathComponent
        let name = (file as NSString).deletingPathExtension
        let ext = (file as NSString).pathExtension
        guard
            !name.isEmpty,
            let url = Bundle.main.url(forResource: name, withExtension: ext.isEmpty ? nil : ext)
        else { return nil }
        return try? Data(contentsOf: url)
    }

    nonisolated static func decode(data: Data, maxPixelSize: CGSize) -> UIImage? {
        guard let image = UIImage(data: data) else { return nil }   // WebP decodes natively on iOS 17
        // UIImage(data:) only parses the header — without forcing it here, the
        // bitmap decode happens lazily inside the main thread's first CA commit,
        // defeating this off-main task. preparingThumbnail also downsamples
        // (aspect-preserving) in the same pass.
        if image.size.width > maxPixelSize.width || image.size.height > maxPixelSize.height {
            // A failed thumbnail leaves the placeholder. Decoding the full image
            // here could exceed the poster memory limit by an arbitrary amount.
            return image.preparingThumbnail(of: maxPixelSize)
        }
        return image.preparingForDisplay() ?? image
    }
}

// MARK: - GameArt

/// Cover art for a game, or an accent-gradient fallback when art is missing / fails to decode.
struct GameArt: View {
    let game: Game

    @Environment(\.pbPalette) private var palette
    @State private var image: UIImage?
    @State private var decodeFailed = false

    init(game: Game) {
        self.game = game
        if let art = game.art {
            _image = State(initialValue: ArtCache.cached(forArt: art))
        }
    }

    var body: some View {
        Rectangle()
            .fill(palette.surfaceVariant)
            .overlay {
                if let image {
                    Image(uiImage: image)
                        .resizable()
                        .scaledToFill()
                } else if game.art == nil || decodeFailed {
                    fallbackGradient
                }
            }
            .clipped()
            .accessibilityHidden(true)
            // Not only while there is no image: a refreshed manifest can rename the art
            // under a card that keeps its identity.
            .task(id: game.art) {
                decodeFailed = false
                guard let art = game.art else { image = nil; return }
                if let cached = ArtCache.cached(forArt: art) { image = cached; return }
                let loaded = await ArtCache.uiImage(forArt: art)
                guard !Task.isCancelled else { return }
                image = loaded
                decodeFailed = loaded == nil
            }
    }

    private var fallbackGradient: LinearGradient {
        LinearGradient(
            colors: [game.accentColor.opacity(0.50), game.accentColor.opacity(0.14)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }
}

// MARK: - GameIcon

/// A game's square brand mark — the manifest `icon`, not the 16:9 cover (a poster crop is
/// unreadable this small). Falls back to the TV glyph for a game with no icon, or an
/// advert that resolved to an unknown launcher subdomain. The mark fills the tile and is
/// clipped to it: icons ship in their own app-icon frame (rounded square, own backdrop),
/// so a plate underneath would only show as a ring around a frame.
struct GameIcon: View {
    let icon: String?
    let size: CGFloat

    @State private var image: UIImage?
    @Environment(\.pbPalette) private var palette

    init(icon: String?, size: CGFloat = 48) {
        self.icon = icon
        self.size = size
        if let icon {
            _image = State(initialValue: ArtCache.cached(forArt: icon))
        }
    }

    var body: some View {
        Group {
            if let image {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .frame(width: size, height: size)
                    .clipShape(RoundedRectangle(cornerRadius: size / 4, style: .continuous))
            } else {
                Image(systemName: "tv")
                    .font(.system(size: size * 0.54))
                    .foregroundStyle(palette.onSurface)
                    .frame(width: size, height: size)
            }
        }
        .accessibilityHidden(true)
        // Re-read on every icon change: a card slot can switch games under the same view
        // (the rejoin card going from one room to another), and keeping a loaded image
        // would show the previous game's icon.
        .task(id: icon) {
            guard let icon else { image = nil; return }
            image = ArtCache.cached(forArt: icon)
            guard image == nil else { return }
            let loaded = await ArtCache.uiImage(forArt: icon)
            if !Task.isCancelled { image = loaded }
        }
    }
}

// MARK: - StepRow

/// Numbered instruction row: 28pt circle + body text.
struct StepRow: View {
    let number: Int
    let text: String

    @Environment(\.pbPalette) private var palette

    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                // Quiet, so Scan is the sheet's one solid button.
                Circle()
                    .fill(palette.surfaceContainerHighest)
                    .frame(width: 28, height: 28)
                Text("\(number)")
                    .font(.pbLabelLarge)
                    .foregroundStyle(palette.onSurface)
            }
            Text(text)
                .font(.pbBodyLarge)
                .foregroundStyle(palette.onSurface)
        }
    }
}

// MARK: - JoinButtons

/// The two join actions in one row: scan, and the keyboard for a typed code. The home dock
/// and a playable game's info sheet, so joining looks the same wherever it's offered.
struct JoinButtons: View {
    let onScan: () -> Void
    let onEnterCode: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        HStack(spacing: 12) {
            ScanButton(action: onScan)
            Button(action: onEnterCode) {
                Image(systemName: "keyboard")
                    .font(.system(size: 20, weight: .medium))
                    .foregroundStyle(palette.onSurface)
                    .frame(width: 56, height: 56)
                    .background(palette.ghost, in: Circle())
                    .overlay(Circle().strokeBorder(palette.ghostLine, lineWidth: 1.5))
            }
            .buttonStyle(PressableCardButtonStyle())
            .accessibilityLabel("Enter code manually")
        }
    }
}

// MARK: - ScanButton

/// The one primary action: scan. The lead of JoinButtons. A flat 56pt pill, like Android's:
/// solid, so the cards scrolling behind the dock can't change its colour.
struct ScanButton: View {
    let action: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        Button(action: action) {
            Label("Scan code", systemImage: "qrcode.viewfinder")
                .font(.pbTitleMedium)
                .foregroundStyle(palette.onAction)
                .multilineTextAlignment(.center)
                .padding(.vertical, 13)
                .frame(maxWidth: .infinity, minHeight: 56)
                .background(palette.action, in: Capsule())
        }
        .buttonStyle(PressableCardButtonStyle())
    }
}

// MARK: - SecondaryButton

/// The secondary action beside the one coral primary: the system bordered button,
/// which inherits the global ink tint, sized to match the primary.
struct SecondaryButton<Label: View>: View {
    let action: () -> Void
    @ViewBuilder let label: () -> Label

    var body: some View {
        Button(action: action) {
            label()
                .font(.pbTitleMedium)
                .frame(maxWidth: .infinity)
        }
        .buttonStyle(.bordered)
        .controlSize(.large)
    }
}

// MARK: - StatusTag

/// A quiet pill beside a game's name: Beta or Coming soon. A live game has no tag at all.
/// Used by the home cards.
struct StatusTag: View {
    let game: Game

    @Environment(\.pbPalette) private var palette

    var body: some View {
        if !game.isPlayable || game.isBeta {
            Text(game.isBeta ? LocalizedStringKey("Beta") : "Coming soon")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(palette.onSurface)
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(Capsule().fill(palette.surfaceVariant))
        }
    }
}

// MARK: - PressableCardButtonStyle

/// Card press micro-interaction: spring scale to 0.97 while pressed.
struct PressableCardButtonStyle: ButtonStyle {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.97 : 1.0)
            .animation(reduceMotion ? nil : .spring(response: 0.35, dampingFraction: 0.7), value: configuration.isPressed)
    }
}

// MARK: - AppSheetContainer

/// House-style sheet: opens fully expanded at its content height, no grabber,
/// 28pt corners, one flat colour.
struct AppSheetContainer<Content: View>: View {
    @State private var measuredHeight: CGFloat = 0
    /// A game's theme-color, used as the sheet surface so an in-game sheet reads as
    /// part of the game. Nil keeps the launcher's. Callers pick the light or dark
    /// palette to match it, so the sheet's text stays legible.
    let surfaceTint: Color?
    @ViewBuilder let content: () -> Content

    @Environment(\.pbPalette) private var palette

    var body: some View {
        // The ScrollView engages only when the detent gets clamped below the
        // content height (small displays, large text) — .basedOnSize keeps a
        // fitting sheet from bouncing.
        ScrollView {
            content()
                .frame(maxWidth: .infinity, alignment: .top)
                // Take the content's IDEAL height: the first layout runs at the
                // .medium placeholder, and without this the compressed first layout
                // (truncated text, collapsed aspect-ratio views) self-consistently
                // measures as the final height.
                .fixedSize(horizontal: false, vertical: true)
                .onGeometryChange(for: CGFloat.self) { proxy in
                    proxy.size.height
                } action: { height in
                    measuredHeight = height
                }
        }
        .scrollBounceBehavior(.basedOnSize)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        // Placeholder until the first measurement, which lands after the slide-up
        // starts. It must be a full-size detent: iOS 26 animates a tiny one out of the
        // bottom-left corner.
        .presentationDetents([measuredHeight > 0 ? .height(fittedHeight) : .custom(PlaceholderDetent.self)])
        .presentationDragIndicator(.hidden)
        .presentationCornerRadius(28)
        .presentationBackground(surfaceTint ?? palette.sheet)
        // Each presentation decides its own bars.
        .modifier(HorizontalBars())
    }

    /// The content's height, or on the iPhone Duo all the height there is when the content
    /// nearly fills it: below full height iOS 27.1 draws the status bar into the sheet's
    /// corner on its cover screen, whatever the app asks for (`HorizontalBars`).
    /// Other iPhones keep a sheet as tall as its content, with home showing above it.
    private var fittedHeight: CGFloat {
        let full = PlaceholderDetent.fullHeight
        return RootHostingController.hasHinge && full > 0 && measuredHeight > full - Self.nearlyFull
            ? full : measuredHeight
    }

    /// How near the full height counts as filling it: on the Duo's cover screen a full sheet
    /// gives the status bar its strip across the top back, and a bottom padding on top.
    private static var nearlyFull: CGFloat { 100 }
}

/// Half the height, as `.medium`, while the content is measured — and where the sheet
/// learns its full height, which only a custom detent is told. A static: one app sheet is
/// up at a time, and each opens on this placeholder.
private struct PlaceholderDetent: CustomPresentationDetent {
    nonisolated(unsafe) static var fullHeight: CGFloat = 0

    static func height(in context: Context) -> CGFloat? {
        fullHeight = context.maxDetentValue
        return context.maxDetentValue / 2
    }
}

/// Keeps the status bar and the bar buttons across the top on the iPhone Duo, where iOS
/// 27.1 otherwise moves them into a vertical bar down the side — the launcher is drawn for
/// a phone's top bars. Every presentation decides its own bars, so each one carries this,
/// and the bar never jumps between the side and the top as sheets open (Apple asks for a
/// stable choice).
struct HorizontalBars: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 27.1, *) {
            content.toolbarVerticalBehavior(.disabled)
        } else {
            content
        }
    }
}

private struct WideSheetCard<Content: View>: View {
    let width: CGFloat
    let close: () -> Void
    @ViewBuilder let content: Content

    /// How far a swipe has pulled the card down.
    @State private var pull: CGFloat = 0
    @Environment(\.pbPalette) private var palette

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture(perform: close)
                .accessibilityHidden(true)
            content
                .frame(width: width)
                .background(palette.sheet, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
                .offset(y: pull)
                .gesture(DragGesture()
                    .onChanged { pull = max($0.translation.height, 0) }
                    .onEnded { drag in
                        // A fling or a long pull closes it; anything less springs back.
                        if drag.predictedEndTranslation.height > 160 {
                            close()
                        } else {
                            withAnimation(.spring(duration: 0.3)) { pull = 0 }
                        }
                    })
                // Floats a little above the edge, as iOS's sheets do.
                .padding(.bottom, 8)
                .accessibilityAction(.escape, close)
        }
        .ignoresSafeArea(edges: .bottom)
    }
}

/// iOS can use the first downward drag just to hide the keyboard. Dismiss
/// the sheet on that same pull while leaving taps and horizontal edits alone.
private struct KeyboardSheetDismissal: ViewModifier {
    let close: () -> Void
    @State private var atTop = true

    func body(content: Content) -> some View {
        content
            // A sheet that overflows at large text sizes must still scroll.
            .onGeometryChange(for: Bool.self) { proxy in
                proxy.frame(in: .scrollView).minY >= -1
            } action: { atTop = $0 }
            .contentShape(Rectangle())
            .simultaneousGesture(DragGesture(coordinateSpace: .global).onChanged { drag in
                if atTop, drag.translation.height > max(48, abs(drag.translation.width)) {
                    close()
                }
            })
    }
}

extension View {
    /// An app sheet as a card of our own, `width` wide: on the open Duo held as a book iOS
    /// keeps a real sheet about a portrait phone wide, whatever size it is asked for. It
    /// rises from the bottom over home like one, and a tap beside it,
    /// a swipe down or the escape gesture closes it.
    func wideSheet<Item: Identifiable, Content: View>(
        item: Binding<Item?>,
        width: CGFloat,
        onDismiss: @escaping () -> Void,
        @ViewBuilder content: @escaping (Item) -> Content
    ) -> some View {
        fullScreenCover(item: item, onDismiss: onDismiss) { value in
            WideSheetCard(width: width, close: { item.wrappedValue = nil }) { content(value) }
                .presentationBackground(.clear)
                .modifier(HorizontalBars())
        }
    }

    func keyboardSheet<Item: Identifiable, Content: View>(
        item: Binding<Item?>,
        onDismiss: (() -> Void)? = nil,
        surfaceTint: Color? = nil,
        @ViewBuilder content: @escaping (Item) -> Content
    ) -> some View {
        appSheet(item: item, onDismiss: onDismiss, surfaceTint: surfaceTint) { request in
            content(request).modifier(KeyboardSheetDismissal {
                // A gesture can keep delivering events as the next rename opens.
                if item.wrappedValue?.id == request.id { item.wrappedValue = nil }
            })
        }
    }

    func appSheet<Item: Identifiable, Content: View>(
        item: Binding<Item?>,
        onDismiss: (() -> Void)?,
        surfaceTint: Color? = nil,
        @ViewBuilder content: @escaping (Item) -> Content
    ) -> some View {
        sheet(item: item, onDismiss: onDismiss) { item in
            AppSheetContainer(surfaceTint: surfaceTint) { content(item) }
        }
    }
}
