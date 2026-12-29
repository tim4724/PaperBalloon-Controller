import SwiftUI
import Observation
import UIKit
import StoreKit

// MARK: - Routes

struct GameHostParams: Hashable {
    let joinUrl: String
    let title: String
    /// The manifest icon, for the name screen.
    let icon: String?
    let allowedHosts: [String]
}

enum Route: Hashable {
    case chooseName(GameHostParams)
    case gameHost(GameHostParams)
    case about
    case licenses
    case webDoc(String)
}

// MARK: - Router

@MainActor @Observable final class AppRouter {

    var path: [Route] = []
    var pendingDeepLink: String? = nil
    /// App Clip only: the pending link is the one the clip was last opened by. iOS reopens
    /// a clip from App Library or Spotlight with its last invocation URL, unasked, and
    /// nothing tells that apart from a fresh scan of the same QR. Android can, and drops
    /// the link (FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY in MainActivity).
    var deepLinkIsRepeat = false
    let messages = MessageCenter()
    /// Home's room cards. Here, not in MainScreen, so a game's exit can reach them.
    let homeRoomPoll = HomeRoomPoll()

    private static let lastLinkKey = "clip.lastLink"

    func handleIncomingURL(_ url: URL) {
        // Deep link always lands on Main; MainScreen owns the resolve + join.
        path.removeAll()
        let link = incomingJoinLink(url)
        pendingDeepLink = link
        if PB.isAppClip {
            deepLinkIsRepeat = link != nil && link == UserDefaults.standard.string(forKey: Self.lastLinkKey)
            UserDefaults.standard.set(link, forKey: Self.lastLinkKey)
        }
    }

    func consumeDeepLink() {
        pendingDeepLink = nil
        deepLinkIsRepeat = false
    }

    func join(game: Game, roomCode: String, url: String) -> Bool {
        guard path.isEmpty, pendingDeepLink == nil else { return false }
        RecentRoomStore.remember(game: game, joinUrl: url, roomCode: roomCode)
        let params = GameHostParams(joinUrl: url, title: game.name, icon: game.icon, allowedHosts: game.hosts)
        // Keep the idle timer and App Clip offer tied to actual gameplay.
        path.append(ProfileStore.picked() == nil ? .chooseName(params) : .gameHost(params))
        return true
    }

    func push(_ route: Route) {
        // A second tap that lands while the first push is still sliding in would stack
        // the same screen twice.
        if path.last == route { return }
        path.append(route)
    }

    func pop() {
        if !path.isEmpty { path.removeLast() }
    }

    func gameEnded(reason: String?) {
        // The player didn't choose to leave — silence would read as a crash. Shown as a
        // banner in the home rejoin slot, not a bottom overlay. (A load failure isn't a
        // session end: the host shows a retry overlay in place.)
        pop()
        // A full room can still remember this player's slot. Clear the launcher
        // card but let the controller keep its clientId for a later join (§6).
        // Replacement keeps the card. Other ends suppress stale cards immediately.
        switch reason {
        case "game_full": RecentRoomStore.clear()
        case "replaced": break
        default: RecentRoomStore.end()
        }
        messages.showGameEndBanner(gameEndMessage(reason))
    }
}

// MARK: - Transient messages

@MainActor @Observable final class MessageCenter {

    var toast: String? = nil
    // The game-end notice, rendered by MainScreen as a banner in the rejoin slot (not a
    // floating overlay). Auto-clears after 5s; a tap/swipe on the banner clears it early.
    var gameEndBanner: String? = nil

    @ObservationIgnored private var toastTask: Task<Void, Never>? = nil
    @ObservationIgnored private var gameEndTask: Task<Void, Never>? = nil

    func showToast(_ text: String, long: Bool = false) {
        toastTask?.cancel()
        toast = text
        toastTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(long ? 3.5 : 2.0))
            guard !Task.isCancelled, let self else { return }
            self.toast = nil
        }
    }

    func showGameEndBanner(_ text: String) {
        gameEndTask?.cancel()
        gameEndBanner = text
        AccessibilityNotification.Announcement(text).post()
        gameEndTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(5.0))
            guard !Task.isCancelled, let self else { return }
            self.gameEndBanner = nil
        }
    }

    func dismissGameEndBanner() {
        gameEndTask?.cancel()
        gameEndBanner = nil
    }
}

// MARK: - Root view

struct RootView: View {

    @Bindable var router: AppRouter
    // App Clip only: the full-app offer, raised when a game hands back to home — the
    // moment the player has just seen what it does, and never over a live controller.
    @State private var offerFullApp = false

