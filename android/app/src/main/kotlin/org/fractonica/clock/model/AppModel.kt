package org.fractonica.clock.model

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.fractonica.clock.alarms.AlarmModel
import org.fractonica.clock.alarms.AlarmSource
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.calls.CallModel
import org.fractonica.clock.calls.makeCalls
import org.fractonica.clock.design.InstrumentMetrics
import org.fractonica.clock.fleet.FleetDemo
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.fleet.FleetSource
import org.fractonica.clock.fleet.liveSource
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.model.readings.NuclideReading
import org.fractonica.clock.screens.journal.WatchedStory
import org.fractonica.clock.standby.SaverModel
import org.fractonica.clock.standby.SaverVariant
import org.fractonica.clock.standby.StandbyModel
import org.fractonica.clock.standby.StandbyShot
import org.fractonica.clock.standby.StandbyShots
import org.fractonica.clock.stories.StoryCamera
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.watch.WatchModel
import org.fractonica.clock.watch.WatchState
import org.fractonica.clock.watch.WatchTarget
import org.fractonica.instruments.Awake
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.Permission
import org.fractonica.instruments.Permissions
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.LayoutClass
import org.fractonica.look.Theme
import java.io.File
import java.time.ZoneId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The one model, for every screen. */
val LocalAppModel = staticCompositionLocalOf<AppModel> { error("no AppModel") }

/**
 * The app's one piece of shared state: which moment is shown, how, and where.
 *
 * Screens read it from [LocalAppModel] and build their own readings from [clock] and [instant] (see `model/readings`). The
 * model holds no reading itself, so a screen is redrawn only when something it actually reads changes: read [instant] and
 * [now] in a draw block, a `derivedStateOf` or a small composable, never in the body of a screen, which would then be
 * composed at every tick, up to thirty times a second. Everything else here changes only when the person does something.
 *
 * - **Time**: [now] is advanced by a scheduler that sleeps until the next visible change ([ClockSchedule]); `--t` freezes it.
 * - **Cursor**: `null` is the present; otherwise a scrubbed instant that every screen shows until [returnToNow]. Always inside
 *   the catalogue. The ways of moving it are in `AppModelTimeTravel.kt`.
 * - **Mode**, **focus** (levels 0...13) and **screen**; mode and focus persist.
 *
 * Used from the main thread only.
 *
 * @param context the application; `null` in a test that runs without Android: nothing is kept, nothing reaches the system.
 * @param scope what everything of the app's models runs in: the main thread's in the app, a test's own.
 */
class AppModel(arguments: LaunchArguments = LaunchArguments.none, val context: Context? = null, val scope: CoroutineScope = MainScope()) {
    /** The clock every client runs on (design/README.md ruling 8). */
    val clock = Catalogue.saros141
    val theme: Theme = Theme.named(arguments.themeName)
    private val preferences =
        Preferences(context?.getSharedPreferences(Preferences.NAME, Context.MODE_PRIVATE), writes = !arguments.pinsState)

    /** The device clock as last sampled by the scheduler (or the frozen instant). */
    var now by mutableStateOf(arguments.frozenInstant ?: Instant.now)
        private set

    /** A scrubbed instant, or `null` for the present. Global to all screens. */
    var cursor by mutableStateOf(arguments.cursor?.let(clock::clamped))
        private set

    // Three states with a property and a `set…` that clamps and keeps: the names are the iPhone's.
    private val modeState = mutableStateOf(arguments.mode ?: preferences.mode)
    private val focusState = mutableStateOf(arguments.focus ?: preferences.focus)
    private val lensState = mutableStateOf(arguments.rung ?: focusState.value)
    val mode: DisplayMode get() = modeState.value

    /** The level the instrument is focused on: 0...13 (ruling 9). */
    val focus: Level get() = focusState.value

    /**
     * The rung of interest: the one the lens inspects and the ladder's wheel is turned to. Any of the 63. Follows the focus
     * until the ladder or the lens points it elsewhere.
     */
    val lensLevel: Level get() = lensState.value

    private var shownScreen by mutableStateOf(arguments.screen ?: Screen.Now)
    var screen: Screen
        get() = shownScreen
        set(value) {
            // Remember where the lens was opened from: closing it goes back there.
            if (value == Screen.Lens && shownScreen != Screen.Lens) lensOrigin = shownScreen
            // And which of CLOCK's five was shown: CLOCK opens it again.
            if (value.isOfPentagon) lastOfPentagon = value
            shownScreen = value
        }

