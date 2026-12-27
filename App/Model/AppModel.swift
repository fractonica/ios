import UserNotifications
import Foundation
import Observation
import FractonicaInstruments
import FractonicaKit

/// The app's one piece of shared state: which moment is shown, how, and where.
///
/// Views read it from the environment (`@Environment(AppModel.self)`) and
/// build their own readings from ``clock`` and ``instant`` (see
/// `Model/Readings/`). The model holds no reading itself, so a view is redrawn
/// only when something it actually reads changes.
///
/// - **Time**: ``now`` is advanced by a scheduler that sleeps until the next
///   visible change (``ClockSchedule``); `--t` freezes it.
/// - **Cursor**: `nil` is the present; otherwise a scrubbed instant that every
///   screen shows until ``returnToNow()``. Always inside the catalogue. The
///   ways of moving it are in `AppModel+TimeTravel.swift`.
/// - **Mode**, **focus** (levels 0...13) and **screen**; mode and focus persist.
@MainActor
@Observable
final class AppModel {
    /// The clock every client runs on (design/README.md ruling 8).
    let clock = Catalogue.saros141
    /// How the app is built on screen.
    private(set) var visual: Visual
    /// The token table `--theme` asks for, whatever the visual.
    private let pinnedTheme: Theme?
    /// The token table of the app's pages.
    var theme: Theme { pinnedTheme ?? visual.theme }
    /// The token table of what covers the app and of what is written into a
    /// film (stories, calls, a camera's picture, the hub's screen): one look,
    /// whatever the visual.
    var coverTheme: Theme { pinnedTheme ?? .astrolabe }

    /// The device clock as last sampled by the scheduler (or the frozen instant).
    private(set) var now: Instant
    /// A scrubbed instant, or `nil` for the present. Global to all screens.
    private(set) var cursor: Instant?
    private(set) var mode: DisplayMode
    /// The level the instrument is focused on: 0...13 (ruling 9).
    private(set) var focus: Level
    /// The rung of interest: the one the lens inspects and the ladder's wheel
    /// is turned to. Any of the 63. Follows the focus until the ladder or the
    /// lens points it elsewhere.
    private(set) var lensLevel: Level
    var screen: Screen {
        didSet {
            // Remember where the lens was opened from: closing it goes back there.
            if screen == .lens, oldValue != .lens { lensOrigin = oldValue }
            // And which of CLOCK's five was shown: CLOCK opens it again.
            if screen.isOfPentagon { lastOfPentagon = screen }
        }
    }
    /// The one of CLOCK's five last shown in this run; `nil` until one was.
    private(set) var lastOfPentagon: Screen?
    /// The screen ``closeLens()`` returns to: the last one shown before the lens.
    private(set) var lensOrigin: Screen = .now
    /// The arrangement on screen, mirrored here by `RootView` for logic that
    /// depends on it (the scheduler's nesting depth). Views take it from
    /// `@Environment(\.designSpace)`.
    var layout: LayoutClass
    /// Earth mode's zone: the device's (ruling 6), or the `--zone` pin.
    private(set) var timeZone: TimeZone
    /// The term of the moment the WAVE screen's keys step: the tumbler last
    /// touched. `nil` is the default one (see ``activeStampField``).
    var stampField: StampField?
    /// The entry of the SEQUENCE wheel at its middle: a place on the circle
    /// of a Nuclide's Helions, counted without end in both directions (the
    /// screen takes it round the circle); `nil` until the screen first turns
    /// it, and then the running Helion is shown.
    var sequenceEntry: Int?
    /// The period whose phase the NUCLIDE screen's glyph shows: 0 (ε, the
    /// Delta's 13 Nuclides) to 4 (ι, the θ's 4 Preons).
    var nuclidePeriod = 0
    /// What the NUCLIDE screen's figure shows: the flower or the Earth's
    /// path in the Moon's frame (a tap on it turns to the other).
    var nuclideFigure: NuclideFigure = .flower
    /// What NOW's centre shows: the Earth whole or one half beside its
    /// mirror image (a tap on it turns to the next).
    var centreEarth: CentreEarth = .whole
    /// Whether a text field has the keyboard (the WAVE screen's "go to", the
    /// journal's search, the hub's form).
    /// The arrow keys then belong to the text, not to the instrument.
    var isTyping = false
    /// The story that plays over the whole screen (`StoryCover`).
    var watched: WatchedStory?
    /// The journal and its link to a hub (JOURNAL, HUB).
    let journal: JournalModel
    /// The boards of the paired hub, and this app as one of them (BOARDS).
    let fleet: FleetModel
    /// A board's camera or microphone, live, and what is taken of it (BOARDS).
    let watch: WatchModel
    /// The phone's cameras and microphone, lent to the hub (DEVICE).
    let live: LiveModel
    /// The alarms at Helion nodes (ALARMS).
    let alarms: AlarmModel
    /// Standby: the events that film themselves (STANDBY).
    let standby: StandbyModel
    /// The screen saver, a clock whose faces come and go (STANDBY).
    let saver: SaverModel
    /// The nodes as calls: they ring, are answered and film themselves
    /// (docs/design/calls.md). Made when first asked for: it needs the whole model.
    @ObservationIgnored private(set) lazy var calls = makeCalls(keeps: keepsCalls, ringsItself: alarms.reachesSystem)
    @ObservationIgnored let keepsCalls: Bool
    /// The node that rings at launch (`--call ring`); `nil` on every ordinary launch.
    let pinnedCall: HelionNode?
    /// The capture a launch counts down to (`--call count`).
    let pinnedShot: StandbyShot?
    @ObservationIgnored var hasOpenedPinnedCall = false
    /// When the app was started, by the device's clock.
    let launched = Instant.now
    /// A movie that stands in for the camera when a story is filmed
    /// (`--story-film`); `nil` on every ordinary launch.
    let storyFilm: URL?
    /// The cameras a story was last filmed with.
    var storyCameras: StoryCameras {
        didSet { preferences.save(storyCameras: storyCameras) }
    }
    /// Hears from the system when an alarm is pressed (the system holds it weakly).
    private var receiver: AlarmReceiver?
    /// Whether the picture is a still one (snapshot mode): a view that would
    /// scroll or take text then draws its first part as it stands, because
    /// the renderer of a still picture draws no scroll view and no text field.
    var drawsStill = false

