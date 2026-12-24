package org.fractonica.clock.watch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.fleet.FleetSource
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.instruments.Awake
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.link.attempt
import org.fractonica.link.client.HubError
import org.fractonica.link.client.HubJob
import org.fractonica.link.client.NamedCapture
import org.fractonica.link.client.StreamEvent
import org.fractonica.link.records.JSONValue
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.time.Duration.Companion.seconds

/** What comes of a stream, apart from everything else: only the picture and the trace are drawn anew for every block. */
class WatchFrame {
    /** The last picture. It stays when no other comes. Read it while drawing: it is another at every block. */
    var image: WatchedImage? by mutableStateOf(null)
        private set

    /** Width over height of the last picture, for the layout: it changes when the camera is turned, and hardly ever else. */
    var shape: Float? by mutableStateOf(null)
        private set

    /** Goes up with every block of sound: the trace has grown. */
    var heard by mutableIntStateOf(0)
        internal set

    /** How loud it was. */
    var trace = SoundTrace(seconds = 20.0)
        internal set

    internal fun show(image: WatchedImage?) {
        this.image = image
        shape = image?.let { it.width.toFloat() / it.height.coerceAtLeast(1) }
    }
}

/**
 * A board's camera or microphone, live, and what is taken of it (WATCH-1, docs/design/watch-w1.md).
 *
 * It follows the instrument's page: a camera's picture begins when the page opens, a microphone's sound when LISTEN is pressed, and
 * both end when the page or the app is left. What is taken is taken by the hub, so a film goes on without the page, and is remembered
 * here until it is over.
 *
 * - [hub]: `null` where there are no boards.
 * - `folder`: where what is being taken is remembered.
 * - [pictures]: what reads a camera's pictures, one for each time it is watched.
 * - [scope]: the main thread's; everything here is touched on it.
 * - [owner]: whose the app is at the hub.
 */
