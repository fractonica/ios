package org.fractonica.link.client

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.fractonica.link.attempt
import org.fractonica.link.records.BlobFiles
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.ParkedRecord
import org.fractonica.link.records.Record
import org.fractonica.link.records.RecordStore
import org.fractonica.link.records.RemoteLink
import java.io.File
import kotlin.math.min

/**
 * Keeps a record store on this device and one hub the same (spec 12 §12.6, 13 §13.6).
 *
 * One **pass** is: ask the hub who it is, read its change feed from the stored cursor, then send what waits here, files first, and
 * read the feed once more. There is no session and no state on the hub: every pass can stop anywhere and the next one goes on.
 *
 * Two rules keep a hub's mishaps from losing records (spec 12 §12.6):
 * - The cursor is kept with the **epoch** the hub answered and both are handed back. A hub whose store is no longer the one the
 *   cursor came from (put back from a copy) answers `410`: the engine forgets the cursor, reads from 0 and sends everything it
 *   holds that the hub does not.
 * - A record the hub took **keeps waiting** until the feed has told of it. One that the feed, read to its end, has not told of is
 *   sent again: the hub answered for it and then lost it.
 *
 * [sync] runs one pass. [start] keeps the two the same while the app is in front: after a pass it holds the change feed open, and
 * sends a change made here a moment after it is made. A hub that cannot be reached is tried again, at longer and longer intervals.
 *
 * [pushDelay] is how many seconds after a change made here it is sent, so a burst of changes goes as one.
 */
