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

    init(deepLink: String?, deepLinkIsRepeat: Bool, isTopVisible: Bool,
         onDeepLinkConsumed: @escaping () -> Void,
         onJoin: @escaping (Game, String, String) -> Bool,
         onOpenLegalDoc: @escaping (String) -> Void,
         onOpenAbout: @escaping () -> Void) {
        self.deepLink = deepLink
        self.deepLinkIsRepeat = deepLinkIsRepeat
        self.isTopVisible = isTopVisible
        self.onDeepLinkConsumed = onDeepLinkConsumed
        self.onJoin = onJoin
        self.onOpenLegalDoc = onOpenLegalDoc
        self.onOpenAbout = onOpenAbout
    }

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
    @State private var profile: Profile = ProfileStore.load()
    // Item-based presentation: values are snapshotted into the request at
    // present time. @State read inside a sheet/cover content closure is not
    // dependency-tracked and can be stale (verified on-device), so the sheets
    // must receive their inputs through the item.
    @State private var profileRequest: ProfileSheetRequest? = nil
    @State private var codeEntry: CodeEntry? = nil
    // A join being resolved outside the code sheet (which shows its own progress): the
    // directory probe a scan or link takes can cost a round trip, and the cover below is
    // the only sign the tap landed.
    @State private var joinTask: Task<Void, Never>?
    @State private var joining = false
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
    @Environment(\.pbPalette) private var palette

    // MARK: Body

    var body: some View {
        let home = homeRooms(poll.rooms(games: games), rejoin: poll.rejoin)
        ZStack(alignment: .bottom) {
            palette.background.ignoresSafeArea()
                .onGeometryChange(for: CGSize.self) { proxy in
                    let insets = proxy.safeAreaInsets
                    return CGSize(width: proxy.size.width + insets.leading + insets.trailing,
                                  height: proxy.size.height + insets.top + insets.bottom)
                } action: { window = $0 }

            ScrollView {
                // One rhythm for the whole stack: the banner, every room card and every
                // poster are cards in a single list, so they all sit 12 apart. The two
                // sections, rooms you can enter and the catalog, each open under a heading
                // with room above it.
                VStack(spacing: 12) {
                    VStack(spacing: 12) { rooms(home) }
                        .frame(maxWidth: isWide ? wideColumn : nil)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(spacing: 12) { catalog(grid: isWide) }
                        .padding(.top, 20)
                }
                .padding(.horizontal, 16)
                .padding(.top, 20)
                .padding(.bottom, 16)
                // Still while anything covers it: the camera above all, and a sheet's trailer.
                .background(alignment: .top) {
                    SkyBackdrop(moving: isTopVisible && scanRequest == nil && infoGame == nil
                                && profileRequest == nil && codeEntry == nil && !joining)
                }
                .animation(.spring(duration: 0.45), value: messages.gameEndBanner)
                .animation(.spring(duration: 0.45), value: home.nearby.count)
                .animation(.spring(duration: 0.45), value: poll.rejoin?.joinUrl)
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
            if joining {
                JoiningCover(message: String(localized: "Joining…"),
                             background: palette.surface,
                             foreground: palette.onSurfaceVariant)
                    .transition(.opacity)
            }
        }
        .navigationTitle("Paper Balloon")
        // The join cover is full-screen; the toolbar pills would otherwise float over it
        // (Android's top bar scrolls inside the content, so it's covered for free).
        .toolbar(joining ? .hidden : .visible, for: .navigationBar)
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
            // over poster art.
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
            cancelJoin()
            // The router already popped to Main — clear anything presented over it,
            // or the cover/sheet would sit on top of the game host this link pushes.
            scanRequest = nil
            infoGame = nil
            profileRequest = nil
            pendingSheetAction = nil
            codeEntry = nil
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
                joinIfLive(link, code: code)
            } else {
                resolveAndJoin(link)
            }
            onDeepLinkConsumed()
        }
        // Browse only while home is on screen AND Local Network has been asked — the same
        // gating as the room poll, and it keeps the Local Network prompt off the
        // game host and off a first launch nobody asked anything of yet.
        .onChange(of: isTopVisible, initial: true) { _, visible in
            if !visible {
                cancelJoin()
                poll.stop()
            }
            if visible {
                // Re-read the profile on pop-back: a rename inside the game host writes
                // the store, and home's chip — and the next game's name — must follow.
                // (Android gets this for free: its Main entry is disposed under the game
                // host, so the remembered load re-runs on return.)
                profile = ProfileStore.load()
                // And the ask: a first join may have shown the prompt meanwhile.
                lanAsked = LocalNetworkAsked.isSet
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
            guard isTopVisible else { return }
            // Refresh membership for the linger window and the recent-room TTL.
            // Each code keeps its own probe across label or membership changes.
            while !Task.isCancelled {
                poll.update(nearby.adverts)
                do { try await Task.sleep(for: roomPollInterval) } catch { return }
            }
        }
        .onDisappear { poll.stop() }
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
            try? await Task.sleep(for: .seconds(8))
            nearbySearchSettled = true
        }
        .appSheet(item: $codeEntry) { entry in
            CodeSheet(entry: entry) { resolveAndJoin($0, in: entry) }
        }
        .fullScreenCover(item: $scanRequest, onDismiss: {
            // Deferred, like the info sheet's actions: presenting the code sheet while the
            // cover is still dismissing would be dropped by UIKit.
            if let action = pendingSheetAction {
                pendingSheetAction = nil
                perform(action)
            }
        }) { request in
            // The scanner validates payloads itself (games passed in), so .code only
            // arrives for a value that resolves.
            QRScannerScreen(games: request.games) { result in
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
        .appSheet(item: $profileRequest) { request in
            ProfileSheet(initial: request.profile) { p in
                ProfileStore.save(p)
                profile = p
                profileRequest = nil
            }
        }
        // A sheet — or, held as a book, a wide card: iOS keeps a sheet about a portrait phone
        // wide there, too narrow for the trailer beside the rest. The card stands in home's
        // 16 pt margins, so split half and half the trailer is about a poster wide.
        .appSheet(item: isWide ? .constant(nil) : $infoGame, onDismiss: afterInfo, content: gameInfo)
        .wideSheet(item: isWide ? $infoGame : .constant(nil), width: window.width - 32,
                   onDismiss: afterInfo, content: gameInfo)
    }

    private func gameInfo(_ game: Game) -> some View {
        GameInfoSheet(
            game: game,
            landscape: isWide,
            onScan: { pendingSheetAction = .scan; infoGame = nil },
            onEnterCode: { pendingSheetAction = .enterCode; infoGame = nil }
        )
    }

    /// Fires the funnel only after the game's sheet is fully gone — presenting the
    /// scanner/code sheet mid-dismiss would be dropped by UIKit.
    private func afterInfo() {
        if let action = pendingSheetAction {
            pendingSheetAction = nil
            perform(action)
        }
    }

    // MARK: Sections

    /// Rooms the player can enter now, and the search for them.
    @ViewBuilder private func rooms(_ home: HomeRooms) -> some View {
        // The game-end notice sits atop the content, above the rejoin card
        // (present only while the room is alive) — a high-contrast strip
        // where the player's eye already is, not a bottom overlay.
        if let banner = messages.gameEndBanner {
            GameEndBanner(message: banner) { messages.dismissGameEndBanner() }
                .transition(.move(edge: .top).combined(with: .opacity))
        }

        // The rejoin room's own advertisement folds INTO the rejoin card, name
        // and all, rather than standing up a second card for the room the
        // player is already being offered.
        let rejoin = poll.rejoin
        // Heads rooms only: the ask and the status lines speak for themselves,
        // and a heading over "No rooms found" would announce a section with
        // nothing in it.
        if rejoin != nil || !home.nearby.isEmpty {
            sectionTitle("Nearby")
                .transition(.opacity)
        }
        if let rejoin {
            RejoinCard(room: rejoin, advert: home.rejoinAdvert, primary: true) {
                resolveAndJoin(rejoin.joinUrl)
            }
            .transition(.opacity.combined(with: .scale(scale: 0.96)))
        }

        // "Searching…" / "No rooms found" are claims about having looked and
        // come up empty — false while a room card is already on screen, rejoin
        // included. The ask is an offer rather than a claim, so it stays
        // regardless: hiding it behind a rejoin card would make discovery
        // invisible for the rest of the session. So does the denied button,
        // which is the same offer by another route.
        // A clip can't browse (no Bonjour), so it makes no claim either way.
        if !PB.isAppClip, nearbyState == .ask || nearbyState == .denied
            || (home.nearby.isEmpty && rejoin == nil) {
            NearbyStatusCard(
                state: nearbyState,
                onAsk: {
                    LocalNetworkAsked.set()
                    lanAsked = true
                    nearby.start()
                },
                onOpenSettings: {
                    guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
                    UIApplication.shared.open(url)
                }
            )
            .transition(.opacity)
        }
        ForEach(home.nearby) { room in
            NearbyCard(room: room, primary: rejoin == nil && room.id == home.nearby.first?.id) {
                launchJoin(room.target)
            }
                .transition(.opacity.combined(with: .scale(scale: 0.96)))
        }
    }

    /// The catalog, two posters across in the `grid` layout.
    @ViewBuilder private func catalog(grid: Bool) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            sectionTitle("Games")
            // Path-free: on a TV the game is an app, on a laptop a website.
            Text("Start a game on your TV or in your browser.")
                .font(.pbBodyLarge)
                .foregroundStyle(palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        let cards = ForEach(games) { game in
            GameCard(game: game) { infoGame = game }
        }
        if grid {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: Self.gridGutter, alignment: .top),
                                GridItem(.flexible(), alignment: .top)],
                      spacing: 12) { cards }
        } else {
            cards
        }
    }

    // MARK: Derived

    /// The open iPhone Duo's inner screen held as a book, the only window home gets that is
    /// wider than tall: the catalog goes two posters across, its gutter on the fold, and the
    /// rooms a poster wide.
    private var isWide: Bool { window.width > window.height }

    /// One poster's width in the grid: half the window less home's margins and the gutter.
    /// Held as a book the inner screen has no side insets to take off as well.
    private var wideColumn: CGFloat { (window.width - 32 - Self.gridGutter) / 2 }

    private static let gridGutter: CGFloat = 16
    /// About a phone's width, centred.
    private static let wideDockWidth: CGFloat = 520

    private var nearbyState: NearbyStatus {
        if !lanAsked { return .ask }
        if nearby.permissionDenied { return .denied }
        if !lan.hasLan { return .noWifi }
        return nearbySearchSettled ? .none : .searching
    }

    /// The heading each home section opens under.
    private func sectionTitle(_ title: LocalizedStringKey) -> some View {
        Text(title)
            .font(.title3.weight(.bold))
            .foregroundStyle(palette.onSurface)
            .frame(maxWidth: .infinity, alignment: .leading)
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
                Text(profile.name)
                    .font(.pbLabelLarge)
                    .lineLimit(1)
            }
            // .primary is scheme-adaptive, so the glass legibility flip works over posters.
            .foregroundStyle(Color.primary)
        }
    }

    private func aboutButton() -> some View {
        Button {
            onOpenAbout()
        } label: {
            // .primary rides the glass legibility adaptation; the default accent
            // tint would pin the color and ignore the poster art beneath the bar.
            Image(systemName: "info.circle")
                .foregroundStyle(Color.primary)
        }
        .accessibilityLabel("About")
    }

    // MARK: Join funnel

    @MainActor
    private func launchJoin(_ target: JoinOutcome) {
        guard case .success(let game, let roomCode, let joinUrl) = target else { return }
        cancelJoin()
        if onJoin(game, roomCode, joinUrl) { successTick += 1 }
    }

    @MainActor
    private func perform(_ action: SheetAction) {
        switch action {
        case .scan:
            scanRequest = ScanRequest(games: games)
        case .enterCode:
            guard codeEntry == nil else { return }  // same double-tap guard as the chip
            codeEntry = CodeEntry()
        }
    }

    /// Typed codes, scans, Universal Links and rejoin taps carry raw input. Nearby
    /// cards already have the relay's answer and pass their target straight to launchJoin.
    @MainActor
    private func resolveAndJoin(_ raw: String, in entry: CodeEntry? = nil) {
        cancelJoin()
        joining = entry == nil
        entry?.error = nil
        entry?.loading = true
        joinTask = Task { @MainActor in
            let outcome = await resolveJoin(raw, games: games)
            guard !Task.isCancelled, entry == nil || codeEntry === entry else { return }
            entry?.loading = false
            joining = false
            switch outcome {
            case .success:
                codeEntry = nil
                launchJoin(outcome)
            case .failure(let message):
                errorTick += 1
                if let entry { entry.error = message } else { messages.showToast(message) }
            }
        }
    }

    /// A link the clip may have been reopened with rather than one the player just scanned
    /// (`AppRouter.deepLinkIsRepeat`): joins only a room that is still there, and otherwise
    /// stays home without a word, like Android's relaunch from recents. Nobody asked to
    /// join, so "Room not found" would be noise — and for the same reason no joining cover
    /// while it asks. A live room that answers late, or after the player opened something
    /// over home, becomes the rejoin card instead: a game jumping in then would surprise.
    private func joinIfLive(_ link: String, code: String) {
        cancelJoin()
        joinTask = Task { @MainActor in
            let asked = ContinuousClock.now
            let lookup = await RoomDirectory.lookup(code: code)
            guard !Task.isCancelled, case .found = lookup else { return }
            // A bare code resolves through this same answer (resolveJoin); asking the
            // relay again would only repeat it.
            let target = originlessCode(link) == nil ? JoinResolver.resolve(link, games: games)
                                                     : resolveLookup(lookup, games: games)
            let homeUntouched = scanRequest == nil && infoGame == nil && profileRequest == nil
                && codeEntry == nil
            if ContinuousClock.now - asked < .seconds(1) && homeUntouched {
                launchJoin(target)
            } else if case .success(let game, let roomCode, let joinUrl) = target {
                RecentRoomStore.remember(game: game, joinUrl: joinUrl, roomCode: roomCode)
                poll.update(nearby.adverts)
            }
        }
    }

    private func cancelJoin() {
        joinTask?.cancel()
        joinTask = nil
        joining = false
        codeEntry?.loading = false
    }

}