    /// Whether `--t` froze time (tests, screenshots, snapshots).
    let isTimeFrozen: Bool
    /// A layout forced by `--layout` or by the snapshot runner.
    let forcedLayout: LayoutClass?
    private let followsDeviceZone: Bool
    private let preferences: Preferences
    private var ticker: Task<Void, Never>?
    /// The wave coasting after a flick (`glide(alongWaveOf:…)`), owned here
    /// so that every other way of moving through time can stop it.
    @ObservationIgnored var coastTask: Task<Void, Never>?

    /// The levels the instrument can focus on.
    nonisolated static let focusRange: ClosedRange<Int> = 0 ... 13

    /// `level` brought into ``focusRange``.
    nonisolated static func focusable(_ level: Level) -> Level {
        Level(min(max(level.index, focusRange.lowerBound), focusRange.upperBound)) ?? .helion
    }

    init(arguments: LaunchArguments = .none) {
        let preferences: Preferences = arguments.pinsState ? .ephemeral : .standard
        self.preferences = preferences
        visual = arguments.visual ?? preferences.visual
        pinnedTheme = arguments.themeName.map(Theme.named)
        isTimeFrozen = arguments.frozenInstant != nil
        now = arguments.frozenInstant ?? .now
        cursor = arguments.cursor.map(clock.clamped)
        mode = arguments.mode ?? preferences.mode
        let focus = arguments.focus ?? preferences.focus
        self.focus = focus
        lensLevel = arguments.rung ?? focus
        let first = arguments.screen ?? .now
        screen = first
        lastOfPentagon = first.isOfPentagon ? first : nil
        nuclideFigure = arguments.figure ?? .flower
        forcedLayout = arguments.layout
        layout = arguments.layout ?? .phone
        followsDeviceZone = arguments.timeZone == nil
        timeZone = arguments.timeZone ?? .current
        let records = JournalSource(arguments), moment = arguments.cursor ?? arguments.frozenInstant ?? .now
        journal = JournalModel(source: records, now: moment)
        let boards = FleetSource(arguments, journal: records)
        live = LiveModel(source: LiveSource(arguments, fleet: boards), folder: boards == .live ? FleetModel.folder(of: journal) : nil)
        fleet = FleetModel(source: boards, journal: journal, live: live, now: moment, page: arguments.screenPage.flatMap(URL.init(string:)))
        watch = WatchModel(fleet: fleet, journal: journal, clock: clock)
        if first == .board || first == .instrument { fleet.shownBoard = FleetDemo.firstBoardID }
        if first == .instrument { fleet.shownInstrument = FleetDemo.firstInstrument }
        // The alarms reach the system only on a launch that pins nothing and
        // hosts no tests, or when `--alarms system` asks for it; every other
        // launch has a queue in memory and asks nothing of anyone.
        storyFilm = arguments.storyFilm.map { URL(fileURLWithPath: $0) }
        storyCameras = preferences.storyCameras
        let source = AlarmSource(arguments)
        keepsCalls = source == .system && !arguments.pinsState
        #if os(iOS)
        let ringing: any RingingAlarms = source == .system ? SystemRingingAlarms() : MemoryRingingAlarms()
        #else
        let ringing: any RingingAlarms = MemoryRingingAlarms()
        #endif
        pinnedCall = arguments.call == nil ? nil : NodeAlarms.upcoming(
            clock, after: arguments.frozenInstant ?? .now, count: 1, quiet: QuietHours(isOn: false), zone: arguments.timeZone ?? .current).first
        pinnedShot = arguments.call == "count" ? pinnedCall.flatMap { [clock] in StandbyShots.of(clock, $0) } : nil
        // Standby films with the phone's or the tablet's own front camera, or
        // with the one the Mac was given.
        standby = StandbyModel(
            clock: clock, isOffered: StoryFilming.standsBy(film: storyFilm) || arguments.standby != nil,
            keeps: source == .system && !arguments.pinsState, shownOn: arguments.standby == "on")
        saver = SaverModel(
            idle: StoryFilming.flavon(clock, from: .now) * Double(SaverModel.idleFlavons), isUp: arguments.saver != nil,
            only: arguments.saver.flatMap(SaverVariant.init(rawValue:)))
        alarms = AlarmModel(
            clock: clock, centre: source == .system ? SystemAlarmCentre() : MemoryAlarmCentre(), ringing: ringing,
            asCalls: StoryFilming.isOffered(film: storyFilm), keeps: source == .system && !arguments.pinsState,
            shownOn: source == .shownOn ? (arguments.cursor ?? arguments.frozenInstant ?? .now, arguments.timeZone ?? .current) : nil)
        #if os(macOS)
        // A launch that opens no camera looks for none.
        if !keepsCalls { standby.found(LiveEquipment.demo.cameras) }
        #endif
        // Shown switched on, it says what comes next (`--standby on`).
        if arguments.standby == "on" { standby.look(now: now, quiet: alarms.settings.quiet, zone: timeZone) }
        if source == .system {
            let receiver = AlarmReceiver(
                hushes: { [weak self] in self?.calls.hushes($0) ?? false },
                isFilming: { [weak self] in self.map { $0.calls.session != nil || $0.live.isFilming || $0.standby.isOn } ?? false },
                opened: { [weak self] node, kind in self?.open(alarmAt: node, kind) })
            UNUserNotificationCenter.current().delegate = receiver
            self.receiver = receiver
            // A call is answered without a question: what it films with is
            // asked for with the alarms. On a Mac standby alone asks.
            if !arguments.pinsState, StoryFilming.isOffered(film: nil) { alarms.askToFilm = { _ = await StoryFilming.ask() } }
        }
    }

