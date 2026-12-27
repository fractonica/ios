import SwiftUI
import FractonicaClient
import FractonicaInstruments
import FractonicaKit
import FractonicaRecords

// SETTINGS and what it holds, and BOARDS, as the system's forms.

// MARK: - SETTINGS

struct VanillaSettings: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        Form {
            Section {
                Toggle("Earth", isOn: Binding(get: { model.mode == .earth }, set: { model.setMode($0 ? .earth : .pure) }))
                    .accessibilityIdentifier("mode")
            } footer: { Text("Shows Earth's dates and units beside the clock's own.") }
            Section {
                ForEach(SettingsLine.read(model), id: \.screen) { line in
                    VanillaLink(identifier: "settings.\(line.screen.rawValue)", action: { model.screen = line.screen }) {
                        HStack(spacing: 14) {
                            VanillaIcon(screen: line.screen)
                            Text(line.screen.word.capitalized)
                            Spacer(minLength: 4)
                            Text(line.state.capitalized).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            Section("Visual") {
                ForEach(Visual.allCases, id: \.self) { visual in
                    Button { model.setVisual(visual) } label: {
                        HStack {
                            Text(visual.word.capitalized)
                            Spacer()
                            if visual == model.visual { Image(systemName: "checkmark").foregroundStyle(.tint).fontWeight(.semibold) }
                        }
                        .contentShape(Rectangle())
                    }
                    .foregroundStyle(.primary)
                    .accessibilityAddTraits(visual == model.visual ? .isSelected : [])
                    .accessibilityIdentifier("visual.\(visual.rawValue)")
                }
            }
        }
        .formStyle(.grouped)
    }
}

// MARK: - HUB

struct VanillaHub: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme
    @Environment(\.designSpace) private var space
    @State private var asksUnpair = false
    @State private var pairsAnew = false
    @State private var scans = false
    @FocusState private var types: Bool

    var body: some View {
        let journal = model.journal
        let reading = HubReading.read(journal.status, entries: journal.entries, clock: model.clock, now: model.instant, mode: model.mode, zone: model.timeZone)
        let showsForm = !reading.isPaired || reading.isTrouble && journal.status.state != .offline || pairsAnew || !journal.pairing.address.isEmpty
        Form {
            Section {
                VanillaFact(label: "Link", value: reading.state.capitalized, identifier: "hub.state")
                if reading.isPaired {
                    VanillaFact(label: "Hub", value: reading.name)
                    VanillaFact(label: "Address", value: reading.address)
                    if let last = reading.lastSync { VanillaFact(label: "Last sync", value: last) }
                    VanillaFact(label: "Waiting", value: "\(reading.waiting)")
                }
            } footer: { if let problem = reading.problem ?? journal.problem { Text(problem) } }
            if !reading.refused.isEmpty {
                Section {
                    ForEach(reading.refused) { entry in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(entry.what).lineLimit(1)
                            Text(entry.why).font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                } header: { Text("Refused by the hub") } footer: { Text("Correct the entry, or press Sync now to send it again.") }
            }
            if reading.isPaired {
                if let rights = RightsReading.read(model.fleet) {
                    Section {
                        VanillaFact(label: "Boards", value: rights.boards)
                        VanillaFact(label: "This device", value: rights.device)
                    } footer: { if let note = rights.note { Text(note).textSelection(.enabled) } }
                }
                Section {
                    Button("Sync now") {
                        Task { await journal.syncNow() }
                        model.fleet.askAgain()
                    }
                    .accessibilityIdentifier("hub.sync")
                    if !showsForm { Button("Pair anew") { pairsAnew = true } }
                    Button("Unpair", role: .destructive) { asksUnpair = true }.accessibilityIdentifier("hub.unpair")
                }
            }
            if showsForm { form }
            if reading.tokenInFile {
                Section {} footer: { Text("This build may not use the Keychain: the hub's token is kept in a file of the app, which only the app reads.") }
            }
        }
        .formStyle(.grouped)
        .vanillaInlineTitle()
        .confirmationDialog("Unpair from this hub?", isPresented: $asksUnpair, titleVisibility: .visible) {
            Button("Unpair", role: .destructive) { Task { await journal.unpair() } }
        } message: {
            Text("The journal stays on this device, and the hub keeps what it has. The hub is told, and this app's key stops working there. If the hub cannot be reached now, it lists this app until it is revoked there.")
        }
        .onAppear {
            if showsForm { journal.lookNearby() }
            if model.fleet.lacksRights { model.fleet.askAgain() }
        }
        .onChange(of: showsForm) { _, shows in if shows { journal.lookNearby() } else { journal.stopLooking() } }
        .onChange(of: reading.isPaired) { _, paired in if paired { pairsAnew = false } }
        .onChange(of: types) { _, types in model.isTyping = types }
        .onDisappear {
            journal.stopLooking()
            model.isTyping = false
        }
        #if os(iOS)
        // The whole screen, as in every visual (docs/design/visuals.md).
        .fullScreenCover(isPresented: $scans) {
            PairingScanner(live: model.live) { link in journal.take(scanned: link) }
                .leavesBySwipe { scans = false }
                .environment(\.theme, model.coverTheme)
                .carriesLiveLine(model.live, model.coverTheme)
                .showsIdentity(model, model.coverTheme, space)
        }
        #endif
    }

    @ViewBuilder private var form: some View {
        @Bindable var journal = model.journal
        Section {
            field("Address", "hub.local", $journal.pairing.address, "hub.field.address")
            field("Code", "XXXX-XXXX", $journal.pairing.code, "hub.field.code").onSubmit { pair() }
            Button(journal.pairing.isBusy ? "Pairing" : "Pair", action: pair).disabled(journal.pairing.isBusy).accessibilityIdentifier("hub.pair")
            #if os(iOS)
            Button("Scan code") { scans = true }.accessibilityIdentifier("hub.scan")
            #endif
        } header: { Text("Pair") } footer: {
            VStack(alignment: .leading, spacing: 6) {
                if let problem = journal.pairing.problem { Text(problem).foregroundStyle(.red) }
                Text(HubScreen.howToPair)
            }
        }
        if !journal.nearby.isEmpty {
            Section("Nearby") {
                ForEach(journal.nearby, id: \.service) { hub in
                    Button(hub.name) { Task { await journal.choose(hub) } }.accessibilityIdentifier("hub.nearby")
                }
            }
        }
    }

    private func pair() { Task { await model.journal.pair() } }

    private func field(_ label: String, _ prompt: String, _ text: Binding<String>, _ identifier: String) -> some View {
        LabeledContent(label) {
            TextField(label, text: text, prompt: Text(prompt))
                .labelsHidden()
                .multilineTextAlignment(.trailing)
                .autocorrectionDisabled()
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .focused($types)
                .accessibilityIdentifier(identifier)
        }
        // A pasted link, or the lines the hub printed, fills both fields.
        .onChange(of: text.wrappedValue) { _, typed in if PairingDraft.holdsLink(typed) { model.journal.take(pasted: typed) } }
    }
}

// MARK: - ALARMS

struct VanillaAlarms: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let alarms = model.alarms
        let reading = AlarmsReading.read(
            settings: alarms.settings, permission: alarms.permission, next: alarms.next, event: alarms.nextEvent, queued: alarms.queued,
            testLead: alarms.testLead, ringing: alarms.asCalls ? alarms.ringingPermission : nil, clock: model.clock, now: model.now,
            mode: model.mode)
        Form {
            Section {
                Toggle("Alarms", isOn: Binding(get: { reading.isOn }, set: { isOn in
                    Task {
                        await alarms.setOn(isOn, now: model.now, zone: model.timeZone)
                        model.calls.beginAnew()
                    }
                }))
                .accessibilityIdentifier("alarms.switch")
                if reading.isAllowed {
                    Button("Ring once") {
                        Task {
                            await alarms.test(now: model.isTimeFrozen ? model.now : .now, zone: model.timeZone)
                            model.calls.reschedule()
                        }
                    }
                    .accessibilityIdentifier("alarms.test")
                }
            } footer: { Text([reading.what, reading.test].compactMap { $0 }.joined(separator: " ")) }
            if reading.isRefused {
                Section {
                    #if os(iOS)
                    Button("Open Settings") { VanillaSystem.openSettings() }
                    #endif
                } footer: { Text(AlarmsReading.refusedNote) }
            }
            if reading.rings {
                Section("Next") {
                    if let next = reading.next { VanillaFact(label: "Node", value: next, identifier: "alarms.next") }
                    if let ringsIn = reading.ringsIn { VanillaFact(label: "Rings in", value: ringsIn) }
                    VanillaFact(label: "Queued", value: "\(reading.queued)")
                }
            }
            if let how = reading.how { call(how, reading) }
            if reading.isAllowed {
                Section {
                    Toggle("Events", isOn: Binding(get: { reading.tellsEvents }, set: { tells in
                        Task { await alarms.setTellsEvents(tells, now: model.now, zone: model.timeZone) }
                    }))
                    .accessibilityIdentifier("alarms.events")
                    if let event = reading.event { VanillaFact(label: "Next", value: event) }
                    if let eventIn = reading.eventIn { VanillaFact(label: "In", value: eventIn) }
                } footer: { Text(reading.eventsNote) }
            }
            quiet(reading)
        }
        .formStyle(.grouped)
        .vanillaInlineTitle()
        .task { await model.refillAlarms() }
    }