// MARK: - Private types

/// Adds the "Controller" navigation subtitle where the OS supports it (iOS 26+).
/// A modifier rather than an inline `if #available` so the SDK-17 build compiles.
private struct HomeNavigationSubtitle: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.navigationSubtitle(Text("Controller"))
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
    let profile: Profile
}

private struct ScanRequest: Identifiable {
    let id = UUID()
    let games: [Game]
}

// MARK: - GameEndBanner

/// The game-end notice shown in the rejoin slot: a high-contrast strip that
/// auto-dismisses (timer lives in MessageCenter) and clears early on a tap or a
/// horizontal swipe.
private struct GameEndBanner: View {
    let message: String
    let onDismiss: () -> Void

    @Environment(\.pbPalette) private var palette
    @State private var dragX: CGFloat = 0

    var body: some View {
        Text(message)
            .font(.pbBodyMedium)
            .foregroundStyle(palette.inverseOnSurface)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .background(RoundedRectangle(cornerRadius: 12).fill(palette.inverseSurface))
            .contentShape(Rectangle())
            .offset(x: dragX)
            .gesture(
                DragGesture()
                    .onChanged { dragX = $0.translation.width }
                    .onEnded { value in
                        if abs(value.translation.width) > 96 {
                            withAnimation(.easeOut(duration: 0.2)) {
                                dragX = value.translation.width > 0 ? 600 : -600
                            }
                            onDismiss()
                        } else {
                            withAnimation(.spring) { dragX = 0 }
                        }
                    }
            )
            .onTapGesture { onDismiss() }
    }
}

