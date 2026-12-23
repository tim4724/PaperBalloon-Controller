import SwiftUI

/// The open-source licenses. The app has no third-party code, so this is the bundled
/// typeface alone; Android's list is generated from its dependencies.
struct LicensesScreen: View {
    @Environment(\.pbPalette) private var palette

    private static let outfit = Bundle.main.url(forResource: "OFL-outfit", withExtension: "txt")
        .flatMap { try? String(contentsOf: $0, encoding: .utf8) } ?? ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text(verbatim: "Outfit")
                    .font(.headline)
                    .foregroundStyle(palette.onSurface)
                Text(verbatim: Self.outfit)
                    .font(.footnote)
                    .foregroundStyle(palette.onSurfaceVariant)
                    .textSelection(.enabled)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
        }
        .background(palette.background)
        .navigationTitle("Open source licenses")
        .navigationBarTitleDisplayMode(.inline)
    }
}
