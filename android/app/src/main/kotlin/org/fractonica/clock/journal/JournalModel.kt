package org.fractonica.clock.journal

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.calls.CallEntry
import org.fractonica.clock.calls.CallOutcome
import org.fractonica.clock.calls.CallPhoto
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.readings.JournalReading
import org.fractonica.clock.stories.NodeChime
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.clock.stories.StoryWriter
import org.fractonica.instruments.NsdSource
import org.fractonica.instruments.PairingDraft
import org.fractonica.instruments.ThisDevice
import org.fractonica.instruments.Vaults
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.link.attempt
import org.fractonica.link.client.FileVault
import org.fractonica.link.client.HubBrowser
import org.fractonica.link.client.MemoryVault
import org.fractonica.link.client.NearbyHub
import org.fractonica.link.client.PairingLink
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.client.TokenVault
import org.fractonica.link.records.BlobFiles
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.FeedEntry
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.RecordQuery
import org.fractonica.link.records.SQLiteRecordStore
import org.fractonica.link.records.StoredRecord
import org.fractonica.link.records.jsonObjectOf
import java.io.File
import java.time.ZoneId
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Which journal the app shows (`--journal`, `--journal-home`). */
sealed interface JournalSource {
    /** The device's own, in the app's folder or, where it is given, in `home`. */
    data class Live(val home: File?) : JournalSource

    /** A made-up one, kept in memory, round the moment shown. */
    data object Demo : JournalSource

    /** None: an empty one, kept in memory. */
    data object Empty : JournalSource

    companion object {
        /**
         * A launch that pins anything shows the made-up journal unless told otherwise, and a unit test's app shows none, so a test
         * or a snapshot never reads or writes the person's.
         */
        fun of(arguments: LaunchArguments, isTest: Boolean): JournalSource {
            if (arguments.journalHome != null && arguments.journal !in setOf("demo", "empty")) return Live(File(arguments.journalHome))
            return when (arguments.journal) {
                "live" -> Live(null)
                "demo" -> Demo
                "empty" -> Empty
                else -> if (arguments.pinsState) Demo else if (isTest) Empty else Live(null)
            }
        }
    }
}

/** A record's time is Unix seconds, the app's an [Instant]: one into the other. A change of representation, not Fractonica arithmetic. */
object RecordTime {
    fun seconds(instant: Instant): Double = instant.microseconds / 1_000_000.0
    fun instant(seconds: Double): Instant = Instant((seconds * 1_000_000).roundToLong())
}

/** What the composer holds while an entry is written. */
data class EntryDraft(
    /** The entry being corrected; `null` for a new one. */
    val id: String? = null,
    val emoji: String = "",
    val title: String = "",
    val text: String = "",
    val blobs: List<BlobRef> = emptyList(),
    /** The node of a Helion the entry is written at, when an alarm led to it. */
    val capture: HelionNode? = null,
    /**
     * The moment a new entry bears when it is not the moment it is saved at: a story's is the moment its filming began. An entry
     * written at a node bears the node, as in the old journal.
     */
    val time: Instant? = null,
) {
    /** Nothing to keep: no emoji, no title, no text and no photo. */
    val isEmpty: Boolean get() = blobs.isEmpty() && JournalEntry(emoji, title, text).isEmpty
}

/**
 * The journal: the records of kind `journal.entry` in this device's store, and the link that keeps the store and a hub the same
 * (`:link`).
 *
 * It shows what is in the store and never waits for a hub: an entry is written here first and sent when a hub can be reached.
 * Every Fractonica word on screen is made by the temporal core from an entry's time ([JournalReading]); this model holds records
 * and no reading.
 *
 * Used from the main thread only.
 *
 * @param context the application; `null` in a test without Android.
 * @param scope the main thread's: what is asked for here goes on when the screen that asked is left.
 */
class JournalModel(val source: JournalSource, private val now: Instant, private val context: Context?, private val scope: CoroutineScope) {
    private var shown by mutableStateOf(emptyList<StoredRecord>())

    /** The entries that match [search], newest first. */
    val entries: List<StoredRecord> get() = shown

    /** How many entries there are of those asked for ([showing]), whatever is searched for. */
    var count by mutableIntStateOf(0)
        private set
    private var chosen by mutableStateOf(Showing.All)

    /** Whose entries are shown. */
    var showing: Showing
        get() = chosen
        set(value) {
            if (value == chosen) return
            chosen = value
            refresh()
        }

    /** Whether any board has sent an entry. */
    var hasSent by mutableStateOf(false)
        private set

    /** Only then is there a choice, and as long as one is made. */
    val offersChoice: Boolean get() = hasSent || showing != Showing.All