// MARK: - RoomCard

/// A room the player can enter right now — the one they just left, or one a display is
/// advertising. The two are the same object to a player, so they are one card; only where
/// the pieces come from differs, which is what `RejoinCard` and `NearbyCard` supply.
///
/// Glass like the game cards (`CardGlass`). Play under the row carries the sunset on the
/// `primary` room only — the first one — so a second room doesn't put a second primary on screen; the
/// rest get the secondary button. The game's colour lives on the icon and nowhere else:
/// routing it through the card's edge or fill made every HexStacker card near-CTA red
/// (its accent is #FF6B6B beside the sunset), which both read as an alert and spent the
/// one colour that's supposed to mean "this is how you play".
private struct RoomCard: View {
    let game: Game
    let title: String
    let roomCode: String
    /// The display's own label ("Wohnzimmer"). Blank when nothing on the LAN names the room.
    let label: String
    /// `pbp` — which box the room is on (§6). Nil when the URL declared nothing.
    let platform: String?
    let primary: Bool
    let onTap: () -> Void

    @Environment(\.pbPalette) private var palette

    /// "Wohnzimmer · Apple TV" — which box, on its own line. Either half may be missing.
    private var locator: String {
        [label.isEmpty ? nil : label, deviceName(platform)].compactMap { $0 }.joined(separator: " · ")
    }

    var body: some View {
        VStack(spacing: 12) {
            Button(action: onTap) {
                row.contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if primary {
                Button(action: onTap) {
                    Text("Play")
                        .font(.pbTitleMedium)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        // Flat, unlike the dock's sunset over glass: the card under it is
                        // glass already.
                        .background(sunsetGradient, in: Capsule())
                }
                .buttonStyle(PressableCardButtonStyle())
            } else {
                SecondaryButton(action: onTap) { Text("Play") }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity)
        .modifier(CardGlass())
    }

    private var row: some View {
        HStack(spacing: 14) {
            GameIcon(game: game, tint: palette.onSurface)
            VStack(alignment: .leading, spacing: 2) {
                cardTitle(title, roomCode,
                          codeColor: palette.onSurface.opacity(0.55))
                    .font(.pbTitleMedium)
                    .lineLimit(1)
                    .truncationMode(.tail)
                if !locator.isEmpty {
                    Text(locator)
                        .font(.pbBodyMedium)
                        .opacity(0.72)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(palette.onSurface)
    }
}

/// The room and game cards' glass: Liquid Glass on iOS 26, like the toolbar pills; before
/// that the site's (theme.css --glass) drawn, a faint sheen and a rim lit along the top in
/// place of a hairline. A modifier rather than an inline `if #available` so the SDK-17
/// build compiles.
private struct CardGlass: ViewModifier {
    @Environment(\.pbPalette) private var palette

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular.tint(palette.cardGlassTint).interactive(), in: shape)
        } else {
            content
                .background(LinearGradient(colors: palette.glass, startPoint: .top, endPoint: .bottom), in: shape)
                .overlay {
                    shape.strokeBorder(LinearGradient(stops: [
                        .init(color: palette.glassRim[0], location: 0),
                        .init(color: palette.glassRim[1], location: 0.3),
                        .init(color: palette.glassRim[2], location: 1),
                    ], startPoint: .top, endPoint: .bottom), lineWidth: 1)
                }
        }
    }
}

/// Interactive glass gives its own press feedback on iOS 26; the card's spring scale is
/// the cue before that. A modifier rather than an inline `if #available` so the SDK-17
/// build compiles.
private struct GlassCardPress: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.buttonStyle(.plain)
        } else {
            content.buttonStyle(PressableCardButtonStyle())
        }
    }
}

/// The room just left: its title comes from the controller page itself once captured, so
/// it beats the manifest's curated name.
///
/// `advert` is the same room as the LAN is currently advertising it, when it still is
/// (`HomeRooms.rejoinAdvert`) — the only source of the room's own NAME, and the freshest
/// source of its platform. Never the only source of that, though: an advertisement is
/// transient — a browser room is advertised only by the phones in it, so it stops naming
/// its box moments after this one leaves — so the platform lives on the room itself.
private struct RejoinCard: View {
    let room: RecentRoom
    var advert: NearbyRoom? = nil
    let primary: Bool
    let onTap: () -> Void

    var body: some View {
        RoomCard(game: room.game,
                 title: room.title ?? room.game.name,
                 roomCode: room.roomCode,
                 label: advert?.label ?? "",
                 platform: advert?.platform ?? room.platform,
                 primary: primary,
                 onTap: onTap)
    }
}

/// A room a display on this network is advertising (contract §8).
private struct NearbyCard: View {
    let room: NearbyRoom
    let primary: Bool
    let onTap: () -> Void

    var body: some View {
        RoomCard(game: room.game,
                 title: room.game.name,
                 roomCode: room.roomCode,
                 label: room.label,
                 platform: room.platform,
                 primary: primary,
                 onTap: onTap)
    }
}

/// "HexStacker A3KX9p" — the room code sits with the thing it belongs to, demoted in
/// color so the name still leads. One concatenated Text, so a long name truncates the
/// pair as a unit.
private func cardTitle(_ name: String, _ roomCode: String, codeColor: Color) -> Text {
    let title = Text(name)
    guard !roomCode.isEmpty else { return title }
    return title + Text("  \(roomCode)").foregroundColor(codeColor)
}

// MARK: - NearbyStatusCard

/// Where discovery currently stands, when it has no room to show for it.
enum NearbyStatus {
    /// Local Network never asked for.
    case ask
    case searching
    case none
    /// Asked, but no Wi-Fi/Ethernet is up — nothing local to search, so the slot
    /// says how to fix that instead of claiming a search happened.
    case noWifi
    /// Local Network was denied, which is unrecoverable in-app.
    case denied
}

