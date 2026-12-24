package org.fractonica.clock.alarms

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Preferences
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.instruments.Permission
import org.fractonica.instruments.Permissions
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import java.io.File
import java.time.ZoneId

/** Where a launch's alarms go: to the system, or nowhere. */
enum class AlarmSource {
    /** The system's alarms and notifications. */
    System,

    /** A queue in memory; nothing rings and nothing is asked. */
    Memory,

    /** The same, shown switched on (`--alarms on`), for a picture or a test. */
    ShownOn;

    companion object {
        /** A launch that pins anything, and a unit test, reach no system unless `--alarms system` asks for it. */
        fun of(arguments: LaunchArguments, isTest: Boolean): AlarmSource = when (arguments.alarms) {
            "system" -> System
            "on" -> ShownOn
            "off" -> Memory
            else -> if (arguments.pinsState || isTest) Memory else System
        }
    }
}

/**
 * The alarms at Helion nodes, as the app holds them: what the person set, what the system allows, and the queue that follows
 * from both (docs/design/tabs-alarms-stories.md, stage B).
 *
 * The queue is filled when the app opens, comes to the front and leaves it, whenever a setting changes, and each time one of it
 * has rung ([AlarmReceiver]): [NodeAlarms.BUDGET] alarms ahead, only what differs replaced. The last one queued says that the
 * app must be opened for the nodes to go on ringing.
 *
 * @param ringing the system's alarms, where a node rings as a call.
 * @param asCalls whether a node rings as a call that films (`CallModel`), and not as a notification alone: there is a camera to
 *   answer it with.
 * @param store where what is set is kept for the next launch; `null` keeps nothing (a pinned launch, a test).
 * @param shownOn a launch pinned with `--alarms on`: the alarms stand switched on, as at that moment, with nothing asked of any
 *   system.
 */
