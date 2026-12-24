import SwiftUI
import FractonicaInstruments

/// What the app shows: the hub's page over the whole glass, once it is paired
/// with a hub that has one, and else its own (``OwnPage``). A small phone at the
/// upper right leads to that one, which stands over the hub's: what is shown
/// there goes on.
struct DevicePages: View {
    let lone: LoneDevice

    var body: some View {
        if let screen = lone.device.screen {
            Layers(screen: screen, lone: lone)
        } else {
            OwnPage(pairing: lone.pairing, live: lone.live, device: lone.device)
        }
    }

    private struct Layers: View {
        @ObservedObject var screen: ScreenModel
        let lone: LoneDevice
        @Environment(\.theme) private var theme

        var body: some View {
            let scribe = Scribe(theme, scale: 1.2), isSeen = screen.isOffered && screen.isUp
            ZStack {
                if screen.isOffered {
                    ScreenStage(screen: screen, live: lone.live, scribe: scribe) {
                        WayOut(device: lone.device, scribe: scribe) { screen.lookAway() }
                    }
                    .overlay(Named(device: lone.device, scribe: scribe))
                    .accessibilityHidden(!isSeen)
                }
                if !isSeen { OwnPage(pairing: lone.pairing, live: lone.live, device: lone.device) }
            }
        }
    }

    private struct Named: View {
        @ObservedObject var device: DeviceModel
        let scribe: Scribe
        var body: some View { IdentityCard(name: device.identity, scribe: scribe) }
    }

    /// To the switches. The phone is lit while the hub is there.
    private struct WayOut: View {
        @ObservedObject var device: DeviceModel
        let scribe: Scribe
        let go: () -> Void

        var body: some View {
            let theme = scribe.theme, isLit = device.isDevice
            Button(action: go) {
                Canvas { context, size in
                    var ink = Ink(context: context, theme: theme, layout: .phone, pixelsPerPoint: 0, pixelOrigin: .zero)
                    PhoneMark.draw(
                        center: CGPoint(x: size.width / 2, y: size.height / 2), radius: 9,
                        color: isLit ? theme.palette.lumenMid : theme.palette.etch3, in: &ink)
                }
                .frame(width: 32, height: 32)
                // It may lie over a film.
                .background(Circle().fill(theme.palette.void.opacity(0.5)))
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("What this device lends")
            .accessibilityValue(isLit ? "Connected" : "Looking for the hub")
            .accessibilityIdentifier("screen.out")
        }
    }
}

/// The app's own page: how it is paired while it is not, and what it lends
/// once it is.
struct OwnPage: View {
    @ObservedObject var pairing: HubPairing
    @ObservedObject var live: LiveModel
    @ObservedObject var device: DeviceModel
    @Environment(\.theme) private var theme

    var body: some View {
        let scribe = Scribe(theme, scale: 1.2)
        ZStack {
            theme.palette.void.ignoresSafeArea()
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: scribe.length(18)) {
                    if let link = pairing.link {
                        LentPage(hub: link.name, scribe: scribe, pairing: pairing, live: live, device: device)
                    } else {
                        PairPage(scribe: scribe, pairing: pairing, live: live)
                    }
                }
                .padding(.horizontal, 22)
                .padding(.vertical, 28)
                .frame(maxWidth: 520, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
        }
        // What is live, and STOP, always in sight, and the button always at
        // hand: the page may be scrolled. The field stays where it is when a
        // stream begins, so that nobody presses STOP in its place.
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 0) {
                if !live.live.isEmpty {
                    LiveLine(words: LiveInstrument.words(live.live), scribe: scribe, stop: { live.stop() })
                        .frame(height: 56)
                }
                if pairing.link != nil, live.switches.contains(.button) {
                    PressField(isPressed: live.isPressed, scribe: scribe) { live.press($0) }
                        .frame(height: 104)
                        .padding(.top, live.live.isEmpty ? 10 : 0)
                        .padding(.bottom, 12)
                }
            }
            .padding(.horizontal, 22)
            .frame(maxWidth: 520)
            .frame(maxWidth: .infinity)
            .background(theme.palette.void.ignoresSafeArea())
        }
        .overlay(IdentityCard(name: device.identity, scribe: scribe))
    }
}

/// The mark, a word beside it, and what it is about under them.
struct PageHead: View {
    let word: String
    let isLit: Bool
    let title: String
    let scribe: Scribe

