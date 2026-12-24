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
 * @param ringsItself whether a node rings by itself when its time comes (not on a pinned launch).
 */
class CallModel(
    private val clock: Catalogue, private val alarms: AlarmModel, val log: CallLog, private val ringsItself: Boolean, private val world: World,
    private val scope: CoroutineScope,
) {
    /** What the model asks of the app round it. */
    class World(
        val now: () -> Instant,
        val zone: () -> ZoneId,
        val hands: CallHands,
        val makeCameras: () -> CallCameras,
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

    /** The app left the front: the system rings from here on. */
    fun rest() {
        alarms.isInFront = false
        wake?.cancel()
        wake = null
        session?.let(world.stays)
    }

    /**
     * Seconds until there is something to do: the next node's alarm is to be taken back, or it rings. Looked at again every
     * quarter of an hour: the device's clock may be set.
     */
    private fun untilNext(): Double {
        val now = world.now()
        val after = listOfNotNull(alarms.next?.rings, alarms.tried?.rings, if (session == null) ringing()?.ends else null)
            .map { it.microseconds(since = now) / 1_000_000.0 }
        return minOf(((after + after.map { it - AlarmModel.HANDOVER }).filter { it > 0 }.minOrNull() ?: 900.0) + 0.01, 900.0)
    }

    /** Rings what rings now and was not taken, and writes what was missed. */
    fun look() {
        if (!willRing) return
        sweepMissed()
        if (session != null) return
        val node = ringing() ?: return
        // Not missed: the person is filming at that very node.
        if (world.isBusy()) return log.mark(node, null)
        open(node, CallSession.Start.Ringing)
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
        begin(node, world.emoji(node), world.makeCameras()).open(start)
        scope.launch { alarms.takeOver() }
        return true
    }

    private fun begin(node: HelionNode, emoji: String, cameras: CallCameras): CallSession {
        val call = CallSession(node, emoji, cameras, clock, world.hands, scope)
        call.onTaken = { log.mark(node, it) }
        call.onOver = { over(node, it) }
        session = call
        return call
    }

    private fun over(node: HelionNode, outcome: CallOutcome?) {
        session = null
        unwritable += node.id
        world.stays(null)
        when (outcome) {
            CallOutcome.Missed -> {
                world.tellMissed(node)
                sweepMissed()
            }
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
        reschedule()
    }

    companion object {
        /** How many Helions back a missed call is still written. */
        const val SWEEP = 15

        /** A missed call's emoji, as in the old journal. */
        const val MISSED_SIGN = "🔴"
    }
}