    private func call(_ how: String, _ reading: AlarmsReading) -> some View {
        Section {
            if reading.canAllowRinging {
                Button("Allow alarms") { Task { await model.alarms.askToRing(now: model.now, zone: model.timeZone) } }
            }
            ForEach(RingGroup.all(model.clock, at: model.now)) { group in
                let isNext = model.alarms.next?.group == group.id
                Button { model.calls.preview(group.tone) } label: {
                    HStack {
                        Label("\(group.first)–\(group.last)", systemImage: "play.circle")
                        Spacer()
                        if isNext { Text("Rings next").foregroundStyle(.secondary) }
                    }
                }
                .accessibilityLabel("Hear \(group.first) to \(group.last)")
                .accessibilityValue(isNext ? "Rings next" : "")
                .accessibilityIdentifier("alarms.sound.\(group.id)")
            }
        } header: { Text("The call") } footer: { Text(how) }
    }

    private func quiet(_ reading: AlarmsReading) -> some View {
        let quiet = model.alarms.settings.quiet
        return Section {
            Toggle("Quiet hours", isOn: Binding(get: { reading.quietOn }, set: { isOn in set(quiet) { $0.isOn = isOn } }))
                .accessibilityIdentifier("alarms.quiet")
            if let hours = reading.quietHours {
                VanillaFact(label: "Hours", value: hours)
                if reading.quietOn {
                    Stepper("From") { set(quiet) { $0.from = QuietHours.stepped(quiet.from, by: 1) } } onDecrement: {
                        set(quiet) { $0.from = QuietHours.stepped(quiet.from, by: -1) }
                    }
                    Stepper("To") { set(quiet) { $0.to = QuietHours.stepped(quiet.to, by: 1) } } onDecrement: {
                        set(quiet) { $0.to = QuietHours.stepped(quiet.to, by: -1) }
                    }
                }
            }
        } footer: { Text(reading.quietHours == nil ? "\(reading.quietNote)\n\n\(reading.note)" : reading.note) }
    }