/// What the TV slot shows when there are no rooms to show.
///
/// `ask` and `denied` are one design: a muted info line in the OS's own
/// permission-education formula — "To [what you want], allow [the toggle by its system
/// name]" — goal first, then the concrete thing to flip, over a button that carries only
/// the verb — ask the system, or open Settings once that's the one place that can still
/// answer. The info line reuses the muted-status row, so every state of the slot is one
/// icon-plus-line; the button stays bare-verb tonal like the info sheet's "Enter code
/// manually", at the same size. Tonal, not the sunset: this is one-time setup that
/// vanishes for good once granted, and it must not outshout the scan CTA you use every
/// session.
///
/// Once granted, searching, not-found and the off-Wi-Fi hint collapse to a muted line — an
/// idle home screen shouldn't carry a box announcing that a TV simply isn't switched on.
private struct NearbyStatusCard: View {
    let state: NearbyStatus
    let onAsk: () -> Void
    let onOpenSettings: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        switch state {
        case .ask:
            askBlock(Text("Allow"), action: onAsk)
        case .denied:
            askBlock(Text("Open Settings"), action: onOpenSettings)
        case .searching:
            statusLine(Text("Searching for rooms nearby…"), showsProgress: true)
        case .noWifi:
            statusLine(Text("Connect to Wi-Fi to find rooms nearby"), icon: "wifi.slash")
        case .none:
            statusLine(Text("No rooms found nearby"))
        }
    }

    private func askBlock(_ verb: Text, action: @escaping () -> Void) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            // Default antenna glyph on purpose: Android's info line quotes the toggle's
            // system icon, but Apple's Settings gives "Local Network" no icon to quote.
            statusLine(Text("To connect directly to the TV, allow **Local Network**."))
            askButton(verb, action: action)
        }
    }

    private func askButton(_ text: Text, action: @escaping () -> Void) -> some View {
        SecondaryButton(action: action) { text }
    }

    /// A 48pt minimum height keeps the muted states interchangeable without the cards
    /// below moving.
    private func statusLine(
        _ text: Text,
        icon: String = "antenna.radiowaves.left.and.right",
        showsProgress: Bool = false
    ) -> some View {
        // The button's metrics (glyph and title size) so the slot doesn't change scale
        // as it moves between offering and reporting — only the muted color says "status".
        HStack(spacing: 10) {
            if showsProgress {
                ProgressView().controlSize(.regular)
            } else {
                Image(systemName: icon).font(.pbTitleMedium)
            }
            text.font(.pbTitleMedium)
            Spacer(minLength: 0)
        }
        .foregroundStyle(.secondary)
        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
        .padding(.horizontal, 4)
        .contentShape(Rectangle())
    }
}

// MARK: - GameCard

/// The language's card: glass, the poster whole and untouched on top, and the name under
/// it with its tag beside it, the player count at the right and where it runs below. The
/// whole card is the tap.
private struct GameCard: View {
    let game: Game
    let onTap: () -> Void

    @Environment(\.pbPalette) private var palette

    /// Where it runs: each live TV app, then the browser host. A game with neither (not
    /// out yet) has no row.
    private var meta: [(icon: String, label: String)] {
        var items: [(String, String)] = []
        for (id, name) in tvPlatforms where game.tvApps[id] == "live" {
            items.append(("tv", String(localized: name)))
        }
        if let host = game.displayHost { items.append(("globe", host)) }
        return items
    }

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 0) {
                GameArt(game: game)
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    .frame(maxWidth: .infinity)

                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 10) {
                        HStack(spacing: 8) {
                            Text(game.name)
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(palette.onSurface)
                                .lineLimit(1)
                            StatusTag(game: game)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        // "1–8" with the person glyph standing in for the word "players"
                        // (Game.playersRange).
                        if let range = game.playersRange {
                            HStack(spacing: 6) {
                                Image(systemName: "person.2")
                                    .font(.system(size: 14, weight: .medium))
                                Text(range)
                                    .font(.subheadline.weight(.medium))
                            }
                            .foregroundStyle(palette.onSurfaceVariant)
                        }
                    }
                    let places = meta
                    if !places.isEmpty {
                        HStack(spacing: 14) {
                            ForEach(places.indices, id: \.self) { i in
                                HStack(spacing: 5) {
                                    Image(systemName: places[i].icon)
                                        .font(.system(size: 12, weight: .medium))
                                    Text(places[i].label)
                                        .font(.subheadline)
                                        .lineLimit(1)
                                }
                            }
                        }
                        .foregroundStyle(palette.onSurfaceVariant)
                    }
                }
                .padding(EdgeInsets(top: 12, leading: 14, bottom: 14, trailing: 14))
            }
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            .modifier(CardGlass())
        }
        .modifier(GlassCardPress())
    }
}

// MARK: - SkyBackdrop

/// The home sky behind the catalog, scrolling with it. One dusk: lilac at the zenith,
/// peach at the horizon, fading into the paper by the first card — with flat white
/// clouds by day; by night its afterglow, a faint rose low and wide at the horizon, with
/// the clouds gone and the stars out.
/// The fleet flies beside the large title: the sunset balloon leads, sea, gold and dusk
/// follow. The background of the scroll content, so it travels with the title; placed in
/// points from the top of the content (just under the large title; negative is above
/// it) and from the screen's edges. Android's SkyBackdrop (MainScreen.kt) draws the
/// same sky around its own title.
///
/// It is alive while it's `moving`: the balloons bob on their strings, some stars
/// twinkle, and once a launch a shooting star may cross the night. A tapped balloon
/// swings; tap one five times running and it slips away, and a new one inflates in its
/// place. The bob and twinkle hold still with Reduce Motion and in Low Power Mode.
private struct SkyBackdrop: View {
    /// Home is the visible top with nothing over it: the sky only moves while it's seen.
    let moving: Bool

