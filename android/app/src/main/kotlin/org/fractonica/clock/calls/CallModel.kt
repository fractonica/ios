package org.fractonica.clock.calls

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.alarms.AlarmModel
import org.fractonica.clock.alarms.AlarmPermission
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.NodePress
import org.fractonica.clock.alarms.RingTone
import org.fractonica.clock.standby.StandbyModel
import org.fractonica.clock.standby.StandbyShot
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import java.time.ZoneId
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import org.fractonica.kit.Unit as ClockUnit

/**
 * The calls of the nodes, as the app holds them: which one is on screen, what became of the last ones, and when the next rings
 * by itself.
 *
 * In front the app rings a call itself, on whatever screen it shows. Elsewhere the system rings it ([AlarmModel]), and what is
 * pressed there leads here. A call that nobody took is written as missed the next time the app is in front.
 *
 * In standby ([StandbyModel]) the app in front rings nothing: the chosen events are captured here as calls that nobody has to
 * answer.
 *
 * @param ringsItself whether a node rings by itself when its time comes (not on a pinned launch).
 */
class CallModel(
    private val clock: Catalogue, private val alarms: AlarmModel, private val standby: StandbyModel, val log: CallLog,
    private val ringsItself: Boolean, private val world: World, private val scope: CoroutineScope,
) {
    /** What the model asks of the app round it. */
    class World(
        val now: () -> Instant,
        val zone: () -> ZoneId,
        val hands: CallHands,
        /** The cameras to film with; `null`: those the person chose last. */
        val makeCameras: (StoryCameras?) -> CallCameras,
        /** The cameras are someone else's now (a story is filmed, a code is read): the call waits, and is not missed for it. */
        val isBusy: () -> Boolean,
        /** The nodes from a moment on that entries of any device already tell of, by the moment in their `capture`. */
        val captured: suspend (Instant) -> List<Instant>,
        /** The calls an earlier launch did not come to write. */
        val unwritten: () -> List<UnwrittenCall> = { emptyList() },
        /** The app leaves the front in the middle of this call, and must live on to end it; `null`: no longer. */
        val stays: (CallSession?) -> Unit = {},
        /** Whether this device writes the missed calls: one of a person's devices does (the phone). */
        val writesMissed: Boolean,
        /** A call is over and kept: the journal shows it. */
        val showJournal: () -> Unit,
        /** A capture in standby is over: the screen saver stands there again. */
        val showSaver: () -> Unit = {},
        /** A few seconds of a sound, to hear it. */
        val preview: (RingTone) -> Unit = {},
        /** The picture a node calls with. */
        val emoji: (HelionNode) -> String = { EmojiCatalog.random() },
        /** A call on screen rang out: said to whoever takes up the phone later. */
        val tellMissed: (HelionNode) -> Unit = {},
    )

    /** The call on screen; `null` when there is none. */
    var session: CallSession? by mutableStateOf(null)
        private set
    private var wake: Job? = null
    private var sweeping: Job? = null

    /** A press on an alarm that came while another call was on screen. */
    private var waiting: NodePress? = null

    /** Calls that were written, or tried, in this launch. */
    private val unwritable = HashSet<String>()

    /** Whether a node rings as a call here. */
    val isOffered: Boolean get() = alarms.asCalls

    /** Whether the app rings the next node itself, being in front. */
    val willRing: Boolean get() = isOffered && ringsItself && alarms.isInFront

    // In front, and not

    /** The app came to the front, or something changed that a call waits for. */
    fun activate() {
        if (!ringsItself) return
        world.stays(null)
        lookAhead()
        // Whether or not the alarms are still on.
        if (!isOffered) return writeUnwritten()
        alarms.isInFront = true
        scope.launch {
            // What the system allows is known from here on.
            alarms.refill(world.now(), world.zone())
            look()
            writeUnwritten()
            await()
        }
    }

    /** Writes what an earlier launch filmed and did not come to write, one after another; a node that rings goes first. */
    private fun writeUnwritten() {
        if (session != null) return
        val call = world.unwritten().firstOrNull { it.entry.node.id !in unwritable } ?: return
        // Tried once a launch: one that cannot be written does not come back at every look.
        unwritable += call.entry.node.id
        begin(call.entry.node, call.entry.emoji, NoCallCameras()).write(call)
    }

    /** Waits for what rings next, while the app is in front. */
    private fun await() {
        wake?.cancel()
        if (!alarms.isInFront) return
        wake = scope.launch {
            while (true) {
                delay(untilNext().seconds)
                look()
                alarms.refill(world.now(), world.zone())
                look()
            }
        }
    }

    /** What rings next has changed: the wait for it begins again. */
    fun reschedule() = await()

    /** Standby was switched, or its events were: what is due now, and the wait anew. */
    fun standbyChanged() {
        lookAhead()
        look()
        await()
    }

    private fun lookAhead() = standby.look(world.now(), alarms.settings.quiet, world.zone())

    /** The app left the front: the system rings from here on. */
    fun rest() {
        alarms.isInFront = false
        wake?.cancel()
        wake = null
        // No film can begin behind another app: the system rings that node after all.
        session?.letPass()
        session?.let(world.stays)
    }

    /**
     * Seconds until there is something to do: the next node's alarm is to be taken back, or it rings. Looked at again every
     * quarter of an hour: the device's clock may be set.
     */
    private fun untilNext(): Double {
        val now = world.now()
        fun seconds(instants: List<Instant?>) = instants.filterNotNull().map { it.microseconds(since = now) / 1_000_000.0 }
        val after = seconds(listOf(alarms.next?.rings, alarms.tried?.rings, if (session == null) ringing()?.ends else null))
        // A capture is begun late rather than not at all, where something was in its way.
        val shot = standby.next.let { seconds(listOf(it?.counts, it?.films, it?.node?.instant)) }
        return minOf(((after + after.map { it - AlarmModel.HANDOVER } + shot).filter { it > 0 }.minOrNull() ?: 900.0) + 0.01, 900.0)
    }

    /** Rings what rings now and was not taken, and writes what was missed. In standby it captures instead. */
    fun look() {
        if (!willRing) return
        sweepMissed()
        if (standby.isOn && alarms.tried?.isRinging(world.now()) != true) return stand()
        if (session != null) return
        val node = ringing() ?: return
        // Not missed: the person is filming at that very node.
        if (world.isBusy()) return log.mark(node, null)
        open(node, CallSession.Start.Ringing)
    }

    /**
     * Standby, in front: a node that would ring now passes in silence and is not missed, and the event whose countdown has begun
     * is captured.
     */
    private fun stand() {
        // But for one that rings on screen: the system rang it before the app came to the front.
        ringing()?.let { if (log[it] == null && session?.node?.id != it.id) log.mark(it, null) }
        lookAhead()
        val shot = standby.next?.takeIf { it.counts <= world.now() } ?: return
        if (session == null && !world.isBusy()) open(shot)
    }

    /** The node that rings now and that nobody took. */
    private fun ringing(): HelionNode? {
        val now = world.now()
        alarms.tried?.takeIf { it.isRinging(now) }?.let { return it }
        if (!alarms.rings) return null
        return NodeAlarms.ringing(clock, now, alarms.settings.quiet, world.zone())?.takeIf { log[it]?.outcome == null }
    }

    // A call

    fun preview(tone: RingTone) {
        if (ringsItself && session == null && !world.isBusy()) world.preview(tone)
    }

    /** Opens a call, unless one is on screen. */
    fun open(node: HelionNode, start: CallSession.Start): Boolean {
        if (session != null) return false
        if (node.isTest) alarms.forgetTest()
        // It rings before the system's own ringing ends: there is no gap between them.
        begin(node, world.emoji(node), world.makeCameras(null)).open(start)
        scope.launch { alarms.takeOver() }
        return true
    }

    /** Counts down to an event's film, and films it with the front camera. */
    fun open(shot: StandbyShot) {
        if (session != null) return
        begin(shot.node, world.emoji(shot.node), world.makeCameras(StoryCameras.Front)).open(CallSession.Start.Standby(shot))
    }

    private fun begin(node: HelionNode, emoji: String, cameras: CallCameras): CallSession {
        val call = CallSession(node, emoji, cameras, clock, world.hands, scope)
        call.onTaken = { outcome ->
            log.mark(node, outcome)
            // Left in the countdown the system still rings it; from here on it does not.
            if (outcome == CallOutcome.Standby && node.kind.rings) scope.launch { alarms.takeOver() }
        }
        call.onOver = { over(node, it) }
        session = call
        return call
    }

    private fun over(node: HelionNode, outcome: CallOutcome?) {
        val stood = session?.isStandby == true
        // Left in the countdown, it is neither done with nor silent: the system rings it, and an app that comes back in time counts on.
        if (stood && (outcome != null || alarms.isInFront)) {
            standby.finished(node, session?.trouble)
            // Let pass, a node is not missed.
            if (outcome == null && node.kind.rings) log.mark(node, null)
            lookAhead()
        }
        session = null
        unwritable += node.id
        world.stays(null)
        when (outcome) {
            CallOutcome.Missed -> {
                world.tellMissed(node)
                sweepMissed()
            }
            // Written at a later launch, it goes by without a word.
            CallOutcome.Standby -> if (stood) world.showSaver()
            null -> Unit
            else -> world.showJournal()
        }
        // Pressed on an alarm while the last call was being written.
        waiting?.let {
            waiting = null
            take(it)
        }
        look()
        writeUnwritten()
    }

    /** A notification, or a button on it, was pressed. */
    fun take(press: NodePress) {
        if (press.node == 0L && press.rang > 0) Instant.ofUnixMilliseconds(press.rang)?.let(alarms::recallTest)
        if (press.act == NodePress.Act.Open) return open(press.node, press.kind)
        val answers = press.act == NodePress.Act.Answer
        val node = node(press.node, press.kind)
        val session = session
        when {
            // It rang in the app already.
            session != null && (node == null || session.node.id == node.id) -> if (answers) session.answer() else session.decline()
            node == null -> Unit
            session != null -> waiting = press
            !node.isTest && log[node]?.outcome != null -> Unit
            // One that rang late films all the same.
            node.isRinging(world.now()) || (answers && world.now() >= node.rings && world.now() < node.closes) ->
                open(node, if (answers) CallSession.Start.Answered else CallSession.Start.Declined)
            else -> world.showJournal()
        }
    }

    /** A notification was pressed: its call while it rings, else the journal, where it stands as missed. */
    fun open(alarmAt: Long, kind: NodeKind) {
        if (session != null) return
        val node = node(alarmAt, kind)
        if (node != null && node.isRinging(world.now()) && (node.isTest || log[node]?.outcome == null)) {
            open(node, CallSession.Start.Ringing)
        } else {
            world.showJournal()
        }
    }

    private fun node(at: Long, kind: NodeKind): HelionNode? = if (at == 0L) alarms.tried else alarms.node(at, kind)

    // Missed calls

    /**
     * Writes an entry for every node that rang out and that nobody took, since the alarms are on and at most [SWEEP] Helions
     * back.
     */
    fun sweepMissed() {
        if (!alarms.rings) {
            // Switched off, or refused by the system: no node rings, and none is missed.
            if (!alarms.settings.isOn || alarms.permission == AlarmPermission.Refused) log.since = null
            return
        }
        val now = world.now()
        val since = log.since
        if (since == null) {
            log.since = now
            return
        }
        if (!world.writesMissed || sweeping?.isActive == true) return
        val far = attempt { clock.instant(byStepping = ClockUnit.Helion, by = -SWEEP, from = now) } ?: now
        val nodes = NodeAlarms.rungOut(clock, maxOf(since, far), now, alarms.settings.quiet, world.zone())
            .filter { log[it] == null && session?.node?.id != it.id }
        if (nodes.isEmpty()) return
        sweeping = scope.launch {
            val captured = world.captured(nodes[0].instant)
            for (node in nodes) {
                if (log[node] != null) continue
                // Another device, or the first app, took it.
                val isCaptured = captured.any { abs(it.microseconds(since = node.instant)) < 1_000_000 }
                if (!isCaptured && !world.hands.keep(CallEntry(node, CallOutcome.Missed, MISSED_SIGN))) continue
                log.mark(node, if (isCaptured) null else CallOutcome.Missed)
            }
        }
    }

    /** What was asked to ring changed (the quiet hours): what rang before is no longer known. */
    fun beginAnew() {
        log.since = if (alarms.settings.isOn) world.now() else null
        lookAhead()
        reschedule()
    }

    companion object {
        /** How many Helions back a missed call is still written. */
        const val SWEEP = 15

        /** A missed call's emoji, as in the old journal. */
        const val MISSED_SIGN = "🔴"
    }
}
