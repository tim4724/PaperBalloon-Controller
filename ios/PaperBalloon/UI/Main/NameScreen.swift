import SwiftUI

// MARK: - NameScreen

/// Before the first game: which game this is, and a name to type or roll to enable Play.
/// Later renames are `ProfileSheet`'s.
struct NameScreen: View {
    let game: String
    let icon: String?
    let onPlay: (Profile) -> Void

    private static let hills: CGFloat = 72

    @State private var name = ""
    @State private var topInset: CGFloat = 0
    @State private var windowHeight: CGFloat = 1000
    @ScaledMetric(relativeTo: .largeTitle) private var titleLine: CGFloat = 38
    @FocusState private var nameFocused: Bool
    @Environment(\.pbPalette) private var palette
    @Environment(\.colorScheme) private var scheme
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    /// What a keyboard, the name, the field and Play leave of the window, so Play stays in
    /// view on a short phone and in large text.
    private var iconSize: CGFloat { min(92, windowHeight - 541 - titleLine) }

    private var trimmedName: String {
        name.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func play() {
        guard !trimmedName.isEmpty else { return }
        onPlay(Profile(name: trimmedName))
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                if verticalSizeClass != .compact {
                    if let icon, iconSize >= 40 {
                        // The hairline keeps a dark icon apart from the night sky.
                        GameIcon(icon: icon, size: iconSize)
                            .overlay {
                                RoundedRectangle(cornerRadius: iconSize / 4, style: .continuous)
                                    .strokeBorder(palette.onSurface.opacity(0.12))
                            }
                            .padding(.bottom, 12)
                    }
                    Text(game)
                        .font(.pbDisplay(32, relativeTo: .largeTitle))
                        .foregroundStyle(palette.onSurface)
                        .multilineTextAlignment(.center)
                        .accessibilityAddTraits(.isHeader)
                        .padding(.bottom, 32)
                }
                NameField(name: $name, focused: $nameFocused, large: true, onSubmit: play)
                    .tint(palette.action)
                    .padding(.bottom, 14)
                Button(action: play) {
                    Text("Play")
                        .font(.pbTitleMedium)
                        .foregroundStyle(trimmedName.isEmpty ? palette.onSurfaceVariant : palette.onPrimary)
                        .frame(maxWidth: .infinity, minHeight: 56)
                        .background(trimmedName.isEmpty ? palette.onSurface.opacity(scheme == .dark ? 0.1 : 0.18) : palette.primary, in: Capsule())
                }
                .buttonStyle(PressableCardButtonStyle())
                .disabled(trimmedName.isEmpty)
            }
            .padding(.vertical, 12)
            .frame(maxWidth: 372)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 24)
            // The home screen's landscape, still: the form is the sky, and stands on the hills.
            // They hang below the content, or a short screen would scroll to show them.
            .background {
                ZStack(alignment: .bottom) {
                    skyGradient(palette.sky)
                    Hills().frame(height: Self.hills)
                }
                // Up behind the navigation bar, whose inset the scroll view keeps.
                .padding(.top, -topInset)
                .padding(.bottom, -Self.hills)
                .background(alignment: .top) {
                    // And past it, for a pull-down.
                    palette.sky[0].frame(height: 1000).offset(y: -topInset - 1000)
                }
            }
        }
        .scrollBounceBehavior(.basedOnSize)
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: { topInset = $0 }
        // The insets include the keyboard's, so this holds still as it slides.
        .onGeometryChange(for: CGFloat.self) {
            $0.size.height + $0.safeAreaInsets.top + $0.safeAreaInsets.bottom
        } action: { windowHeight = $0 }
        .background(palette.background.ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { nameFocused = true }
    }
}