    /** The one of CLOCK's five last shown in this run; `null` until one was. */
    var lastOfPentagon by mutableStateOf(screen.takeIf { it.isOfPentagon })
        private set

    /** The screen [closeLens] returns to: the last one shown before the lens. */
    var lensOrigin by mutableStateOf(Screen.Now)
        private set

    /** The arrangement on screen, mirrored here by the root for logic that depends on it. Screens take it from `LocalDesignSpace`. */
    var layout by mutableStateOf(arguments.layout ?: LayoutClass.Phone)

    /** Earth mode's zone: the device's (ruling 6), or the `--zone` pin. */
    var timeZone: ZoneId by mutableStateOf(arguments.timeZone ?: ZoneId.systemDefault())
        private set

    /** The term of the moment the WAVE screen's keys step: the tumbler last touched. `null` is the default one (see [activeStampField]). */
    var stampField: StampField? by mutableStateOf(null)

    /**
     * The entry of the SEQUENCE wheel at its middle: a place on the circle of a Nuclide's Helions, counted without end in both
     * directions (the screen takes it round the circle); `null` until the screen first turns it, and then the running Helion
     * is shown.
     */
    var sequenceEntry: Int? by mutableStateOf(null)

    /** The period whose phase the NUCLIDE screen's glyph shows: 0 (ε, the Delta's 13 Nuclides) to 4 (ι, the θ's 4 Preons). */
    var nuclidePeriod by mutableIntStateOf(0)

    /** What the NUCLIDE screen's figure shows: the flower or the Earth's path in the Moon's frame (a tap on it turns to the other). */
    var nuclideFigure by mutableStateOf(arguments.figure ?: NuclideFigure.Flower)

    /** What NOW's centre shows: the Earth whole or one half beside its mirror image (a tap on it turns to the next). */
    var centreEarth by mutableStateOf(CentreEarth.Whole)

    /**
     * Whether a line to type on has the keyboard (the WAVE screen's "go to", the journal's search, the hub's form). The arrow
     * keys then belong to the text, not to the instrument.
     */
    var isTyping by mutableStateOf(false)

    /** The story that plays over the whole screen (`StoryCover`). */
    var watched: WatchedStory? by mutableStateOf(null)

    /** Whether `--t` froze time (tests, pictures). */
    val isTimeFrozen: Boolean = arguments.frozenInstant != null

    /** A layout forced by `--layout`. */
    val forcedLayout: LayoutClass? = arguments.layout
    private val followsDeviceZone = arguments.timeZone == null
    private var ticker: Job? = null

    /**
     * The wave coasting after a flick ([glide]), owned here so that every other way of moving through time can stop it.
     */
    var coastTask: Job? = null
        internal set

    /** When the app was started, by the device's clock. */
    val launched: Instant = Instant.now

    /** A movie that stands in for the camera when a story is filmed (`--story-film`); `null` on every ordinary launch. */
    val storyFilm: File? = arguments.storyFilm?.let(::File)

    private var chosenCameras by mutableStateOf(preferences.storyCameras)

    /** The cameras a story was last filmed with. */
    var storyCameras: StoryCameras
        get() = chosenCameras
        set(value) {
            chosenCameras = value
            preferences.save(value)
        }

    /** The journal and its link to a hub (JOURNAL, HUB). */
    val journal: JournalModel

    /** The boards of the paired hub, and this app as one of them (BOARDS). */
    val fleet: FleetModel

    /** A board's camera or microphone, live, and what is taken of it (BOARDS). */
    val watch: WatchModel

    /** The phone's cameras and microphone, lent to the hub (DEVICE). */
    val live: LiveModel

    /** The alarms at Helion nodes (ALARMS). */
    val alarms: AlarmModel

    /** Standby: the events that film themselves (STANDBY). */
    val standby: StandbyModel

    /** The screen saver, a clock whose faces come and go (STANDBY). */
    val saver: SaverModel

    /** The nodes as calls: they ring, are answered and film themselves (docs/design/calls.md). Made when first asked for: it needs the whole model. */
    val calls: CallModel by lazy(LazyThreadSafetyMode.NONE) { makeCalls(keeps = keepsCalls, ringsItself = alarms.reachesSystem) }
    internal val keepsCalls: Boolean

    /** The node that rings at launch (`--call ring`); `null` on every ordinary launch. */
    val pinnedCall: HelionNode?

    /** The capture a launch counts down to (`--call count`). */
    val pinnedShot: StandbyShot?
    internal var hasOpenedPinnedCall = false

