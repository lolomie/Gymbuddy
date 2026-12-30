import SwiftUI

/// A real, full-width button toggles details. Unlike a container identifier on a
/// DisclosureGroup, the button exposes one unambiguous semantic touch target.
@MainActor
struct GymExpandableRow<Summary: View, Detail: View>: View {
    @Environment(\.gymCopy) private var copy
    @Environment(\.gymPalette) private var palette
    @State private var expanded = false
    let controlID: String
    let rowLabel: String
    private let summary: () -> Summary
    private let detail: () -> Detail

    init(controlID: String, rowLabel: String,
         @ViewBuilder summary: @escaping () -> Summary,
         @ViewBuilder detail: @escaping () -> Detail) {
        self.controlID = controlID
        self.rowLabel = rowLabel
        self.summary = summary
        self.detail = detail
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button {
                expanded.toggle()
            } label: {
                HStack(alignment: .center, spacing: 12) {
                    summary()
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .fixedSize(horizontal: false, vertical: true)
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.accent)
                        .accessibilityHidden(true)
                }
                .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                .contentShape(Rectangle())
                .foregroundStyle(palette.text)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(rowLabel)
            .accessibilityValue(copy(expanded ? "common.expanded" : "common.collapsed"))
            .accessibilityHint(copy(expanded ? "common.hideDetails" : "common.showDetails"))
            .accessibilityIdentifier(controlID)

            // Action buttons are distinct accessibility elements, only when open.
            if expanded { detail() }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