class SyncEngine(
    private val store: RecordStore,
    private val files: BlobFiles,
    private val vault: TokenVault,
    private val session: OkHttpClient? = null,
    private val pushDelay: Double = 1.0,
    private val now: () -> Double = { System.currentTimeMillis() / 1000.0 },
) {
    enum class State {
        /** No hub, or no token for it. */
        Unpaired,

        /** The two agree, as far as this side knows. */
        Idle,

        /** A pass is running. */
        Syncing,

        /** The hub did not answer, or answered with a fault. It is tried again. */
        Offline,

        /** The hub no longer takes the token: the client was revoked there. */
        Revoked,

        /** Another hub answers at the address. Pair again to use it. */
        OtherHub,
    }

    data class Status(
        val state: State = State.Unpaired,
        /** The hub: its id, name and address, the cursor, and when the two last agreed. */
        val link: RemoteLink? = null,
        /** Records that wait to be sent. */
        val pending: Int = 0,
        /** Records the hub refused. */
        val parked: List<ParkedRecord> = emptyList(),
        /** Why the last pass did not finish, in the hub's or the system's own words. */
        val problem: String? = null,
        /** Where the token is kept. */
        val vault: VaultPlace = VaultPlace.Memory,
    )

    /** Everything below is touched on this dispatcher alone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val one = Dispatchers.Default.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + one)

    private val told = MutableStateFlow(Status(vault = vault.place))
    private var pass: Job? = null
    private var runner: Job? = null
    private var waiting: Job? = null
    private var nudge: Job? = null
    private var nudged = false
    private val fetches = HashMap<String, Deferred<File>>()

    // MARK: Status

    val status: Status get() = told.value

    /** Reads where things stand from the store, without asking the hub. */
    suspend fun load(): Status = withContext(one) {
        val state = when {
            api() == null -> State.Unpaired
            status.state == State.Unpaired -> State.Idle
            else -> status.state
        }
        set(state, status.problem)
        status
    }

    /** The status now, and every status after it. A reader that is slow gets the newest. */
    fun statusUpdates(): StateFlow<Status> = told.asStateFlow()

    private suspend fun set(state: State, problem: String? = null) {
        told.value = Status(
            state, attempt { store.link() }, attempt { store.pendingCount() } ?: 0, attempt { store.parked() }.orEmpty(), problem, vault.place,
        )
    }

    /**
     * The hub's API with this app's token, when there is a hub and a token. What an app uses for the hub's other half, the fleet
     * ([FleetLink], [HubAPI.enrol]).
     */
    suspend fun api(): HubAPI? = attempt { store.link() }?.let { HubLink(it).api(vault, session) }

    // MARK: Pairing

    /**
     * Redeems a pairing code at a hub (spec 13 §13.3) and links the store to it. [name] is what the hub will call this app; [platform]
     * says what it runs on (`Android 16`).
     */
    suspend fun pair(address: HubAddress, code: String, name: String, platform: String): HubInfo = withContext(one) {
        val (link, hub) = HubLink.pair(address, code, name, platform, vault, session)
        store.setLink(link.hub, link.name, link.address, link.client)
        set(State.Idle)
        wake()
        hub
    }

    /**
     * Unpairs: this device forgets the token, and the hub is told to revoke it (`DELETE /v1/me`), so its list shows the client as
     * revoked. The records stay, here and on the hub.
     *
     * Answers whether the hub knows: `true` when it revoked the client now or had already, `false` when it could not be reached. Then
     * this device is unpaired all the same, and the hub goes on listing the client until someone revokes it there
     * (`fr records clients`).
     */
    suspend fun unpair(): Boolean = withContext(one) {
        // The token, while it is still held: the hub is told with this copy of it.
        val api = api()
        attempt { store.link() }?.let { HubLink(it).forget(vault) }
        set(State.Unpaired)
        wake() // the held request ends, and finds no token
        api?.leave() ?: false
    }

    // MARK: One pass

    /** Runs one pass, after any pass that is running, and answers how things stand. A pass goes to its end also when the caller does not wait. */
    suspend fun sync(): Status = withContext(one) {
        while (true) (pass ?: break).join()
        val mine = scope.launch {
            try {
                onePass()
            } finally {
                pass = null
            }
        }
        pass = mine
        mine.join()
        status
    }

    /** Lets the records the hub refused be sent again, and runs a pass. */
    suspend fun retry(): Status {
        attempt { store.retryParked() }
        return sync()
    }

    private suspend fun onePass() {
        val api = api()
        val link = attempt { store.link() }
        if (api == null || link == null) return set(State.Unpaired)
        set(State.Syncing)
        try {
            if (api.info().id != link.hub) return set(State.OtherHub)
            pull(api)
            // The feed was read to its end. What an earlier pass sent and the feed still has not told of is not on the hub (it answered,
            // then lost it): send it again.
            store.resendUnconfirmed()
            // What is sent now comes back in the feed, and only that makes it safe.
            if (push(api)) pull(api)
            store.setSynced(now())
            set(State.Idle)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            set(if ((error as? HubError)?.isUnauthorized == true) State.Revoked else State.Offline, error.message?.ifEmpty { null } ?: "$error")
        }
    }

    private suspend fun pull(api: HubAPI) {
        val link = store.link() ?: return
        var cursor = link.cursor
        var epoch = link.epoch
        // With no epoch held (a hub that names none, as the journal hub; or a store from before epochs) the first page is asked from one
        // change before the cursor. A hub whose store went back answers a cursor before ours: the feed's cursor is never less than
        // `after`, so asking from the cursor itself could not show it. This sees less than an epoch does: not a store that went back and
        // has since moved past us.
        var probing = epoch == null && cursor > 0
        while (true) {
            val page = try {
                api.changes(after = if (probing) cursor - 1 else cursor, epoch = epoch)
            } catch (error: HubError) {
                if (!error.isGone || cursor == 0L) throw error
                null
            }
            if (page == null || probing && page.cursor < cursor) {
                // The hub's store is not the one this cursor came from.
                store.restartLink()
                cursor = 0
                epoch = null
                probing = false
                continue
            }
            probing = false
            store.merge(page.changes)
            store.setCursor(page.cursor, page.epoch)
            cursor = page.cursor
            epoch = page.epoch
            if (!page.more) return
        }
    }

    /** Sends what waits. Answers whether anything was sent. */
    private suspend fun push(api: HubAPI): Boolean {
        var sent = false
        while (true) {
            val batch = store.pending(limit = 100)
            if (batch.isEmpty()) return sent
            sent = true
            upload(batch.filterNot { it.deleted }.flatMap { it.blobs }, api)
            // Of two answers for one record the first counts.
            val answers = api.batch(batch.map { it.record }).asReversed().associateBy { it.id }
            for (stored in batch) {
                val record = stored.record
                val hash = record.contentHash
                val answer = answers[record.id] ?: throw HubError.badAnswer(200, "a batch answer without ${record.id}")
                if (answer.error != null) {
                    refused(record, hash, answer.error, api)
                } else {
                    store.settle(record.id, hash, answer.record ?: throw HubError.badAnswer(answer.status, "no record for ${record.id}"))
                }
            }
        }
    }

    /** What to do with a record the hub did not take. */
    private suspend fun refused(record: Record, hash: String, error: HubError, api: HubAPI) {
        when {
            // The hub holds a version that wins. It becomes ours.
            error.status == 409 -> error.current?.let { store.settle(record.id, hash, it) } ?: park(record, hash, error)
            error.status == 422 && error.missing.isNotEmpty() -> {
                // The hub lacks files of it: send them and the record once more.
                upload(record.blobs.filter { it.hash in error.missing }, api, check = false)
                try {
                    store.settle(record.id, hash, api.put(record))
                } catch (again: HubError) {
                    val current = again.current.takeIf { again.status == 409 }
                    when {
                        current != null -> store.settle(record.id, hash, current)
                        again.status == 409 || again.isFinal -> park(record, hash, again)
                        else -> throw again
                    }
                }
            }
            error.isFinal -> park(record, hash, error)
            // 401, 429, a fault of the hub: nothing about this record. The pass ends and is run again.
            else -> throw error
        }
    }

    /** A refusal that sending the same record again will not change. */
    private val HubError.isFinal: Boolean get() = status in 400..<500 && status !in setOf(401, 408, 409, 429)

    private suspend fun park(record: Record, hash: String, error: HubError) = store.park(record.id, hash, error.code, error.message)

    /**
     * Sends the files the hub does not have, smallest first. A file that is not on this device is left: if the hub lacks it too, the
     * hub refuses the record and says so.
     */
    private suspend fun upload(blobs: List<BlobRef>, api: HubAPI, check: Boolean = true) {
        var wanted = blobs.distinctBy { it.hash }
        if (check) {
            val missing = wanted.map { it.hash }.chunked(500).flatMap { api.missingBlobs(it) }.toSet()
            wanted = wanted.filter { it.hash in missing }
        }
        for (blob in wanted.sortedBy { it.size }) {
            val file = files.localURL(blob) ?: continue
            try {
                api.uploadBlob(blob.hash, blob.type, file)
            } catch (error: HubError) {
                if (!error.isFinal) throw error
            }
        }
    }

    // MARK: Staying the same

    /** Starts keeping the store and the hub the same, until [stop]. */
    suspend fun start() = withContext(NonCancellable + one) {
        if (runner == null) runner = scope.launch { run() }
    }

    /** Stops what [start] started. A pass that is running goes to its end. */
    suspend fun stop() = withContext(NonCancellable + one) {
        runner?.cancel()
        runner = null
        nudge?.cancel()
        nudge = null
    }

    private suspend fun run(): Unit = coroutineScope {
        val updates = store.updates()
        launch { updates.collect { changedHere() } }
        var pause = 2.0
        while (true) {
            sync()
            when (status.state) {
                State.Idle -> {
                    pause = 2.0
                    listen()
                }
                State.Offline -> {
                    pause(pause)
                    pause = min(60.0, pause * 2)
                }
                State.Unpaired, State.Revoked, State.OtherHub -> pause(86400.0) // until someone pairs
                State.Syncing -> Unit // another pass began meanwhile; the next `sync` waits for it
            }
        }
    }

    /** Whether a record is to send now (one that was sent and waits for the feed is not). */
    private suspend fun hasToSend(): Boolean = !attempt { store.pending(limit = 1) }.isNullOrEmpty()

    /** The store changed. If something is now to send, send it in a moment. */
    private suspend fun changedHere() {
        if (nudge != null || !hasToSend()) return
        nudge = scope.launch {
            delay((pushDelay * 1000).toLong())
            nudge = null
            wake()
        }
    }

    /** Ends whatever the loop is waiting on, so it runs a pass now. */
    private fun wake() {
        nudged = true
        waiting?.cancel()
    }

    /** Waits [seconds], or less when something wakes the loop. */
    private suspend fun pause(seconds: Double) {
        wait { delay((seconds * 1000).toLong()) }
    }

    /** Holds the hub's change feed open and takes what it tells, until there is something to send, or the hub stops answering. */
    private suspend fun listen() {
        while (true) {
            val api = api() ?: return
            val link = attempt { store.link() } ?: return
            if (hasToSend()) return
            // A refusal ends the listening and the next pass deals with it: `410` (the store went back) and `401`, which a hub answers the
            // moment it revokes us.
            val page = wait { api.changes(after = link.cursor, epoch = link.epoch, wait = 25) } ?: return
            attempt {
                store.merge(page.changes)
                store.setCursor(page.cursor, page.epoch)
                if (page.changes.isNotEmpty()) store.setSynced(now())
            } ?: return
            set(State.Idle)
            // Something sent that the feed still has not told of: a pass sends it again.
            if (status.pending > 0) return
        }
    }

    /** Runs [body] so that [wake] can end it. `null` when it was woken, or failed. */
    private suspend fun <T : Any> wait(body: suspend () -> T): T? {
        if (nudged) {
            nudged = false
            return null
        }
        val task = scope.async { body() }
        waiting = task
        return try {
            task.await()
        } catch (_: Exception) {
            // Woken, or failed. When it is this loop that was stopped, it goes no further.
            currentCoroutineContext().ensureActive()
            null
        } finally {
            task.cancel()
            waiting = null
            nudged = false
        }
    }

    // MARK: Files

    /**
     * The file of a record, for showing it: the whole file when it is on this device, else from the hub: with [thumbnail], a JPEG
     * whose long side is at most that many pixels, kept in the cache. Where the hub cannot make a thumbnail of an image, the image
     * itself is fetched, if it is not large.
     *
     * Two that ask for one file wait for one download, which goes on when one of them does not wait.
     */
    suspend fun file(blob: BlobRef, thumbnail: Int? = null): File = withContext(one) {
        files.localURL(blob)?.let { return@withContext it }
        thumbnail?.let { files.localThumbnail(blob.hash, it) }?.let { return@withContext it }
        val key = "${blob.hash}-${thumbnail ?: 0}"
        fetches[key]?.let { return@withContext it.await() }
        val api = api() ?: throw HubError(0, "unpaired", "the file is on the hub, and no hub is paired")
        val fetch = fetches.getOrPut(key) {
            scope.async {
                try {
                    withContext(Dispatchers.IO) { fetch(blob, thumbnail, api) }
                } finally {
                    fetches.remove(key)
                }
            }
        }
        fetch.await()
    }

    private suspend fun fetch(blob: BlobRef, thumbnail: Int?, api: HubAPI): File {
        if (thumbnail != null) {
            try {
                return files.keepThumbnail(api.downloadBlob(blob.hash, thumb = thumbnail), blob.hash, thumbnail)
            } catch (error: HubError) {
                // The hub cannot make thumbnails (spec 12 §12.5): show the image itself.
                if (error.status != 404 || !blob.type.startsWith("image/") || blob.size > largestImageInPlaceOfThumbnail) throw error
            }
        }
        return files.keepFetched(api.downloadBlob(blob.hash), blob.hash, blob.type)
    }

    companion object {
        /** How many seconds unpairing waits for the hub: it must not hold the person up when the hub is away. */
        const val unpairTimeout: Double = 5.0

        /** An image above this size is not fetched whole just to stand in for a thumbnail. */
        const val largestImageInPlaceOfThumbnail: Long = 25 * 1024 * 1024
    }
}