    @Environment(\.colorScheme) private var scheme
    @Environment(\.pbPalette) private var palette
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.displayScale) private var displayScale

    // Sky time runs only while the sky ticks and carries on from where it stopped, so the
    // hidden craft never jumps: `clockStart` is when sky time 0 would have been, `heldAt`
    // when it last stopped. (The fleet and the stars keep their own, `SkyMotionView`.)
    @State private var clockStart = Date.now
    @State private var heldAt: Date?
    @State private var shootingStarAt: Date?
    /// The hidden sky's craft flies only while a pull shows it: the seconds it flew in
    /// earlier pulls, and the sky time this one brought it into view.
    @State private var craftFlown: TimeInterval = 0
    @State private var hiddenSkyAt: TimeInterval?
    // Whether the fleet and the stars are on screen: scrolled past them, nothing moving shows.
    @State private var fleetInView = true
    @State private var starsInView = true
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    // Per balloon: a tap's count (the swing's trigger) and which way it pushed, and its
    // slips (that animation's trigger) and when it last slipped.
    @State private var swings = [Int](repeating: 0, count: Self.fleet.count)
    @State private var pushes = [Double](repeating: 1, count: Self.fleet.count)
    @State private var slips = [Int](repeating: 0, count: Self.fleet.count)
    @State private var slippedAt = [Date](repeating: .distantPast, count: Self.fleet.count)
    // The run of taps on one balloon; a tap on another starts a new one.
    @State private var runBalloon = -1
    @State private var runTaps = 0
    @State private var lastTap = Date.distantPast
    /// Once a launch: a second visit to the night sky doesn't get another.
    @MainActor private static var shootingStarShown = false
    /// Once a launch: which of each sky's craft tows the banner.
    private static let dayCraft = SkyCraft.allCases.filter { !$0.night }.randomElement()!
    private static let nightCraft = SkyCraft.allCases.filter(\.night).randomElement()!

    // How far the sky reaches above the content: past the top of the screen, with room to
    // spare for a pull-down bounce.
    private static let above: CGFloat = 1000
    // The sky's stops, from the content top: where the screen's top sits on the phone
    // the language was drawn for, the horizon (peach), the night's halfway colour and its
    // rose horizon, lower and wider than the day's, and where either sky has become the
    // paper.
    private static let screenTop: CGFloat = -193
    private static let horizon: CGFloat = 27
    private static let nightMid: CGFloat = -43
    private static let nightHorizon: CGFloat = 137
    private static let paper: CGFloat = 327
    // x as a fraction of the width, y, radius.
    private static let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)] = [
        (0.08, -153, 1.2), (0.31, -103, 1), (0.51, -163, 1.3), (0.77, -123, 1), (0.92, -43, 1.2),
        (0.18, -3, 1), (0.64, 17, 1.1), (0.85, 107, 1), (0.10, 137, 1.2), (0.46, 197, 1),
        (0.15, -173, 0.8), (0.41, -133, 1.2), (0.62, -73, 0.9), (0.87, -163, 1), (0.05, -83, 1.3),
        (0.28, -43, 0.8), (0.74, -33, 1.1), (0.95, 17, 0.9), (0.38, 37, 1), (0.21, 67, 1.2),
        (0.56, 87, 0.8), (0.77, 57, 1.3), (0.08, 177, 0.9), (0.33, 147, 1.1), (0.67, 157, 0.8),
        (0.90, 187, 1.2), (0.49, 217, 0.9), (0.95, -93, 0.8),
    ]
    // Clouds: left (from the screen's right edge when `fromRight`), top, width. One
    // overflows the left edge, one drifts behind the fleet at the right — never behind
    // the toolbar pills or over the status line below.
    private static let clouds: [(x: CGFloat, y: CGFloat, width: CGFloat, fromRight: Bool)] = [
        (-12, -140, 118, false), (-10, -100, 150, true), (118, -162, 54, false),
    ]
    // The fleet in colour order (sunset, sea, gold, dusk): width, end margin, top. The
    // sunset is the biggest; the rest fly smaller and further off.
    private static let fleet: [(width: CGFloat, end: CGFloat, top: CGFloat)] = [
        (40, 48, -75), (24, 104, -43), (15, 20, -81), (17, 5, -45),
    ]
    private static let balloonAspect: CGFloat = 58 / 82.43  // SkyBalloon's viewBox
    /// Each balloon's bob, in seconds per cycle — no two alike, so the fleet never moves as one.
    private static let bobPeriods: [Double] = [6.2, 5.1, 7.3, 5.7]
    /// How far a balloon bobs either way, as a share of its width.
    private static let bobDepth: CGFloat = 0.06
    /// How far below the content top the fleet reaches at the bottom of its bob, and the
    /// stars.
    private static let fleetReach = fleet.map { $0.top + $0.width / balloonAspect + $0.width * bobDepth }.max()!
    private static let starsReach = stars.map { $0.y + $0.r }.max()!
    /// The band the stars and the shooting star use, from the top of the content.
    private static let starBand: (top: CGFloat, height: CGFloat) = (-200, 430)
    /// The smallest target a balloon gets: the small ones are far narrower than a finger.
    private static let target: CGFloat = 48
    /// A slipped balloon's rise, slow off the knot and quickening (Android: MainScreen.kt
    /// `SLIP_EASING`), and how long it is gone: the rise and a moment before a new one
    /// inflates.
    private static let slipRise: TimeInterval = 5
    private static let slipCurve = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.55, y: 0),
                                                    endControlPoint: UnitPoint(x: 1, y: 1))
    private static let slipAway: TimeInterval = 5.3
    private static let tapsToSlip = 5
    private static let tapRunGap: TimeInterval = 1.5
    /// Late enough that a quick visit never sees it, early enough that a lingering one might.
    private static let shootingStarAfter: ClosedRange<Double> = 10...40
    private static let shootingStarDuration: TimeInterval = 0.9
    private static let shootingStarAngle = 25 * Double.pi / 180
    // Where it starts: x as a fraction of the width, y below the top of the screen.
    @State private var shootingFrom = CGPoint(x: .random(in: 0.05...0.45), y: .random(in: 20...120))

    /// Read whenever `moving` or what's on screen changes (Android also holds still on a
    /// low-RAM phone). Only while something that moves is on screen: the fleet, and at
    /// night the stars.
    private var ticking: Bool {
        moving && (fleetInView || scheme == .dark && starsInView)
            && !reduceMotion && !lowPower
    }

    var body: some View {
        let dark = scheme == .dark
        let fleetColors = [
            dark ? PBPalette.fleetSunsetNight : PBPalette.fleetSunset,
            PBPalette.fleetSea,
            PBPalette.fleetGold,
            dark ? PBPalette.fleetDuskNight : PBPalette.fleetDusk,
        ]
        let height = Self.above + Self.paper
        GeometryReader { geo in
            let width = geo.size.width
            ZStack(alignment: .topLeading) {
                LinearGradient(
                    stops: dark ? [
                        .init(color: PBPalette.skyNight[0], location: (Self.above + Self.screenTop) / height),
                        .init(color: PBPalette.skyNight[1], location: (Self.above + Self.nightMid) / height),
                        .init(color: PBPalette.skyNight[2], location: (Self.above + Self.nightHorizon) / height),
                        .init(color: palette.background, location: 1),
                    ] : [
                        .init(color: PBPalette.skyLight[0], location: (Self.above + Self.screenTop) / height),
                        .init(color: PBPalette.skyLight[1], location: (Self.above + Self.horizon) / height),
                        .init(color: palette.background, location: 1),
                    ],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(width: width, height: height)
                if dark {
                    starField(width: width)
                } else {
                    ForEach(Self.clouds.indices, id: \.self) { i in
                        let cloud = Self.clouds[i]
                        Puff()
                            .fill(.white)
                            .frame(width: cloud.width, height: cloud.width * 0.45)
                            .offset(x: cloud.fromRight ? width + cloud.x - cloud.width : cloud.x,
                                    y: Self.above + cloud.y)
                    }
                }
                ForEach(Self.fleet.indices, id: \.self) { i in
                    let balloon = Self.fleet[i]
                    let balloonHeight = balloon.width / Self.balloonAspect
                    BalloonBob(art: balloonArt(i, colors: fleetColors[i], dark: dark), index: i,
                               moving: ticking && fleetInView)
                        .frame(width: balloon.width, height: balloonHeight)
                        .keyframeAnimator(initialValue: Swing(), trigger: swings[i]) { content, swing in
                            content
                                .rotationEffect(.degrees(swing.angle), anchor: .bottom)
                                .offset(y: swing.lift)
                        } keyframes: { _ in
                            // Pushed from the left it swings right, about its knot.
                            KeyframeTrack(\.angle) {
                                CubicKeyframe(pushes[i] * 9, duration: 0.12)
                                SpringKeyframe(0, duration: 1.6, spring: Spring(response: 0.45, dampingRatio: 0.25))
                            }
                            KeyframeTrack(\.lift) {
                                CubicKeyframe(-4, duration: 0.1)
                                SpringKeyframe(0, duration: 1.2, spring: Spring(response: 0.45, dampingRatio: 0.4))
                            }
                        }
                        .keyframeAnimator(initialValue: Slip(), trigger: slips[i]) { content, slip in
                            content
                                .scaleEffect(slip.scale, anchor: .bottom)
                                .offset(x: slip.sway, y: slip.rise)
                        } keyframes: { _ in
                            // Rising, swaying as it goes, out past the top of the sky, so a
                            // pull-down never finds it waiting up there; a moment later a
                            // new one inflates in its place.
                            KeyframeTrack(\.rise) {
                                LinearKeyframe(-(Self.above + balloon.top + balloonHeight), duration: Self.slipRise,
                                               timingCurve: Self.slipCurve)
                                LinearKeyframe(-(Self.above + balloon.top + balloonHeight), duration: Self.slipAway - Self.slipRise)
                                MoveKeyframe(0)
                            }
                            KeyframeTrack(\.sway) {
                                CubicKeyframe(balloon.width * 0.2, duration: Self.slipRise / 6)
                                CubicKeyframe(-balloon.width * 0.2, duration: Self.slipRise / 3)
                                CubicKeyframe(balloon.width * 0.2, duration: Self.slipRise / 3)
                                CubicKeyframe(0, duration: Self.slipRise / 6)
                            }
                            KeyframeTrack(\.scale) {
                                LinearKeyframe(1, duration: Self.slipAway)
                                MoveKeyframe(0)
                                SpringKeyframe(1, duration: 1.2, spring: Spring(response: 0.5, dampingRatio: 0.45))
                            }
                        }
                        .offset(x: width - balloon.end - balloon.width, y: Self.above + balloon.top)
                }
            }
            .offset(y: -Self.above)
            .allowsHitTesting(false)
            // The hidden craft's clock runs only while a pull shows it.
            .overlay(alignment: .topLeading) {
                TimelineView(.animation(paused: !ticking || hiddenSkyAt == nil)) { timeline in
                    let t = (heldAt ?? timeline.date).timeIntervalSince(clockStart)
                    HiddenSky(dark: dark, craft: dark ? Self.nightCraft : Self.dayCraft,
                              flight: craftFlown + (hiddenSkyAt.map { max(0, t - $0) } ?? 0))
                }
                .frame(width: width)
                .onGeometryChange(for: Bool.self) { $0.frame(in: .global).maxY > 0 } action: { revealed in
                    // The next pull finds it where this one left it.
                    let t = (heldAt ?? .now).timeIntervalSince(clockStart)
                    if !revealed, let at = hiddenSkyAt { craftFlown += t - at }
                    hiddenSkyAt = revealed ? t : nil
                }
                .position(x: width / 2, y: Self.screenTop + HiddenSky.center)
                .allowsHitTesting(false)
            }
            // In the content's own space: y 0 is the top of the content.
            .background { WindowTaps { tapped(at: $0, width: width) } }
        }
        .onGeometryChange(for: Bool.self) { $0.frame(in: .global).minY + Self.fleetReach > 0 } action: { fleetInView = $0 }
        .onGeometryChange(for: Bool.self) { $0.frame(in: .global).minY + Self.starsReach > 0 } action: { starsInView = $0 }
        .accessibilityHidden(true)
        .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)) { _ in
            lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
        }
        .sensoryFeedback(.impact(flexibility: .soft, intensity: 0.7), trigger: swings)
        .onChange(of: ticking, initial: true) { _, isTicking in
            if !isTicking {
                heldAt = heldAt ?? .now
            } else if let held = heldAt {
                clockStart += Date.now.timeIntervalSince(held)
                heldAt = nil
            }
        }
        .task(id: dark && ticking) {
            guard dark, ticking, !Self.shootingStarShown else { return }
            try? await Task.sleep(for: .seconds(Double.random(in: Self.shootingStarAfter)))
            guard !Task.isCancelled else { return }
            shootingStarAt = .now
            Self.shootingStarShown = true
            // Cut short if the sky stops: it doesn't come back.
            try? await Task.sleep(for: .seconds(Self.shootingStarDuration))
            shootingStarAt = nil
        }
    }

    /// A balloon's gradient through its silhouette, as a bitmap drawn once per look:
    /// masked in place, the vector asset was drawn again on every frame of the bob.
    private func balloonArt(_ i: Int, colors: [Color], dark: Bool) -> UIImage? {
        let key = "\(i) \(dark) \(displayScale)"
        if let art = Self.balloonArt[key] { return art }
        let width = Self.fleet[i].width
        let renderer = ImageRenderer(content:
            LinearGradient(colors: colors, startPoint: .top, endPoint: .bottom)
                .mask(Image("SkyBalloon").resizable())
                .frame(width: width, height: width / Self.balloonAspect))
        renderer.scale = displayScale
        let art = renderer.uiImage
        Self.balloonArt[key] = art
        return art
    }
    @MainActor private static var balloonArt: [String: UIImage] = [:]

    /// The stars twinkle on their own (`StarField`); a shooting star, once a launch, is
    /// drawn only while it crosses.
    private func starField(width: CGFloat) -> some View {
        let ink = palette.onSurface
        return StarField(stars: Self.stars, width: width, top: Self.starBand.top, ink: UIColor(ink),
                         moving: ticking && starsInView)
            .overlay {
                if let at = shootingStarAt {
                    TimelineView(.animation(paused: !ticking)) { timeline in
                        Canvas { context, _ in
                            // A streak falling right at 25°: its tail grows as it goes, and it
                            // flares and fades.
                            let p = timeline.date.timeIntervalSince(at) / Self.shootingStarDuration
                            guard p > 0, p < 1 else { return }
                            let (dx, dy) = (cos(Self.shootingStarAngle), sin(Self.shootingStarAngle))
                            let head = CGPoint(x: shootingFrom.x * width + dx * 260 * p,
                                               y: Self.screenTop - Self.starBand.top + shootingFrom.y + dy * 260 * p)
                            let tailLength = min(1, p * 3) * 90
                            let tail = CGPoint(x: head.x - dx * tailLength, y: head.y - dy * tailLength)
                            var streak = Path()
                            streak.move(to: tail)
                            streak.addLine(to: head)
                            context.stroke(streak, with: .linearGradient(
                                Gradient(colors: [.clear, ink.opacity(sin(p * .pi))]),
                                startPoint: tail, endPoint: head),
                                style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
                        }
                    }
                }
            }
            .frame(width: width, height: Self.starBand.height)
            .offset(y: Self.above + Self.starBand.top)
    }

    /// A balloon bobbing on its string and leaning about its knot, each on its own periods so
    /// the fleet never moves as one. Core Animation runs it, outside the app: driven from
    /// SwiftUI, every frame of it re-rendered the whole home screen.
    private struct BalloonBob: UIViewRepresentable {
        let art: UIImage?
        let index: Int
        let moving: Bool

        func makeUIView(context: Context) -> SkyMotionView {
            let view = SkyMotionView()
            let bob = CALayer()
            let lean = CALayer()
            lean.anchorPoint = CGPoint(x: 0.5, y: 1)  // the knot
            bob.addSublayer(lean)
            view.layer.addSublayer(bob)
            view.art = lean
            let period = bobPeriods[index]
            let depth = fleet[index].width * bobDepth
            SkyMotionView.wave(lean, "transform.rotation.z", by: 3 * .pi / 180, period: period * 1.4,
                               phase: Double(index))
            SkyMotionView.wave(bob, "transform.translation.y", by: depth, period: period, phase: Double(index) * 1.7)
            view.place = { bounds in
                bob.frame = bounds
                lean.bounds = bounds
                lean.position = CGPoint(x: bounds.midX, y: bounds.maxY)
            }
            return view
        }

        func updateUIView(_ view: SkyMotionView, context: Context) {
            if let lean = view.art, lean.contents as AnyObject? !== art?.cgImage {
                // At once: a fade would never play while the sky holds still (paused layer
                // time), leaving the other look's balloon in place.
                CATransaction.begin()
                CATransaction.setDisableActions(true)
                lean.contents = art?.cgImage
                lean.contentsScale = art?.scale ?? 1
                CATransaction.commit()
            }
            view.moving = moving
        }
    }

    private func tapped(at point: CGPoint, width: CGFloat) {
        // Never behind a game: the window's taps reach here while home is covered too.
        guard moving else { return }
        // A balloon's target is its whole outline, widened to a fingertip for the small
        // ones; where two overlap, the nearer middle wins.
        let targets = Self.fleet.map { balloon in
            let height = balloon.width / Self.balloonAspect
            return CGRect(x: width - balloon.end - balloon.width, y: balloon.top, width: balloon.width, height: height)
                .insetBy(dx: -max(Self.target - balloon.width, 0) / 2, dy: -max(Self.target - height, 0) / 2)
        }
        let distance = { (r: CGRect) in hypot(r.midX - point.x, r.midY - point.y) }
        guard let i = targets.indices.filter({ targets[$0].contains(point) })
            .min(by: { distance(targets[$0]) < distance(targets[$1]) }) else { return }
        // Gone off the top: nothing there to tap until its replacement starts to inflate.
        if Date.now.timeIntervalSince(slippedAt[i]) < Self.slipAway { return }
        pushes[i] = point.x < targets[i].midX ? 1 : -1
        swings[i] += 1
        runTaps = i == runBalloon && Date.now.timeIntervalSince(lastTap) < Self.tapRunGap ? runTaps + 1 : 1
        runBalloon = i
        lastTap = .now
        guard runTaps >= Self.tapsToSlip else { return }
        runTaps = 0
        slippedAt[i] = .now
        slips[i] += 1
        launcherHaptics.play(slipHaptic)
    }
}