    /** The timeline is the hub's Feed: what people wrote and what boards sent. */
    enum class Showing {
        All, Journal, Boards;

        val word: String get() = name

        /** The kinds of record, as the store and the hub's Feed name them. */
        val kinds: List<String>
            get() = when (this) {
                All -> Journal.kinds + Boards.kinds
                Journal -> listOf("journal.*")
                Boards -> listOf(FeedEntry.kinds)
            }
    }

    private var sought by mutableStateOf("")

    /** Words every shown entry must hold; empty shows all. */
    var search: String
        get() = sought
        set(value) {
            if (value == sought) return
            sought = value
            refresh()
        }

    /** An entry that another screen leads to: JOURNAL opens it. */
    var wanted: String? by mutableStateOf(null)

    /** The keyboard asked for a new entry (Ctrl+N): JOURNAL opens the composer. */
    var isAsked by mutableStateOf(false)

    /** The composer or the story camera stands over the screens: no key may take the screen from under them. */
    var isComposing by mutableStateOf(false)

    /** The link to the hub, as the engine last said it. */
    var status by mutableStateOf(SyncEngine.Status())
        private set

    /** Why the store could not be opened or written, if it could not. */
    var problem: String? by mutableStateOf(null)
        private set

    /** Hubs in sight on the local network, while the hub's form looks for them. */
    var nearby by mutableStateOf(emptyList<NearbyHub>())
        private set
    var pairing by mutableStateOf(PairingDraft())
    private val store: SQLiteRecordStore
    val files: BlobFiles

    /** The link to the hub. The fleet goes over the same pairing (`FleetModel`). */
    val engine: SyncEngine
    val vault: TokenVault

    /** A hub took a pairing code. It may be the hub from before, for which nothing in [status] changes, with other rights. */
    var onPaired: (() -> Unit)? = null

    /** The folder a live journal is kept in; `null` for one in memory. */
    val home: File?
    private var watcher: Job? = null
    private var looking: Job? = null
    private var refreshes = 0
    private val browser by lazy { context?.let { HubBrowser(NsdSource(it)) } }

    private class Timeline(val entries: List<StoredRecord>, val mode: DisplayMode, val zone: ZoneId, val reading: JournalReading)

