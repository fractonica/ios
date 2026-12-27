import SwiftUI
import FractonicaKit
#if os(iOS)
import UIKit
#endif

/// ALARMS: a ring before each node of a Helion (the owner, 2026-12-21;
/// docs/design/tabs-alarms-stories.md, stage B). One of the things SETTINGS
/// holds. Where there is a camera a node rings as a call that films itself
/// (docs/design/calls.md), with the sound of its ζ, which can be heard here.
///
/// It says how the alarms stand (`OFF`, `ON`, `REFUSED`), which node rings
/// next and how far off that is, and it is where they are switched, where
/// the quiet hours are set, and where one can be rung to hear it. The quiet
/// hours are hours of the Earth's day: pure mode says only whether they
/// are kept, Earth mode shows and sets them.
struct AlarmsScreen: View {
    @Environment(AppModel.self) private var model
    @Environment(\.designSpace) private var space
    @Environment(\.theme) private var theme

    var body: some View {
        let places = AlarmsPlaces(layout: space.layout)
        let scribe = Scribe(theme, space), palette = theme.palette
        let alarms = model.alarms
        let reading = AlarmsReading.read(
            settings: alarms.settings, permission: alarms.permission, next: alarms.next, event: alarms.nextEvent, queued: alarms.queued,
            testLead: alarms.testLead, ringing: alarms.asCalls ? alarms.ringingPermission : nil, clock: model.clock, now: model.now,
            mode: model.mode)
        ZStack {
            PlateView(center: places.plate, firstRadius: 150)
            DesignCanvas { ink in
                let palette = ink.palette, theme = ink.theme
                ink.text(Screen.alarms.word, at: CGPoint(x: places.left, y: 85), theme.engraved(8.5, palette.ash))
                NodeMark.draw(center: places.mark, radius: 11, color: reading.rings ? palette.lumenMid : palette.etch3, in: &ink)
                ink.text(reading.state, at: CGPoint(x: places.mark.x + 22, y: places.mark.y + 4.5), theme.engraved(11, reading.rings ? palette.lumen : palette.ash))
            }
            Color.clear
                .accessibilityElement()
                .accessibilityLabel("Alarms")
                .accessibilityValue(reading.state.capitalized)
                .accessibilityIdentifier("alarms.state")
                .designFrame(CGRect(x: places.left, y: places.mark.y - 16, width: 240, height: 32))
            // ALARMS is one of the things SETTINGS holds, and leaves to it.
            Button { model.screen = .settings } label: {
                scribe.engraved("‹  Settings", 7.5, palette.ash).instrumentsWayBack()
                    .padding(.top, scribe.length(10))
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Back to settings")
            .accessibilityIdentifier("alarms.close")
            .designFrame(places.back)
            Scroll {
                VStack(alignment: .leading, spacing: scribe.length(14)) {
                    scribe.letter(reading.what, 11, palette.ash)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: scribe.length(10)) {
                        EngravedButton(title: reading.switchWord, scribe: scribe, lit: !reading.isOn, identifier: "alarms.switch") {
                            Task {
                                await alarms.setOn(!reading.isOn, now: model.now, zone: model.timeZone)
                                model.calls.beginAnew()
                            }
                        }
                        if reading.isAllowed {
                            EngravedButton(title: "Ring once", scribe: scribe, identifier: "alarms.test") {
                                Task {
                                    await alarms.test(now: model.isTimeFrozen ? model.now : .now, zone: model.timeZone)
                                    model.calls.reschedule()
                                }
                            }
                        }
                    }
                    if let test = reading.test {
                        scribe.letter(test, 11, palette.ash)
                            .accessibilityIdentifier("alarms.testing")
                    }
                    if reading.isRefused { refused(scribe) }
                    if reading.rings { queue(reading, scribe) }
                    if let how = reading.how { call(how, reading, scribe) }
                    if reading.isAllowed { events(reading, scribe) }
                    quiet(reading, scribe)
                    scribe.letter(reading.note, 10, palette.etch3)
                        .fixedSize(horizontal: false, vertical: true)
                }
                .padding(.horizontal, scribe.length(20))
                .padding(.bottom, scribe.length(24))
            }
            .designFrame(places.content)
        }
        .task { await model.refillAlarms() }
    }