    var body: some View {
        let palette = scribe.palette, theme = scribe.theme, isLit = isLit
        VStack(alignment: .leading, spacing: scribe.length(12)) {
            scribe.engraved("Fractonica Device", 8.5, palette.ash)
            HStack(spacing: scribe.length(10)) {
                Canvas { context, size in
                    var ink = Ink(context: context, theme: theme, layout: .phone, pixelsPerPoint: 0, pixelOrigin: .zero)
                    PhoneMark.draw(
                        center: CGPoint(x: size.width / 2, y: size.height / 2), radius: size.height / 2 - 1,
                        color: isLit ? theme.palette.lumenMid : theme.palette.etch3, in: &ink)
                }
                .frame(width: scribe.length(16), height: scribe.length(26))
                .accessibilityHidden(true)
                scribe.engraved(word, 11, isLit ? palette.lumen : palette.ash)
                    .accessibilityIdentifier("state")
            }
            scribe.letter(title, 24, palette.bone, weight: .thin)
                .lineLimit(2)
                .minimumScaleFactor(0.6)
                .accessibilityIdentifier("title")
        }
    }
}

/// How the device stands with its hub.
struct Connection: Equatable {
    let word: String
    let isLit: Bool
    let problem: String?

    static func read(standing: DeviceModel.Standing?, isDevice: Bool, problem: String?, hub: String) -> Connection {
        if let standing, !standing.mayBeDevice {
            return Connection(
                word: "Not allowed", isLit: false,
                problem: "\(hub) does not let this app be one of its devices. Forget the hub here, then pair with a code from PAIR on its DEVICES page.")
        }
        guard !isDevice else { return Connection(word: "Connected", isLit: true, problem: nil) }
        return Connection(word: "Looking for the hub", isLit: false, problem: problem)
    }
}

/// What this device lends, each with its switch.
struct LentPage: View {
    let hub: String
    let scribe: Scribe
    @ObservedObject var pairing: HubPairing
    @ObservedObject var live: LiveModel
    @ObservedObject var device: DeviceModel
    @State private var asksForget = false

    var body: some View {
        let palette = scribe.palette
        let reading = DeviceReading.read(live, isLent: device.standing?.mayBeDevice != false, .device, hasPage: device.standing?.screens)
        let connection = Connection.read(standing: device.standing, isDevice: device.isDevice, problem: device.problem, hub: hub)
        if let screen = device.screen { BackToScreen(screen: screen, scribe: scribe) }
        VStack(alignment: .leading, spacing: scribe.length(4)) {
            PageHead(word: connection.word, isLit: connection.isLit, title: device.standing?.alias ?? ThisDevice.name, scribe: scribe)
            scribe.letter("at \(hub)", 12, palette.ash).lineLimit(1)
                .accessibilityIdentifier("hub")
        }
        if let problem = connection.problem {
            scribe.letter(problem, 11, palette.ash)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("problem")
        }
        VStack(spacing: 0) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            ForEach(reading.lines, id: \.instrument) { line in
                InstrumentRow(line: line, scribe: scribe) { on in
                    Task { await live.setSwitch(on, of: line.instrument) }
                } more: {}
            }
        }
        if reading.isRefused {
            VStack(alignment: .leading, spacing: scribe.length(8)) {
                scribe.letter(DeviceReading.refusedNote(live.refused, .device), 11, palette.ash)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("device.refused")
                EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "device.settings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            }
        }
        scribe.letter(reading.what, 11, palette.ash).fixedSize(horizontal: false, vertical: true)
        scribe.letter(DeviceReading.note(live.table, .device), 10, palette.etch3).fixedSize(horizontal: false, vertical: true)
        EngravedButton(title: "Forget this hub", scribe: scribe, identifier: "forget") { asksForget = true }
            .confirmationDialog("Forget \(hub)?", isPresented: $asksForget, titleVisibility: .visible) {
                Button("Forget", role: .destructive) { Task { await pairing.forget() } }
                Button("Stay paired", role: .cancel) {}
            } message: {
                Text("Nothing is lent to it any more, and all switches go off. To come back, pair with a new code.")
            }
    }
}

/// Back to what the hub shows, where it shows something.
private struct BackToScreen: View {
    @ObservedObject var screen: ScreenModel
    let scribe: Scribe

    var body: some View {
        if screen.isOffered {
            Button { screen.open() } label: {
                scribe.engraved("‹  Screen", 8.5, scribe.palette.ash)
                    .frame(minWidth: 88, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Back to the screen")
            .accessibilityIdentifier("screen.back")
        }
    }
}
