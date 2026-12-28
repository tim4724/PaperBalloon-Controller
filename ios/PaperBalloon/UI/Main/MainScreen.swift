import SwiftUI
import UIKit

// MARK: - MainScreen (home / launcher)

struct MainScreen: View {
    let deepLink: String?
    /// See `AppRouter.deepLinkIsRepeat`.
    let deepLinkIsRepeat: Bool
    /// True while this screen is the visible top of the stack. Drives the rejoin
    /// poll: onAppear does NOT re-fire on NavigationStack pop-back, and scenePhase
    /// proved unreliable as a task trigger here (stuck .inactive at launch), so the
    /// router's path emptiness is the signal — mirroring Android's STARTED gating.
    let isTopVisible: Bool
    let onDeepLinkConsumed: () -> Void
    let onJoin: (Game, String, String) -> Bool
    let onOpenLegalDoc: (String) -> Void
    let onOpenAbout: () -> Void

    // MARK: State

    // Seeded synchronously (cached fetch, else bundled); the once-per-launch
    // refresh (RootView) updates it live when the served manifest differs.
    @ObservedObject private var manifest = ManifestStore.shared
    private var games: [Game] { manifest.games }
    // Rooms advertised on the LAN by native display apps (contract §8). Browsed only
    // while this screen is the visible top; resolved against `games` on every render,
    // so a manifest refresh re-admits (or drops) an advert without restarting anything.
    @StateObject private var nearby = NearbyBrowser()
    // Whether a network mDNS could traverse — Wi-Fi or Ethernet — is up at all. Only
    // picks the status line's wording — browsing keeps running regardless (see
    // LanMonitor on the hotspot case).
    @StateObject private var lan = LanMonitor()
    @State private var lanAsked = LocalNetworkAsked.isSet
    /// mDNS discovery never "completes" — it just keeps listening — so a spinner would
    /// spin forever with the TV off. Settle to a plain "not found" after a grace period.
    @State private var nearbySearchSettled = false
    @State private var poll = HomeRoomPoll()
    @State private var profile: Profile? = ProfileStore.picked()
    // Item-based presentation: values are snapshotted into the request at
    // present time. @State read inside a sheet/cover content closure is not
    // dependency-tracked and can be stale (verified on-device), so the sheets
    // must receive their inputs through the item.
    @State private var profileRequest: ProfileSheetRequest? = nil
    @State private var joins = JoinCoordinator()
    @State private var scanRequest: ScanRequest? = nil
    @State private var infoGame: Game? = nil
    // A scan/enter action tapped inside the info sheet, run once it dismisses.
    @State private var pendingSheetAction: SheetAction? = nil
    // Haptic triggers (any change fires the paired sensoryFeedback).
    @State private var successTick = 0
    @State private var errorTick = 0
    // The window, safe areas included; see isWide.
    @State private var window: CGSize = .zero

