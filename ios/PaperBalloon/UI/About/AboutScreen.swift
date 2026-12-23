import SwiftUI

/// The About hub: the feedback form and the website, then the legal documents (privacy
/// notice + imprint, kept plainly labeled so the Impressum stays findable) and the
/// open-source licenses. Two taps from home (info icon → here → document), satisfying the
/// "reachable from within the app" requirement for the Impressum.
struct AboutScreen: View {
    let onSendFeedback: () -> Void
    let onOpenPrivacy: () -> Void
    let onOpenImprint: () -> Void
    let onOpenLicenses: () -> Void

    @Environment(\.pbPalette) private var palette
    @Environment(\.openURL) private var openURL

    var body: some View {
        ZStack {
            palette.background.ignoresSafeArea()
            VStack(spacing: 0) {
                ScrollView {
                    VStack(spacing: 0) {
                        AboutRow(label: "Send feedback", action: onSendFeedback)
                        Divider()
                        // The marketing site is a full website, not a legal doc, so it opens
                        // in the system browser rather than the in-app WebDocScreen viewer.
                        AboutRow(label: "paperballoon.games", icon: "arrow.up.forward") {
                            if let url = URL(string: PB.localizedWebsiteURL) { openURL(url) }
                        }
                        Divider()
                        AboutRow(label: "Privacy Policy", action: onOpenPrivacy)
                        Divider()
                        AboutRow(label: "Impressum", action: onOpenImprint)
                        Divider()
                        AboutRow(label: "Open source licenses", action: onOpenLicenses)
                        Divider()
                    }
                }
                .scrollBounceBehavior(.basedOnSize)

                Text("Version \(PB.appVersion)")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .padding(.vertical, 20)
            }
        }
        .navigationTitle("About")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct AboutRow: View {
    let label: LocalizedStringKey
    // "chevron.right" = pushes an in-app screen; external links pass "arrow.up.forward".
    var icon: String = "chevron.right"
    let action: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        Button(action: action) {
            HStack {
                Text(label)
                    .font(.pbBodyLarge)
                    .foregroundStyle(palette.onSurface)
                Spacer()
                Image(systemName: icon)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 18)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
