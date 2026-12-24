package org.fractonica.clock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.fleet.FleetDemo
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.EntryReading
import org.fractonica.clock.model.readings.JournalReading
import org.fractonica.clock.screens.boards.isTurned
import org.fractonica.clock.screens.journal.spoken
import org.fractonica.clock.watch.NoSound
import org.fractonica.clock.watch.PictureDecoder
import org.fractonica.clock.watch.PictureReader
import org.fractonica.clock.watch.SoundReserve
import org.fractonica.clock.watch.SoundTrace
import org.fractonica.clock.watch.TakingOutcome
import org.fractonica.clock.watch.WatchHub
import org.fractonica.clock.watch.WatchLess
import org.fractonica.clock.watch.WatchLine
import org.fractonica.clock.watch.WatchModel
import org.fractonica.clock.watch.WatchState
import org.fractonica.clock.watch.WatchTarget
import org.fractonica.clock.watch.WatchWords
import org.fractonica.clock.watch.WatchedImage
import org.fractonica.clock.watch.WatchedOn
import org.fractonica.clock.watch.WatchedSound
import org.fractonica.instruments.Awake
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.link.client.HubError
import org.fractonica.link.client.HubJob
import org.fractonica.link.client.NamedCapture
import org.fractonica.link.client.PictureBlock
import org.fractonica.link.client.SoundBlock
import org.fractonica.link.client.StreamEvent
import org.fractonica.link.client.StreamInfo
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.Record
import org.fractonica.link.records.StoredRecord
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Collections

/**
 * A board's camera and microphone, live, and what is taken of them (WATCH-1): what is said of a stream, what is shown and heard of it,
 * and the model with a hub played by the test. The way to a real hub is `WatchHubTests`; the way out of the loudspeaker and a real JPEG
 * need Android (`androidTest`, `WatchDeviceTests`).
 */
class WatchTests {
    private val clock = Catalogue.saros141
    private val folder = temporaryFolder("fx-watched")

    @After
    fun removeTheFolder() {
        folder.deleteRecursively()
    }