    /// The node that rings next, how far off its ring is, and how many wait.
    private func queue(_ reading: AlarmsReading, _ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(9)) {
            if let next = reading.next { fact("Next", next, scribe, identifier: "alarms.next") }
            if let ringsIn = reading.ringsIn { fact("Rings in", ringsIn, scribe, identifier: "alarms.in") }
            fact("Queued", "\(reading.queued)", scribe, identifier: "alarms.queued")
        }
    }

    /// How a call reaches the person here, and what it sounds like.
    private func call(_ how: String, _ reading: AlarmsReading, _ scribe: Scribe) -> some View {
        let palette = scribe.palette, alarms = model.alarms
        return VStack(alignment: .leading, spacing: scribe.length(8)) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            scribe.engraved("The call", 8.5, palette.bone)
            scribe.letter(how, 10, palette.etch3)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("alarms.how")
            if reading.canAllowRinging {
                EngravedButton(title: "Allow alarms", scribe: scribe, lit: true, identifier: "alarms.allow") {
                    Task { await alarms.askToRing(now: model.now, zone: model.timeZone) }
                }
            }
            scribe.letter(reading.sounds, 10, palette.etch3)
                .fixedSize(horizontal: false, vertical: true)
            FlowLayout(spacing: scribe.length(6)) {
                ForEach(RingGroup.all(model.clock, at: model.now)) { group in
                    let isNext = alarms.next?.group == group.id
                    Button { model.calls.preview(group.tone) } label: {
                        scribe.value("\(group.first)–\(group.last)", 11.5, digits: isNext ? palette.lumen : palette.bone)
                            .padding(.horizontal, scribe.length(12))
                            .frame(minHeight: max(scribe.length(30), 30))
                            .overlay(Capsule().stroke(isNext ? palette.lumenDim : palette.etch2, lineWidth: 1))
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Hear \(group.first) to \(group.last)")
                    .accessibilityValue(isNext ? "Rings next" : "")
                    .accessibilityIdentifier("alarms.sound.\(group.id)")
                }
            }
        }
    }

    /// The events that are told of and do not ring.
    private func events(_ reading: AlarmsReading, _ scribe: Scribe) -> some View {
        let palette = scribe.palette, alarms = model.alarms
        return VStack(alignment: .leading, spacing: scribe.length(8)) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            HStack {
                scribe.engraved("Events", 8.5, palette.bone)
                Spacer()
                EngravedButton(title: reading.eventsWord, scribe: scribe, lit: reading.tellsEvents, identifier: "alarms.events") {
                    Task { await alarms.setTellsEvents(!reading.tellsEvents, now: model.now, zone: model.timeZone) }
                }
            }
            if let event = reading.event { fact("Next", event, scribe, identifier: "alarms.event") }
            if let eventIn = reading.eventIn { fact("In", eventIn, scribe, identifier: "alarms.event.in") }
            scribe.letter(reading.eventsNote, 10, palette.etch3)
                .fixedSize(horizontal: false, vertical: true)
        }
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

    /// The quiet hours: whether they are kept, and in Earth mode which.
    private func quiet(_ reading: AlarmsReading, _ scribe: Scribe) -> some View {
        let palette = scribe.palette, quiet = model.alarms.settings.quiet
        return VStack(alignment: .leading, spacing: scribe.length(8)) {
            Rectangle().fill(palette.etch2).frame(height: 1)
            HStack(spacing: scribe.length(10)) {
                scribe.engraved("Quiet hours", 8.5, palette.bone)
                Spacer(minLength: scribe.length(8))
                EngravedButton(title: reading.quietWord, scribe: scribe, lit: reading.quietOn, identifier: "alarms.quiet") {
                    var changed = quiet
                    changed.isOn.toggle()
                    set(changed)
                }
                .accessibilityLabel("Quiet hours")
                .accessibilityValue(reading.quietWord.capitalized)
            }
            if let hours = reading.quietHours {
                scribe.earth(hours, 12)
                    .accessibilityLabel("Quiet hours, Earth")
                    .accessibilityValue(hours)
                    .accessibilityIdentifier("alarms.hours")
                if reading.quietOn {
                    hour("From", scribe, identifier: "alarms.from") { step in
                        var changed = quiet
                        changed.from = QuietHours.stepped(quiet.from, by: step)
                        set(changed)
                    }
                    hour("To", scribe, identifier: "alarms.to") { step in
                        var changed = quiet
                        changed.to = QuietHours.stepped(quiet.to, by: step)
                        set(changed)
                    }
                }
            } else {
                scribe.letter(reading.quietNote, 10, palette.etch3)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    /// One end of the quiet hours, moved an hour earlier or later.
    private func hour(_ label: String, _ scribe: Scribe, identifier: String, move: @escaping (Int) -> Void) -> some View {
        HStack(spacing: scribe.length(10)) {
            scribe.engraved(label, 6.5, scribe.palette.etch3)
                .frame(width: scribe.length(74), alignment: .leading)
            EngravedButton(title: "Earlier", scribe: scribe, identifier: "\(identifier).earlier") { move(-1) }
            EngravedButton(title: "Later", scribe: scribe, identifier: "\(identifier).later") { move(1) }
        }
    }

    private func set(_ quiet: QuietHours) {
        Task {
            await model.alarms.setQuiet(quiet, now: model.now, zone: model.timeZone)
            model.calls.beginAnew()
        }
    }

    /// The system refuses: where that is changed.
    private func refused(_ scribe: Scribe) -> some View {
        VStack(alignment: .leading, spacing: scribe.length(8)) {
            scribe.letter(AlarmsReading.refusedNote, 11, scribe.palette.ash)
                .fixedSize(horizontal: false, vertical: true)
                .accessibilityIdentifier("alarms.refused")
            #if os(iOS)
            EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "alarms.settings") {
                if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
            }
            #endif
        }
    }
}

/// What ALARMS says, read once for the moment shown. Every Fractonica word
/// and number in it is the core's; the Earth hours appear in Earth mode only.
struct AlarmsReading: Equatable, Sendable {
    /// `OFF`, `ON` or `REFUSED`.
    let state: String
    /// The switch stands on.
    let isOn: Bool
    /// The system allows notifications.
    let isAllowed: Bool
    let isRefused: Bool
    /// Nodes ring: switched on and allowed.
    let rings: Bool
    /// What the alarms are, with the lead in the core's words.
    let what: String
    /// `35η Obed, Begins`.
    let next: String?
    /// How far off the next ring is, in the core's words.
    let ringsIn: String?
    let queued: Int
    /// The events that do not ring are told of.
    let tellsEvents: Bool
    /// `Helion Peak, 35η David`: the next that is told of.
    let event: String?
    let eventIn: String?
    let quietOn: Bool
    /// `⊕ 23:00 to 07:00`: Earth mode only.
    let quietHours: String?
    /// `A test rings in 1λ.`
    let test: String?
    /// How a node calls on this device; `nil` where it does not call.
    let how: String?
    /// The person was not asked yet whether calls may ring as alarms.
    let canAllowRinging: Bool

    var switchWord: String { isOn ? "Switch off" : "Switch on" }
    var quietWord: String { quietOn ? "Kept" : "Not kept" }
    var eventsWord: String { tellsEvents ? "Told" : "Not told" }

    /// Which events are told of.
    let eventsNote = "A notification, without a ring, at the \(Quarter.peak.name) and the \(Quarter.valley.name) of each Helion, and at all four points of each longer period: where it begins, its \(Quarter.peak.name), \(Quarter.node.name) and \(Quarter.valley.name)."
    /// What stands in place of the hours in pure mode.
    let quietNote = "Nothing rings and nothing is told in the quiet hours. They are hours of the Earth's day: Earth mode shows and sets them."
    /// What keeps the nodes ringing, and whose the setting is.
    let note = "The alarms are set on this device alone. It queues them ahead and fills the queue whenever Fractonica is opened; left closed for long, the last one queued says so."
    /// What the nodes sound like.
    let sounds = "Each ζ of a Nuclide rings with a sound of its own. Press one to hear it; the lit one rings next."
    static let refusedNote = "The system refuses notifications from Fractonica. Allow them in its settings, under Notifications."

    static func read(
        settings: AlarmSettings, permission: AlarmPermission, next: HelionNode?, event: PeriodEvent? = nil, queued: Int, testLead: String?,
        ringing: RingingPermission? = nil, clock: Catalogue, now: Instant, mode: DisplayMode
    ) -> AlarmsReading {
        let isOn = settings.isOn && (permission != .notAsked || ringing == .allowed)
        let rings = settings.isOn && (permission == .allowed || ringing == .allowed)
        let isRefused = settings.isOn && permission == .refused && !rings
        let lead = NodeAlarms.lead(clock, at: now)
        let ringsIn = next.flatMap { node in (try? clock.span(from: now, to: node.rings))?.text(maxParts: 2) }
        let quiet = settings.quiet
        let event = rings && settings.tellsEvents ? event : nil
        return AlarmsReading(
            state: rings ? "ON" : isRefused ? "REFUSED" : "OFF", isOn: isOn, isAllowed: permission == .allowed || ringing == .allowed,
            isRefused: isRefused, rings: rings,
            what: ringing == nil
                ? "A ring \(lead) before each Helion begins, and \(lead) before its \(Quarter.node.name)."
                : "A call \(lead) before each Helion begins, and \(lead) before its \(Quarter.node.name). Answer, and the node comes in the middle of the story it films; the entry is written by itself.",
            next: next.map { "\($0.title), \($0.what)" }, ringsIn: ringsIn, queued: queued,
            tellsEvents: settings.tellsEvents, event: event.map { "\($0.title), \($0.subtitle)" },
            eventIn: event.flatMap { event in (try? clock.span(from: now, to: event.instant))?.text(maxParts: 2) }, quietOn: quiet.isOn,
            quietHours: mode == .earth ? Ink.earth("\(QuietHours.text(quiet.from)) to \(QuietHours.text(quiet.to))") : nil,
            test: testLead.map { "A test rings in \($0)." }, how: ringing.map(how), canAllowRinging: rings && ringing == .notAsked)
    }

    private static func how(_ ringing: RingingPermission) -> String {
        switch ringing {
        case .allowed: return "The next \(NodeAlarms.ringingBudget) nodes ring as the system's alarms do: through silence and Focus, until they are taken. The ones after them come as notifications."
        case .notAsked: return "A node rings as a notification, which silence and Focus hold back. Allowed as an alarm, it rings through both until it is taken."
        case .refused: return "A node rings as a notification: Fractonica may not set alarms. Allow them in the system's settings and it rings through silence and Focus."
        case .unsupported: return "A node rings as a notification, which silence and Focus hold back. Press it to answer."
        }
    }
}

extension QuietHours {
    /// `23:00`: an hour of the Earth's day, as a clock shows it.
    static func text(_ hour: Int) -> String { (hour < 10 ? "0" : "") + "\(hour):00" }

    /// `hour` moved by `step` hours, round the day.
    static func stepped(_ hour: Int, by step: Int) -> Int { ((hour + step) % 24 + 24) % 24 }
}

/// Where ALARMS's pieces sit in each arrangement (design coordinates): as HUB's.
struct AlarmsPlaces {
    let layout: LayoutClass

    private var phone: Bool { layout == .phone }
    var left: CGFloat { phone ? 20 : 132 }
    var plate: CGPoint { phone ? CGPoint(x: 196.5, y: 430) : CGPoint(x: 684, y: 400) }
    var mark: CGPoint { CGPoint(x: left + 11, y: 124) }
    /// The way back to SETTINGS, at the right of the state line.
    var back: CGRect { CGRect(x: phone ? 260 : 527, y: 111, width: 113, height: 44) }
    var content: CGRect {
        phone ? CGRect(x: 0, y: 152, width: 393, height: 602) : CGRect(x: 112, y: 152, width: 548, height: 624)
    }
}
