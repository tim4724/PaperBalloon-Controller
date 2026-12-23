import SwiftUI
import UIKit

struct HomeRoomSection: View {
    let home: HomeRooms
    let rejoin: RecentRoom?
    let nearbyState: NearbyStatus
    let onAsk: () -> Void
    let onRejoin: (RecentRoom) -> Void
    let onJoin: (JoinOutcome) -> Void
    @Environment(MessageCenter.self) private var messages

    var body: some View {
        if let banner = messages.gameEndBanner {
            GameEndBanner(message: banner) { messages.dismissGameEndBanner() }
                .transition(.move(edge: .top).combined(with: .opacity))
        }

        if rejoin != nil || !home.nearby.isEmpty {
            HomeSectionTitle(title: "Nearby")
                .transition(.opacity)
        }
        if let rejoin {
            RejoinCard(room: rejoin, advert: home.rejoinAdvert) {
                onRejoin(rejoin)
            }
            .transition(.opacity.combined(with: .scale(scale: 0.96)))
        }

        // Permission actions remain available alongside a rejoin card. The
        // App Clip has no Bonjour support and never offers discovery.
        if !PB.isAppClip, nearbyState == .ask || nearbyState == .denied
            || (home.nearby.isEmpty && rejoin == nil) {
            NearbyStatusCard(
                state: nearbyState,
                onAsk: onAsk,
                onOpenSettings: {
                    guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
                    UIApplication.shared.open(url)
                }
            )
            .transition(.opacity)
        }
        ForEach(home.nearby) { room in
            NearbyCard(room: room) {
                onJoin(room.target)
            }
            .transition(.opacity.combined(with: .scale(scale: 0.96)))
        }
    }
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
            .accessibilityAddTraits(.isButton)
            .accessibilityAction(.escape, onDismiss)
    }
}

// MARK: - RoomCard

/// A room the player can enter right now — the one they just left, or one a display is
/// advertising. The two are the same object to a player, so they are one card; only where
/// the pieces come from differs, which is what `RejoinCard` and `NearbyCard` supply.
///
/// Flat and neutral, like the game's card in the catalog, with Play in ink: coral
/// stays Scan's alone, however many rooms there are.
private struct RoomCard: View {
    let game: Game
    let title: String
    let roomCode: String
    /// The display's own label ("Wohnzimmer"). Blank when nothing on the LAN names the room.
    let label: String
    /// `pbp` — which box the room is on (§6). Nil when the URL declared nothing.
    let platform: String?
    let onTap: () -> Void

    @Environment(\.dynamicTypeSize) private var typeSize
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
            Button(action: onTap) {
                Text("Play")
                    .font(.pbTitleMedium)
                    .foregroundStyle(palette.onPrimary)
                    .frame(maxWidth: .infinity, minHeight: 48)
                    .background(palette.primary, in: Capsule())
            }
            .buttonStyle(PressableCardButtonStyle())
        }
        .padding(14)
        .frame(maxWidth: .infinity)
        .background(palette.sheet, in: cardShape)
        .overlay(cardShape.strokeBorder(palette.line))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel([String(localized: "Play"), title, roomCode.map(String.init).joined(separator: " "), locator]
            .filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { onTap() }
    }

    private var row: some View {
        HStack(spacing: 14) {
            GameIcon(game: game, tint: palette.onSurface)
            VStack(alignment: .leading, spacing: 2) {
                cardTitle(title, roomCode,
                          codeColor: palette.onSurface.opacity(0.55))
                    .font(.pbTitleMedium)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
                    .truncationMode(.tail)
                if !locator.isEmpty {
                    Text(locator)
                        .font(.pbBodyMedium)
                        .opacity(0.72)
                        .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
                        .truncationMode(.tail)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(palette.onSurface)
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
    let onTap: () -> Void

    var body: some View {
        RoomCard(game: room.game,
                 title: room.title ?? room.game.name,
                 roomCode: room.roomCode,
                 label: advert?.label ?? "",
                 platform: advert?.platform ?? room.platform,
                 onTap: onTap)
    }
}

/// A room a display on this network is advertising (contract §8).
private struct NearbyCard: View {
    let room: NearbyRoom
    let onTap: () -> Void

    var body: some View {
        RoomCard(game: room.game,
                 title: room.game.name,
                 roomCode: room.roomCode,
                 label: room.label,
                 platform: room.platform,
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
/// manually", at the same size. Tonal, not coral: this is one-time setup that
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

    /// A 40pt minimum height keeps the muted states interchangeable without the cards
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
        .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
        .padding(.horizontal, 4)
        .contentShape(Rectangle())
    }
}

// MARK: - Previews

/// The home screen's room-card states in one strip, fed by CardSamples so the ones that
/// otherwise need a live room — an Android TV display, a game with no manifest icon, a
/// name long enough to truncate — are reachable while editing. The cards are theme
/// chrome, so the light/dark pair is checking that they adapt rather than sitting as a
/// slab. Mirrored by Android `HomeRoomSection.kt`; a card change wants both.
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
        NearbyCard(room: CardSamples.nearbyFull) {}
        NearbyCard(room: CardSamples.nearbyDeviceOnly) {}
        NearbyCard(room: CardSamples.nearbyLabelOnly) {}
        NearbyCard(room: CardSamples.nearbyBare) {}
        NearbyCard(room: CardSamples.nearbyAndroidTv) {}
        NearbyCard(room: CardSamples.nearbyIconless) {}
        NearbyCard(room: CardSamples.nearbyLongName) {}
    }
}

#Preview("Nearby — dark") {
    PreviewStrip {
        NearbyStatusCard(state: .ask, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .searching, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .none, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .noWifi, onAsk: {}, onOpenSettings: {})
        NearbyStatusCard(state: .denied, onAsk: {}, onOpenSettings: {})
        NearbyCard(room: CardSamples.nearbyFull) {}
        NearbyCard(room: CardSamples.nearbyAndroidTv) {}
        NearbyCard(room: CardSamples.nearbyIconless) {}
        NearbyCard(room: CardSamples.nearbyLongName) {}
    }
    .preferredColorScheme(.dark)
}

#Preview("Rejoin — light") {
    PreviewStrip {
        RejoinCard(room: CardSamples.rejoinPlain) {}
        RejoinCard(room: CardSamples.rejoinIconless) {}
        RejoinCard(room: CardSamples.rejoinPageTitle) {}
        RejoinCard(room: CardSamples.rejoinNoCode) {}
        RejoinCard(room: CardSamples.rejoinWithDevice) {}
        // The room's display is still advertising: its name joins the locator, and its
        // relay-declared platform stands in for a remembered URL that named no box.
        RejoinCard(room: CardSamples.rejoinPlain, advert: CardSamples.nearbyFull) {}
        RejoinCard(room: CardSamples.rejoinWeb) {}
    }
}

#Preview("Rejoin — dark") {
    PreviewStrip {
        RejoinCard(room: CardSamples.rejoinPlain) {}
        RejoinCard(room: CardSamples.rejoinIconless) {}
    }
    .preferredColorScheme(.dark)
}