    @Environment(MessageCenter.self) private var messages
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.pbPalette) private var palette

    // MARK: Body

    var body: some View {
        let home = homeRooms(poll.rooms(games: games), rejoin: poll.rejoin)
        let homeAnimation: Animation? = reduceMotion ? nil : .spring(duration: 0.45)
        ZStack(alignment: .bottom) {
            palette.background.ignoresSafeArea()
                .onGeometryChange(for: CGSize.self) { proxy in
                    let insets = proxy.safeAreaInsets
                    return CGSize(width: proxy.size.width + insets.leading + insets.trailing,
                                  height: proxy.size.height + insets.top + insets.bottom)
                } action: { window = $0 }

            homeList {
                // One rhythm for the whole stack: the banner, every room card and every
                // poster are cards in a single list, so they all sit 12 apart. The two
                // sections, rooms you can enter and the catalog, each open under a heading
                // with room above it.
                VStack(spacing: 12) {
                    VStack(spacing: 12) {
                        HomeRoomSection(
                            home: home, rejoin: poll.rejoin, nearbyState: nearbyState,
                            onAsk: {
                                LocalNetworkAsked.set()
                                lanAsked = true
                                nearby.start()
                            },
                            onRejoin: { room in
                                completeJoin(JoinResolver.resolve(room.joinUrl, games: games, knownRoomCode: room.roomCode))
                            },
                            onJoin: completeJoin
                        )
                    }
                    .frame(maxWidth: isWide ? wideColumn : nil)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(spacing: 12) {
                        GameCatalog(games: games, grid: isWide) { infoGame = $0 }
                    }
                    .padding(.top, 14)
                }
                .padding(.horizontal, 16)
                .padding(.top, SkyBackdrop.hillsBottom - 2)
                .padding(.bottom, 16)
                // Still while anything covers it: the camera above all, and a sheet's trailer.
                .background(alignment: .top) {
                    SkyBackdrop(moving: isTopVisible && scanRequest == nil && infoGame == nil
                                && profileRequest == nil && joins.codeEntry == nil && !joins.joining)
                }
                .animation(homeAnimation, value: messages.gameEndBanner)
                .animation(homeAnimation, value: home.nearby.count)
                .animation(homeAnimation, value: poll.rejoin?.roomCode)
            }
            // The dock sits in a bar at the bottom edge: the list scrolls under it, and
            // the content is inset so the last card stays reachable.
            .modifier(DockBar {
                JoinButtons(
                    onScan: { perform(.scan) },
                    onEnterCode: { perform(.enterCode) }
                )
                .frame(maxWidth: isWide ? Self.wideDockWidth : nil)
                .padding(.horizontal, 16)
                // The safe area already clears the home indicator — anything more
                // reads as a floating gap.
                .padding(.bottom, 4)
            })

            // The same cover the game host shows while the controller paints, so a join
            // is ONE loading screen from tap to page: this one names no game because
            // resolving is what discovers which one, and the host's picks up the name.
            if joins.joining {
                JoiningCover(message: String(localized: "Joining…"),
                             background: palette.surface,
                             foreground: palette.onSurfaceVariant)
                    .transition(.opacity)
            }
        }
        .navigationTitle("Paper Balloon")
        // The join cover is full-screen; the toolbar pills would otherwise float over it
        // (Android's top bar scrolls inside the content, so it's covered for free).
        .toolbar(joins.joining ? .hidden : .visible, for: .navigationBar)
        // "Controller" subtitle under the app name, matching Android's HomeTopBar.
        // Native subtitle slot is iOS 26+; on earlier releases the bar shows the
        // title alone (no subtitle affordance existed pre-26).
        .modifier(HomeNavigationSubtitle())
        .navigationBarTitleDisplayMode(.large)
        .toolbar {
            // The name capsule and the About button are unrelated actions, so they
            // read as two distinct glass pills rather than one merged container. On
            // iOS 26 a ToolbarSpacer(.fixed) is what splits the shared glass into two
            // pills with the system's standard gap — and the system keeps them the
            // same height (the icon-only About item becomes a circle on its own).
            // Labels are .primary (scheme-adaptive) so the glass legibility flip works
            // over poster art; the default accent tint would pin their colour.
            ToolbarItem(placement: .topBarTrailing) {
                chipButton()
            }
            if #available(iOS 26.0, *) {
                ToolbarSpacer(.fixed, placement: .topBarTrailing)
            }
            ToolbarItem(placement: .topBarTrailing) {
                aboutButton()
            }
        }
        .sensoryFeedback(.success, trigger: successTick)
        .sensoryFeedback(.error, trigger: errorTick)
        .ignoresSafeArea(.keyboard)
        .onChange(of: deepLink, initial: true) { _, newValue in
            guard let link = newValue else { return }
            joins.cancel()
            // The router already popped to Main — clear anything presented over it,
            // or the cover/sheet would sit on top of the game host this link pushes.
            scanRequest = nil
            infoGame = nil
            profileRequest = nil
            pendingSheetAction = nil
            joins.codeEntry = nil
            let firstSegment = originlessCode(link) ?? URLComponents(string: link)?.controllerPathSegments.first
            if let legal = PB.legalDocUrl(link) {
                // Legal pages arrive only as App Clip invocations (the AASA claims room
                // paths only). Host-checked like a scanned one: the link inside Apple's
                // default App Clip link is anyone's to write. The URL keeps its locale
                // segment (/en/privacy vs /privacy), so the viewer loads the right variant.
                onOpenLegalDoc(legal)
            } else if PB.isAppClip, !validRoomCode(firstSegment ?? "") {
                // A clip opens for every URL under an experience's prefix, including
                // Apple's own room-less App Clip link — those just show home.
            } else if deepLinkIsRepeat, let code = firstSegment {
                joins.resumeIfLive(link, code: code, games: games,
                                   homeUntouched: { scanRequest == nil && infoGame == nil && profileRequest == nil },
                                   onJoin: completeJoin,
                                   onRemembered: { poll.update(nearby.adverts) })
            } else {
                resolveAndJoin(link)
            }
            onDeepLinkConsumed()
        }
        // Browse only while home is on screen AND Local Network has been asked — the same
        // gating as the room poll, and it keeps the Local Network prompt off the
        // game host and off a first launch nobody asked anything of yet.
        .onChange(of: isTopVisible, initial: true) { _, visible in
            if visible {
                // Re-read the profile on pop-back: a rename inside the game host writes
                // the store, and home's chip — and the next game's name — must follow.
                // (Android gets this for free: its Main entry is disposed under the game
                // host, so the remembered load re-runs on return.)
                profile = ProfileStore.picked()
                // And the ask: a first join may have shown the prompt meanwhile.
                lanAsked = LocalNetworkAsked.isSet
            } else {
                joins.cancel()
                poll.pause()
            }
            if visible && lanAsked { nearby.start() } else { nearby.stop() }
            // Unlike the browser, not gated on the ask: watching the path is
            // passive, and the ask button costs nothing to leave un-hinted.
            if visible { lan.start() } else { lan.stop() }
        }
        // A browser that failed while the app was suspended has stopped for good; a
        // no-op while it is still running.
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
            if isTopVisible && lanAsked { nearby.start() }
        }
        .task(id: isTopVisible ? nearby.adverts : nil) {
            guard isTopVisible, !Task.isCancelled else { return }
            poll.update(nearby.adverts)
        }
        .onDisappear { poll.pause() }
        // Keyed on the LAN too: Wi-Fi coming back restarts the grace period, so the slot
        // reads "Searching…" again instead of a stale instant "No rooms found".
        .task(id: [lanAsked, lan.hasLan]) {
            nearbySearchSettled = false
            guard lanAsked else { return }
            #if DEBUG
            // UI-test hook: `-uitest.holdSearch YES` keeps "Searching…" up, which
            // StoreScreenshotTests asserts and captures — on a slow CI simulator the
            // grace period ran out first.
            if UserDefaults.standard.bool(forKey: "uitest.holdSearch") { return }
            #endif
            do { try await Task.sleep(for: .seconds(8)) } catch { return }
            nearbySearchSettled = true
        }
        .keyboardSheet(item: $joins.codeEntry) { entry in
            CodeSheet(entry: entry) { resolveAndJoin($0, in: entry) }
        }
        .fullScreenCover(item: $scanRequest, onDismiss: runPendingSheetAction) { request in
            // The scanner validates payloads itself (games passed in), so .code only
            // arrives for a value that resolves.
            QRScannerScreen(games: request.games) { result in
                // A deep link may already have dismissed or replaced this scanner.
                guard scanRequest?.id == request.id else { return }
                scanRequest = nil
                switch result {
                case .code(let raw):
                    // The launcher's own privacy/imprint URL isn't a room — route it
                    // to the doc viewer (host-validated: the payload is untrusted)
                    // instead of failing it.
                    if let legal = PB.legalDocUrl(raw) {
                        successTick += 1
                        onOpenLegalDoc(legal)
                        return
                    }
                    resolveAndJoin(raw)
                case .enterCode:
                    pendingSheetAction = .enterCode
                case .failure(let message):
                    errorTick += 1
                    messages.showToast(String(localized: "Scanner unavailable: \(message)"), long: true)
                case .cancelled:
                    break
                }
            }
            .modifier(HorizontalBars())
        }
        .keyboardSheet(item: $profileRequest) { request in
            ProfileSheet(initial: request.profile) { p in
                ProfileStore.save(p)
                profile = p
                profileRequest = nil
            }
        }
        // A sheet — or, held as a book, a wide card: iOS keeps a sheet about a portrait phone
        // wide there, too narrow for the trailer beside the rest. The card stands in home's
        // 16 pt margins, so split half and half the trailer is about a poster wide.
        .appSheet(item: isWide ? .constant(nil) : $infoGame, onDismiss: runPendingSheetAction, content: gameInfo)
        .wideSheet(item: isWide ? $infoGame : .constant(nil), width: window.width - 32,
                   onDismiss: runPendingSheetAction, content: gameInfo)
    }

    private func gameInfo(_ game: Game) -> some View {
        GameInfoSheet(
            game: game,
            landscape: isWide,
            onScan: { pendingSheetAction = .scan; infoGame = nil },
            onEnterCode: { pendingSheetAction = .enterCode; infoGame = nil }
        )
    }

    /// Fires the funnel only after the game's sheet or the scanner's cover is fully gone —
    /// presenting the scanner/code sheet mid-dismiss would be dropped by UIKit.
    private func runPendingSheetAction() {
        if let action = pendingSheetAction {
            pendingSheetAction = nil
            perform(action)
        }
    }

    // MARK: Derived

    /// The open iPhone Duo's inner screen held as a book, the only window home gets that is
    /// wider than tall: the catalog goes two posters across, its gutter on the fold, and the
    /// rooms a poster wide.
    private var isWide: Bool { window.width > window.height }

    /// One poster's width in the grid: half the window less home's margins and the gutter.
    /// Held as a book the inner screen has no side insets to take off as well.
    private var wideColumn: CGFloat { (window.width - 32 - GameCatalog.gridGutter) / 2 }

    /// About a phone's width, centred.
    private static let wideDockWidth: CGFloat = 520

    private var nearbyState: NearbyStatus {
        if !lanAsked { return .ask }
        if nearby.permissionDenied { return .denied }
        if !lan.hasLan { return .noWifi }
        return nearbySearchSettled ? .none : .searching
    }

    // The pinned dock can open a game from anywhere in the catalog.
    // Reveal the temporary banner on return. A normal exit keeps the scroll position.
    private func homeList<Content: View>(@ViewBuilder content: @escaping () -> Content) -> some View {
        let top = "home-top"
        return ScrollViewReader { proxy in
            ScrollView { content().id(top) }
                .onChange(of: messages.gameEndBanner) { _, message in
                    if message != nil { proxy.scrollTo(top, anchor: .top) }
                }
        }
    }

    private func chipButton() -> some View {
        Button {
            // A second tap can land before the sheet covers the chip; a fresh request
            // id would make SwiftUI dismiss and re-present the sheet.
            guard profileRequest == nil else { return }
            profileRequest = ProfileSheetRequest(profile: profile)
        } label: {
            HStack(spacing: 6) {
                Image(systemName: "person.crop.circle.fill")
                    .symbolRenderingMode(.hierarchical)
                if let profile {
                    Text(profile.name)
                        .font(.pbLabelLarge)
                        .lineLimit(1)
                        .minimumScaleFactor(0.9)
                        .padding(.trailing, 6)
                }
            }
            // Leave room for About even as the icon scales with Dynamic Type.
            // Otherwise a wide name moves both buttons into the overflow menu on SE.
            .frame(maxWidth: window.width * 0.7)
            .foregroundStyle(Color.primary)
        }
        .accessibilityLabel(Text(profile?.name ?? String(localized: "Name")))
    }

    private func aboutButton() -> some View {
        Button {
            onOpenAbout()
        } label: {
            Image(systemName: "info.circle")
                .foregroundStyle(Color.primary)
        }
        .accessibilityLabel("About")
    }

    // MARK: Join funnel

    // A direct card tap supersedes any pending directory request.
    private func completeJoin(_ target: JoinOutcome) {
        joins.cancel()
        switch target {
        case .success(let game, let code, let url):
            if onJoin(game, code, url) { successTick += 1 }
        case .failure(let message):
            errorTick += 1
            if joins.codeEntry?.error == nil { messages.showToast(message) }
        }
    }

    private func perform(_ action: SheetAction) {
        switch action {
        case .scan:
            scanRequest = ScanRequest(games: games)
        case .enterCode:
            guard joins.codeEntry == nil else { return }  // same double-tap guard as the chip
            joins.codeEntry = CodeEntry()
        }
    }

    private func resolveAndJoin(_ raw: String, in entry: CodeEntry? = nil) {
        joins.resolve(raw, games: games, in: entry, complete: completeJoin)
    }
}