    init {
        val moment = arguments.cursor ?: arguments.frozenInstant ?: Instant.now
        // A unit test's app reaches nothing of the system's, as a pinned launch does.
        val isTest = context == null
        val records = JournalSource.of(arguments, isTest)
        journal = JournalModel(records, moment, context, scope)
        val boards = FleetSource.of(arguments, records)
        live = LiveModel(liveSource(arguments, boards), if (boards == FleetSource.Live) FleetModel.folder(journal) else null, scope = scope)
        fleet = FleetModel(boards, journal, live, moment, page = arguments.screenPage, scope = scope)
        watch = WatchModel(fleet, journal, clock, scope)
        if (screen == Screen.Board || screen == Screen.Instrument) fleet.shownBoard = FleetDemo.firstBoardID
        if (screen == Screen.Instrument) fleet.shownInstrument = FleetDemo.firstInstrument
        // The alarms reach the system only on a launch that pins nothing and hosts no tests, or when `--alarms system` asks
        // for it; every other launch has a queue in memory and asks nothing of anyone.
        val source = AlarmSource.of(arguments, isTest)
        keepsCalls = source == AlarmSource.System && !arguments.pinsState
        pinnedCall = if (arguments.call == null) null else NodeAlarms.upcoming(
            clock, after = arguments.frozenInstant ?: Instant.now, count = 1, quiet = QuietHours(isOn = false), zone = timeZone,
        ).firstOrNull()
        pinnedShot = if (arguments.call == "count") pinnedCall?.let { StandbyShots.of(clock, it) } else null
        alarms = AlarmModel.of(source, clock, context, storyFilm, keeps = keepsCalls, shownAt = moment to timeZone)
        standby = StandbyModel(
            clock, isOffered = StoryFilming.isOffered(storyFilm) || arguments.standby != null,
            store = context?.takeIf { keepsCalls }?.getSharedPreferences(Preferences.NAME, Context.MODE_PRIVATE), shownOn = arguments.standby == "on")
        saver = SaverModel(
            idle = StoryFilming.flavon(clock, from = Instant.now).seconds * SaverModel.IDLE_FLAVONS, scope, isUp = arguments.saver != null,
            only = SaverVariant.of(arguments.saver))
        // Shown switched on, it says what comes next (`--standby on`).
        if (arguments.standby == "on") standby.look(now, alarms.settings.quiet, timeZone)
    }

    /** What the saver does not cover by itself: something is filmed, called, written, played or watched, or the hub has the screen. */
    private val isInUse: Boolean
        get() = isInterrupted || live.takers.isNotEmpty() || isTyping || watched != null || watch.isFull || watch.state.phase == WatchState.Phase.Live

    /** The screen saver comes back by itself while standby is on and the app is on screen. */
    fun followStandby(isShown: Boolean) {
        saver.mayStart = { !isInUse }
        saver.comesBack(isShown && standby.isOn && !isTimeFrozen)
        Awake.shared.set(Awake.Reason.Standby, standby.isOn && !isTimeFrozen)
    }

    /** Switches standby. The person is asked for the camera now: later nobody may be there to be asked. */
    suspend fun setStandby(on: Boolean) {
        if (on) alarms.askToFilm?.invoke()
        standby.setOn(on)
        if (on && alarms.askToFilm != null && StoryCamera.exists && Permissions.shared?.isAllowed(Permission.Camera) == false) standby.refused()
    }

    /** Something stands over whatever is shown and has the sound to itself: a node's call, or what the hub puts on the screen. */
    val isInterrupted: Boolean get() = calls.session != null || fleet.device.screen?.isUp == true

    /** An alarm was pressed: its call opens, or, where nothing films, the journal, ready to write at that node. */
    fun openAlarm(at: Long, kind: NodeKind) {
        if (alarms.asCalls) return calls.open(alarmAt = at, kind)
        if (at == 0L) return
        alarms.opened = alarms.node(at, kind)
        screen = Screen.Journal
    }

    /** Fills the alarms' queue for the moment the device clock shows. Also where the clock does not run, woken by the system. */
    suspend fun refillAlarms() {
        if (followsDeviceZone) timeZone = ZoneId.systemDefault()
        alarms.refill(now = if (isTimeFrozen) now else Instant.now, zone = timeZone)
    }

    // The moment shown

    /** The moment every screen shows: the cursor if there is one, else now. */
    val instant: Instant get() = cursor ?: now

    /** Whether the present is shown (no scrubbed cursor). */
    val isAtNow: Boolean by derivedStateOf { cursor == null }

    /** Whether the clock is defined at the moment shown. */
    val isInCatalogue: Boolean by derivedStateOf { instant in clock }

