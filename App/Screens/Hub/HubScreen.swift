import SwiftUI
import FractonicaClient
import FractonicaInstruments
import FractonicaKit

/// HUB: the link between this device's journal and the hub that keeps the
/// records for every device.
///
/// It says how the link stands (`NOT PAIRED`, `IN SYNC`, `SYNCING`,
/// `OFFLINE`, `REVOKED`, `ANOTHER HUB`), what waits to be sent and what the
/// hub refused, and it is where a link is made: with the code that PAIR on
/// the hub's DEVICES page shows, or the link or the code that `fr records pair`
/// prints on its machine (on an iPhone or an iPad the QR code of either can be
/// read with the camera, `PairingScanner`), to an address typed or to a hub
/// found on the local network.
///
/// The journal works with no hub at all: nothing here is needed to read or
/// to write.
struct HubScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    @State private var asksUnpair = false
    @State private var pairsAnew = false
    @State private var scans = false

    var body: some View {
        @Bindable var journal = model.journal
        let places = HubPlaces(layout: space.layout)
        let scribe = Scribe(theme, space), palette = theme.palette
        let reading = HubReading.read(journal.status, entries: journal.entries, clock: model.clock, now: model.instant, mode: model.mode, zone: model.timeZone)
        let showsForm = !reading.isPaired || reading.isTrouble && journal.status.state != .offline || pairsAnew || !journal.pairing.address.isEmpty
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            DesignCanvas { ink in
                let palette = ink.palette, theme = ink.theme
                ink.text(Screen.hub.word, at: CGPoint(x: places.left, y: 85), theme.engraved(8.5, palette.ash))
                HubMark.draw(center: places.mark, radius: 11, color: reading.isTrouble ? palette.etch3 : palette.lumenMid, in: &ink)
                ink.text(reading.state, at: CGPoint(x: places.mark.x + 22, y: places.mark.y + 4.5), theme.engraved(11, reading.isTrouble ? palette.ash : palette.lumen))
            }
            Color.clear
                .accessibilityElement()
                .accessibilityLabel("Link")
                .accessibilityValue(reading.state)
                .accessibilityIdentifier("hub.state")
                .designFrame(CGRect(x: places.left, y: places.mark.y - 16, width: 240, height: 32))
            // HUB is one of the things SETTINGS holds, and leaves to it.
            Button { model.screen = .settings } label: {
                scribe.engraved("‹  Settings", 7.5, palette.ash).instrumentsWayBack()
                    .padding(.top, scribe.length(10))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Back to settings")
            .accessibilityIdentifier("hub.close")
            .designFrame(places.back)
            Scroll {
                VStack(alignment: .leading, spacing: scribe.length(14)) {
                    if reading.isPaired { link(reading, scribe) }
                    if let problem = reading.problem ?? journal.problem {
                        scribe.letter(problem, 11, palette.ash)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("hub.problem")
                    }
                    if reading.isPaired {
                        HStack(spacing: scribe.length(10)) {
                            EngravedButton(title: "Sync now", scribe: scribe, lit: true, identifier: "hub.sync") {
                                Task { await model.journal.syncNow() }
                                model.fleet.askAgain()
                            }
                            EngravedButton(title: "Unpair", scribe: scribe, identifier: "hub.unpair") { asksUnpair = true }
                            if !showsForm {
                                EngravedButton(title: "Pair anew", scribe: scribe, identifier: "hub.again") { pairsAnew = true }
                            }
                        }
                    }
                    if !reading.refused.isEmpty { refused(reading, scribe) }
                    if reading.isPaired, let rights = RightsReading.read(model.fleet) { boards(rights, scribe) }
                    if showsForm { form(journal, scribe) }
                    if reading.tokenInFile {
                        scribe.letter("This build may not use the Keychain: the hub's token is kept in a file of the app, which only the app reads.", 10, palette.etch3)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .padding(.horizontal, scribe.length(20))
                .padding(.bottom, scribe.length(24))
            }
            .designFrame(places.content)
        }
        .confirmationDialog("Unpair from this hub?", isPresented: $asksUnpair, titleVisibility: .visible) {
            Button("Unpair", role: .destructive) { Task { await model.journal.unpair() } }
            Button("Stay paired", role: .cancel) {}
        } message: {
            Text("The journal stays on this device, and the hub keeps what it has. The hub is told, and this app's key stops working there. If the hub cannot be reached now, it lists this app until it is revoked there.")
        }
        .onAppear {
            if showsForm { model.journal.lookNearby() }
            // What was missing may have been allowed since.
            if model.fleet.lacksRights { model.fleet.askAgain() }
        }
        .onChange(of: showsForm) { _, shows in
            if shows { model.journal.lookNearby() } else { model.journal.stopLooking() }
        }
        .onChange(of: reading.isPaired) { _, paired in if paired { pairsAnew = false } }
        .onDisappear { model.journal.stopLooking() }
        // The whole screen, as the composer takes it: a sheet would bring the
        // system's status bar back.
        #if os(iOS)
        .fullScreenCover(isPresented: $scans) {
            PairingScanner(live: model.live) { link in model.journal.take(scanned: link) }
                .leavesBySwipe { scans = false }
                .environment(\.theme, theme)
                .carriesLiveLine(model.live, theme)
                .showsIdentity(model, theme, space)
        }
        #endif
    }

    /// The hub and how far the two agree.
    private func link(_ reading: HubReading, _ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(9)) {
            fact("Hub", reading.name, scribe, identifier: "hub.name")
            fact("Address", reading.address, scribe, identifier: "hub.address")
            if let last = reading.lastSync { fact("Last sync", last, scribe, identifier: "hub.last", earth: model.mode == .earth) }
            fact("Waiting", "\(reading.waiting)", scribe, identifier: "hub.waiting")
            if !reading.refused.isEmpty { fact("Refused", "\(reading.refused.count)", scribe, identifier: "hub.refused") }
        }
    }

    private func fact(_ label: String, _ value: String, _ scribe: Scribe, identifier: String, earth: Bool = false) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: scribe.length(10)) {
            scribe.engraved(label, 6.5, scribe.palette.etch3)
                .frame(width: scribe.length(74), alignment: .leading)
            (earth ? scribe.earth(value, 11) : scribe.value(value, 12.5))
                .lineLimit(2)
                .multilineTextAlignment(.leading)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(value)
        .accessibilityIdentifier(identifier)
    }

    /// What the hub lets this app do with its boards, and what it is among them.
    private func boards(_ rights: RightsReading, _ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(9)) {
            fact("Boards", rights.boards, scribe, identifier: "hub.boards")
            fact("This device", rights.device, scribe, identifier: "hub.device")
            if let note = rights.note {
                scribe.letter(note, 10.5, scribe.palette.ash)
                    .fixedSize(horizontal: false, vertical: true)
                    .textSelection(.enabled)
                    .accessibilityIdentifier("hub.rights")
            }
        }
    }

    /// What the hub would not take, and why, in its own words.
    private func refused(_ reading: HubReading, _ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            scribe.engraved("Refused by the hub", 6.5, scribe.palette.etch3)
            ForEach(reading.refused) { entry in
                VStack(alignment: .leading, spacing: scribe.length(3)) {
                    scribe.letter(entry.what, 12.5, scribe.palette.bone).lineLimit(1)
                    scribe.letter(entry.why, 10.5, scribe.palette.ash).fixedSize(horizontal: false, vertical: true)
                }
            }
            scribe.letter("Correct the entry, or press Sync now to send it again.", 10, scribe.palette.etch3)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    /// Where a link is made.
    @ViewBuilder
    private func form(_ journal: JournalModel, _ scribe: Scribe) -> some View {
        @Bindable var journal = journal
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: scribe.length(14)) {
            HStack(spacing: scribe.length(8)) {
                scribe.engraved("Pair", 7.5, palette.ash)
                Rectangle().fill(palette.etch2).frame(height: 1)
            }
            scribe.letter(HubScreen.howToPair, 10.5, palette.etch3)
                .fixedSize(horizontal: false, vertical: true)
            RuledField(label: "Address", text: $journal.pairing.address, prompt: "hub.local", identifier: "hub.field.address", scribe: scribe)
            RuledField(label: "Code", text: $journal.pairing.code, prompt: "XXXX-XXXX", identifier: "hub.field.code", scribe: scribe) {
                Task { await model.journal.pair() }
            }
            if let problem = journal.pairing.problem {
                scribe.letter(problem, 11, palette.now)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("hub.pair.problem")
            }
            HStack(spacing: scribe.length(10)) {
                EngravedButton(title: journal.pairing.isBusy ? "Pairing" : "Pair", scribe: scribe, lit: true, identifier: "hub.pair") {
                    Task { await model.journal.pair() }
                }
                .disabled(journal.pairing.isBusy)
                #if os(iOS)
                EngravedButton(title: "Scan code", scribe: scribe, identifier: "hub.scan") { scans = true }
                #endif
            }
            if !journal.nearby.isEmpty {
                scribe.engraved("Nearby", 6.5, palette.etch3)
                ForEach(journal.nearby, id: \.service) { hub in
                    Button { Task { await model.journal.choose(hub) } } label: {
                        scribe.letter(hub.name, 12.5, palette.bone)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("hub.nearby")
                }
            }
        }
        // A pasted link, or the lines the hub printed, fills both fields.
        .onChange(of: journal.pairing.address) { _, text in takeIfPasted(text) }
        .onChange(of: journal.pairing.code) { _, text in takeIfPasted(text) }
    }

    /// How a link is made, in one sentence: with the camera where there is one to hold up.
    static var howToPair: String {
        #if os(iOS)
        "On the hub's DEVICES page press PAIR. Scan the code it shows, or type the address and the code. On its machine  fr records pair  does the same, and prints a link to paste here."
        #else
        "On the hub's DEVICES page press PAIR, and type the address and the code. On its machine  fr records pair  does the same, and prints a link to paste here."
        #endif
    }

    private func takeIfPasted(_ text: String) {
        guard PairingDraft.holdsLink(text) else { return }
        model.journal.take(pasted: text)
    }
}

/// Where HUB's pieces sit in each arrangement (design coordinates).
struct HubPlaces {
    let layout: LayoutClass

    private var phone: Bool { layout == .phone }
    var left: CGFloat { phone ? 20 : 132 }
    var plate: CGPoint { phone ? CGPoint(x: 196.5, y: 430) : CGPoint(x: 684, y: 400) }
    /// Centre of the hub's mark; the state word stands beside it.
    var mark: CGPoint { CGPoint(x: left + 11, y: 124) }
    /// The way back to SETTINGS: on the phone under the mode control's
    /// frame, clear of it; on the desktop at the column's right end.
    var back: CGRect { CGRect(x: phone ? 260 : 527, y: 111, width: 113, height: 44) }
    /// The facts, the buttons and the form.
    var content: CGRect {
        phone ? CGRect(x: 0, y: 152, width: 393, height: 602) : CGRect(x: 112, y: 152, width: 548, height: 624)
    }
}