    /** Runs a test with a scope on its own thread, which stands for the main one; what it began ends with it. */
    private fun onMain(test: suspend CoroutineScope.() -> Unit) = runBlocking {
        val main = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            main.test()
        } finally {
            main.cancel()
        }
    }

    // How it stands

    private val picture = StreamEvent.Picture(PictureBlock(0, 4, 3, ByteArray(0)))
    private val info = StreamInfo(id = 1, kind = "jpeg")

    private fun at(seconds: Double): Instant = vectorA.advanced(byMicroseconds = (seconds * 1_000_000).toLong())

    private fun words(state: WatchState, on: WatchedOn = WatchedOn.Board, isAway: Boolean = false): WatchWords =
        WatchWords.read(state, of = WatchTarget.Medium.Picture, on, isAway)

    @Test
    fun itIsLiveOnlyWhilePicturesCome() {
        var state = WatchState()
        assertEquals("Not started", words(state).word)
        state = state.opened().took(StreamEvent.Welcome(info), at = at(0.0))
        assertEquals("Starting", words(state).word)
        // A camera wakes up: some seconds are nothing to speak of.
        state = state.looked(at = at(6.0))
        assertEquals(WatchState.Phase.Starting, state.phase)
        state = state.looked(at = at(7.0))
        assertEquals("No picture comes", words(state).word)
        state = state.took(picture, at = at(8.0))
        assertTrue(words(state).isLive)
        state = state.looked(at = at(9.4))
        assertEquals(WatchState.Phase.Live, state.phase)
        state = state.looked(at = at(9.6))
        assertEquals("No picture comes", words(state).word)
        assertEquals("No network", words(state, isAway = true).word)
        assertFalse(words(state).isLive)
        // Since when: the moment of the last picture, kept through every wait.
        val events = listOf(
            StreamEvent.Ended("net_lost", code = null, message = null), StreamEvent.Waiting("offline", null), StreamEvent.Lost("gone"),
            StreamEvent.Welcome(null))
        for (event in events) {
            state = state.took(event, at = at(12.0))
            assertEquals("$event", at(8.0), state.last)
            assertFalse("$event", words(state).isLive)
        }
        // One paced slowly is given two and a half of its intervals.
        val slow = WatchState().opened().took(StreamEvent.Started(StreamInfo(id = 2, kind = "jpeg", interval = 2000)), at = at(0.0))
            .took(picture, at = at(1.0)).looked(at = at(5.9))
        assertEquals(WatchState.Phase.Live, slow.phase)
        assertEquals(WatchState.Phase.Still, slow.looked(at = at(6.1)).phase)
    }

    /** The dashboard's words (devices, `state/kept.ts`): keep the two alike. */
    @Test
    fun itSaysWhyThereIsNone() {
        fun after(vararg events: StreamEvent, on: WatchedOn = WatchedOn.Board): WatchWords =
            words(events.fold(WatchState().opened()) { state, event -> state.took(event, at = vectorA) }, on)

        val said = listOf(
            Triple(StreamEvent.Waiting("sleep", null), "Asleep", "Left the app"),
            Triple(StreamEvent.Waiting("offline", null), "Offline", "No network"),
            Triple(StreamEvent.Waiting("off", null), "Off on the board", "Off on the phone"),
            Triple(StreamEvent.Waiting("busy", "cam is taken"), "Busy", "In use on the phone"),
            Triple(StreamEvent.Waiting("stopped", null), "Stopped", "Stopped"),
            Triple(StreamEvent.Waiting("refused", "too large"), "Not possible", "Not possible"),
            Triple(StreamEvent.Waiting("again", null), "Starting again", "Starting again"),
            Triple(StreamEvent.Lost(null), "The hub does not answer", "The hub does not answer"),
        )
        for ((event, board, phone) in said) {
            assertEquals(board, after(event).word)
            assertEquals(phone, after(event, on = WatchedOn.Phone).word)
        }
        assertEquals("cam is taken", after(StreamEvent.Waiting("busy", "cam is taken")).line)
        assertNull(after(StreamEvent.Waiting("busy", "cam is taken"), on = WatchedOn.Phone).line)
        assertEquals("In use on the Mac", after(StreamEvent.Waiting("busy", null), on = WatchedOn.Mac).word)
        assertEquals("Off on the Mac", after(StreamEvent.Waiting("off", null), on = WatchedOn.Mac).word)
        assertEquals(
            "the sensor is silent",
            after(StreamEvent.Ended("error", code = "sensor", message = "the sensor is silent"), StreamEvent.Waiting("again", null)).line)
        // Only what the person can end by asking again offers START.
        assertTrue(after(StreamEvent.Waiting("stopped", null)).canStart)
        assertFalse(after(StreamEvent.Waiting("offline", null)).canStart)
        assertEquals("no such device", after(StreamEvent.Refused(code = 4400, message = "no such device")).line)
        assertEquals("Not allowed", after(StreamEvent.Refused(code = 4401, message = null)).word)
        assertEquals("Not allowed", after(StreamEvent.Unpaired).word)
        assertFalse(after(StreamEvent.Refused(code = 404, message = null)).canStart)
        assertEquals("Less detail: the board is hot", WatchLess.words("heat", on = WatchedOn.Board))
        assertNull(WatchLess.words("none", on = WatchedOn.Board))
        // No word names an Earth unit or a share in percent.
        for (word in said.flatMap { listOf(it.second, it.third) }) assertFalse(word, "%" in word || "second" in word)
    }

    // Pictures and sound

    /** Reads a picture by its head alone; one without bytes cannot be read. */
    private val reader = PictureReader { if (it.jpeg.isEmpty()) null else WatchedImage(null, it.width, it.height) }

    private fun picture(width: Int, height: Int = 8): PictureBlock = PictureBlock(width, width, height, byteArrayOf(1))

    @Test
    fun theNewestPictureWins() = onMain {
        val shown = mutableListOf<Int>()
        val decoder = PictureDecoder(reader, scope = this) { shown += it.width }
        // The main thread is held while they come: none can be shown meanwhile.
        for (width in 1..40) decoder.take(picture(width))
        eventually("the last is shown") { shown.lastOrNull() == 40 }
        assertTrue("$shown", shown.size < 4)
        assertEquals(shown.sorted(), shown)
        // One that cannot be read is no end: the next is shown.
        decoder.take(PictureBlock(41, 1, 1, ByteArray(0)))
        delay(50)
        decoder.take(picture(5))
        eventually("the one after it") { shown.last() == 5 }
        // Closed, it shows nothing more.
        decoder.end()
        decoder.take(picture(6))
        delay(50)
        assertEquals(5, shown.last())
    }

    private fun block(first: Int, value: Int = 8192, count: Int = 1600): SoundBlock = SoundBlock(first, 16_000, ShortArray(count) { value.toShort() })

    private fun SoundReserve.taken(count: Int): List<Float> = FloatArray(count) { 9f }.also { take(into = it) }.toList()

    @Test
    fun theReserveWaitsForALittleAndNeverFallsFarBehind() {
        val silence = listOf(0f, 0f, 0f, 0f)
        val reserve = SoundReserve()
        assertEquals("nothing came", silence, reserve.taken(4))
        for (index in 0..<2) reserve.put(block(index * 1600))
        assertEquals("two tenths of a second are too little", silence, reserve.taken(4))
        reserve.put(block(3200))
        assertEquals(listOf(0.25f, 0.25f, 0.25f, 0.25f), reserve.taken(4))
        assertEquals(0.3, reserve.seconds, 0.001)
        // It runs dry, and waits for a little again.
        assertEquals(silence, reserve.taken(4800).takeLast(4))
        reserve.put(block(4800))
        assertEquals(silence, reserve.taken(4))
        // Two seconds at once: what is heard is the last of them.
        for (index in 0..<20) reserve.put(block(index * 1600, if (index == 19) 16_384 else 8192))
        assertTrue(reserve.seconds in SoundReserve.lead..SoundReserve.most)
        // Another rate begins anew.
        reserve.put(SoundBlock(0, 48_000, shortArrayOf(1, 2)))
        assertEquals(48_000, reserve.rate)
        assertTrue(reserve.seconds < 0.001)
    }

    @Test
    fun theTraceIsAsLoudAsTheSoundAndShowsWhatIsMissing() {
        val trace = SoundTrace(seconds = 2.0)
        assertEquals(50, trace.most)
        trace.put(block(0, Short.MAX_VALUE.toInt()))
        trace.put(block(1600, 0))
        // A level for every 640 samples, two and a half to a block.
        assertEquals(5, trace.levels.size)
        assertEquals(1f, trace.levels.first()!!, 0.001f)
        assertEquals(0f, trace.levels.last())
        // Half a second was lost on the way.
        trace.put(block(3200 + 8000))
        assertEquals(12, trace.levels.count { it == null })
        // It keeps what it has room for.
        for (index in 0..<40) trace.put(block(12_800 + index * 1600))
        assertEquals(50, trace.levels.size)
        assertFalse(null in trace.levels)
        // A quarter of the loudest is 12 dB under it, of 72.
        assertEquals(1 - 12.04f / 72, trace.levels.last()!!, 0.001f)
        assertEquals(0f, SoundTrace.level(of = 0.0))
    }

    // The model

    /** The hub's part, played by the test. */
    private class FakeHub : WatchHub {
        class Line(val target: WatchTarget, val tell: (StreamEvent) -> Unit) : WatchLine {
            var isRunning = false
                private set
            var wasRunning = false
                private set

            override suspend fun start() {
                isRunning = true
                wasRunning = true
            }

            override suspend fun stop() {
                isRunning = false
            }
        }

        val lines = mutableListOf<Line>()
        val asked = mutableListOf<String>()
        val jobs = mutableMapOf<String, HubJob>()

        /** What the next question is answered with instead. */
        var refusal: HubError? = null

        fun set(job: HubJob) {
            jobs[job.id] = job
        }

        override fun line(to: WatchTarget, events: (StreamEvent) -> Unit): WatchLine = Line(to, events).also { lines += it }

        private fun ask(what: String) {
            asked += what
            refusal?.let { throw it }
        }

        private fun begin(what: String): HubJob {
            ask(what)
            return HubJob("job-${jobs.size + 1}", HubJob.State.Working).also(::set)
        }

        override suspend fun captures(of: String): List<NamedCapture> = listOf(
            NamedCapture("sky", take = "timelapse", from = "cam"), NamedCapture("room", take = "audio"),
            NamedCapture("charge", take = "value", from = "cell.mv", problem = "it is not there"))

        override suspend fun take(medium: String, of: String, from: String): HubJob = begin("$medium $of $from")
        override suspend fun run(capture: String, of: String): HubJob = begin("run $capture")

        override suspend fun finish(job: String): HubJob {
            ask("finish $job")
            return jobs[job] ?: HubJob(job, HubJob.State.Working)
        }

        override suspend fun wait(job: String, seconds: Int): HubJob {
            repeat(500) {
                val now = jobs[job] ?: throw HubError(status = 403, code = "forbidden", message = "not yours")
                if (now.state.isOver) return now
                delay(10)
            }
            return HubJob(job, HubJob.State.Working)
        }
    }

    private class HeardSound : WatchedSound {
        val rates: MutableList<Int> = Collections.synchronizedList(mutableListOf())

        override fun play(reserve: SoundReserve?, rate: Int) {
            if (rates.lastOrNull() != rate) rates += rate
        }
    }

    private val camera = WatchTarget(board = "b", instrument = "cam", capability = "fr.camera")
    private val microphone = WatchTarget(board = "b", instrument = "mic", capability = "fr.audio_in")
    private val cell = WatchTarget(board = "b", instrument = "cell", capability = "fr.battery")

    private fun CoroutineScope.watch(hub: FakeHub, sound: WatchedSound = NoSound, client: String = "me"): WatchModel =
        WatchModel(hub, sound, folder, clock, scope = this, pictures = { reader }) { WatchModel.Owner("hub", client) }

    /** Closed in the same moment as it was opened, again and again: nothing goes on being watched. */
    @Test
    fun aPageLeftAtOnceStopsWhatItStarted() = onMain {
        val hub = FakeHub()
        val model = watch(hub)
        model.activate()
        repeat(200) {
            model.show(camera)
            model.show(null)
        }
        assertEquals(200, hub.lines.size)
        eventually("each was opened and closed") { hub.lines.all { it.wasRunning && !it.isRunning } }
    }

    @Test
    fun aCameraIsWatchedWhileItsPageIsShown() = onMain {
        val hub = FakeHub()
        val model = watch(hub)
        model.show(camera)
        assertTrue("the app is not in front", hub.lines.isEmpty())
        model.activate()
        assertEquals(listOf(camera), hub.lines.map { it.target })
        eventually("asked for") { hub.lines[0].isRunning }
        hub.lines[0].tell(StreamEvent.Welcome(info))
        hub.lines[0].tell(StreamEvent.Picture(picture(8, 6)))
        eventually("a picture is shown") { model.frame.image?.width == 8 && model.state.phase == WatchState.Phase.Live }
        assertEquals(8 / 6f, model.frame.shape)
        assertTrue("the screen stays on", Awake.Reason.Watch in Awake.shared.reasons)
        // The app leaves the screen, and comes back.
        model.rest()
        eventually("not watched") { !hub.lines[0].isRunning }
        assertFalse(Awake.Reason.Watch in Awake.shared.reasons)
        assertNotNull("the last picture stays", model.frame.image)
        model.activate()
        eventually("watched again") { hub.lines.size == 2 && hub.lines[1].isRunning }
        // What the way of before still tells is not heard.
        hub.lines[0].tell(StreamEvent.Lost("late"))
        delay(50)
        assertEquals(WatchState.Phase.Starting, model.state.phase)
        // START begins it anew.
        hub.lines[1].tell(StreamEvent.Waiting("stopped", null))
        eventually("stopped") { model.state.phase == WatchState.Phase.Waiting("stopped") }
        model.startAgain()
        assertEquals(3, hub.lines.size)
        // Another page: nothing of it is left.
        model.isFull = true
        model.show(null)
        eventually("not watched") { hub.lines.none { it.isRunning } }
        assertNull(model.frame.image)
        assertFalse(model.isFull)
        assertEquals(WatchState.Phase.Off, model.state.phase)
    }

    @Test
    fun aMicrophoneIsAskedForWithListenOnly() = onMain {
        val hub = FakeHub()
        val sound = HeardSound()
        val model = watch(hub, sound)
        model.activate()
        model.show(microphone)
        delay(50)
        assertTrue(hub.lines.isEmpty())
        model.listen(true)
        assertEquals(1, hub.lines.size)
        hub.lines[0].tell(StreamEvent.Started(StreamInfo(id = 1, kind = "audio", rate = 16_000)))
        hub.lines[0].tell(StreamEvent.Sound(block(0)))
        eventually("it is heard") { sound.rates == listOf(0, 16_000) }
        assertEquals(2, model.frame.trace.levels.size)
        assertEquals(1, model.frame.heard)
        // A call rings: the sound goes on coming, unheard, and is given back.
        model.isHushed = true
        hub.lines[0].tell(StreamEvent.Sound(block(1600)))
        eventually("it came") { model.frame.heard == 2 }
        assertEquals(listOf(0, 16_000, 0), sound.rates)
        model.isHushed = false
        assertEquals(listOf(0, 16_000, 0, 16_000), sound.rates)
        model.listen(false)
        assertEquals(0, sound.rates.last())
        eventually("not watched") { !hub.lines[0].isRunning }
        // Left and come back to, it waits for LISTEN again.
        model.listen(true)
        model.rest()
        model.activate()
        assertFalse(model.isListening)
        assertEquals(2, hub.lines.size)
    }

    @Test
    fun aPhotoLeadsToItsEntry() = onMain {
        val hub = FakeHub()
        val model = watch(hub)
        model.activate()
        model.show(camera)
        model.take("photo")
        model.take("photo")
        assertTrue(model.isTaking("photo", of = camera))
        eventually("asked once") { hub.asked == listOf("photo b cam") && model.takings.size == 1 }
        assertNull("a photo is nothing to stop", model.recording(of = camera))
        hub.set(HubJob("job-1", HubJob.State.Completed, result = jsonOf("entry" to "feed:job-1", "medium" to "photo")))
        eventually("it is there") { model.outcomes[camera] == TakingOutcome("Photo", entry = "feed:job-1") }
        assertFalse(model.isTaking("photo", of = camera))
        // The hub's own words when it did not work.
        model.take("photo")
        eventually("asked again") { model.takings.size == 1 }
        assertNull(model.outcomes[camera])
        hub.set(HubJob("job-2", HubJob.State.Failed, message = "the camera gave no picture"))
        eventually("it says why") { model.outcomes[camera]?.problem == "the camera gave no picture" }
        hub.refusal = HubError(status = 200, code = "DEVICE_OFFLINE", message = "cam is offline")
        model.take("photo")
        eventually("refused") { model.outcomes[camera]?.problem == "cam is offline" }
        hub.refusal = HubError(status = 0, code = "unreachable", message = "The request timed out.")
        model.take("photo")
        eventually("no hub") { model.outcomes[camera]?.problem == "The hub does not answer." }
        // Read on its page, it is gone with it.
        model.show(null)
        assertTrue(model.outcomes.isEmpty())
    }

    @Test
    fun aFilmGoesOnWithoutTheAppAndIsStoppedLater() = onMain {
        val hub = FakeHub()
        val first = watch(hub)
        first.activate()
        first.show(camera)
        first.take("video")
        eventually("it runs") { first.recording(of = camera)?.job == "job-1" }
        first.rest()
        // The app was closed meanwhile.
        val model = watch(hub)
        assertEquals("job-1", model.recording(of = camera)?.job)
        model.activate()
        model.show(camera)
        val film = model.recording(of = camera)!!
        // STOP that nobody heard is offered again.
        hub.refusal = HubError(status = 0, code = "unreachable", message = "")
        model.finish(film)
        assertTrue("shown at once", film.id in model.ending)
        eventually("not heard") { model.ending.isEmpty() }
        assertEquals("It goes on. The hub does not answer.", model.outcomes[camera]?.problem)
        assertNotNull(model.recording(of = camera))
        hub.refusal = null
        model.finish(film)
        hub.set(HubJob("job-1", HubJob.State.Completed, result = jsonOf("entry" to "feed:job-1")))
        eventually("kept") { model.outcomes[camera] == TakingOutcome("Film", entry = "feed:job-1") }
        assertNull(model.recording(of = camera))
        eventually("nothing is remembered") { !folder.resolve("recordings.json").exists() }
    }

    @Test
    fun aRecordingTheHubForgotIsSaidToBeLost() = onMain {
        val hub = FakeHub()
        val model = watch(hub)
        model.activate()
        model.show(microphone)
        model.take("audio")
        eventually("it runs") { model.recording(of = microphone) != null }
        hub.jobs.clear() // the hub was restarted
        eventually("lost") { model.outcomes[microphone] == TakingOutcome("Recording", problem = TakingOutcome.lost) }
        assertTrue(model.takings.isEmpty())
        // Another client of the hub, or another hub, has nothing to do with it.
        model.take("audio")
        eventually("another runs") { model.takings.size == 1 }
        model.rest()
        eventually("it is remembered") { watch(hub, client = "another").takings.size == 1 }
        val anew = watch(hub, client = "another")
        anew.activate()
        assertTrue(anew.takings.isEmpty())
        eventually("forgotten on the disk too") { watch(hub).takings.isEmpty() }
    }

    @Test
    fun theOwnersCapturesStandOnTheirInstruments() = onMain {
        val hub = FakeHub()
        val model = watch(hub)
        model.activate()
        model.show(camera)
        eventually("they are known") { model.captures.isNotEmpty() }
        assertEquals(listOf("sky"), model.captures(of = camera).map { it.name })
        assertEquals(listOf("room"), model.captures(of = microphone).map { it.name })
        assertEquals(listOf("charge"), model.captures(of = cell).map { it.name })
        val sky = model.captures(of = camera).first()
        model.run(sky)
        assertTrue(model.isRunning(sky, of = camera))
        eventually("it runs") { hub.asked == listOf("run sky") && model.recording(of = camera)?.capture == "sky" }
        assertFalse(model.isTaking("photo", of = camera))
        // A battery gives nothing live, and nobody asks it to.
        model.show(cell)
        delay(50)
        assertEquals(listOf(camera), hub.lines.map { it.target })
        assertEquals("the same board's are still known", 1, model.captures(of = cell).size)
    }

    // In the app

    private fun app(vararg arguments: String): AppModel =
        launched("--t", VECTOR_A, "--zone", "UTC", "--mode", "pure", "--screen", "boards", *arguments)

    @Test
    fun onlyAnotherDevicesInstrumentIsWatched() {
        val model = app()
        assertNull(model.watchable)
        model.openBoard(FleetDemo.cameraBoardID)
        assertNull("the board's page shows no picture", model.watchable)
        model.openInstrument("cam")
        assertEquals(WatchTarget(FleetDemo.cameraBoardID, "cam", capability = "fr.camera"), model.watchable)
        assertEquals(WatchTarget.Medium.Picture, model.watchable?.medium)
        model.openInstrument("cell")
        assertNull(model.watchable?.medium)
        model.screen = Screen.Journal
        assertNull(model.watchable)
        // This device's own page (D13).
        model.openBoard(FleetDemo.thisDeviceID)
        model.openInstrument("battery")
        assertNull(model.watchable)
        // Where there are no boards nobody is asked for anything.
        val none = app("--boards", "off")
        none.watch.activate()
        none.watch.show(camera)
        assertNull(none.watch.target)
    }

    @Test
    fun whatWasTakenOpensInTheJournal() {
        val model = app()
        model.journal.showing = JournalModel.Showing.Journal
        model.journal.search = "sea"
        model.watch.isFull = true
        model.openEntry("demo-photo")
        assertEquals(Screen.Journal, model.screen)
        assertEquals("demo-photo", model.journal.wanted)
        assertEquals(JournalModel.Showing.All, model.journal.showing)
        assertEquals("", model.journal.search)
        assertFalse(model.watch.isFull)
        assertNotNull(model.journal.entry("demo-photo"))
    }

    // A recording in the journal

    private fun recording(source: String?): StoredRecord {
        val time = RecordTime.seconds(vectorA)
        val data = jsonOf(
            "medium" to "audio", "title" to "Rain", "alias" to "porch-mic", "instance" to "mic", "cap" to "fr.audio_in", "duration" to 62,
            "levels" to listOf(0, 50, 100, 120),
        ).`object`!!
        val sound = BlobRef(hash = "h", type = "audio/mp4", size = 1, role = "audio")
        val record = Record("r", "feed.audio", time, end = time + 62, data = data, blobs = listOf(sound), created = time, updated = time)
        return StoredRecord(record, source)
    }

    private fun opened(source: String?, client: String?) =
        EntryReading.read(recording(source), clock, DisplayMode.Pure, ZoneId.of("UTC"), client)

    @Test
    fun aRecordingIsDrawnByItsLoudness() {
        val row = JournalReading.read(listOf(recording("me")), clock, DisplayMode.Pure, ZoneId.of("UTC")).sections.first().rows.first()
        assertEquals("porch-mic · audio", row.source)
        val feed = row.words.feed!!
        assertEquals(listOf(0.0, 0.5, 1.0, 1.0), feed.levels)
        val span = clock.span(vectorA, vectorA.advanced(byMicroseconds = 62_000_000)).text(maxParts = 2)
        assertEquals(span, feed.span)
        assertNull(feed.measure)
        assertTrue(span in row.spoken)
    }

    @Test
    fun whatThisAppHadTakenIsItsToDelete() {
        assertTrue(opened("me", client = "me").canDelete)
        assertFalse(opened("c_local", client = "me").canDelete)
        assertFalse(opened("another", client = "me").canDelete)
        assertFalse("with no hub nobody knows whose it is", opened(null, client = null).canDelete)
        assertFalse(opened("me", client = "me").canEdit)
    }

    @Test
    fun aWidePictureIsTurnedOnAHighScreen() {
        assertTrue(isTurned(4 / 3f, width = 1080f, height = 2400f))
        assertFalse("the phone lies on its side itself", isTurned(4 / 3f, width = 2400f, height = 1080f))
        assertFalse(isTurned(9 / 16f, width = 1080f, height = 2400f))
        assertFalse("square", isTurned(1f, width = 1080f, height = 2400f))
        assertFalse("nothing came yet", isTurned(null, width = 1080f, height = 2400f))
    }
}