class WatchModel(
    private val hub: WatchHub?, private val sound: WatchedSound = NoSound, folder: File? = null, private val clock: Catalogue,
    private val scope: CoroutineScope, private val pictures: () -> PictureReader = ::BitmapReader, private val owner: () -> Owner?,
) {
    /** The hub's id and this app's at it. */
    data class Owner(val hub: String, val client: String)

    /** The one of the app: it stands on the boards the app shows. */
    constructor(fleet: FleetModel, journal: JournalModel, clock: Catalogue, scope: CoroutineScope) : this(
        hub = when (fleet.source) {
            FleetSource.Live -> PairedWatchHub(journal.engine::api)
            FleetSource.Demo -> WatchDemo()
            FleetSource.Off -> null
        },
        sound = if (fleet.source == FleetSource.Live) SoundOutput() else NoSound,
        folder = if (fleet.source == FleetSource.Live) FleetModel.folder(journal) else null,
        clock = clock, scope = scope, owner = { fleet.standing?.let { Owner(it.hub, it.client) } },
    )

    /** The instrument whose page is shown; `null` on every other page, and on this app's own. */
    var target: WatchTarget? by mutableStateOf(null)
        private set
    var state by mutableStateOf(WatchState())
        private set

    /** LISTEN was pressed. */
    var isListening by mutableStateOf(false)
        private set

    /** The picture fills the screen. */
    var isFull by mutableStateOf(false)
    val frame = WatchFrame()

    /** The named captures of the board shown. */
    var captures: List<NamedCapture> by mutableStateOf(emptyList())
        private set

    private val file = folder?.resolve("recordings.json")

    /** What the hub takes now, the last asked for at the end. */
    var takings: List<Taking> by mutableStateOf(
        file?.let { attempt { JSONValue.parse(it.readBytes()).array } }.orEmpty().mapNotNull(Taking::of))
        private set

    /** Those that wait for another to end. */
    var queued: Set<String> by mutableStateOf(emptySet())
        private set

    /** Those that were told to end. */
    var ending: Set<String> by mutableStateOf(emptySet())
        private set
    var outcomes: Map<WatchTarget, TakingOutcome> by mutableStateOf(emptyMap())
        private set

    /** What was asked for and not answered yet. */
    private var asked: Set<Asked> by mutableStateOf(emptySet())

    /** [what]: `photo`, `video`, `audio`; or a capture's name behind a slash. */
    private data class Asked(val target: WatchTarget, val what: String)

    /** How it stands, told on only when that changes. */
    private var inner = WatchState()
    private var line: WatchLine? = null

    /** Its start. A stop waits for it: come first, it would stop nothing. */
    private var opening: Job? = null
    private var decoder: PictureDecoder? = null
    private var reserve = SoundReserve()
    private var looking: Job? = null
    private val followers = HashMap<String, Job>()

    /** What a line of before still tells is not heard. */
    private var turn = 0
    private var isFront = false

    // What is shown

    /** Another page is shown, or none that has anything to watch. */
    fun show(target: WatchTarget?) {
        val next = target.takeIf { hub != null }
        val before = this.target
        if (next == before) return
        close()
        // What came of something was read on its page.
        if (before != null) outcomes -= before
        isListening = false
        isFull = false
        frame.show(null)
        if (next?.board != before?.board) captures = emptyList()
        this.target = next
        openIfWanted()
        askForCaptures()
    }

    /** The app is in front. */
    fun activate() {
        if (hub == null || isFront) return
        isFront = true
        belongs()
        openIfWanted()
        askForCaptures()
        takings.forEach(::follow)
    }

    /** The app left the screen: nothing is watched, and the hub goes on with what it takes. */
    fun rest() {
        if (!isFront) return
        isFront = false
        close()
        isListening = false
        followers.values.forEach { it.cancel() }
        followers.clear()
    }

    /** LISTEN, and again to end it. */
    fun listen(on: Boolean) {
        if (target?.medium != WatchTarget.Medium.Sound || on == isListening) return
        isListening = on
        if (on) openIfWanted() else close()
    }

    /** START: somebody stopped it, or the hub said no. */
    fun startAgain() {
        close()
        openIfWanted()
    }

    /** Something else has the sound: a node's call. The sound goes on coming, unheard. */
    var isHushed = false
        set(value) {
            if (field == value) return
            field = value
            play()
        }

    // The stream

    private fun openIfWanted() {
        val hub = hub ?: return
        val target = target ?: return
        val medium = target.medium ?: return
        if (!isFront || line != null || !(medium == WatchTarget.Medium.Picture || isListening)) return
        val turn = ++turn
        val reserve = SoundReserve()
        val trace = SoundTrace(seconds = StoryFilming.flavon(clock, from = Instant.now))
        this.reserve = reserve
        if (medium == WatchTarget.Medium.Sound) frame.trace = trace
        val decoder = if (medium == WatchTarget.Medium.Picture) PictureDecoder(pictures(), scope) { if (turn == this.turn) frame.show(it) } else null
        this.decoder = decoder
        inner = inner.opened()
        tell()
        val line = hub.line(to = target) { event ->
            when (event) {
                is StreamEvent.Picture -> decoder?.take(event.block)
                is StreamEvent.Sound -> {
                    reserve.put(event.block)
                    trace.put(event.block)
                }
                is StreamEvent.Started, is StreamEvent.Welcome -> trace.`break`()
                else -> {}
            }
            scope.launch { took(event, turn) }
        }
        this.line = line
        opening = scope.launch { line.start() }
        looking = scope.launch {
            while (true) {
                delay(500)
                inner = inner.looked(at = Instant.now)
                tell()
            }
        }
    }

    private fun close() {
        turn += 1
        looking?.cancel()
        looking = null
        decoder?.end()
        decoder = null
        val line = line
        val opening = opening
        if (line != null) scope.launch {
            opening?.join()
            line.stop()
        }
        this.line = null
        this.opening = null
        inner = inner.closed()
        tell()
        play()
    }

    private fun took(event: StreamEvent, turn: Int) {
        if (turn != this.turn) return
        inner = inner.took(event, at = Instant.now)
        if (event is StreamEvent.Sound) {
            frame.heard += 1
            play()
        }
        tell()
    }

    /**
     * Tells how it stands when that is another than was told. The moment of the last block goes with it, and is read only when no more
     * come.
     */
    private fun tell() {
        if (inner.phase != state.phase || inner.message != state.message || inner.stream != state.stream) state = inner
        Awake.shared.set(Awake.Reason.Watch, state.phase == WatchState.Phase.Live)
    }

    private fun play() {
        val plays = line != null && isListening && !isHushed && reserve.rate > 0
        if (plays) sound.play(reserve, reserve.rate) else sound.play(null, 0)
    }

    // Taking

    /** The named captures of an instrument, as its page's buttons. */
    fun captures(of: WatchTarget): List<NamedCapture> {
        if (of.board != target?.board) return emptyList()
        return captures.filter { capture ->
            // A reading is `instance.property`; the board's only camera or microphone goes without a name.
            capture.from?.let { return@filter it.substringBefore('.') == of.instrument }
            when (capture.take) {
                "photo", "timelapse", "video" -> of.medium == WatchTarget.Medium.Picture
                "audio" -> of.medium == WatchTarget.Medium.Sound
                else -> false
            }
        }
    }

    /** The film or the recording RECORD began there, or a capture that runs as one. */
    fun recording(of: WatchTarget): Taking? = takings.find { it.target == of && it.runs }

    /** PHOTO's picture was asked for and is not here yet. */
    fun isTaking(medium: String, of: WatchTarget): Boolean =
        Asked(of, medium) in asked || takings.any { it.target == of && it.medium == medium && it.capture == null }

    fun isRunning(capture: NamedCapture, of: WatchTarget): Boolean =
        Asked(of, "/${capture.name}") in asked || takings.any { it.target == of && it.capture == capture.name }

    /** PHOTO and RECORD: takes a photo, a film or a recording. */
    fun take(medium: String) {
        val target = target ?: return
        ask(target, medium, capture = null) { it.take(medium, of = target.board, from = target.instrument) }
    }

    /** Runs a named capture of the board. */
    fun run(capture: NamedCapture) {
        val target = target ?: return
        ask(target, capture.take, capture.name) { it.run(capture.name, of = target.board) }
    }

    private fun ask(target: WatchTarget, medium: String, capture: String?, request: suspend (WatchHub) -> HubJob) {
        val hub = hub ?: return
        val asked = Asked(target, capture?.let { "/$it" } ?: medium)
        if (asked in this.asked) return
        val owner = owner() ?: return
        this.asked += asked
        outcomes -= target
        val began = RecordTime.seconds(Instant.now)
        scope.launch {
            try {
                val job = request(hub)
                if (job.state.isOver) {
                    outcomes += target to TakingOutcome.read(job, of = medium)
                } else {
                    val taking = Taking(job.id, target, medium, capture, began, owner.hub, owner.client)
                    takings += taking
                    if (job.state == HubJob.State.Queued) queued += job.id
                    keep()
                    if (isFront) follow(taking)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                outcomes += target to TakingOutcome(Taking.word(medium), problem = words(error))
            } finally {
                this@WatchModel.asked -= asked
            }
        }
    }

    /** STOP: the film or the recording ends now, and is kept. */
    fun finish(taking: Taking) {
        val hub = hub ?: return
        if (taking.id in ending) return
        ending += taking.id
        outcomes -= taking.target
        scope.launch {
            try {
                hub.finish(taking.job)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (taking !in takings) return@launch
                if (isUnknown(error)) return@launch over(taking, lost(taking))
                // Not heard: it goes on, and STOP is offered again.
                ending -= taking.id
                outcomes += taking.target to TakingOutcome(Taking.word(taking.medium), problem = "It goes on. ${words(error)}")
            }
        }
    }

    /** Waits for the end of what is taken, while the app is in front. */
    private fun follow(taking: Taking) {
        val hub = hub ?: return
        if (taking.id in followers) return
        followers[taking.id] = scope.launch {
            var wait = 1
            while (true) {
                try {
                    // What waits for another is asked again soon: its beginning is told by nobody.
                    val job = hub.wait(taking.job, seconds = if (taking.id in queued) 2 else 25)
                    if (job.state.isOver) return@launch over(taking, TakingOutcome.read(job, of = taking.medium))
                    if (job.state == HubJob.State.Queued) queued += taking.id else queued -= taking.id
                    wait = 1
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    if (isUnknown(error)) return@launch over(taking, lost(taking))
                    delay(wait.seconds)
                    wait = minOf(10, wait * 2)
                }
            }
        }
    }

    private fun lost(taking: Taking) = TakingOutcome(Taking.word(taking.medium), problem = TakingOutcome.lost)

    private fun over(taking: Taking, outcome: TakingOutcome) {
        if (taking !in takings) return
        forget(taking)
        keep()
        outcomes += taking.target to outcome
    }

    private fun forget(taking: Taking) {
        followers.remove(taking.id)?.cancel()
        takings = takings.filter { it.id != taking.id }
        queued -= taking.id
        ending -= taking.id
    }

    /**
     * The hub does not know the job, or says it is none of this app's: it was restarted meanwhile, and what it took is gone.
     */
    private fun isUnknown(error: Exception): Boolean =
        error is HubError && (error.status == 403 || error.status == 404 || error.code.lowercase() == "not_found")

    private fun words(error: Exception): String = (error as? HubError)?.takeUnless { it.isUnreachable }?.description ?: "The hub does not answer."

    private fun askForCaptures() {
        val hub = hub ?: return
        val board = target?.board ?: return
        if (!isFront) return
        scope.launch {
            // A hub that does not let apps see them has none for this app.
            val found = attempt { hub.captures(of = board) } ?: return@launch
            if (target?.board == board) captures = found
        }
    }

    // Kept between starts

    /** Another hub, or this one paired anew, knows nothing of what was taken before. */
    fun belongs() {
        val owner = owner()
        val foreign = takings.filter { Owner(it.hub, it.client) != owner }
        if (foreign.isEmpty()) return
        foreign.forEach(::forget)
        keep()
    }

    private fun keep() {
        val file = file ?: return
        attempt {
            if (takings.isEmpty()) {
                file.delete()
            } else {
                file.parentFile?.mkdirs()
                val next = file.resolveSibling("${file.name}.new")
                next.writeBytes(JSONValue.Array(takings.map { it.json }).data)
                Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }
        }
    }
}
