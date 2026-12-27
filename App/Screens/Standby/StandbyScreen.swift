import AVFoundation
import SwiftUI
import FractonicaInstruments
import FractonicaKit

/// STANDBY (docs/design/standby.md): the screen saver, which is started here,
/// and the standby mode, in which the chosen events of each Helion film
/// themselves with the front camera, or the Mac's, and nothing rings. One of
/// the things SETTINGS holds. Where nothing films it has the screen saver alone.
struct StandbyScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        let places = AlarmsPlaces(layout: space.layout)
        let scribe = Scribe(theme, space), palette = theme.palette
        let reading = StandbyReading.read(model.standby, name: model.deviceName, clock: model.clock, now: model.now)
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            DesignCanvas { ink in
                let palette = ink.palette, theme = ink.theme
                ink.text(Screen.standby.word, at: CGPoint(x: places.left, y: 85), theme.engraved(8.5, palette.ash))
                StandbyMark.draw(center: places.mark, radius: 9, color: reading.isOn ? palette.lumenMid : palette.etch3, in: &ink)
                ink.text(reading.state, at: CGPoint(x: places.mark.x + 22, y: places.mark.y + 4.5), theme.engraved(11, reading.isOn ? palette.lumen : palette.ash))
            }
            Color.clear
                .accessibilityElement()
                .accessibilityLabel("Standby")
                .accessibilityValue(reading.state.capitalized)
                .accessibilityIdentifier("standby.state")
                .designFrame(CGRect(x: places.left, y: places.mark.y - 16, width: 240, height: 32))
            Button { model.screen = .settings } label: {
                scribe.engraved("‹  Settings", 7.5, palette.ash).instrumentsWayBack()
                    .padding(.top, scribe.length(10))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Back to settings")
            .accessibilityIdentifier("standby.close")
            .designFrame(places.back)
            Scroll {
                VStack(alignment: .leading, spacing: scribe.length(14)) {
                    saver(scribe)
                    if model.standby.isOffered { standby(reading, scribe) }
                }
                .padding(.horizontal, scribe.length(20))
                .padding(.bottom, scribe.length(24))
            }
            .designFrame(places.content)
        }
        .looksForCameras()
    }

    private func saver(_ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            HStack {
                scribe.engraved("Screen saver", 8.5, scribe.palette.bone)
                Spacer()
                EngravedButton(title: "Start", scribe: scribe, lit: true, identifier: "standby.saver") { model.saver.start() }
            }
            note(StandbyReading.saverNote, scribe)
        }
    }

    @ViewBuilder
    private func standby(_ reading: StandbyReading, _ scribe: Scribe) -> some View {
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: scribe.length(9)) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            HStack {
                scribe.engraved("Standby", 8.5, palette.bone)
                Spacer()
                EngravedButton(title: reading.switchWord, scribe: scribe, lit: !reading.isOn, identifier: "standby.switch") {
                    Task { await model.setStandby(!reading.isOn) }
                }
            }
            note(reading.what, scribe)
            if let trouble = reading.trouble {
                scribe.letter(trouble, 11, palette.ash)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("standby.trouble")
            }
            if let camera = reading.camera { fact("Camera", camera, scribe, identifier: "standby.camera") }
            if !reading.others.isEmpty {
                FlowLayout(spacing: scribe.length(8)) {
                    ForEach(reading.others) { camera in
                        EngravedButton(title: "Use \(camera.name)", scribe: scribe, identifier: "standby.camera.\(camera.id)") { model.standby.use(camera) }
                            .lineLimit(1)
                    }
                }
            }
            if let next = reading.next { fact("Next", next, scribe, identifier: "standby.next") }
            if let filmsIn = reading.filmsIn { fact("Films in", filmsIn, scribe, identifier: "standby.in") }
        }
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            scribe.engraved("Events", 8.5, palette.bone)
            FlowLayout(spacing: scribe.length(6)) {
                ForEach(NodeKind.allCases, id: \.self) { kind in
                    let isChosen = reading.events.contains(kind)
                    EngravedButton(title: kind.way, scribe: scribe, lit: isChosen, identifier: "standby.event.\(kind.rawValue)") {
                        model.standby.set(kind, !isChosen)
                    }
                    .accessibilityAddTraits(isChosen ? .isSelected : [])
                }
            }
            note(StandbyReading.eventsNote, scribe)
        }
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            fact("Its name", reading.name, scribe, identifier: "standby.name")
            note(StandbyReading.nameNote, scribe)
        }
    }

    private func note(_ text: String, _ scribe: Scribe) -> some View {
        scribe.letter(text, 10.5, scribe.palette.ash)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func fact(_ label: String, _ value: String, _ scribe: Scribe, identifier: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: scribe.length(10)) {
            scribe.engraved(label, 6.5, scribe.palette.etch3)
                .frame(width: scribe.length(74), alignment: .leading)
            scribe.value(value, 12.5)
                .lineLimit(2)
                .multilineTextAlignment(.leading)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(value)
        .accessibilityIdentifier(identifier)
    }
}