    /// What the saver does not cover by itself: something is filmed, called,
    /// written, played or watched, or the hub has the screen.
    private var isInUse: Bool {
        isInterrupted || !live.takers.isEmpty || isTyping || watched != nil || watch.isFull || watch.state.phase == .live
    }

    /// The screen saver comes back by itself while standby is on and the app is on screen.
    func followStandby(isShown: Bool) {
        saver.mayStart = { [weak self] in self?.isInUse == false }
        saver.comesBack(isShown && standby.isOn && !isTimeFrozen)
        Awake.shared.set(.standby, isShown && standby.isOn && !isTimeFrozen)
    }

    #if os(macOS)
    /// A Mac is in front as long as its window can be seen, behind other apps
    /// too: the events film themselves. Closed, hidden or in the Dock, the
    /// system rings as ALARMS says.
    func attend(_ isShown: Bool) {
        followStandby(isShown: isShown)
        if isShown { calls.activate() } else { calls.rest() }
        Task {
            await refillAlarms()
            // macOS takes a new build for another app, and has forgotten what
            // the person allowed: asked now, and not when nobody is there.
            if isShown, standby.isOn, keepsCalls { _ = await StoryFilming.ask() }
        }
    }

    /// Which cameras are connected: looked for when STANDBY is shown or
    /// switched on, never on a launch that opens none.
    func lookForCameras() async {
        guard keepsCalls else { return }
        standby.found(await Task.detached { MacCameras.connected }.value)
    }
    #endif