    private func set(_ quiet: QuietHours, _ change: (inout QuietHours) -> Void) {
        var changed = quiet
        change(&changed)
        Task {
            await model.alarms.setQuiet(changed, now: model.now, zone: model.timeZone)
            model.calls.beginAnew()
        }
    }
}

// MARK: - STANDBY

struct VanillaStandby: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = StandbyReading.read(model.standby, name: model.deviceName, clock: model.clock, now: model.now)
        Form {
            Section {
                Button("Start") { model.saver.start() }.accessibilityIdentifier("standby.saver")
            } header: { Text("Screen saver") } footer: { Text(StandbyReading.saverNote) }
            if model.standby.isOffered {
                Section {
                    Toggle("Standby", isOn: Binding(get: { reading.isOn }, set: { isOn in Task { await model.setStandby(isOn) } }))
                        .accessibilityIdentifier("standby.switch")
                    if let camera = reading.camera { VanillaFact(label: "Camera", value: camera, identifier: "standby.camera") }
                    ForEach(reading.others) { camera in
                        Button("Use \(camera.name)") { model.standby.use(camera) }.accessibilityIdentifier("standby.camera.\(camera.id)")
                    }
                    if let next = reading.next { VanillaFact(label: "Next", value: next, identifier: "standby.next") }
                    if let filmsIn = reading.filmsIn { VanillaFact(label: "Films in", value: filmsIn, identifier: "standby.in") }
                } footer: { Text([reading.trouble, reading.what].compactMap { $0 }.joined(separator: "\n\n")) }
                Section {
                    ForEach(NodeKind.allCases, id: \.self) { kind in
                        Toggle(kind.way, isOn: Binding(get: { reading.events.contains(kind) }, set: { model.standby.set(kind, $0) }))
                            .accessibilityIdentifier("standby.event.\(kind.rawValue)")
                    }
                } header: { Text("Events") } footer: { Text(StandbyReading.eventsNote) }
                Section { VanillaFact(label: "Its name", value: reading.name, identifier: "standby.name") } footer: { Text(StandbyReading.nameNote) }
            }
        }
        .formStyle(.grouped)
        .vanillaInlineTitle()
        .looksForCameras()
    }
}

