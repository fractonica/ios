import SwiftUI
import FractonicaInstruments
import FractonicaKit

/// SETTINGS: the small fourth tab (the owner, 2026-12-21). A page that lists
/// what it holds, each line with how that thing stands; a press opens it.
///
/// It holds HUB, the link to the hub that keeps the records, ALARMS, the
/// ring before each node of a Helion (docs/design/tabs-alarms-stories.md,
/// stage B), STANDBY, the screen saver and the events that film themselves
/// (docs/design/standby.md), and DEVICE, what this phone or Mac lends its hub
/// (docs/design/phone-p1-stage-a.md).
struct SettingsScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        let places = SettingsPlaces(layout: space.layout)
        let scribe = Scribe(theme, space)
        let journal = model.journal
        let hub = HubReading.read(journal.status, entries: journal.entries, clock: model.clock, now: model.instant, mode: model.mode, zone: model.timeZone)
        let alarms = AlarmsReading.read(
            settings: model.alarms.settings, permission: model.alarms.permission, next: model.alarms.next,
            queued: model.alarms.queued, testLead: nil, clock: model.clock, now: model.now, mode: model.mode)
        let standby = StandbyReading.read(model.standby, name: "", clock: model.clock, now: model.now)
        let device = DeviceReading.read(model.live, isLent: model.fleet.standing?.mayBeDevice == true)
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            DesignCanvas { ink in
                ink.text(Screen.settings.word, at: CGPoint(x: places.left, y: 85), ink.theme.engraved(8.5, ink.palette.ash))
            }
            VStack(alignment: .leading, spacing: 0) {
                line(.hub, state: hub.state, lit: !hub.isTrouble, scribe)
                line(.alarms, state: alarms.state, lit: alarms.rings, scribe)
                line(.standby, state: standby.state, lit: standby.isOn, scribe)
                line(.device, state: device.state, lit: device.isLit, scribe)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .padding(.horizontal, scribe.length(20))
            .designFrame(places.content)
        }
    }

    /// One thing SETTINGS holds: its mark, its name, how it stands, and the way in.
    private func line(_ screen: Screen, state: String, lit: Bool, _ scribe: Scribe) -> some View {
        let palette = scribe.palette
        return Button { model.screen = screen } label: {
            VStack(spacing: 0) {
                HStack(spacing: scribe.length(12)) {
                    SigilView(screen: screen, color: lit ? palette.lumenMid : palette.etch3)
                        .frame(width: scribe.length(22), height: scribe.length(22))
                    scribe.engraved(screen.word, 8.5, palette.bone)
                    Spacer(minLength: scribe.length(8))
                    scribe.engraved(state, 7.5, lit ? palette.lumen : palette.ash)
                        .lineLimit(1)
                    scribe.engraved("›", 9, palette.etch3)
                }
                .frame(minHeight: max(scribe.length(52), 44))
                Rectangle().fill(palette.etch2).frame(height: 1)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(screen.word.capitalized)
        .accessibilityValue(state)
        .accessibilityAddTraits(.isButton)
        .accessibilityIdentifier("settings.\(screen.rawValue)")
        .help(screen.hint)
    }
}

/// A screen's sigil as a view, for a line of a list: drawn about the
/// middle of its frame, at the scale of the design.
struct SigilView: View {
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme
    let screen: Screen
    let color: Color

    var body: some View {
        let scale = space.scale, layout = space.layout, theme = theme, screen = screen, color = color
        Canvas { context, size in
            context.translateBy(x: size.width / 2, y: size.height / 2)
            context.scaleBy(x: scale, y: scale)
            var ink = Ink(context: context, theme: theme, layout: layout, pixelsPerPoint: 0, pixelOrigin: .zero)
            SigilRenderer.draw(screen, center: .zero, color: color, in: &ink)
        }
        .accessibilityHidden(true)
    }
}

/// Where SETTINGS's pieces sit in each arrangement (design coordinates).
struct SettingsPlaces {
    let layout: LayoutClass

    private var phone: Bool { layout == .phone }
    var left: CGFloat { phone ? 20 : 132 }
    var plate: CGPoint { phone ? CGPoint(x: 196.5, y: 430) : CGPoint(x: 684, y: 400) }
    /// The lines, under the screen's name.
    var content: CGRect {
        phone ? CGRect(x: 0, y: 112, width: 393, height: 620) : CGRect(x: 112, y: 112, width: 548, height: 640)
    }
}
