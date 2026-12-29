import SwiftUI
import UIKit

// MARK: - ProfileSheet

struct ProfileSheet: View {
    let onSave: (Profile) -> Void

    @State private var name: String
    /// The sheet exists to type one name, so it opens with the field live. It also
    /// earns the height: in a compact height (landscape, in-game) UIKit presents this
    /// FULL-SCREEN, and the keyboard is what fills the space under the row. Android
    /// opens with the keyboard too, in both orientations (see its ProfileSheet).
    @FocusState private var nameFocused: Bool
    @Environment(\.pbPalette) private var palette
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.dismiss) private var dismiss

    init(initial: Profile?, onSave: @escaping (Profile) -> Void) {
        self.onSave = onSave
        _name = State(initialValue: initial?.name ?? "")
    }

    private var trimmedName: String {
        name.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func save() {
        guard !trimmedName.isEmpty else { return }
        onSave(Profile(name: trimmedName))
    }

    /// Two layouts, like Android's: stacked, and in a compact height (a phone in
    /// landscape, in-game) the field and Save sharing a row with the title dropped —
    /// the field can show its own placeholder. AnyLayout switches without rebuilding the field, so a page
    /// turning the screen mid-rename keeps its focus and keyboard.
    ///
    /// The compact row leads with a close button. UIKit presents the sheet
    /// full-screen there, so there is no backdrop to tap away and the keyboard hides
    /// most of the sheet — swipe-down still dismisses, but nothing says so. Keeping it
    /// a real sheet (`presentationCompactAdaptation(.none)`) crashes inside UIKit's
    /// sheet interaction on iOS 26.
    ///
    /// Picked by size class, not measured space: AppSheetContainer takes the
    /// content's IDEAL height for its detent, so a GeometryReader in here is proposed
    /// no height and collapses.
    var body: some View {
        let compact = verticalSizeClass == .compact
        let layout = compact
            ? AnyLayout(HStackLayout(spacing: 12))
            : AnyLayout(VStackLayout(alignment: .leading, spacing: 16))
        VStack(alignment: .leading, spacing: 16) {
            if !compact {
                Text(String(localized: "Name"))
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(palette.onSurface)
            }
            layout {
                if compact { GlassCloseButton(label: String(localized: "Cancel")) { dismiss() } }
                NameField(name: $name, focused: $nameFocused, onSubmit: save)
                saveButton(fullWidth: !compact)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, compact ? 16 : 24)
        .padding(.bottom, compact ? 20 : 28)
        .onAppear { nameFocused = true }
    }

    private func saveButton(fullWidth: Bool) -> some View {
        Button(action: save) {
            Text(String(localized: "Save"))
                .font(.pbTitleMedium)
                .foregroundStyle(palette.onPrimary)
                .frame(maxWidth: fullWidth ? .infinity : nil)
        }
        .modifier(ProminentGlassButton())
        .buttonBorderShape(.roundedRectangle(radius: 14))
        .controlSize(.large)
        .disabled(trimmedName.isEmpty)
    }
}

// MARK: - NameField

/// The name's one field, with its rules and the dice. `large` is `NameScreen`'s look.
struct NameField: View {
    @Binding var name: String
    let focused: FocusState<Bool>.Binding
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.colorScheme) private var scheme
    var large = false
    let onSubmit: () -> Void

    @Environment(\.pbPalette) private var palette

    var body: some View {
        HStack(spacing: 8) {
            // As wide as the dice, so the name stands in the middle.
            if large { Color.clear.frame(width: 44, height: 44) }
            TextField("", text: $name, prompt: large || verticalSizeClass == .compact
                ? Text("Name").foregroundStyle(palette.onSurfaceVariant) : nil)
                .accessibilityLabel(String(localized: "Name"))
                .focused(focused)
                .textInputAutocapitalization(.words)
                // A player name is a proper noun — correcting it is always wrong. It
                // also drops the QuickType bar, which is height this sheet can't spare
                // in landscape.
                .autocorrectionDisabled()
                .submitLabel(.done)
                .onSubmit(onSubmit)
                .font(large ? .pbDisplay(24, relativeTo: .title2) : .pbBodyLarge)
                .multilineTextAlignment(large ? .center : .leading)
                .foregroundStyle(palette.onSurface)
                .onChange(of: name) { _, newValue in
                    let capped = Profile.capped(newValue)
                    if capped != newValue { name = capped }
                }
            // The glyph is the whole label, and a `.plain` button is tappable only
            // where its label draws — so a bare glyph is a ~22pt target. The frame is
            // the touch area, not the art: Android's dice sits in an IconButton and
            // gets the 48dp minimum for free.
            Button { name = FunnyName.random() } label: {
                Image(systemName: "die.face.5.fill")
                    .font(.title2)
                    .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                    .foregroundStyle(palette.onSurface)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Generate a random name")
        }
        .padding(.horizontal, large ? 12 : 16)
        .frame(minHeight: large ? 60 : 52)
        .frame(maxWidth: .infinity)
        .background(
            // At night the sheets' near-black would be a hole in the sky.
            large ? (scheme == .dark ? palette.surfaceContainerHighest : palette.sheet) : Color(uiColor: .tertiarySystemFill),
            in: RoundedRectangle(cornerRadius: large ? 30 : 12, style: .continuous)
        )
    }
}