class AlarmModel(
    private val clock: Catalogue,
    private val centre: AlarmCentre,
    private val ringing: RingingAlarms = MemoryRingingAlarms(),
    val asCalls: Boolean = false,
    private val store: SharedPreferences? = null,
    shownOn: Pair<Instant, ZoneId>? = null,
) {
    var settings: AlarmSettings by mutableStateOf(store?.getString(KEY, null)?.let(AlarmSettings::parse) ?: AlarmSettings())
        private set
    var permission: AlarmPermission by mutableStateOf(AlarmPermission.NotAsked)
        private set

    /** How many wait in the queue. */
    var queued: Int by mutableStateOf(0)
        private set

    /** The next node that will ring; `null` while the alarms are off. */
    var next: HelionNode? by mutableStateOf(null)
        private set

    /** The next event that is told of and does not ring; `null` while none is. */
    var nextEvent: PeriodEvent? by mutableStateOf(null)
        private set

    /** A node whose alarm was pressed where nothing films: the journal opens at it and takes it. */
    var opened: HelionNode? by mutableStateOf(null)

    /** Whether calls may ring as the system's alarms. */
    var ringingPermission: RingingPermission by mutableStateOf(RingingPermission.Allowed)
        private set

    /** Whether a call may light the locked phone and fill its screen. */
    var fillsScreen: Boolean by mutableStateOf(true)
        private set

    /** The made-up node of the last `Ring once`, until it was taken or rang out. */
    var tried: HelionNode? by mutableStateOf(null)
        private set

    /** How long until the test rings, in the core's words; `null` when none was asked for. */
    var testLead: String? by mutableStateOf(null)
        private set

    /** Whether the app is in front: it then rings a call itself. */
    var isInFront: Boolean = false

    /** Asks for what a call films with, where the person was not asked yet. */
    var askToFilm: (suspend () -> kotlin.Unit)? = null

    /** Whether the queue is the system's own (not one kept in memory). */
    val reachesSystem: Boolean get() = centre is SystemAlarmCentre

    /**
     * Whether nodes ring: switched on, and the system allows it. A call needs the notifications too: without its own nothing
     * says who rings, and nobody could answer.
     */
    val rings: Boolean get() = settings.isOn && permission == AlarmPermission.Allowed

    /** Whether calls ring as the system's alarms, not as notifications. */
    val ringsAsAlarms: Boolean get() = asCalls && ringingPermission == RingingPermission.Allowed

    private var wanted: Pair<Instant, ZoneId>? = null
    private var isFilling = false

    init {
        if (shownOn != null) {
            settings = settings.copy(isOn = true)
            permission = AlarmPermission.Allowed
            val (now, zone) = shownOn
            val nodes = plan(now, zone)
            queued = nodes.size
            next = nodes.firstOrNull()
            nextEvent = events(now, zone).firstOrNull()
        }
    }

    /** The nodes the queue should hold now. */
    private fun plan(now: Instant, zone: ZoneId): List<HelionNode> = NodeAlarms.upcoming(clock, now, NodeAlarms.BUDGET, settings.quiet, zone)

    /** The events the queue should hold now, beside the nodes. */
    private fun events(now: Instant, zone: ZoneId): List<PeriodEvent> =
        if (rings && settings.tellsEvents) PeriodEvents.upcoming(clock, now, PeriodEvents.BUDGET, settings.quiet, zone) else emptyList()

    /** Switches the alarms on or off. The system is asked the first time they are switched on, never before. */
    suspend fun setOn(on: Boolean, now: Instant, zone: ZoneId) {
        set(settings.copy(isOn = on))
        if (on) {
            if (centre.permission() == AlarmPermission.NotAsked) centre.ask()
            if (asCalls) askToFilm?.invoke()
        }
        refill(now, zone)
    }

    /** Whether the events that do not ring are told of. */
    suspend fun setTellsEvents(tells: Boolean, now: Instant, zone: ZoneId) {
        set(settings.copy(tellsEvents = tells))
        refill(now, zone)
    }

    suspend fun setQuiet(quiet: QuietHours, now: Instant, zone: ZoneId) {
        set(settings.copy(quiet = quiet))
        refill(now, zone)
    }

    private fun set(settings: AlarmSettings) {
        this.settings = settings
        store?.edit { putString(KEY, settings.text) }
    }

    /**
     * Brings the queue to what the settings and the system allow now. Asked for again while it runs, it runs once more with the
     * later moment.
     */
    suspend fun refill(now: Instant, zone: ZoneId) {
        wanted = now to zone
        if (isFilling) return
        isFilling = true
        try {
            while (true) {
                val (at, place) = wanted ?: break
                wanted = null
                fill(at, place)
            }
        } finally {
            isFilling = false
        }
    }

    /** Whether the first of the queue has rung, or was told of, by `at`: time to fill it again. */
    fun isDue(at: Instant): Boolean = !isFilling && (next?.let { at >= it.rings } == true || nextEvent?.let { at >= it.instant } == true)

    private suspend fun fill(now: Instant, zone: ZoneId) {
        permission = centre.permission()
        if (asCalls) {
            ringingPermission = ringing.permission()
            fillsScreen = ringing.fillsScreen()
        }
        if (tried?.let { it.ends <= now } == true) tried = null
        val nodes = if (rings) plan(now, zone) else emptyList()
        queued = nodes.size
        next = nodes.firstOrNull()
        val events = events(now, zone)
        nextEvent = events.firstOrNull()
        val alarms = nodes.mapIndexed { index, node -> alarm(node, now, isLast = index == nodes.lastIndex, tone = if (asCalls) node.tone else null) }
        if (asCalls) {
            val test = tried?.takeIf { it.rings > now }?.let { alarm(it, now, tone = it.tone) }
            // What rings next while the app is in front it rings itself.
            ringing.set(if (ringsAsAlarms) (alarms + listOfNotNull(test)).filterNot { isInFront && it.delay < HANDOVER } else emptyList())
        }
        val notices = (if (ringsAsAlarms) emptyList() else alarms) + events.map {
            QueuedAlarm(it.id, it.title, it.subtitle, it.stamp, delay = seconds(now, it.instant), node = it.instant.microseconds, kind = "")
        }
        val marks = notices.associate { it.id to it.mark }
        val waiting = centre.waiting() - NodeAlarms.TEST_ID
        centre.remove(waiting.filter { (id, mark) -> marks[id] != mark }.keys)
        centre.add(notices.filter { waiting[it.id] != it.mark })
    }

    /** Rings once, a little later, to hear it: where a node rings as a call, as a call that can be answered. */
    suspend fun test(now: Instant, zone: ZoneId = ZoneId.systemDefault()) {
        if (centre.permission() == AlarmPermission.NotAsked) centre.ask()
        permission = centre.permission()
        if (permission != AlarmPermission.Allowed) return
        val at = attempt { clock.instant(byStepping = Unit.Flavon, by = NodeAlarms.TEST_FLAVONS, from = now) } ?: return
        val node = NodeAlarms.madeUp(clock, ringing = at) ?: return
        if (asCalls) tried = node
        if (ringsAsAlarms) refill(now, zone) else centre.add(listOf(alarm(node, now, tone = if (asCalls) node.tone else null)))
        testLead = NodeAlarms.lead(clock, now, NodeAlarms.TEST_FLAVONS)
    }

    /** The test was taken, or let ring out. */
    fun forgetTest() {
        tried = null
        testLead = null
    }

    /** A test rings that was asked for before the system ended the app: it is made up once more. */
    fun recallTest(rang: Instant) {
        if (tried == null) tried = NodeAlarms.madeUp(clock, ringing = rang)
    }

    /** The app rings a node itself, or it was taken: whatever the system rings ends. */
    suspend fun takeOver() = ringing.hush()

    /** The node an alarm's press brought back, read again by the core. */
    fun node(at: Long, kind: NodeKind): HelionNode? = NodeAlarms.node(clock, kind, Instant(at))

    companion object {
        private const val KEY = "alarms"

        /** In front, a call's alarm is taken back this long before it rings: the app rings it itself. Seconds. */
        const val HANDOVER = 20.0

        /** The line the last alarm of a queue ends with. */
        const val LAST_LINE = "The last one queued: open Fractonica to keep the nodes ringing."

        /**
         * The app's own.
         *
         * @param film the movie that stands in for the camera (`--story-film`): with it, or a camera, a node calls.
         * @param keeps whether what is set is kept for the next launch, and the person is asked for the cameras: not on a pinned
         *   one.
         * @param shownAt the moment and zone a queue that is only shown ([AlarmSource.ShownOn]) is filled for.
         */
        fun of(source: AlarmSource, clock: Catalogue, context: Context?, film: File?, keeps: Boolean, shownAt: Pair<Instant, ZoneId>): AlarmModel {
            val system = context?.takeIf { source == AlarmSource.System }
            val model = AlarmModel(
                clock,
                centre = system?.let(::SystemAlarmCentre) ?: MemoryAlarmCentre(),
                ringing = system?.let(::SystemRingingAlarms) ?: MemoryRingingAlarms(),
                asCalls = StoryFilming.isOffered(film),
                store = context?.takeIf { keeps }?.getSharedPreferences(Preferences.NAME, Context.MODE_PRIVATE),
                shownOn = shownAt.takeIf { source == AlarmSource.ShownOn },
            )
            // A call is answered without a question: what it films with is asked for with the alarms.
            if (system != null && keeps) model.askToFilm = {
                Permissions.shared?.run {
                    ask(Permission.Camera)
                    ask(Permission.Microphone)
                }
            }
            return model
        }

        /** The alarm of a node: its words, and how long until it rings. */
        fun alarm(node: HelionNode, now: Instant, isLast: Boolean = false, tone: RingTone? = null): QueuedAlarm = QueuedAlarm(
            node.id, title = if (node.isTest) "Fractonica" else node.title, node.subtitle,
            body = if (node.isTest) "" else if (isLast) "${node.stamp}\n$LAST_LINE" else node.stamp, delay = seconds(now, node.rings),
            node = if (node.isTest) 0 else node.instant.microseconds, kind = node.kind.rawValue, tone = tone, lasts = seconds(node.rings, node.ends),
        )

        /** The system counts in seconds: the same two moments on its scale. */
        private fun seconds(from: Instant, to: Instant): Double = to.microseconds(since = from) / 1_000_000.0
    }
}