    /// Switches standby. The person is asked for the camera now: later nobody
    /// may be there to be asked.
    func setStandby(_ on: Bool) async {
        var mayFilm = true
        if on, keepsCalls {
            #if os(macOS)
            await lookForCameras()
            #endif
            mayFilm = await StoryFilming.ask()
        }
        standby.setOn(on)
        if !mayFilm { standby.refused() }
    }

    /// Something stands over whatever is shown and has the sound to itself: a
    /// node's call, or what the hub puts on the screen.
    var isInterrupted: Bool { calls.session != nil || fleet.device.screen?.isUp == true }

    /// An alarm was pressed: its call opens, or, where nothing films, the
    /// journal, ready to write at that node.
    func open(alarmAt node: Int64, _ kind: NodeKind) {
        if alarms.asCalls { return calls.open(alarmAt: node, kind) }
        guard node != 0 else { return }
        alarms.opened = alarms.node(at: node, kind)
        screen = .journal
    }

    /// Fills the alarms' queue for the moment the device clock shows.
    func refillAlarms() async {
        await alarms.refill(now: isTimeFrozen ? now : .now, zone: timeZone)
    }

    // MARK: The moment shown

    /// The moment every screen shows: the cursor if there is one, else now.
    var instant: Instant { cursor ?? now }
    /// Whether the present is shown (no scrubbed cursor).
    var isAtNow: Bool { cursor == nil }
    /// Whether the clock is defined at the moment shown.
    var isInCatalogue: Bool { clock.contains(instant) }

    /// Moves the cursor; time travel clamps to the catalogue (ruling 7).
    /// Any move but the coasting wave's own frames stops that coast (see
    /// `AppModel+TimeTravel.swift`), so a tap on NOW, a typed moment or a
    /// tumbler is not undone by the frame after it.
    func scrub(to instant: Instant) {
        stopGlide()
        cursor = clock.clamped(instant)
    }

    /// Drops the cursor: every screen shows the present again.
    func returnToNow() {
        stopGlide()
        cursor = nil
    }

    /// Moves the cursor without stopping a coast: the coast's own frames.
    func moveCursorWhileGliding(to instant: Instant) {
        cursor = clock.clamped(instant)
    }

    /// Stops the wave coasting after a flick, if it is.
    func stopGlide() {
        coastTask?.cancel()
        coastTask = nil
    }

    // MARK: Mode, focus, screen