enum VanillaSystem {
    #if os(iOS)
    @MainActor static func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }
    #endif
}

// MARK: - DEVICE

struct VanillaDevice: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme

    var body: some View {
        let reading = DeviceReading.read(model.live, isLent: model.fleet.standing?.mayBeDevice == true, hasPage: model.fleet.standing?.screens)
        Form {
            Section { VanillaFact(label: "Device", value: reading.state.capitalized, identifier: "device.state") } footer: { Text(reading.what) }
            Section {
                ForEach(reading.lines, id: \.instrument) { line in row(line) }
            } footer: { Text(DeviceReading.note(model.live.table)) }
            if reading.isRefused {
                Section {
                    #if os(iOS)
                    Button("Open Settings") { VanillaSystem.openSettings() }
                    #endif
                } footer: { Text(DeviceReading.refusedNote(model.live.refused)) }
            }
        }
        .formStyle(.grouped)
        .vanillaInlineTitle()
        #if os(iOS)
        .safeAreaInset(edge: .bottom) {
            if reading.lines.contains(where: { $0.instrument == .button && $0.isOn }) {
                PressField(isPressed: model.live.isPressed, scribe: Scribe(sheet: theme)) { model.live.press($0) }
                    .frame(height: 74)
                    .padding()
                    .background(.bar)
            }
        }
        #endif
        .onAppear { model.live.look() }
    }

    @ViewBuilder private func row(_ line: DeviceReading.Line) -> some View {
        let name = line.instrument.name
        let words = VStack(alignment: .leading, spacing: 2) {
            Text(line.instrument.word.capitalized)
            Text([line.state, line.which].compactMap { $0 }.joined(separator: " · "))
                .font(.footnote)
                .foregroundStyle(line.isLive ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
        }
        if line.canSwitch {
            Toggle(isOn: Binding(get: { line.isOn }, set: { on in Task { await model.live.setSwitch(on, of: line.instrument) } })) { words }
                .accessibilityIdentifier("device.\(name).switch")
        } else {
            words.accessibilityElement(children: .combine).accessibilityIdentifier("device.\(name)")
        }
        ForEach(line.others) { camera in
            Button("Use \(camera.name)") { model.live.choose(camera) }
        }
        if line.instrument == .screen, let screen = model.fleet.device.screen, screen.isOffered {
            Button("Show it") { screen.open() }
        }
    }
}

// MARK: - BOARDS

struct VanillaBoards: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        let reading = BoardsReading.read(
            model.fleet.link, deviceID: model.fleet.deviceID, clock: model.clock, now: model.now, mode: model.mode, zone: model.timeZone)
        Form {
            Section {
                ForEach(reading.rows) { row in
                    VanillaLink(identifier: "board.\(row.name)", action: { model.open(board: row.id) }) {
                        HStack(spacing: 12) {
                            Circle().fill(row.isHere ? AnyShapeStyle(.green) : AnyShapeStyle(.quaternary)).frame(width: 10, height: 10)
                                .accessibilityLabel(row.isHere ? "Here" : "")
                            VStack(alignment: .leading, spacing: 2) {
                                Text(row.name)
                                Text(row.isThisDevice ? "This device" : row.what).font(.footnote).foregroundStyle(.secondary)
                                if let earth = row.earth { Text(Ink.earth(earth)).font(.caption).foregroundStyle(.secondary) }
                            }
                        }
                    }
                }
                if reading.isOpen, reading.rows.isEmpty { Text("This hub knows no board yet.").foregroundStyle(.secondary) }
            } header: {
                Text(reading.state).accessibilityIdentifier("boards.state")
            } footer: { if let problem = reading.problem { Text(problem) } }
        }
        .formStyle(.grouped)
    }
}