/// The night's stars, a third of them twinkling, run by Core Animation like the fleet.
/// `top` is where the view's top sits in the stars' own y.
private struct StarField: UIViewRepresentable {
    let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)]
    let width: CGFloat
    let top: CGFloat
    let ink: UIColor
    let moving: Bool

    func makeUIView(context: Context) -> SkyMotionView { SkyMotionView() }

    func updateUIView(_ view: SkyMotionView, context: Context) {
        let ink = ink.resolvedColor(with: view.traitCollection).cgColor
        if view.drawn != [width, ink] {
            view.drawn = [width, ink]
            view.layer.sublayers?.forEach { $0.removeFromSuperlayer() }
            let dots = stars.map { star in
                CGPath(ellipseIn: CGRect(x: star.x * width - star.r, y: star.y - top - star.r,
                                         width: star.r * 2, height: star.r * 2), transform: nil)
            }
            let fixed = CAShapeLayer()
            let path = CGMutablePath()
            for i in dots.indices where i % 3 != 0 { path.addPath(dots[i]) }
            fixed.path = path
            fixed.fillColor = ink.copy(alpha: 0.75)
            view.layer.addSublayer(fixed)
            for i in stride(from: 0, to: dots.count, by: 3) {
                let star = CAShapeLayer()
                star.path = dots[i]
                star.fillColor = ink
                SkyMotionView.wave(star, "opacity", around: 0.45, by: 0.3, period: 2.4 + Double(i % 4) * 0.6,
                                   phase: Double(i))
                view.layer.addSublayer(star)
            }
        }
        view.moving = moving
    }
}

