import SwiftUI
import FractonicaKit
#if os(iOS)
import UIKit
#endif

/// DEVICE: what this phone lends its hub, each with a switch of its own
/// (PHONE-1 stage A, docs/design/phone-p1-stage-a.md, D1). One of the things
/// SETTINGS holds.
///
/// A switch here is the only consent to a stream: the system's question may
/// have been answered for stories long before. So all are off at first, and
/// off again when the app is paired with another hub.
struct DeviceScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        let places = AlarmsPlaces(layout: space.layout)
        let scribe = Scribe(theme, space), palette = theme.palette
        let reading = DeviceReading.read(model.live, isLent: model.fleet.standing?.mayBeDevice == true)
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            DesignCanvas { ink in
                let palette = ink.palette, theme = ink.theme
                ink.text(Screen.device.word, at: CGPoint(x: places.left, y: 85), theme.engraved(8.5, palette.ash))
                PhoneMark.draw(center: places.mark, radius: 11, color: reading.isLit ? palette.lumenMid : palette.etch3, in: &ink)
                ink.text(reading.state, at: CGPoint(x: places.mark.x + 22, y: places.mark.y + 4.5), theme.engraved(11, reading.isLit ? palette.lumen : palette.ash))
            }
            Color.clear
                .accessibilityElement()
                .accessibilityLabel("Device")
                .accessibilityValue(reading.state.capitalized)
                .accessibilityIdentifier("device.state")
                .designFrame(CGRect(x: places.left, y: places.mark.y - 16, width: 230, height: 32))
            Button { model.screen = .settings } label: {
                scribe.engraved("‹  Settings", 7.5, palette.ash)
                    .padding(.top, scribe.length(10))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Back to settings")
            .accessibilityIdentifier("device.close")
            .designFrame(places.back)
            Scroll {
                VStack(alignment: .leading, spacing: scribe.length(14)) {
                    scribe.letter(reading.what, 11, palette.ash)
                        .fixedSize(horizontal: false, vertical: true)
                    VStack(spacing: 0) {
                        Rectangle().fill(palette.etch2).frame(height: 1)
                        ForEach(reading.lines, id: \.instrument) { line($0, reading, scribe) }
                    }
                    if reading.isRefused { refused(scribe) }
                    scribe.letter(DeviceReading.note, 10, palette.etch3)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.horizontal, scribe.length(20))
                .padding(.bottom, scribe.length(24))
            }
            .designFrame(places.content)
        }
    }

    /// One instrument: its name, how it stands, its switch.
    private func line(_ line: DeviceReading.Line, _ reading: DeviceReading, _ scribe: Scribe) -> some View {
        let palette = scribe.palette, name = line.instrument.name
        return VStack(spacing: 0) {
            HStack(spacing: scribe.length(10)) {
                VStack(alignment: .leading, spacing: scribe.length(4)) {
                    scribe.engraved(line.instrument.word, 8.5, palette.bone)
                    scribe.letter(line.state, 11, line.isLive ? palette.lumen : palette.ash)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(line.instrument.word)
                .accessibilityValue(line.state)
                .accessibilityIdentifier("device.\(name)")
                Spacer(minLength: scribe.length(8))
                if line.canSwitch {
                    EngravedButton(title: line.isOn ? "On" : "Off", scribe: scribe, lit: line.isOn, identifier: "device.\(name).switch") {
                        Task { await model.live.setSwitch(!line.isOn, of: line.instrument) }
                    }
                    .accessibilityLabel(line.instrument.word)
                    .accessibilityValue(line.isOn ? "On" : "Off")
                }
            }
            .padding(.vertical, scribe.length(8))
            .frame(minHeight: max(scribe.length(60), 52))
            Rectangle().fill(palette.etch2).frame(height: 1)
        }
    }

    /// The system refuses: where that is changed.
    private func refused(_ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            scribe.letter(DeviceReading.refusedNote, 11, scribe.palette.ash)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("device.refused")
            #if os(iOS)
            EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "device.settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            #endif
        }
    }
}

/// What DEVICE says of the instruments, and SETTINGS in one word.
struct DeviceReading: Equatable, Sendable {
    struct Line: Equatable, Sendable {
        let instrument: LiveInstrument
        let state: String
        let isOn: Bool
        let isLive: Bool
        let canSwitch: Bool
    }

    /// `LIVE`, `ON`, `OFF`, or `NOT PAIRED`: with no hub there is nobody to lend to.
    let state: String
    let isLit: Bool
    let what: String
    let lines: [Line]
    let isRefused: Bool

    static let refusedNote = "The system refuses Fractonica the camera or the microphone. Allow it in its settings, then switch it on here."
    /// Who sees it, said where it is switched on (`phone-p1.md`, D15).
    static let note = "Whoever uses the hub's computer sees and hears what is live, and a line on every screen here says what it is, with Stop. What is sent is not encrypted: on a network you share with others, they could read it."

    @MainActor
    static func read(_ live: LiveModel, isLent: Bool) -> DeviceReading {
        let lines = live.instruments.map { instrument in
            let isOn = live.switches.contains(instrument), isLive = live.live.contains(instrument)
            let has = live.has(instrument)
            let state = !has ? "Not on this device"
                : live.refused.contains(instrument) ? "Refused by the system"
                : isLive ? "Live"
                : !isOn ? "Off"
                : live.access(of: instrument) == .taken ? "Waits, it is in use here"
                : "Ready"
            return Line(instrument: instrument, state: state, isOn: isOn, isLive: isLive, canSwitch: has && isLent)
        }
        let isLive = lines.contains(where: \.isLive), isOn = lines.contains(where: \.isOn)
        return DeviceReading(
            state: isLive ? "LIVE" : isOn ? "ON" : isLent ? "OFF" : "NOT PAIRED", isLit: isLive || isOn,
            what: isLent
                ? "What your hub may show live while Fractonica is on screen. Each is off until you switch it on, and stays as you leave it."
                : "Your hub can show these live while Fractonica is on screen. Pair with a hub that takes this device first, under Hub.",
            lines: lines, isRefused: !live.refused.isEmpty)
    }
}
