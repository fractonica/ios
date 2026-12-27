package org.fractonica.clock.calls

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.RingTone
import org.fractonica.clock.journal.PhotoEncoder
import org.fractonica.clock.standby.StandbyShot
import org.fractonica.clock.standby.StandbyTrouble
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.link.records.BlobRef
import java.io.File
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds

/** What a call films with. The phone's is [PhoneCallCameras]; a test has its own. */
interface CallCameras {
    /** Where the pictures come together, for the live picture. */
    val stage: StoryStage

    /** What this device can show, once it runs. */
    val offers: List<StoryCameras>

    /**
     * Starts the cameras and the microphone, or answers that they run.
     *
     * @param asks whether the person may be asked for them now.
     */
    suspend fun start(asks: Boolean): CallPicture

    fun turn(to: StoryCameras)

    /**
     * Films until [stopFilming], for as many seconds as `lasts` says at the longest, told the moment of the first frame. Both are called on a thread of the cameras'.
     */
    suspend fun film(lasts: ((Instant) -> Double)?, began: (Instant) -> Unit): StoryStage.Film?

    fun stopFilming()

    /** What a camera sees now. */
    suspend fun photo(side: StorySide): CallPhoto?

    /** The cameras rest, and are free for others when this returns. */
    suspend fun stop()
}

/** How the cameras stand for a call. */
enum class CallPicture {
    None,
    Ready,

    /** The system does not let the app use them. */
    Refused,

    /** The person was not asked for them yet. */
    NotAsked,
}

/** A photo of a call, before it is kept: `front` or `back`. */
class CallPhoto(val side: StorySide, val photo: PhotoEncoder.Photo)

/** What a call leaves behind: the entry to be. */
data class CallEntry(val node: HelionNode, val outcome: CallOutcome, val emoji: String, val blobs: List<BlobRef> = emptyList())

/** What a call asks of the app round it. */
class CallHands(
    /** The moment it is, on the app's clock. */
    val now: () -> Instant,
    /** Rings with a sound; `null` ends the ringing. */
    val ring: (RingTone?) -> Unit = {},
    /** Clicks softly at each Blink of a countdown from now on; `null` ends it. */
    val count: (StandbyShot?) -> Unit = {},
    /**
     * Makes a story of what was filmed: the video and its still, as an entry lists them, with a sound at the node; `null` when it
     * could not be written. Told how far it is, 0 ... 1, on any thread.
     */
    val write: suspend (StoryStage.Film, HelionNode, (Double) -> Unit) -> List<BlobRef>?,
    /** The same film kept as it is, when no story could be made of it. */
    val keepFilm: suspend (StoryStage.Film) -> List<BlobRef>?,
    val keepPhotos: suspend (List<CallPhoto>) -> List<BlobRef>,
    /** Writes the entry; whether it was kept. */
    val keep: suspend (CallEntry) -> Boolean,
    /** Keeps the call on disk until its entry is written; answers where its film is then. */
    val shelve: suspend (UnwrittenCall) -> StoryStage.Film? = { it.film },
    val unshelve: (HelionNode) -> Unit = {},
)

/**
 * One call: a node that rings, and what comes of it, as the first Fractonica app did it (docs/design/calls.md).
 *
 * - **Answered**: nothing more is asked. The cameras run from the first ring, and film from the pick-up until it is hung up,
 *   for a Preon at the longest (the owner, 2026-12-26). Then the story is made and the entry written; until it is, the call can
 *   be let go ([discard]).
 * - **Muted**: the same with the screen dark; nobody looks at it, so its film ends by itself a Flavon after the node.
 * - **Declined**: a photo from each camera.
 * - **Rung out**: an entry that says it was missed.
 *
 * In standby (docs/design/standby.md) nothing rings and nobody answers: the Blinks to the film are counted, the front camera films
 * from a Flavon before the event to a Flavon after it, and the entry is written.
 *
 * @param emoji the caller's picture, and then the entry's.
 * @param scope the main thread's: what the call does goes on in it.
 * @param settle from the pick-up to the filming.
 */
