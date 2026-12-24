import SwiftUI
import FractonicaInstruments

/// One instrument that is lent: its name, how it stands, its switch; of a
/// Mac's, which one it is. The small app Fractonica Device shows the same rows.
struct InstrumentRow<More: View>: View {
    let line: DeviceReading.Line
    let scribe: Scribe
    let set: (Bool) -> Void
    /// What stands under the row, above its rule.
    @ViewBuilder let more: () -> More

    var body: some View {
        let palette = scribe.palette, name = line.instrument.name
        VStack(spacing: 0) {
            HStack(spacing: scribe.length(10)) {
                VStack(alignment: .leading, spacing: scribe.length(4)) {
                    scribe.engraved(line.instrument.word, 8.5, palette.bone)
                    scribe.letter(line.state, 11, line.isLive ? palette.lumen : palette.ash)
                        .fixedSize(horizontal: false, vertical: true)
                    if let which = line.which {
                        scribe.letter(which, 11, palette.ash).lineLimit(1)
                    }
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(line.instrument.word)
                .accessibilityValue([line.state, line.which].compactMap { $0 }.joined(separator: ", "))
                .accessibilityIdentifier("device.\(name)")
                Spacer(minLength: scribe.length(8))
                if line.canSwitch {
                    EngravedButton(title: line.isOn ? "On" : "Off", scribe: scribe, lit: line.isOn, identifier: "device.\(name).switch") {
                        set(!line.isOn)
                    }
                    .accessibilityLabel(line.instrument.word)
                    .accessibilityValue(line.isOn ? "On" : "Off")
                }
            }
            .padding(.vertical, scribe.length(8))
            .frame(minHeight: max(scribe.length(60), 52))
            more()
            Rectangle().fill(palette.etch2).frame(height: 1)
        }
    }
}
