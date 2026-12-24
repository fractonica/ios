import SwiftUI
import FractonicaInstruments

/// How the phone is paired: with the code that PAIR on the hub's DEVICES page
/// shows, held to the camera or typed.
struct PairPage: View {
    let scribe: Scribe
    @ObservedObject var pairing: HubPairing
    @ObservedObject var live: LiveModel
    @Environment(\.theme) private var theme
    @State private var scans = false

    var body: some View {
        let palette = scribe.palette
        PageHead(word: "Not paired", isLit: false, title: "Lend this device to your hub", scribe: scribe)
            .onAppear { pairing.lookNearby() }
            .onDisappear { pairing.stopLooking() }
        if let ending = pairing.ending {
            scribe.letter(ending, 12, palette.bone)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("ending")
        }
        scribe.letter("On the hub's DEVICES page press PAIR. Scan the code it shows, or type the address and the code.", 12, palette.ash)
            .fixedSize(horizontal: false, vertical: true)
        EngravedButton(title: "Scan code", scribe: scribe, lit: true, identifier: "scan") { scans = true }
            .fullScreenCover(isPresented: $scans) {
                PairingScanner(live: live, app: "Fractonica Device") { pairing.take(scanned: $0) }
                    .environment(\.theme, theme)
            }
        TypedLine(label: "Address", prompt: "hub.local", text: $pairing.draft.address, identifier: "address", scribe: scribe)
            .keyboardType(.URL)
            .textInputAutocapitalization(.never)
            .onChange(of: pairing.draft.address) { pairing.takeIfPasted($0) }
        TypedLine(label: "Code", prompt: "XXXX-XXXX", text: $pairing.draft.code, identifier: "code", scribe: scribe)
            .textInputAutocapitalization(.characters)
            .onChange(of: pairing.draft.code) { pairing.takeIfPasted($0) }
            .onSubmit { Task { await pairing.pair() } }
        if let problem = pairing.draft.problem {
            scribe.letter(problem, 12, palette.now)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("pair.problem")
        }
        EngravedButton(title: pairing.draft.isBusy ? "Pairing" : "Pair", scribe: scribe, lit: true, identifier: "pair") {
            Task { await pairing.pair() }
        }
        .disabled(pairing.draft.isBusy)
        VStack(alignment: .leading, spacing: 0) {
            if !pairing.nearby.isEmpty { scribe.engraved("Nearby", 6.5, palette.etch3) }
            ForEach(pairing.nearby) { hub in
                Button { Task { await pairing.choose(hub) } } label: {
                    scribe.letter(hub.name, 13, palette.bone)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("nearby")
            }
        }
    }
}

/// A line to type on, as in the big app: an engraved label, the text, a rule.
struct TypedLine: View {
    let label: String
    let prompt: String
    @Binding var text: String
    let identifier: String
    let scribe: Scribe
    @FocusState private var hasKeyboard: Bool

    var body: some View {
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: scribe.length(4)) {
            scribe.engraved(label, 6.5, palette.etch3)
            TextField("", text: $text, prompt: scribe.letter(prompt, 13, palette.etch3))
                .textFieldStyle(.plain)
                .font(scribe.font(13))
                .foregroundColor(palette.bone)
                .accentColor(palette.lumen)
                .disableAutocorrection(true)
                .focused($hasKeyboard)
                .frame(minHeight: 32)
                .accessibilityLabel(label)
                .accessibilityIdentifier(identifier)
            Rectangle().fill(hasKeyboard ? palette.lumen : palette.etch2).frame(height: 1)
        }
        .contentShape(Rectangle())
        .onTapGesture { hasKeyboard = true }
    }
}
