import SwiftUI

struct HomeSectionTitle: View {
    let title: LocalizedStringKey
    @Environment(\.pbPalette) private var palette

    var body: some View {
        Text(title)
            .accessibilityAddTraits(.isHeader)
            .font(.pbDisplay(22, relativeTo: .title3))
            .foregroundStyle(palette.onSurface)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The room and game cards' outline: flat, with a hairline.
let cardShape = RoundedRectangle(cornerRadius: 24, style: .continuous)