/// Hosts sky layers whose Core Animation clock holds while the sky does not move and
/// carries on from there.
private final class SkyMotionView: UIView {
    /// Lays the layers out in the view's bounds.
    var place: (CGRect) -> Void = { _ in }
    /// A balloon's artwork.
    var art: CALayer?
    /// What the layers were last drawn for, so they're built again only when it changes.
    var drawn: [AnyHashable] = []

    var moving = true {
        didSet {
            guard moving != oldValue else { return }
            if moving {
                let held = layer.timeOffset
                layer.speed = 1
                layer.timeOffset = 0
                layer.beginTime = 0
                layer.beginTime = layer.convertTime(CACurrentMediaTime(), from: nil) - held
            } else {
                let now = layer.convertTime(CACurrentMediaTime(), from: nil)
                layer.speed = 0
                layer.timeOffset = now
            }
        }
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        isUserInteractionEnabled = false
    }

    required init?(coder: NSCoder) { fatalError() }

    override func layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        place(bounds)
        CATransaction.commit()
    }

    /// Sets `keyPath` of `layer` swinging for ever through `around + by · sin(2πt / period + phase)`.
    static func wave(_ layer: CALayer, _ keyPath: String, around: Double = 0, by: Double, period: Double,
                     phase: Double) {
        let wave = CABasicAnimation(keyPath: keyPath)
        wave.fromValue = around - by
        wave.toValue = around + by
        wave.duration = period / 2
        wave.autoreverses = true
        wave.repeatCount = .infinity
        // Close to a sine's easing, from trough to crest and back.
        wave.timingFunction = CAMediaTimingFunction(controlPoints: 0.37, 0, 0.63, 1)
        // The trough is a quarter turn before the phase's zero.
        wave.timeOffset = (phase / (2 * .pi) + 0.25).truncatingRemainder(dividingBy: 1) * period
        // Kept through the app's trips to the background.
        wave.isRemovedOnCompletion = false
        layer.add(wave, forKey: keyPath)
    }
}

/// Taps anywhere in the window, in this view's coordinates. The fleet flies beside the
/// large title, where the navigation bar takes every touch, so the sky listens at the
/// window instead: alongside everything else, cancelling and delaying nothing. A tap on
/// something presented over the navigation stack, a sheet, isn't the sky's.
private struct WindowTaps: UIViewRepresentable {
    let onTap: (CGPoint) -> Void

    func makeUIView(context: Context) -> TapView { TapView() }
    func updateUIView(_ view: TapView, context: Context) { view.onTap = onTap }

    final class TapView: UIView, UIGestureRecognizerDelegate {
        var onTap: (CGPoint) -> Void = { _ in }
        private lazy var recognizer: UITapGestureRecognizer = {
            let recognizer = UITapGestureRecognizer(target: self, action: #selector(tapped))
            recognizer.cancelsTouchesInView = false
            recognizer.delaysTouchesEnded = false
            recognizer.delegate = self
            return recognizer
        }()

        override func willMove(toWindow newWindow: UIWindow?) {
            window?.removeGestureRecognizer(recognizer)
            newWindow?.addGestureRecognizer(recognizer)
        }

        override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? { nil }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

        @objc private func tapped(_ recognizer: UITapGestureRecognizer) {
            guard let window else { return }
            var responder: UIResponder? = self
            while let next = responder, !(next is UINavigationController) { responder = next.next }
            if let stack = (responder as? UINavigationController)?.view,
               window.hitTest(recognizer.location(in: window), with: nil)?.isDescendant(of: stack) != true {
                return
            }
            onTap(recognizer.location(in: self))
        }
    }
}

/// Above the top of the screen, for a pull-down to find: a craft towing a banner just out
/// of sight, flying right a little further with each pull, and above it, for a firmer
/// pull, the sun by day or a crescent moon among a few more stars by night. Both start at
/// the left: the toolbar pills a pull draws them past sit at the right, and the name pill
/// grows with the name. Laid out around its own middle, `center` points above the top of
/// the screen. Android: MainScreen.kt's HiddenSky, which its RubberBand lets a pull show.
private struct HiddenSky: View {
    let dark: Bool
    let craft: SkyCraft
    /// Seconds the craft has flown while pulls showed it.
    let flight: TimeInterval

    static let center: CGFloat = -105
    private static let height: CGFloat = 190
    // From the top of this view: the craft's top edge 36 points above the screen's top,
    // the sun or moon's middle 80.
    private static let craftTop: CGFloat = 164
    private static let orbMiddle: CGFloat = 120
    /// Where the first pull finds the craft; it flies right from there, wrapping round once
    /// it has left on the right.
    private static let craftStart: CGFloat = 18
    /// Wider than any craft and its banner in any language, so it wraps out of sight.
    private static let craftRoom: CGFloat = 240
    // x as a fraction of the width, y and radius in points from the top of this view.
    private static let stars: [(x: CGFloat, y: CGFloat, r: CGFloat)] = [
        (0.08, 40, 1), (0.42, 22, 1.2), (0.55, 90, 0.9), (0.86, 46, 1.1), (0.94, 120, 0.8), (0.3, 112, 1),
    ]