extension View {
    /// Every visual's STANDBY: on a Mac it follows which cameras are connected while it is shown.
    func looksForCameras() -> some View { modifier(LooksForCameras()) }
}

private struct LooksForCameras: ViewModifier {
    @Environment(AppModel.self) private var model

    func body(content: Content) -> some View {
        #if os(macOS)
        content
            .task { await model.lookForCameras() }
            .onReceive(NotificationCenter.default.publisher(for: AVCaptureDevice.wasConnectedNotification).receive(on: DispatchQueue.main)) { _ in
                Task { await model.lookForCameras() }
            }
            .onReceive(NotificationCenter.default.publisher(for: AVCaptureDevice.wasDisconnectedNotification).receive(on: DispatchQueue.main)) { _ in
                Task { await model.lookForCameras() }
            }
        #else
        content
        #endif
    }
}

/// What STANDBY says, read once for the moment it is. Every span is the core's.
struct StandbyReading: Equatable, Sendable {
    /// `OFF`, `ON`, `REFUSED`; `SCREEN SAVER` where nothing films.
    let state: String
    let isOn: Bool
    let what: String
    let events: Set<NodeKind>
    /// `35η Obed, Descent`
    let next: String?
    /// How far off its film's beginning is.
    let filmsIn: String?
    let trouble: String?
    /// What the stories are called.
    let name: String
    /// The Mac's camera that films, and the others it has; a phone says nothing of its own.
    var camera: String?
    var others: [LiveCamera] = []

    var switchWord: String { isOn ? "Switch off" : "Switch on" }

    static let saverNote = "The clock in six faces that fade in and out, each at another place, so that nothing burns into the display. A touch or a key ends it."
    static let eventsNote = "The points of each Helion that are filmed. The \(NodeKind.start.way) is where it begins, the \(NodeKind.node.way) its \(Quarter.node.name). Nothing is filmed in the quiet hours that ALARMS keeps."
    static let nameNote = "Each story is written into the journal under the name of this device."

    #if os(macOS)
    static let isMac = true
    #else
    static let isMac = false
    #endif

    @MainActor
    static func read(
        _ standby: StandbyModel, name: String, clock: Catalogue, now: Instant, isMac: Bool = StandbyReading.isMac
    ) -> StandbyReading {
        let isOn = standby.isOn, flavon = NodeAlarms.lead(clock, at: now), next = isOn ? standby.next : nil
        let count = Span(blinks: Unit.flavon.blinks).text(in: .blink)
        let camera = isMac ? standby.camera : nil
        let gone = !isMac || !standby.isCameraGone ? nil : camera.map {
            "\($0.name) is not connected, or sees nothing. Until it is back nothing is filmed."
        } ?? "No camera is connected. Until there is one nothing is filmed."
        let trouble: String? = switch standby.trouble {
        case .refused: "Fractonica may not use the camera. Allow it in the system's settings."
        case .noCamera: "The camera did not come at the last event. Nothing was filmed."
        case .notKept: "The last story could not be written into the journal. It is tried again when Fractonica is opened next."
        case nil: nil
        }
        return StandbyReading(
            state: !standby.isOffered ? "SCREEN SAVER" : !isOn ? "OFF" : standby.trouble == .refused ? "REFUSED" : "ON", isOn: isOn,
            what: (isMac ? "As long as Fractonica's window can be seen, also behind others, nothing rings. The camera" : "While Fractonica is in front nothing rings. The front camera")
                + " films each event by itself, from \(flavon) before it to \(flavon) after it, and \(count) are counted down before that. Then the screen saver comes back. "
                + (isMac ? "With the window closed, hidden or in the Dock, Fractonica rings as ALARMS says." : "Left, Fractonica rings as ALARMS says."),
            events: standby.settings.events, next: next.map { "\($0.node.title), \($0.node.kind.way)" },
            filmsIn: next.flatMap { shot in
                now < shot.films ? (try? clock.span(from: now, to: shot.films))?.text(maxParts: 2) : nil
            }, trouble: isOn ? standby.trouble == .refused ? trouble : gone ?? trouble : nil, name: name,
            camera: camera?.name, others: isMac ? (standby.cameras ?? []).filter { $0.id != camera?.id } : [])
    }
}
