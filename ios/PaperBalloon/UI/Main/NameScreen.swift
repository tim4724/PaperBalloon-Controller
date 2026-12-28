import SwiftUI

// MARK: - NameScreen

/// Before the first game, type a name or roll the dice to enable Play.
/// Later renames are `ProfileSheet`'s.
struct NameScreen: View {
    let onPlay: (Profile) -> Void

    @State private var name = ""
    @FocusState private var nameFocused: Bool
    @Environment(\.pbPalette) private var palette
    @Environment(\.verticalSizeClass) private var verticalSizeClass

    private var trimmedName: String {
        name.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func play() {
        guard !trimmedName.isEmpty else { return }
        onPlay(Profile(name: trimmedName))
    }

    var body: some View {
        let compact = verticalSizeClass == .compact
        ScrollView {
            VStack(spacing: 0) {
                if !compact {
                    balloons
                }
                VStack(alignment: .leading, spacing: 12) {
                    if !compact {
                        Text(String(localized: "Name"))
                            .font(.title3.weight(.semibold))
                            .foregroundStyle(palette.onSurface)
                            .accessibilityAddTraits(.isHeader)
                            .padding(.leading, 12)
                    }
                    NameField(name: $name, focused: $nameFocused, large: true, onSubmit: play)
                        .tint(palette.action)
                    Button(action: play) {
                        Text("Play")
                            .font(.pbTitleMedium)
                            .foregroundStyle(palette.onPrimary)
                            .frame(maxWidth: .infinity, minHeight: 56)
                            .background(palette.primary, in: Capsule())
                    }
                    .buttonStyle(PressableCardButtonStyle())
                    .disabled(trimmedName.isEmpty)
                    .opacity(trimmedName.isEmpty ? 0.4 : 1)
                }
                .padding(16)
                .background(palette.sheet, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
                .padding(.bottom, 12)
            }
            .frame(maxWidth: 420)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 20)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(LinearGradient(colors: palette.sky, startPoint: .top, endPoint: .bottom).ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { nameFocused = true }
    }

    // Scale the illustration and gap together so Play fits above the SE keyboard.
    private var balloons: some View {
        GeometryReader { proxy in
            let size = proxy.size.height * 0.78
            HStack(alignment: .bottom, spacing: 20) {
                balloon(1)
                    .frame(height: size * 0.52)
                    .rotationEffect(.degrees(-10))
                    .offset(y: -size * 0.29)
                balloon(0)
                    .frame(height: size)
                balloon(2)
                    .frame(height: size * 0.62)
                    .rotationEffect(.degrees(10))
                    .offset(y: -size * 0.1)
            }
            .frame(maxWidth: .infinity)
        }
        .aspectRatio(2.5, contentMode: .fit)
    }

    private func balloon(_ index: Int) -> some View {
        PBPalette.fleet[index]
            .mask(Image("SkyBalloonPaper").resizable())
            .overlay { PBPalette.fleetDeep[index].mask(Image("SkyBalloonFolds").resizable()) }
            .overlay { Image("SkyBalloon").resizable() }
            .aspectRatio(SkyBackdrop.balloonAspect, contentMode: .fit)
            .accessibilityHidden(true)
    }
}