struct VanillaBoard: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme

    var body: some View {
        if let board = model.fleet.board(model.fleet.shownBoard) {
            page(board)
        } else {
            ContentUnavailableView("The hub no longer has this board.", systemImage: Screen.board.symbol)
        }
    }

    private func page(_ board: Board) -> some View {
        let fleet = model.fleet, isHere = fleet.canReach(board)
        let reading = BoardReading.read(
            board, fleet: fleet.link.fleet, pending: fleet.pending, deviceID: fleet.deviceID, clock: model.clock, now: model.now, mode: model.mode, zone: model.timeZone)
        return Form {
            Section {
                VanillaFact(label: "State", value: reading.state, earth: reading.earth, identifier: "board.state")
                ForEach(reading.facts, id: \.label) { VanillaFact(label: $0.label, value: $0.value) }
                if reading.canIdentify {
                    Button("Identify") { Task { await fleet.identify(board) } }.disabled(!isHere).accessibilityIdentifier("board.identify")
                }
            } footer: {
                if let answer = fleet.answer(board, FleetModel.itself, "identify") {
                    Text(answer.words)
                } else if reading.isThisDevice {
                    Text("Fractonica on this device. The hub sees its battery while the app is open.")
                }
            }
            Section("Instruments") {
                ForEach(reading.rows) { row in instrument(row, of: board, isHere: isHere) }
                if reading.rows.isEmpty {
                    Text(reading.isHere ? "It has told of nothing it has." : "What it has is told when it comes back.").foregroundStyle(.secondary)
                }
            }
        }
        .formStyle(.grouped)
        .navigationTitle(reading.name)
        .vanillaInlineTitle()
    }

    private func instrument(_ row: BoardReading.Row, of board: Board, isHere: Bool) -> some View {
        HStack {
            VanillaLink(identifier: "instrument.\(row.id)", action: { model.open(instrument: row.id) }) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(row.id)
                    Text(row.kind).font(.footnote).foregroundStyle(.secondary)
                }
                Spacer(minLength: 4)
                if row.power == nil, let value = row.value { QuantityView(text: value, scribe: Scribe(sheet: theme), size: 15, isDim: !board.isHere) }
            }
            if let power = row.power {
                // A light is switched right on its line, without opening it.
                Toggle(row.id, isOn: Binding(get: { power.isOn == true }, set: { on in
                    guard let instrument = board.instrument(row.id) else { return }
                    Task { await model.fleet.set(power.field, to: .bool(on), with: power.setter, of: instrument, on: board) }
                }))
                .labelsHidden()
                .disabled(!isHere || power.isPending)
                .accessibilityIdentifier("power.\(row.id)")
            }
        }
        // Two things to press on one row: each answers for itself.
        .buttonStyle(.borderless)
    }
}

/// An instrument's page is made from the hub's catalog, whatever its members
/// are: the instrument's own page, in the system's colours and face.
struct VanillaInstrument: View {
    @Environment(AppModel.self) private var model
    @Environment(\.theme) private var theme

    var body: some View {
        if let board = model.fleet.board(model.fleet.shownBoard), let instrument = model.fleet.shownInstrument.flatMap(board.instrument) {
            InstrumentPage(board: board, instrument: instrument, scribe: Scribe(sheet: theme), covers: false)
                .id(ControlKey(board: board.id, instrument: instrument.name, member: ""))
                .navigationTitle(instrument.name)
                .vanillaInlineTitle()
        } else {
            ContentUnavailableView("The board no longer has this instrument.", systemImage: Screen.instrument.symbol)
        }
    }
}