    var body: some View {
        ZStack {
            NavigationStack(path: $router.path) {
                MainScreen(
                    deepLink: router.pendingDeepLink,
                    deepLinkIsRepeat: router.deepLinkIsRepeat,
                    isTopVisible: router.path.isEmpty,
                    poll: router.homeRoomPoll,
                    onDeepLinkConsumed: { router.consumeDeepLink() },
                    onJoin: router.join,
                    // A privacy/imprint link opens the in-app doc viewer over Main,
                    // rather than routing the URL through the join resolver.
                    onOpenLegalDoc: { router.push(.webDoc($0)) },
                    onOpenAbout: { router.push(.about) }
                )
                .navigationDestination(for: Route.self) { route in
                    switch route {
                    case .chooseName(let params):
                        NameScreen(game: params.title, icon: params.icon) { profile in
                            guard router.path.last == route else { return }
                            ProfileStore.save(profile)
                            // Replace name entry so leaving the game returns directly home.
                            router.path = [.gameHost(params)]
                        }
                    case .gameHost(let params):
                        GameHostScreen(
                            joinUrl: params.joinUrl,
                            title: params.title,
                            allowedHosts: params.allowedHosts,
                            onLeave: { router.pop() },
                            onGameEnd: { router.gameEnded(reason: $0) }
                        )
                    case .about:
                        AboutScreen(
                            onSendFeedback: { router.push(.webDoc(PB.localizedContactURL)) },
                            onOpenPrivacy: { router.push(.webDoc(PB.privacyURL)) },
                            onOpenImprint: { router.push(.webDoc(PB.imprintURL)) },
                            onOpenLicenses: { router.push(.licenses) }
                        )
                    case .licenses:
                        LicensesScreen()
                    case .webDoc(let url):
                        WebDocScreen(url: url, onOpenDoc: { router.push(.webDoc($0)) })
                    }
                }
            }
            // Above the NavigationStack so a toast floats over whatever screen is up.
            MessageOverlay()
        }
        .pbThemed()
        .modifier(HorizontalBars())
        .environment(router.messages)
        // Pull the served manifest once per launch. Here, above the stack: a join pushes
        // the game host over home, and ManifestStore doesn't retry a cancelled fetch.
        .task { await ManifestStore.shared.refresh() }
        // NavigationStack can skip appearance callbacks. Tie the room lifetime,
        // idle timer and system chrome to the same route transition.
        .onChange(of: router.path, initial: true) { oldPath, path in
            let isGame: (Route) -> Bool = { if case .gameHost = $0 { return true } else { return false } }
            let previous = oldPath.first(where: isGame)
            let game = path.first(where: isGame)
            if previous != nil, previous != game { RecentRoomStore.leave() }
            // Here because a swipe back pops the path without going through the router.
            if previous != nil, game == nil { router.homeRoomPoll.offerRejoin() }
            if game != nil { RecentRoomStore.enter() }
            UIApplication.shared.isIdleTimerDisabled = game != nil
            if game == nil {
                ChromeState.shared.reset()
            } else if ChromeState.shared.orientation == nil {
                // A page is portrait until it asks (§10), except on the Duo's inner
                // screen, where the root locks nothing.
                ChromeState.shared.orientation = .portrait
            }
            if PB.isAppClip {
                offerFullApp = game == nil && previous != nil
            }
        }
        .appStoreOverlay(isPresented: $offerFullApp) {
            SKOverlay.AppClipConfiguration(position: .bottom)
        }
        .task {
            // Warm the web engine for the first game join, once launch has settled.
            // A join can't realistically happen this early (it needs a scan or typed
            // code), and if one does, retire() makes this a no-op.
            do { try await Task.sleep(for: .seconds(1)) } catch { return }
            // Creating the web view blocks the main thread for several frames. A scroll runs
            // the main loop in tracking mode, so in default mode this waits for it to end.
            RunLoop.main.perform(inModes: [.default]) {
                MainActor.assumeIsolated { WebViewWarmer.warmUp() }
            }
        }
    }
}

// MARK: - Message overlay

struct MessageOverlay: View {

    @Environment(MessageCenter.self) private var messages

    var body: some View {
        VStack {
            if let toast = messages.toast {
                Text(toast)
                    .font(.pbBodyMedium)
                    .foregroundStyle(.white)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(Capsule().fill(Color(white: 0.15, opacity: 0.92)))
                    .padding(.horizontal, 32)
                    .transition(.opacity)
            }
        }
        .padding(.bottom, 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .allowsHitTesting(false)
        .animation(.easeInOut(duration: 0.2), value: messages.toast)
    }
}