// MARK: - Private types

/// Adds the "Controller" navigation subtitle where the OS supports it (iOS 26+).
private struct HomeNavigationSubtitle: ViewModifier {
    @Environment(\.pbPalette) private var palette

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content
                .navigationSubtitle(Text("Controller"))
                // The system's grey is too faint on the sky.
                .toolbar {
                    ToolbarItem(placement: .largeSubtitle) {
                        Text("Controller")
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(palette.onSurface)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
        } else {
            content
        }
    }
}

private enum SheetAction {
    case scan
    case enterCode
}

private struct ProfileSheetRequest: Identifiable {
    let id = UUID()
    let profile: Profile?
}

private struct ScanRequest: Identifiable {
    let id = UUID()
    let games: [Game]
}

// MARK: - Dock bar (floating over the poster list)

/// The dock's bar at the bottom edge. iOS 27 has a bar with the soft scroll edge, a
/// progressive blur the list dissolves into. iOS 26 (seen on 26.5, Xcode 27 build) draws
/// no blur under this bar, soft or automatic, only a grey veil, so there the bar brings its
/// own (`DockFrost`). Before 26 it is the system bar material with its hairline, like a
/// toolbar.
private struct DockBar<Bar: View>: ViewModifier {
    @ViewBuilder let bar: () -> Bar