class CallSession(
    val node: HelionNode, val emoji: String, val cameras: CallCameras, private val clock: Catalogue, private val hands: CallHands,
    private val scope: CoroutineScope, private val settle: Duration = 1.seconds,
) {
    /** How the call comes to the app: still ringing, or taken on the alarm. */
    sealed interface Start {
        data object Ringing : Start
        data object Answered : Start
        data object Declined : Start

        /** Nobody is asked: it counts down and films by itself. */
        data class Standby(val shot: StandbyShot) : Start
    }

    sealed interface Phase {
        data object Ringing : Phase

        /** Standby: the Blinks to the film are counted. */
        data object Counting : Phase
        data object Filming : Phase
        data object Writing : Phase

        /** The entry is being kept, or is. */
        data class Ended(val outcome: CallOutcome) : Phase

        /** It could not be kept: said on the screen, and tried again there. */
        data object Failed : Phase
    }

    val id: UUID = UUID.randomUUID()
    var phase: Phase by mutableStateOf(Phase.Ringing)
        private set

    /** Picked up by Mute: the screen stays dark. */
    var isMuted by mutableStateOf(false)
        private set

    /** The capture this is, in standby. */
    var shot: StandbyShot? by mutableStateOf(null)
        private set
    val isStandby: Boolean get() = shot != null

    /** Why nothing came of it, in standby. */
    var trouble: StandbyTrouble? = null
        private set
    var picture by mutableStateOf(CallPicture.None)
        private set

    /** Whether the cameras were asked for and have answered. */
    var isPictureKnown by mutableStateOf(false)
        private set

    /** The filming runs. */
    var isFilming by mutableStateOf(false)
        private set

    /** When it began, on the app's clock. */
    var began: Instant? by mutableStateOf(null)
        private set

    /** How far the story's writing is, 0 ... 1. */
    var written by mutableDoubleStateOf(0.0)
        private set

    /** Photos taken while it films. */
    var photos: List<CallPhoto> by mutableStateOf(emptyList())
        private set

    /** Told how it went as soon as it was taken, and when it is over (`null`: it could not be kept, and was let go). */
    var onTaken: (CallOutcome) -> Unit = {}
    var onOver: (CallOutcome?) -> Unit = {}

    private var ringsOut: Job? = null
    private var work: Job? = null
    private val hungUp = CompletableDeferred<Unit>()

    /** What waits to be kept, for another try. */
    private var film: StoryStage.Film? = null

    /** The film a story was made of, until the entry is kept. */
    private var footage: File? = null
    private var entry: CallEntry? = null

    /** The entry is being written: it is too late to let the call go. */
    private var isKeeping = false

    /** What it does next, when what it does now is done. */
    private fun next(body: suspend () -> Unit) {
        val before = work
        work = scope.launch {
            before?.join()
            body()
        }
    }

    // Ringing

    fun open(start: Start) {
        // An alarm that rang late is still answered.
        val now = hands.now()
        if (now >= node.ends && !(start == Start.Answered && now < node.closes)) return ringOut()
        when (start) {
            Start.Ringing -> {
                hands.ring(node.tone)
                ringsOut = scope.launch {
                    while (true) {
                        val left = node.ends.microseconds(since = hands.now())
                        if (left <= 0) break
                        delay(left.microseconds)
                    }
                    ringOut()
                }
                next {
                    // The person is asked for the cameras when they pick up, not while it rings.
                    val picture = cameras.start(asks = false)
                    if (picture != CallPicture.NotAsked) {
                        this.picture = picture
                        isPictureKnown = true
                    }
                }
            }
            Start.Answered -> answer()
            Start.Declined -> decline()
            is Start.Standby -> count(start.shot)
        }
    }

    fun answer() = pickUp(muted = false)

    /** Films as an answered call does, with the screen dark. */
    fun mute() = pickUp(muted = true)

    private fun endRinging() {
        ringsOut?.cancel()
        hands.ring(null)
    }

    private fun pickUp(muted: Boolean) {
        if (phase != Phase.Ringing) return
        endRinging()
        isMuted = muted
        phase = Phase.Filming
        onTaken(if (muted) CallOutcome.Muted else CallOutcome.Answered)
        next { run(muted) }
    }

    private suspend fun run(muted: Boolean) {
        // The second after the pick-up passes while the cameras are asked for.
        val settled = scope.launch { withTimeoutOrNull(settle) { hungUp.await() } }
        picture = cameras.start(asks = true)
        isPictureKnown = true
        if (picture == CallPicture.Ready) {
            settled.join()
            if (!hungUp.isCompleted) {
                // The first frame's moment is the device's; the call's own clock may be pinned.
                val shift = hands.now().microseconds(since = Instant.now)
                film = cameras.film(
                    lasts = { start -> start.advanced(shift).let { if (muted) mutedLength(it) else StoryFilming.longest(clock, from = it) } },
                    began = { start -> scope.launch { filmingBegan(start.advanced(shift)) } },
                )
            }
        } else {
            // Nothing to film with: the call goes on until it is hung up.
            hungUp.await()
        }
        isFilming = false
        entry = CallEntry(node, if (muted) CallOutcome.Muted else CallOutcome.Answered, emoji)
        cameras.stop()
        finish()
    }

    private fun filmingBegan(at: Instant) {
        if (phase != Phase.Filming) return
        isFilming = true
        began = at
        // Hung up before the first frame came.
        if (hungUp.isCompleted) cameras.stopFilming()
    }

    /** How many seconds a muted call's film lasts that begins at a moment: until a Flavon after the node, or after its own beginning. */
    fun mutedLength(start: Instant): Double {
        val from = maxOf(start, node.instant)
        return from.microseconds(since = start) / 1_000_000.0 + StoryFilming.flavon(clock, from)
    }

    /**
     * How far the film is towards having its node in the very middle: 1 once as much is filmed after the node as before it. The
     * film runs on until it is hung up. `null` where no node is in it.
     */
    fun balance(at: Instant): Double? {
        val half = node.instant.microseconds(since = began?.takeIf { it < node.instant } ?: return null)
        return ((at.microseconds - node.instant.microseconds + half) / (2.0 * half)).coerceIn(0.0, 1.0)
    }

    /** The button that ends the call; leaving the screen is the same. */
    fun hangUp() {
        if (phase != Phase.Filming || !hungUp.complete(Unit)) return
        cameras.stopFilming()
    }

    // Standby

    /** Counts the Blinks to the film and films by itself (D3 to D5). Come too late for the whole of it, it begins where it stands (D13). */
    private fun count(shot: StandbyShot) {
        this.shot = shot
        phase = Phase.Counting
        hands.count(shot)
        next { stand(shot) }
    }

    private suspend fun stand(shot: StandbyShot) {
        // Nobody is there to be asked: that was done when it was switched on.
        picture = cameras.start(asks = false)
        isPictureKnown = true
        if (picture != CallPicture.Ready) {
            trouble = if (picture == CallPicture.None) StandbyTrouble.NoCamera else StandbyTrouble.Refused
            return pass()
        }
        // The cameras changed the app's sound: it clicks on in the new one.
        if (!hungUp.isCompleted) hands.count(shot)
        while (!hungUp.isCompleted) {
            val left = shot.films.microseconds(since = hands.now())
            if (left <= 0) break
            withTimeoutOrNull(left.microseconds) { hungUp.await() }
        }
        if (hungUp.isCompleted || shot.ends.microseconds(since = hands.now()) <= 1_000_000) return pass()
        hands.count(null)
        phase = Phase.Filming
        onTaken(CallOutcome.Standby)
        val shift = hands.now().microseconds(since = Instant.now)
        film = cameras.film(
            lasts = { start -> (shot.ends.microseconds(since = start.advanced(shift)) / 1_000_000.0).coerceAtLeast(1.0) },
            began = { start -> scope.launch { filmingBegan(start.advanced(shift)) } },
        )
        isFilming = false
        cameras.stop()
        if (film == null) {
            trouble = StandbyTrouble.NoCamera
            onOver(null)
            return
        }
        entry = CallEntry(node, CallOutcome.Standby, emoji)
        finish()
    }

    /** This one is not filmed: pressed in the countdown, or the app was left in it. */
    fun letPass() {
        if (phase != Phase.Counting || !hungUp.complete(Unit)) return
        hands.count(null)
    }

    private suspend fun pass() {
        hands.count(null)
        cameras.stop()
        onOver(null)
    }

    // While it films

    fun turn(to: StoryCameras) = cameras.turn(to)

    /** A photo of what one camera sees, kept beside the story. */
    suspend fun takePhoto(side: StorySide) {
        if (phase != Phase.Filming || !isFilming) return
        photos = photos + (cameras.photo(side) ?: return)
    }

    // Declined, missed

    fun decline() {
        if (phase != Phase.Ringing) return
        endRinging()
        phase = Phase.Ended(CallOutcome.Declined)
        onTaken(CallOutcome.Declined)
        next {
            if (cameras.start(asks = false) == CallPicture.Ready) photos = listOf(StorySide.Front, StorySide.Back).mapNotNull { cameras.photo(it) }
            cameras.stop()
            entry = CallEntry(node, CallOutcome.Declined, emoji)
            finish()
        }
    }

    private fun ringOut() {
        if (phase != Phase.Ringing) return
        endRinging()
        phase = Phase.Ended(CallOutcome.Missed)
        next {
            cameras.stop()
            onOver(CallOutcome.Missed)
        }
    }

    // Keeping it

    /** Writes a call an earlier launch did not come to write. */
    fun write(call: UnwrittenCall) {
        if (phase != Phase.Ringing) return
        phase = Phase.Writing
        entry = call.entry
        film = call.film
        photos = call.photos
        next { finish() }
    }

    private suspend fun finish() {
        var entry = entry ?: return
        // On another try the story may be made already: what lies there then still tells the whole call.
        if (entry.blobs.isEmpty()) film = hands.shelve(UnwrittenCall(entry, film, photos))
        film?.let { film ->
            phase = Phase.Writing
            val tell: (Double) -> Unit = { part -> scope.launch { written = part } }
            // It may have failed for want of what another app had: once more, whole.
            val made = hands.write(film, node, tell) ?: hands.write(film, node, tell) ?: hands.keepFilm(film)
            if (made == null) return fail()
            entry = entry.copy(blobs = made)
            this.film = null
            footage = film.url
        }
        if (photos.isNotEmpty()) {
            entry = entry.copy(blobs = entry.blobs + hands.keepPhotos(photos))
            photos = emptyList()
        }
        this.entry = entry
        currentCoroutineContext().ensureActive()
        isKeeping = true
        val isKept = try {
            hands.keep(entry)
        } finally {
            isKeeping = false
        }
        if (!isKept) return fail()
        this.entry = null
        forget()
        phase = Phase.Ended(entry.outcome)
        onOver(entry.outcome)
    }

    /**
     * It could not be kept. The page says so and waits for the person; in standby nobody is there: it stays on the shelf, and is
     * written at the next launch.
     */
    private fun fail() {
        phase = Phase.Failed
        if (!isStandby) return
        trouble = StandbyTrouble.NotKept
        onOver(null)
    }

    /**
     * Lets go of the call while its story is written: the film, the photos and the entry to be. It does not wait for the writing
     * to end.
     */
    fun discard() {
        val outcome = entry?.outcome
        if (phase != Phase.Writing || isKeeping || outcome == null) return
        work?.cancel()
        forget()
        film = null
        entry = null
        photos = emptyList()
        phase = Phase.Ended(outcome)
        // It may have been on its way to the disk just then.
        next { hands.unshelve(node) }
        onOver(null)
    }

    /** Keeps it after all, from its failed page. */
    fun again() {
        if (phase != Phase.Failed) return
        phase = Phase.Writing
        next { finish() }
    }

    /** Leaves its failed page without an entry. */
    fun giveUp() {
        if (phase != Phase.Failed) return
        forget()
        film = null
        entry = null
        onOver(null)
    }

    /** The clean footage is not kept, nor what lay on disk of the call. */
    private fun forget() {
        film?.url?.delete()
        footage?.delete()
        footage = null
        hands.unshelve(node)
    }
}