    func setMode(_ mode: DisplayMode) {
        guard mode != self.mode else { return }
        self.mode = mode
        preferences.save(mode: mode)
        // Earth mode shows seconds: wake the scheduler now, not after its
        // current sleep, so they turn on time from the first one.
        if ticker != nil {
            stop()
            start()
        }
    }

    /// Builds the app another way; the moment, the mode, the rung and the
    /// screen stay as they are.
    func setVisual(_ visual: Visual) {
        guard visual != self.visual else { return }
        self.visual = visual
        preferences.save(visual: visual)
    }

    func toggleMode() {
        setMode(mode.toggled)
    }

    /// Focuses the instrument on `level` (clamped to ``focusRange``). The
    /// lens follows.
    func setFocus(_ level: Level) {
        let level = AppModel.focusable(level)
        lensLevel = level
        guard level != focus else { return }
        focus = level
        preferences.save(focus: level)
    }

    /// One step finer (+1) or coarser (−1): the arrow keys, the scroll wheel.
    func stepFocus(by steps: Int) {
        setFocus(focus.offset(by: steps) ?? (steps > 0 ? Level.all[Level.count - 1] : .alpha))
    }

    /// The next view of the Earth at NOW's centre: whole, its left half
    /// mirrored, its right half mirrored.
    func showNextCentreEarth() {
        centreEarth = centreEarth.next
    }

    /// The other figure of the NUCLIDE screen: the flower, the Earth's path.
    func toggleNuclideFigure() {
        nuclideFigure = nuclideFigure.other
    }

    /// Opens the lens on `level` (any rung), or on the focus.
    func openLens(on level: Level? = nil) {
        lensLevel = level ?? focus
        screen = .lens
    }

    /// Points the lens at a rung without leaving the current screen. The
    /// instrument's focus follows while the rung is one it can show (the
    /// lens's limb: "the same control and the same state", DESIGN.md §8).
    func setLensLevel(_ level: Level) {
        lensLevel = level
        if AppModel.focusRange.contains(level.index) { setFocus(level) }
    }

    /// Turns the ladder to a rung: the rung of interest changes, the
    /// instrument's focus does not (a long press on the ladder does that).
    func inspect(_ level: Level) {
        lensLevel = level
    }

    /// Turns the SEQUENCE wheel by whole entries (the arrow keys, the scroll
    /// wheel, VoiceOver). Before the screen has placed it there is nothing to
    /// turn from.
    func stepSequence(by steps: Int) {
        guard let entry = sequenceEntry else { return }
        sequenceEntry = entry + steps
    }

    /// Picks the NUCLIDE screen's period a step finer (+1) or coarser (−1),
    /// stopping at ε and ι (the arrow keys, the scroll wheel, VoiceOver).
    func stepNuclidePeriod(by steps: Int) {
        nuclidePeriod = min(max(nuclidePeriod + steps, 0), NuclideReading.periodCount - 1)
    }

    /// Whether the rung of interest is one the instrument can focus on.
    var canFocusOnRung: Bool { AppModel.focusRange.contains(lensLevel.index) }

    /// Focuses the instrument on the rung of interest (the ladder's long
    /// press, the menu's ⌘↩). Does nothing for a rung finer than the
    /// instrument reads.
    func focusOnRung() {
        guard canFocusOnRung else { return }
        setFocus(lensLevel)
    }

    /// Leaves the lens for the screen it was opened from (swipe down, Escape).
    func closeLens() {
        guard screen == .lens else { return }
        screen = lensOrigin
    }

    /// The screen a step back leads to; `nil` on the tabs, which have
    /// nothing behind them. HUB, ALARMS, STANDBY and DEVICE are things SETTINGS holds, the
    /// lens leaves to where it was opened from, the others of CLOCK's five
    /// to its page.
    var screenBehind: Screen? {
        switch screen {
        case .hub, .alarms, .standby, .device: return .settings
        case .lens: return lensOrigin
        case .ladder, .wave, .sequence, .nuclide: return .clock
        case .board: return .boards
        case .instrument: return .board
        case .now, .journal, .clock, .boards, .settings: return nil
        }
    }

