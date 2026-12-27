import SwiftUI
import FractonicaInstruments
import FractonicaKit
#if os(iOS)
import UIKit
#else
import AppKit
#endif

/// DEVICE: what this phone, or this Mac, lends its hub, each with a switch of
/// its own (PHONE-1 stage A, docs/design/phone-p1-stage-a.md, D1; the Mac:
/// docs/design/mac-devices.md; the sensors and the button:
/// docs/design/device-app.md). One of the things SETTINGS holds.
///
/// A switch here is the only consent to a stream: the system's question may
/// have been answered for stories long before. So whatever the system asks
/// about is off at first, and off again when the app is paired with another hub.
struct DeviceScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        let places = AlarmsPlaces(layout: space.layout)
        let scribe = Scribe(theme, space), palette = theme.palette
        let reading = DeviceReading.read(model.live, isLent: model.fleet.standing?.mayBeDevice == true, hasPage: model.fleet.standing?.screens)
        let hasField = reading.lines.contains { $0.instrument == .button && $0.isOn }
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
                scribe.engraved("‹  Settings", 7.5, palette.ash).instrumentsWayBack()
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
                        ForEach(reading.lines, id: \.instrument) { line in
                            InstrumentRow(line: line, scribe: scribe) { on in
                                Task { await model.live.setSwitch(on, of: line.instrument) }
                            } more: {
                                if !line.others.isEmpty { choices(line, scribe) }
                                if line.instrument == .screen, let screen = model.fleet.device.screen, screen.isOffered {
                                    EngravedButton(title: "Show it", scribe: scribe, identifier: "device.screen.open") { screen.open() }
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(.bottom, scribe.length(12))
                                }
                            }
                        }
                    }
                    if reading.isRefused { refused(scribe) }
                    scribe.letter(DeviceReading.note(model.live.table), 10, palette.etch3)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.horizontal, scribe.length(20))
                .padding(.bottom, scribe.length(24))
            }
            .designFrame(hasField ? places.contentOverAField : places.content)
            #if os(iOS)
            if hasField {
                PressField(isPressed: model.live.isPressed, scribe: scribe) { model.live.press($0) }
                    .designFrame(places.field)
            }
            #endif
        }
        .onAppear { model.live.look() }
    }

    /// The cameras connected to a Mac that has more than one. A press takes
    /// that one, also under a stream.
    private func choices(_ line: DeviceReading.Line, _ scribe: Scribe) -> some View {
        FlowLayout(spacing: scribe.length(8)) {
            ForEach(line.others) { camera in
                EngravedButton(title: "Use \(camera.name)", scribe: scribe, identifier: "device.\(line.instrument.name).\(camera.id)") {
                    model.live.choose(camera)
                }
                .lineLimit(1)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.bottom, scribe.length(12))
    }

    /// The system refuses: where that is changed.
    private func refused(_ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            scribe.letter(DeviceReading.refusedNote(model.live.refused), 11, scribe.palette.ash)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("device.refused")
            #if os(iOS)
            EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "device.settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            #else
            EngravedButton(title: "Open System Settings", scribe: scribe, lit: true, identifier: "device.settings") {
                let page = model.live.refused.contains(.mic) ? "Privacy_Microphone" : "Privacy_Camera"
                if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?\(page)") { NSWorkspace.shared.open(url) }
            }
            #endif
        }
    }
}

extension AlarmsPlaces {
    /// The button of DEVICE, above the live line. It stands still while the list scrolls.
    var field: CGRect {
        layout == .phone ? CGRect(x: 20, y: 648, width: 353, height: 74) : CGRect(x: 132, y: 700, width: 508, height: 74)
    }

    /// The list above that field.
    var contentOverAField: CGRect {
        CGRect(x: content.minX, y: content.minY, width: content.width, height: field.minY - 8 - content.minY)
    }
}