    func body(content: Content) -> some View {
        if #available(iOS 27.0, *) {
            content
                .scrollEdgeEffectStyle(.soft, for: .bottom)
                .safeAreaBar(edge: .bottom) { bar() }
        } else if #available(iOS 26.0, *) {
            content
                .scrollEdgeEffectHidden(true, for: .bottom)
                .safeAreaBar(edge: .bottom) { bar().background { DockFrost() } }
        } else {
            content
                .safeAreaInset(edge: .bottom) {
                    bar()
                        .padding(.top, 8)
                        .background(.bar)
                        .overlay(alignment: .top) { Divider() }
                }
        }
    }
}

/// iOS 26's stand-in for the soft scroll edge: the list blurred under a half veil of the
/// page (blur alone reads as out-of-focus posters, not frost), faded in over the top half.
private struct DockFrost: View {
    @Environment(\.pbPalette) private var palette

    var body: some View {
        Rectangle()
            .fill(.ultraThinMaterial)
            .overlay(palette.background.opacity(0.5))
            .mask(LinearGradient(colors: [.clear, .black], startPoint: .top, endPoint: .center))
            // The fade starts a little above the buttons, so they sit in frost, not on its edge.
            .padding(.top, -16)
            .ignoresSafeArea(edges: .bottom)
    }
}