    /// One step back (the swipe from the left edge, Escape).
    func goBack() {
        guard let behind = screenBehind else { return }
        screen = behind
    }

    /// One step finer (+1) or coarser (−1) on whatever the screen in front
    /// scales by: the ladder's wheel, the lens's limb (all 63 rungs), the
    /// sequence's wheel (its entries), the nuclide's periods, else the
    /// instrument's focus. The
    /// arrow keys, the menu.
    func step(by steps: Int) {
        let last = Level.all[Level.count - 1]
        let target = lensLevel.offset(by: steps) ?? (steps > 0 ? last : .alpha)
        switch screen {
        case .ladder: inspect(target)
        case .lens: setLensLevel(target)
        case .now, .wave: stepFocus(by: steps)
        case .sequence: stepSequence(by: steps)
        case .nuclide: stepNuclidePeriod(by: steps)
        case .journal, .hub, .clock, .settings, .alarms, .standby, .device, .boards, .board, .instrument: break
        }
    }

    /// A tab's sigil was pressed. CLOCK opens the one of its five last shown
    /// (its pentagon the first time), and its pentagon when one of the five
    /// is already on screen; every other tab opens its own page.
    func open(tab: Screen) {
        guard tab == .clock else {
            screen = tab
            return
        }
        screen = screen.tab == .clock ? .clock : (lastOfPentagon ?? .clock)
    }

    /// Opens a board's page, or puts it beside the list.
    func open(board: String) {
        if fleet.shownBoard != board { fleet.shownInstrument = nil }
        fleet.forgetAnswers()
        fleet.shownBoard = board
        screen = .board
    }

    /// Opens the page of an instrument of the board shown.
    func open(instrument: String) {
        fleet.forgetAnswers()
        fleet.shownInstrument = instrument
        screen = .instrument
    }

    /// Opens an entry in JOURNAL, whatever was shown or searched there.
    func open(entry id: String) {
        watch.isFull = false
        journal.showing = .all
        journal.search = ""
        journal.wanted = id
        screen = .journal
    }

    /// The instrument whose page is shown, where it is another device's: this
    /// one shows no picture of its own cameras (WATCH-1, D13).
    var watchable: WatchTarget? {
        guard screen == .instrument, let board = fleet.board(fleet.shownBoard), board.id != fleet.deviceID,
              let instrument = fleet.shownInstrument.flatMap(board.instrument)
        else { return nil }
        return WatchTarget(board: board.id, instrument: instrument.name, capability: instrument.capability)
    }

    /// The level whose ring is moving on screen: the lens's own rung while
    /// the lens shows a live ring, else the focus. The scheduler paces the
    /// redraws by it.
    var movingLevel: Level {
        screen == .lens && AppModel.focusRange.contains(lensLevel.index) ? lensLevel : focus
    }

    // MARK: The scheduler

    /// Starts advancing ``now``. Does nothing when time is frozen.
    func start() {
        guard !isTimeFrozen, ticker == nil else { return }
        ticker = Task { [weak self] in
            while !Task.isCancelled {
                guard let self else { return }
                let delay = self.tick()
                try? await Task.sleep(for: delay)
            }
        }
    }

    /// Stops advancing ``now`` (the app left the foreground).
    func stop() {
        ticker?.cancel()
        ticker = nil
    }

    /// Samples the device clock and returns how long to sleep until the next
    /// visible change.
    private func tick() -> Duration {
        let sampled = Instant.now
        now = sampled
        if followsDeviceZone, timeZone != TimeZone.current { timeZone = .current }
        // The queue's first alarm has rung: one more is queued at its far end.
        if alarms.isDue(at: sampled) { Task { await alarms.refill(now: sampled, zone: timeZone) } }
        let next = ClockSchedule.nextChange(
            in: clock, after: sampled, focus: movingLevel, nestDepth: InstrumentMetrics.standard(layout).nestDepth,
            earth: mode == .earth, cursor: cursor
        )
        return ClockSchedule.delay(from: sampled, until: next)
    }
}
