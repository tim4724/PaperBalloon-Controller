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
                                .font(.title3.weight(.semibold))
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
                    let places = meta
                    if !places.isEmpty {
                        let placesLayout = layout(horizontalSpacing: 14, verticalSpacing: 4)
                        placesLayout {
                            ForEach(places.indices, id: \.self) { i in
                                HStack(spacing: 5) {
                                    Image(systemName: places[i].icon)
                                        .accessibilityHidden(true)
                                        .font(.system(size: 12, weight: .medium))
                                    Text(places[i].label)
                                        .font(.subheadline)
                                        .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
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
