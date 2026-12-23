import SwiftUI

struct GameCatalog: View {
    let games: [Game]
    let grid: Bool
    let onOpen: (Game) -> Void
    static let gridGutter: CGFloat = 16
    @Environment(\.pbPalette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HomeSectionTitle(title: "Games")
            // Path-free: on a TV the game is an app, on a laptop a website.
            Text("Start a game on your TV or in your browser.")
                .font(.pbBodyLarge)
                .foregroundStyle(palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        let cards = ForEach(games) { game in
            GameCard(game: game) { onOpen(game) }
        }
        if grid {
            LazyVGrid(columns: [GridItem(.flexible(), spacing: Self.gridGutter, alignment: .top),
                                GridItem(.flexible(), alignment: .top)],
                      spacing: 12) { cards }
        } else {
            cards
        }
    }
}

private struct GameCard: View {
    let game: Game
    let onTap: () -> Void
    @Environment(\.dynamicTypeSize) private var typeSize

    @Environment(\.pbPalette) private var palette

    private func platform(_ icon: String, _ label: String) -> some View {
        HStack(spacing: 5) {
            Image(systemName: icon)
                .accessibilityHidden(true)
                .font(.system(size: 12, weight: .medium))
            Text(label)
                .font(.subheadline)
                .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
        }
    }

    @ViewBuilder private var platforms: some View {
        let tvs = tvPlatforms.filter { game.tvApps[$0.0] == "live" }
        let row = layout(horizontalSpacing: 14, verticalSpacing: 4)
        let tvRow = row {
            ForEach(tvs, id: \.0) { _, name in
                platform("tv", String(localized: name))
            }
        }
        if let host = game.displayHost {
            // Wrap the whole address onto its own row before SwiftUI hyphenates it.
            let website = platform("globe", host)
            if tvs.isEmpty {
                website
            } else {
                ViewThatFits(in: .horizontal) {
                    row {
                        tvRow
                        website
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        tvRow
                        website
                    }
                }
            }
        } else if !tvs.isEmpty {
            tvRow
        }
    }

    private func layout(horizontalSpacing: CGFloat, verticalSpacing: CGFloat) -> AnyLayout {
        typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: verticalSpacing))
            : AnyLayout(HStackLayout(spacing: horizontalSpacing))
    }

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 0) {
                GameArt(game: game)
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    .frame(maxWidth: .infinity)

                VStack(alignment: .leading, spacing: 6) {
                    let titleLayout = layout(horizontalSpacing: 10, verticalSpacing: 6)
                    titleLayout {
                        let nameLayout = layout(horizontalSpacing: 8, verticalSpacing: 6)
                        nameLayout {
                            Text(game.name)
                                .font(.pbDisplay(23, relativeTo: .title3))
                                .foregroundStyle(palette.onSurface)
                                .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
                            StatusTag(game: game)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        // "1–8" with the person glyph standing in for the word "players"
                        // (Game.playersRange).
                        if let range = game.playersRange {
                            HStack(spacing: 6) {
                                Image(systemName: "person.2")
                                    .accessibilityLabel("Players")
                                    .font(.system(size: 14, weight: .medium))
                                Text(range)
                                    .font(.subheadline.weight(.medium))
                            }
                            .foregroundStyle(palette.onSurfaceVariant)
                        }
                    }
                    platforms.foregroundStyle(palette.onSurfaceVariant)
                }
                .padding(EdgeInsets(top: 12, leading: 16, bottom: 15, trailing: 16))
                // On the body rather than the card, whose corners it would fringe the art's with.
                .background(palette.sheet)
            }
            .clipShape(cardShape)
            .overlay(cardShape.strokeBorder(palette.line))
        }
        .buttonStyle(PressableCardButtonStyle())
    }
}