    /**
     * Moves the cursor; time travel clamps to the catalogue (ruling 7). Any move but the coasting wave's own frames stops that
     * coast, so a tap on NOW, a typed moment or a tumbler is not undone by the frame after it.
     */
    fun scrub(to: Instant) {
        stopGlide()
        cursor = clock.clamped(to)
    }

    /** Drops the cursor: every screen shows the present again. */
    fun returnToNow() {
        stopGlide()
        cursor = null
    }

    /** Moves the cursor without stopping a coast: the coast's own frames. */
    internal fun moveCursorWhileGliding(to: Instant) {
        cursor = clock.clamped(to)
    }

    /** Stops the wave coasting after a flick, if it is. */
    fun stopGlide() {
        coastTask?.cancel()
        coastTask = null
    }

    // Mode, focus, screen

    fun setMode(mode: DisplayMode) {
        if (mode == this.mode) return
        modeState.value = mode
        preferences.save(mode)
        // Earth mode shows seconds: wake the scheduler now, not after its current sleep, so they turn on time from the first one.
        if (ticker != null) {
            stop()
            start()
        }
    }

    fun toggleMode() = setMode(mode.toggled)

    /** Focuses the instrument on `level` (clamped to [focusRange]). The lens follows. */
    fun setFocus(level: Level) {
        val focused = focusable(level)
        lensState.value = focused
        if (focused == focus) return
        focusState.value = focused
        preferences.save(focused)
    }

    /** One step finer (+1) or coarser (−1): the arrow keys, the scroll wheel. */
    fun stepFocus(by: Int) = setFocus(stepped(focus, by))

    private fun stepped(level: Level, by: Int): Level = level.offset(by) ?: if (by > 0) Level.all.last() else Level.alpha

    /** The next view of the Earth at NOW's centre: whole, its left half mirrored, its right half mirrored. */
    fun showNextCentreEarth() {
        centreEarth = centreEarth.next
    }

    /** The other figure of the NUCLIDE screen: the flower, the Earth's path. */
    fun toggleNuclideFigure() {
        nuclideFigure = nuclideFigure.other
    }

    /** Opens the lens on `on` (any rung), or on the focus. */
    fun openLens(on: Level? = null) {
        lensState.value = on ?: focus
        screen = Screen.Lens
    }

    /**
     * Points the lens at a rung without leaving the current screen. The instrument's focus follows while the rung is one it
     * can show (the lens's limb: "the same control and the same state", DESIGN.md §8).
     */
    fun setLensLevel(level: Level) {
        lensState.value = level
        if (level.index in focusRange) setFocus(level)
    }

    /** Turns the ladder to a rung: the rung of interest changes, the instrument's focus does not (a long press on the ladder does that). */
    fun inspect(level: Level) {
        lensState.value = level
    }

    /**
     * Turns the SEQUENCE wheel by whole entries (the arrow keys, the scroll wheel, TalkBack). Before the screen has placed it
     * there is nothing to turn from.
     */
    fun stepSequence(by: Int) {
        sequenceEntry = sequenceEntry?.plus(by)
    }

    /** Picks the NUCLIDE screen's period a step finer (+1) or coarser (−1), stopping at ε and ι (the arrow keys, the scroll wheel, TalkBack). */
    fun stepNuclidePeriod(by: Int) {
        nuclidePeriod = (nuclidePeriod + by).coerceIn(0, NuclideReading.periodCount - 1)
    }

    /** Whether the rung of interest is one the instrument can focus on. */
    val canFocusOnRung: Boolean get() = lensLevel.index in focusRange

    /** Focuses the instrument on the rung of interest (the ladder's long press, Ctrl+Return). Does nothing for a rung finer than the instrument reads. */
    fun focusOnRung() {
        if (canFocusOnRung) setFocus(lensLevel)
    }

    /** Leaves the lens for the screen it was opened from (swipe down, Escape). */
    fun closeLens() {
        if (screen == Screen.Lens) screen = lensOrigin
    }

    /**
     * The screen a step back leads to; `null` on the tabs, which have nothing behind them. HUB, ALARMS, STANDBY and DEVICE are
     * things SETTINGS holds, the lens leaves to where it was opened from, the others of CLOCK's five to its page.
     */
    val screenBehind: Screen?
        get() = when (screen) {
            Screen.Hub, Screen.Alarms, Screen.Standby, Screen.Device -> Screen.Settings
            Screen.Lens -> lensOrigin
            Screen.Ladder, Screen.Wave, Screen.Sequence, Screen.Nuclide -> Screen.Clock
            Screen.Board -> Screen.Boards
            Screen.Instrument -> Screen.Board
            Screen.Now, Screen.Journal, Screen.Clock, Screen.Boards, Screen.Settings -> null
        }