    private var timeline: Timeline? = null
    private val images = object : LruCache<String, Bitmap>(max(Runtime.getRuntime().maxMemory() / 6 / 1024, 16_384L).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    /** Whether this is the device's own journal (it then talks to a hub). */
    val isLive: Boolean get() = source is JournalSource.Live

    init {
        var opened: SQLiteRecordStore? = null
        if (source is JournalSource.Live) {
            // Out of any backup's reach: a store that came back from one would not be the one its hub knows.
            val folder = source.home ?: (context?.noBackupFilesDir ?: scratch).resolve(FOLDER)
            home = folder
            try {
                opened = SQLiteRecordStore(folder.resolve("records.sqlite"))
            } catch (error: Exception) {
                problem = "The journal could not be opened: ${error.said}"
            }
            files = BlobFiles(root = folder.resolve("blobs"), cache = source.home?.resolve("cache") ?: (context?.cacheDir ?: scratch).resolve(FOLDER))
            // A folder of the caller's own keeps its token with it, never in the person's vault.
            vault = if (source.home == null && context != null) Vaults.standard(context) else FileVault(folder.resolve("link.json"))
        } else {
            home = null
            val folder = scratch.resolve("fractonica-journal-${UUID.randomUUID()}")
            files = BlobFiles(root = folder.resolve("blobs"), cache = folder.resolve("cache"))
            vault = MemoryVault()
        }
        // A store in memory asks nothing of the system.
        store = opened ?: SQLiteRecordStore()
        engine = SyncEngine(store, files, vault)
        status = SyncEngine.Status(vault = vault.place)
        if (source == JournalSource.Demo) {
            // Shown at once, before the store has them: a still picture is drawn without waiting.
            shown = JournalDemo.records(around = now).map { StoredRecord(it) }
                .sortedWith(compareByDescending(StoredRecord::time).thenByDescending(StoredRecord::id))
            count = shown.size
            hasSent = shown.any { FeedEntry.of(it.record) != null }
        }
    }

    // Running

    /** Starts showing the store and, for the live journal, keeping it and the hub the same. Called when the app comes to the front. */
    fun activate() {
        if (watcher == null) watcher = scope.launch {
            launch {
                if (source == JournalSource.Demo) JournalDemo.records(around = now).forEach { attempt { store.write(it) } }
                val updates = store.updates()
                load()
                updates.collect { load() }
            }
            launch {
                engine.load()
                engine.statusUpdates().collect { status = it }
            }
        }
        if (isLive) scope.launch { engine.start() }
    }

    /** Lets the link rest while the app is not in front. A pass that is running goes on to its end. */
    fun rest() {
        scope.launch { engine.stop() }
        stopLooking()
    }

    private fun refresh() {
        scope.launch { load() }
    }

    private suspend fun load() {
        refreshes += 1
        val turn = refreshes
        val found = attempt { store.records(RecordQuery(showing.kinds, search)) }
        val all = attempt { store.count(RecordQuery(showing.kinds)) }
        val sent = attempt { store.count(RecordQuery(Showing.Boards.kinds)) }
        // A later search has been asked since.
        if (turn != refreshes) return
        if (found != null && found != shown) shown = found
        if (all != null) count = all
        if (sent != null) hasSent = sent > 0
    }

    /** The entry with that id, if it is among those shown. */
    fun entry(id: String?): StoredRecord? = if (id == null) null else entries.firstOrNull { it.id == id }

    /** The timeline of the entries shown. A long journal is read once for each change of it, not for every frame of a swipe over it. */
    fun reading(clock: Catalogue, mode: DisplayMode, zone: ZoneId): JournalReading {
        val entries = entries
        timeline?.let { if (it.entries === entries && it.mode == mode && it.zone == zone) return it.reading }
        return JournalReading.read(entries, clock, mode, zone).also { timeline = Timeline(entries, mode, zone, it) }
    }

    // Writing

    /**
     * Keeps a new entry, made at `at`, or the corrected one. An entry keeps the time it was first written at; correcting it changes
     * its version.
     */
    suspend fun save(draft: EntryDraft, at: Instant, zone: ZoneId): Boolean = kept {
        val seconds = RecordTime.seconds(at)
        val entry = JournalEntry(trimmed(draft.emoji), trimmed(draft.title), draft.text.trim())
        val old = draft.id?.let { store.record(it) }?.record
        if (old != null) {
            // What this app does not know of stays.
            val data = entry.copy(transcript = JournalEntry(old.data).transcript).write(into = old.data)
            store.write(old.copy(data = data, blobs = draft.blobs, updated = old.nextUpdated(at = seconds)))
        } else {
            val bears = (draft.capture?.instant ?: draft.time)?.let(RecordTime::seconds) ?: seconds
            val record = entry.record(time = bears, zone = zone.id, blobs = draft.blobs, now = seconds)
            val node = draft.capture
            store.write(if (node == null) record else record.copy(data = record.data.with("capture", JSONValue.Object(capture(node)))))
            // What was just written is seen.
            if (showing == Showing.Boards) showing = Showing.All
        }
    }

    /**
     * Writes the entry of a call: at its node, with its emoji and how it went for a title, or the one given. A call rung to try it is no
     * node's: its entry has no `capture`.
     */
    suspend fun keep(call: CallEntry, at: Instant, zone: ZoneId, title: String? = null): Boolean = kept {
        val record = JournalEntry(call.emoji, title ?: call.outcome.title)
            .record(time = RecordTime.seconds(call.node.instant), zone = zone.id, blobs = call.blobs, now = RecordTime.seconds(at))
        val data = if (call.node.isTest) record.data else record.data.with("capture", JSONValue.Object(capture(call.node, call.outcome)))
        store.write(record.copy(data = data))
    }

    private suspend fun kept(write: suspend () -> Unit): Boolean = said("The entry could not be kept") { write() } != null

    /** What `body` answers; where it fails, [problem] says so and it is `null`. */
    private suspend fun <T : Any> said(what: String, body: suspend () -> T): T? = try {
        body().also { problem = null }
    } catch (error: Exception) {
        currentCoroutineContext().ensureActive()
        problem = "$what: ${error.said}"
        null
    }

    /** The nodes that entries tell of, deleted ones too, from `since` on: written here, or by another device and already fetched. */
    suspend fun captured(since: Instant): List<Instant> =
        attempt { store.records(RecordQuery(JournalEntry.kind, includeDeleted = true)) }.orEmpty().filter { it.time >= RecordTime.seconds(since) }
            .mapNotNull { it.data["capture"]?.get("at")?.number }.map(RecordTime::instant)

    /** Returns when the link has nothing to fetch, or cannot, or after so many seconds at the latest. */
    suspend fun settled(within: Double) {
        if (!isLive) return
        withTimeoutOrNull((within * 1000).toLong()) {
            engine.statusUpdates().first { it.state != SyncEngine.State.Syncing && (it.state != SyncEngine.State.Unpaired || it.link == null) }
        }
    }

    /** Keeps the photos of a call, as `front` and `back`. */
    suspend fun keep(photos: List<CallPhoto>): List<BlobRef> = withContext(Dispatchers.IO) {
        photos.mapNotNull { taken ->
            attempt { files.add(taken.photo, role = "photo", name = if (taken.side == StorySide.Front) "front" else "back") }
        }
    }

    suspend fun delete(id: String, at: Instant) {
        said("The entry could not be deleted") { store.delete(id, RecordTime.seconds(at)) ?: Unit }
    }

    /** Takes a picked picture into the journal's files: made smaller, its place and camera data left out ([PhotoEncoder]). */
    suspend fun addPhoto(data: ByteArray): BlobRef? = withContext(Dispatchers.IO) {
        PhotoEncoder.encode(data)?.let { attempt { files.add(it, role = "photo") } }
    }

    private fun trimmed(text: String): String? = text.trim().ifEmpty { null }

    // Stories

    /**
     * Makes a story of a movie as the stage filmed it, the strip in it ([StoryWriter]), kept among the journal's files with its
     * still. The movie itself is removed whatever happens (the owner, 2026-12-21). Who may need it once more keeps it
     * (`keepsPlain`), and then removes it. Where a Helion's node passes in it, the story has a sound there ([NodeChime]): the
     * call's own `node`, or the one the core finds.
     *
     * @param progress told how far it is, 0 ... 1, on any thread.
     * @return the video and its still, as an entry lists them; `null` when the story could not be written ([problem] says why).
     */
    suspend fun addStory(
        plain: File, start: Instant, clock: Catalogue, node: HelionNode? = null, name: String? = null, keepsPlain: Boolean = false,
        progress: (Double) -> Unit = {},
    ): List<BlobRef>? {
        val url = StoryStage.scratch.resolve("story-${UUID.randomUUID()}.mp4")
        try {
            val context = context ?: throw StoryWriter.Failure.CannotWrite("there is no Android")
            val blobs = withContext(Dispatchers.IO) {
                val story = StoryWriter.write(context, plain, url, chime = { length -> passing(clock, start, length, node) }, progress = progress)
                val still = PhotoEncoder.encode(story.poster) ?: throw StoryWriter.Failure.CannotWrite("the still could not be made")
                val poster = files.add(still, role = "poster")
                listOf(files.add(story.url, "video/mp4", "video", name, story.width, story.height, story.duration, poster.hash), poster)
            }
            problem = null
            return blobs
        } catch (error: Exception) {
            // A writing the person stopped (the camera closed) is no problem to tell of.
            currentCoroutineContext().ensureActive()
            problem = "The story could not be written: ${(error as? StoryWriter.Failure)?.said ?: error.said}"
            return null
        } finally {
            url.delete()
            if (!keepsPlain) plain.delete()
        }
    }

    private fun passing(clock: Catalogue, start: Instant, length: Double, node: HelionNode?): StoryWriter.Passing? {
        val end = StoryFrame.moment(start, after = length)
        val passes = (node ?: NodeAlarms.passing(clock, from = start, to = end))?.takeIf { start < it.instant && it.instant < end } ?: return null
        return StoryWriter.Passing(NodeChime.of(passes.rank), at = passes.instant.microseconds(since = start) / 1_000_000.0)
    }

    /** Keeps a film as it was filmed, where no story could be made of it: what was filmed is not filmed again. */
    suspend fun addFilm(url: File, name: String): List<BlobRef>? = withContext(Dispatchers.IO) {
        attempt {
            val (length, first) = StoryWriter.look(url) ?: return@withContext null
            val poster = first?.let(PhotoEncoder::encode)?.let { attempt { files.add(it, role = "poster") } }
            val video = files.add(url, "video/mp4", "video", name, first?.width, first?.height, length, poster?.hash)
            listOfNotNull(video, poster)
        }
    }

    /**
     * Drops the files of a story that was filmed and not kept: the video and its still. Only for a draft that was never saved: a
     * file an entry names stays, whatever becomes of the entry.
     */
    fun forgetStory(blobs: List<BlobRef>) {
        val story = blobs.filter { it.role == "video" || it.role == "poster" }
        if (story.isNotEmpty()) scope.launch(Dispatchers.IO) { story.forEach(files::removeOwn) }
    }

    /** The whole file of an entry on this device, fetched from the hub when only the hub has it; `null` when it cannot be had now. */
    suspend fun file(blob: BlobRef): File? = attempt { engine.file(blob) }

    // Pictures

    private fun key(blob: BlobRef, large: Boolean) = "${blob.hash}-$large"

    /** The picture of a file, as far as it is already at hand. */
    fun picture(blob: BlobRef, large: Boolean): Bitmap? = images.get(key(blob, large))

    /**
     * The picture of a file: from this device where the file is here, else from the hub (a thumbnail for a tile, the whole image
     * when `large`). `null` when it is not an image, or cannot be had now.
     *
     * @param side the long side it is shown at, in pixels: a large one is decoded no larger.
     */
    suspend fun loadPicture(blob: BlobRef, large: Boolean, side: Int = PhotoEncoder.LONG_SIDE): Bitmap? {
        val wanted = if (large) min(side, PhotoEncoder.LONG_SIDE) else TILE
        picture(blob, large)?.let { held ->
            if (!large || max(held.width, held.height) >= min(wanted, max(blob.width ?: wanted, blob.height ?: wanted))) return held
        }
        if (!blob.type.startsWith("image/")) return null
        val image = withContext(Dispatchers.IO) {
            attempt { engine.file(blob, thumbnail = if (large) null else TILE) }?.let { PhotoEncoder.picture(it, longSide = wanted) }
        }
        if (image != null) images.put(key(blob, large), image)
        return image
    }

    // The hub

    /**
     * Fills the hub's form from a pairing link; `false` for any other. It pairs nothing: the person sees which hub it names and
     * presses the button themself, so a link met somewhere cannot send the journal to a hub that is not theirs.
     */
    fun take(link: Uri): Boolean {
        take(scanned = PairingLink.of(link.toString()) ?: return false)
        return true
    }

    /** Fills the form from a link that was read (a QR code held to the camera, a link the system opened). Like every link, it pairs nothing. */
    fun take(scanned: PairingLink) {
        pairing = PairingDraft(scanned)
    }

    /** Fills the form from pasted text: a link, the lines `fr records pair` printed, a code, or an address. */
    fun take(pasted: String) {
        pairing = pairing.take(pasted)
    }

    suspend fun pair() {
        if (pairing.isBusy) return
        pairing = pairing.checked()
        val (address, code) = pairing.read() ?: return
        pairing = pairing.copy(isBusy = true, problem = null)
        try {
            engine.pair(address, code, name = ThisDevice.name, platform = ThisDevice.platform)
            pairing = PairingDraft()
            stopLooking()
            onPaired?.invoke()
        } catch (error: Exception) {
            pairing = pairing.copy(isBusy = false)
            currentCoroutineContext().ensureActive()
            pairing = pairing.failed(error)
        }
    }

    suspend fun unpair() {
        engine.unpair()
    }

    /** Runs a pass now, and lets what the hub refused be sent again. */
    suspend fun syncNow() {
        engine.retry()
    }

    /** Looks for hubs on the local network, for the form. The device's own journal only: a test or a demo never asks the network. */
    fun lookNearby() {
        val browser = browser
        if (!isLive || looking != null || browser == null) return
        looking = scope.launch { browser.hubs().collect { nearby = it } }
    }

    fun stopLooking() {
        looking?.cancel()
        looking = null
        nearby = emptyList()
    }

    /** Puts a hub in sight into the form. */
    suspend fun choose(hub: NearbyHub) {
        val address = browser?.address(hub)
        pairing =
            if (address != null) pairing.copy(address = address.description, problem = null) else pairing.copy(problem = "That hub did not answer")
    }

    companion object {
        private const val FOLDER = "journal"

        /** The long side of a tile's picture, in pixels. */
        private const val TILE = 512
        private val scratch: File get() = StoryStage.scratch

        private val Exception.said: String get() = message ?: toString()

        /** Keeps a picture made here. */
        private fun BlobFiles.add(photo: PhotoEncoder.Photo, role: String, name: String? = null): BlobRef =
            add(photo.data, photo.type, role, name, photo.width, photo.height)

        /**
         * What an entry's `capture` says of the node it was written at: when the node is, in Unix seconds as every record's time
         * is, the longest period that has it, which point it is (`start`, `peak`, `node`, `valley`), how rare such a node is,
         * and how its call went. The names are the old journal's (`fractonica/clock`, hub/API.md).
         */
        fun capture(of: HelionNode, outcome: CallOutcome? = null): JSONObject {
            val said = jsonObjectOf(
                "at" to RecordTime.seconds(of.instant), "level" to of.rank.rawValue, "boundary" to of.kind.rawValue,
                "rarity" to if (outcome == CallOutcome.Missed) "common" else of.rank.rarity)
            return if (outcome == null) said else said.with("outcome", JSONValue.String(outcome.rawValue))
        }
    }
}