    var body: some View {
        GeometryReader { geo in
            let width = geo.size.width
            ZStack(alignment: .topLeading) {
                // Its own view, so the craft's every frame passes it by.
                Lights(dark: dark, width: width)
                let flown = (Self.craftStart + Self.craftRoom + craft.speed * flight)
                    .truncatingRemainder(dividingBy: width + Self.craftRoom)
                TowedBanner(craft: craft, t: flight)
                    .offset(x: flown - Self.craftRoom, y: Self.craftTop + craft.bob(flight))
            }
        }
        .frame(height: Self.height)
    }

    /// The stars and the sun, or the moon: a crescent cut from a full disc.
    private struct Lights: View {
        let dark: Bool
        let width: CGFloat

        @Environment(\.pbPalette) private var palette

        var body: some View {
            ZStack(alignment: .topLeading) {
                if dark {
                    ForEach(HiddenSky.stars.indices, id: \.self) { i in
                        let star = HiddenSky.stars[i]
                        Circle()
                            .fill(palette.onSurface.opacity(0.75))
                            .frame(width: star.r * 2, height: star.r * 2)
                            .position(x: star.x * width, y: star.y)
                    }
                    Circle()
                        .subtracting(Circle().offset(x: 12, y: -9))
                        .fill(palette.onSurface)
                        .frame(width: 38, height: 38)
                        .position(x: width * 0.13, y: HiddenSky.orbMiddle)
                } else {
                    ZStack {
                        Circle().fill(PBPalette.fleetGold[1].opacity(0.25)).frame(width: 66, height: 66)
                        Circle()
                            .fill(LinearGradient(colors: [PBPalette.fleetGold[1], PBPalette.fleetGold[0]],
                                                 startPoint: .top, endPoint: .bottom))
                            .frame(width: 44, height: 44)
                    }
                    .position(x: width * 0.13, y: HiddenSky.orbMiddle)
                }
            }
        }
    }
}

/// A tapped balloon's swing (degrees) and bounce (points).
private struct Swing {
    var angle = 0.0
    var lift = 0.0
}

/// A balloon slipping its string: how far it has risen and swayed, and the new
/// one's inflation.
private struct Slip {
    var rise = 0.0
    var sway = 0.0
    var scale = 1.0
}

/// The launcher's own haptics, in CONTRACT.md §12's primitives (Android: MainScreen.kt
/// `SLIP_HAPTIC`): a balloon slipping its string swells slowly.
@MainActor private let launcherHaptics = GameHaptics(idleShutdown: true)
private let slipHaptic = [HapticStep(primitive: .slowRise, scale: 0.5, delay: 0)]

/// A flat cloud: a rounded bar with three circles rising from it, on a 200×90 grid.
private struct Puff: Shape {
    func path(in rect: CGRect) -> Path {
        let s = rect.width / 200
        var path = Path()
        path.addRoundedRect(in: CGRect(x: rect.minX + 16 * s, y: rect.minY + 52 * s, width: 168 * s, height: 34 * s),
                            cornerSize: CGSize(width: 17 * s, height: 17 * s))
        for (cx, cy, r) in [(62.0, 54.0, 30.0), (106.0, 44.0, 38.0), (150.0, 58.0, 24.0)] {
            path.addEllipse(in: CGRect(x: rect.minX + (cx - r) * s, y: rect.minY + (cy - r) * s,
                                       width: 2 * r * s, height: 2 * r * s))
        }
        return path
    }
}

// MARK: - Dock bar (floating over the poster list)

/// The dock's bar at the bottom edge. iOS 27 has a bar with the soft scroll edge, a
/// progressive blur the list dissolves into. iOS 26 (seen on 26.5, Xcode 27 build) draws
/// no blur under this bar, soft or automatic, only a grey veil, so there the bar brings its
/// own (`DockFrost`). Before 26 it is the system bar material with its hairline, like a
/// toolbar. A modifier rather than an inline `if #available` so the SDK-17 build compiles.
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
/// page, the recipe of Android's `DockPanel` (blur alone reads as out-of-focus posters, not
/// frost), but faded in over the top half rather than hard-edged.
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

// MARK: - Previews

/// The home screen's room-card states in one strip, fed by CardSamples so the ones that
/// otherwise need a live room — an Android TV display, a game with no manifest icon, a
/// name long enough to truncate — are reachable while editing. The cards are theme
/// chrome, so the light/dark pair is checking that they adapt rather than sitting as a
/// slab. Mirrored by Android `MainScreen.kt`; a card change wants both.
private struct PreviewStrip<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        ScrollView {
            // Home's own card spacing and padding, so the previews show the gaps the
            // real screen has.
            VStack(spacing: 12) { content }
                .padding(16)
        }
        .background(Color(.systemBackground))
        .pbThemed()
    }
}

#Preview("Nearby — light") {
    PreviewStrip {
        NearbyStatusCard(state: .ask, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .searching, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .none, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .noWifi, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .denied, onAsk: {}, onOpenSettings: {})
        NearbyCard(room: CardSamples.nearbyFull, primary: true) {}
        NearbyCard(room: CardSamples.nearbyDeviceOnly, primary: false) {}
        NearbyCard(room: CardSamples.nearbyLabelOnly, primary: false) {}
        NearbyCard(room: CardSamples.nearbyBare, primary: false) {}
        NearbyCard(room: CardSamples.nearbyAndroidTv, primary: false) {}
        NearbyCard(room: CardSamples.nearbyIconless, primary: false) {}
        NearbyCard(room: CardSamples.nearbyLongName, primary: false) {}
    }
}

#Preview("Nearby — dark") {
    PreviewStrip {
        NearbyStatusCard(state: .ask, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .searching, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .none, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .noWifi, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .denied, onAsk: {}, onOpenSettings: {})
        NearbyCard(room: CardSamples.nearbyFull, primary: true) {}
        NearbyCard(room: CardSamples.nearbyAndroidTv, primary: false) {}
        NearbyCard(room: CardSamples.nearbyIconless, primary: false) {}
        NearbyCard(room: CardSamples.nearbyLongName, primary: false) {}
    }
    .preferredColorScheme(.dark)
}

#Preview("Rejoin — light") {
    PreviewStrip {
        RejoinCard(room: CardSamples.rejoinPlain, primary: true) {}
        RejoinCard(room: CardSamples.rejoinIconless, primary: false) {}
        RejoinCard(room: CardSamples.rejoinPageTitle, primary: false) {}
        RejoinCard(room: CardSamples.rejoinNoCode, primary: false) {}
        RejoinCard(room: CardSamples.rejoinWithDevice, primary: false) {}
        // The room's display is still advertising: its name joins the locator, and its
        // relay-declared platform stands in for a remembered URL that named no box.
        RejoinCard(room: CardSamples.rejoinPlain, advert: CardSamples.nearbyFull, primary: false) {}
        RejoinCard(room: CardSamples.rejoinWeb, primary: false) {}
    }
}

#Preview("Rejoin — dark") {
    PreviewStrip {
        RejoinCard(room: CardSamples.rejoinPlain, primary: true) {}
        RejoinCard(room: CardSamples.rejoinIconless, primary: false) {}
    }
    .preferredColorScheme(.dark)
}