    /** One step back (the swipe from the left edge, Escape, the system's Back). */
    fun goBack() {
        screen = screenBehind ?: return
    }

    /**
     * One step finer (+1) or coarser (−1) on whatever the screen in front scales by: the ladder's wheel, the lens's limb (all
     * 63 rungs), the sequence's wheel (its entries), the nuclide's periods, else the instrument's focus. The arrow keys.
     */
    fun step(by: Int) {
        when (screen) {
            Screen.Ladder -> inspect(stepped(lensLevel, by))
            Screen.Lens -> setLensLevel(stepped(lensLevel, by))
            Screen.Now, Screen.Wave -> stepFocus(by)
            Screen.Sequence -> stepSequence(by)
            Screen.Nuclide -> stepNuclidePeriod(by)
            Screen.Journal, Screen.Hub, Screen.Clock, Screen.Settings, Screen.Alarms, Screen.Standby, Screen.Device, Screen.Boards,
            Screen.Board, Screen.Instrument -> Unit
        }
    }

    /**
     * A tab's sigil was pressed. CLOCK opens the one of its five last shown (its pentagon the first time), and its pentagon
     * when one of the five is already on screen; every other tab opens its own page.
     */
    fun openTab(tab: Screen) {
        screen = if (tab != Screen.Clock) tab else if (screen.tab == Screen.Clock) Screen.Clock else lastOfPentagon ?: Screen.Clock
    }

    /** Opens a board's page, or puts it beside the list. */
    fun openBoard(id: String) {
        if (fleet.shownBoard != id) fleet.shownInstrument = null
        fleet.forgetAnswers()
        fleet.shownBoard = id
        screen = Screen.Board
    }

    /** Opens the page of an instrument of the board shown. */
    fun openInstrument(name: String) {
        fleet.forgetAnswers()
        fleet.shownInstrument = name
        screen = Screen.Instrument
    }

    /** Opens an entry in JOURNAL, whatever was shown or searched there. */
    fun openEntry(id: String) {
        watch.isFull = false
        journal.showing = JournalModel.Showing.All
        journal.search = ""
        journal.wanted = id
        screen = Screen.Journal
    }

    /** The instrument whose page is shown, where it is another device's: this one shows no picture of its own cameras (WATCH-1, D13). */
    val watchable: WatchTarget?
        get() {
            if (screen != Screen.Instrument) return null
            val board = fleet.board(fleet.shownBoard)?.takeIf { it.id != fleet.deviceID } ?: return null
            val instrument = board.instruments.find { it.name == fleet.shownInstrument } ?: return null
            return WatchTarget(board.id, instrument.name, instrument.capability)
        }

    /**
     * The level whose ring is moving on screen: the lens's own rung while the lens shows a live ring, else the focus. The
     * scheduler paces the redraws by it.
     */
    val movingLevel: Level get() = if (screen == Screen.Lens && lensLevel.index in focusRange) lensLevel else focus

    // The scheduler

    /** Starts advancing [now]. Does nothing when time is frozen. */
    fun start() {
        if (isTimeFrozen || ticker != null) return
        ticker = scope.launch { while (isActive) delay(tick()) }
    }

    /** Stops advancing [now] (the app left the foreground). */
    fun stop() {
        ticker?.cancel()
        ticker = null
    }

    /** Samples the device clock and returns how long to sleep until the next visible change. */
    private fun tick(): Duration {
        val sampled = Instant.now
        now = sampled
        if (followsDeviceZone) timeZone = ZoneId.systemDefault()
        // The queue's first alarm has rung: one more is queued at its far end.
        if (alarms.isDue(at = sampled)) scope.launch { alarms.refill(now = sampled, zone = timeZone) }
        val next = ClockSchedule.nextChange(
            clock, after = sampled, focus = movingLevel, nestDepth = InstrumentMetrics.standard(layout).nestDepth,
            earth = mode == DisplayMode.Earth, cursor = cursor)
        return ClockSchedule.delay(from = sampled, until = next)
    }

    companion object {
        /** The levels the instrument can focus on. */
        val focusRange: IntRange = 0..13

        /** `level` brought into [focusRange]. */
        fun focusable(level: Level): Level = Level.of(level.index.coerceIn(focusRange)) ?: Level.helion
    }
}
