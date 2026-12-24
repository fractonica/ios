package org.fractonica.clock

import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.ImageReader
import android.media.MediaFormat
import android.opengl.GLES20
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.drawing.GlobeRenderer
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.screens.journal.StoryPlayback
import org.fractonica.clock.stories.NodeChime
import org.fractonica.clock.stories.Seen
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryEarths
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StoryMixer
import org.fractonica.clock.stories.StoryOverlay
import org.fractonica.clock.stories.StoryReading
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.clock.stories.StoryStandIn
import org.fractonica.clock.stories.StoryStrip
import org.fractonica.clock.stories.StoryWriter
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Fractonica
import org.fractonica.kit.Instant
import org.fractonica.link.records.BlobRef
import org.fractonica.link.records.SHA256Text
import org.fractonica.look.Theme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * A story from the cameras' frames to the journal: the strip, the picture of the two cameras, the film and its sound, the file and
 * its playing. The frames and the tones are made up and handed over by the test: no camera and no microphone is opened.
 */
class StoryFilmTests {
    private val clock = Catalogue.saros141
    private val a = Instant.ofUnixSeconds(1_791_460_800L)!!
    private val utc = ZoneId.of("UTC")
    private val theme = Theme.named(null)
    private val back = plate(270, 480, Tint.back)
    private val front = plate(270, 480, Tint.front)
    private val left = ArrayList<File>()
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @After
    fun clean() = left.forEach { it.delete() }

    private fun kept(file: File): File = file.also { left += it }

    private fun nanoseconds(number: Int, perSecond: Int = 30): Long = number * 1_000_000_000L / perSecond

    private suspend fun eventually(what: String, holds: () -> Boolean) {
        repeat(600) {
            if (withContext(Dispatchers.Main) { holds() }) return
            delay(20)
        }
        throw AssertionError("it never came to hold: $what")
    }

    // The strip

    @Test
    fun theStripIsBlackWithTheEarthAndTheMoment() {
        val reading = StoryReading.read(clock, a)!!
        val earths = StoryOverlay.earths(clock, a, theme)
        val disc = earths.left!!
        assertNotNull(earths.right)
        assertFalse(disc.sameAs(earths.right))
        // Each disc is one half of the Earth beside its mirror image.
        for (y in 8 until disc.height - 8 step 16) for (x in 8 until disc.width / 2 - 8 step 16) {
            assertEquals("$x, $y", disc.light(x, y), disc.light(disc.width - 1 - x, y), 2f)
        }
        val band = StoryOverlay.image(reading, earths, theme, StoryFrame.PIXELS_WIDTH)
        assertEquals(1080 to 252, band.width to band.height)
        // Black from edge to edge: nothing of the picture shows through it.
        for ((x, y) in listOf(2 to 2, 1077 to 2, 2 to 249, 1077 to 249, 540 to 2, 540 to 249)) {
            assertEquals("$x, $y", 255, band.getPixel(x, y) ushr 24)
            assertTrue("$x, $y", band.light(x, y) < 12)
        }
        // A disc at each side, and the name and the two lines between them.
        val side = (GlobeRenderer.BOX * StoryFrame.EARTH * 3).toInt()
        val margin = (StoryFrame.MARGIN * 3).toInt()
        assertTrue("the left disc", band.brightest(margin, 18, side, side) > 200)
        assertTrue("the right disc", band.brightest(1080 - margin - side, 18, side, side) > 200)
        for ((line, rows) in listOf("name" to (30 to 100), "date" to (110 to 150), "time" to (165 to 215))) {
            assertTrue(line, band.brightest(margin + side + 6, rows.first, 1080 - 2 * (margin + side) - 12, rows.second - rows.first) > 170)
        }
        // Nothing runs into a disc: a clear column stands at each side of the lines.
        assertTrue(band.brightest(margin + side + 2, 0, 6, 240) < 40)
        // The longest name still fits between the discs.
        for (name in (0 until 100).mapNotNull(Fractonica::helionName).filter { it.length > 9 }) {
            val drawn =
                StoryOverlay.image(StoryReading(name, "δ#10 ε#12", "100η 35ι 26λ 88ν"), StoryEarths(null, null), theme, StoryFrame.PIXELS_WIDTH)
            assertTrue(name, drawn.brightest(0, 0, margin + side, 240) < 40)
        }
    }

    // The two cameras

    /** One camera fills what is under the strip; both have a square each, the front one above. */
    @Test
    fun thePictureOfOneCameraAndOfBoth() {
        StoryStage(width = 360, height = 804).hand {
            val mixer = StoryMixer()
            fun seen(picture: Bitmap): Seen {
                mixer.begin()
                val texture = mixer.texture(GLES20.GL_TEXTURE_2D)
                mixer.load(picture, texture)
                return Seen(texture, GLES20.GL_TEXTURE_2D, StoryMixer.upsideDown, picture.width, picture.height)
            }
            val back = seen(plate(540, 960, Tint.back))
            val front = seen(plate(540, 960, Tint.front))
            fun tints(cameras: StoryCameras, back: Seen?, front: Seen?): List<Tint> {
                val picture = mixer.off(360, 804) { mixer.picture(cameras, back, front, 360, 804) }!!
                // The strip is left black, whatever is seen.
                assertEquals(listOf(Tint.Dark, Tint.Dark), listOf(2, 81).map { picture.tint(180, it) })
                return listOf(87, 441, 447, 801).map { picture.tint(180, it) }
            }
            assertEquals(List(4) { Tint.Back }, tints(StoryCameras.Back, back, front))
            assertEquals(List(4) { Tint.Front }, tints(StoryCameras.Front, back, front))
            assertEquals(listOf(Tint.Front, Tint.Front, Tint.Back, Tint.Back), tints(StoryCameras.Both, back, front))
            // Before the front camera has shown anything its square is dark.
            assertEquals(listOf(Tint.Dark, Tint.Dark, Tint.Back, Tint.Back), tints(StoryCameras.Both, back, null))
            assertNull(mixer.off(360, 804) { mixer.picture(StoryCameras.Front, back, null, 360, 804) })
            assertNull(mixer.off(360, 804) { mixer.picture(StoryCameras.Back, null, front, 360, 804) })
            assertNull(mixer.off(360, 804) { mixer.picture(StoryCameras.Both, null, null, 360, 804) })
            // A frame lying on its side fills the picture with its middle, not squeezed into it.
            assertEquals(List(4) { Tint.Back }, tints(StoryCameras.Back, seen(plate(960, 540, Tint.back, edge = 200)), null))
            mixer.close()
        }
    }

    /** The cameras are turned while the story runs: one film, without a gap, each frame with its own moment in the strip. */
    @Test
    fun theCamerasTurnWhileAStoryRuns() = runBlocking {
        val stage = StoryStage(StoryStrip(clock, theme) { a }, width = 360, height = 804)
        stage.set(hears = true, clock = System::nanoTime)
        var before = Instant.now
        val begun = AtomicInteger(0)
        val turns = listOf(StoryCameras.Back, StoryCameras.Both, StoryCameras.Front, StoryCameras.Back)
        // Both cameras run all the time, as on a phone; the sound beside them.
        val film = stage.filmed(began = { begun.incrementAndGet() }) {
            // Its encoders are open.
            hand {}
            before = Instant.now
            val first = System.nanoTime()
            for (number in 0 until 60) {
                if (number % 15 == 0) turn(turns[number / 15])
                val at = first + nanoseconds(number)
                // Slower than the film's own clock: an emulator's encoder is behind otherwise, and frames are left out.
                delay(70)
                hand {
                    frame(front, StorySide.Front, at)
                    frame(back, StorySide.Back, at)
                    sound(tone(from = number * 1600L, count = 1600), at)
                }
            }
        }!!
        kept(film.url)
        assertEquals(1, begun.get())
        // It began at its first frame.
        assertTrue("${film.start.microseconds(since = before)}", film.start.microseconds(since = before) in -100_000..3_000_000)
        val read = Read(film.url)
        assertNotNull(read.sound)
        assertEquals(2.0, read.length, 0.15)
        assertTrue("one picture for each frame of the camera that leads: ${read.moments().size}", read.moments().size > 50)
        val seen = listOf(
            0.2 to listOf(Tint.Back, Tint.Back), 0.75 to listOf(Tint.Front, Tint.Back), 1.25 to listOf(Tint.Front, Tint.Front),
            1.75 to listOf(Tint.Back, Tint.Back),
        )
        for ((at, expected) in seen) {
            val picture = read.frame(at)
            assertEquals("$at", expected,
                listOf(picture.tint(picture.width / 2, picture.height * 260 / 804), picture.tint(picture.width / 2, picture.height * 620 / 804)))
            // The strip stands over whichever camera is seen.
            assertTrue("$at: dark at the edge", picture.light(3, 3) < 24)
            assertTrue("$at: the lines",
                picture.brightest(picture.width * 100 / 360, picture.height * 8 / 804, picture.width * 160 / 360, picture.height * 68 / 804) > 120)
        }
        // The moment runs: the strip of the end is another than that of the beginning, down to the Blink.
        val (early, late) = read.frame(0.05) to read.frame(1.9)
        assertTrue(difference(early, late, rows = early.height * 58 / 804 until early.height * 74 / 804) > 0.5f)
    }

    /** An encoder that falls behind loses frames; when it has caught up the film goes on. */
    @Test
    fun aFilmGoesOnWhenItsEncoderHasCaughtUp() = runBlocking {
        val stage = StoryStage(width = 720, height = 1608)
        val film = stage.filmed {
            // Ten seconds of them, as fast as they can be drawn.
            hand { for (number in 0 until 300) frame(back, StorySide.Back, nanoseconds(number)) }
            delay(2000)
            for (number in 300 until 330) {
                hand { frame(back, StorySide.Back, nanoseconds(number)) }
                delay(100)
            }
        }!!
        val moments = Read(kept(film.url)).moments()
        note("${moments.count { it < 10_000_000 }} of 300 frames that came at once, ${moments.count { it >= 10_000_000 }} of the 30 after them")
        // More than the recorder lets the encoder be behind: it was not left with frames it waits for in vain.
        assertTrue("${moments.size}", moments.count { it >= 10_000_000 } > 12)
    }

    /** How much two pictures differ in some rows, on the average pixel. */
    private fun difference(one: Bitmap, other: Bitmap, rows: IntRange): Float {
        var sum = 0f
        for (y in rows) for (x in 0 until one.width) sum += abs(one.light(x, y) - other.light(x, y))
        return sum / (rows.count() * one.width)
    }

    /** A film nobody stops (a muted call's) ends when it is told to, and one without a frame is none. */
    @Test
    fun aFilmNobodyStopsEndsAndNothingMakesNoFilm() = runBlocking {
        val stage = StoryStage(width = 270, height = 480)
        val film = stage.filmed(lasts = { 0.5 }) {
            for (number in 0 until 30) {
                hand {
                    frame(back, StorySide.Back, nanoseconds(number))
                    // Every third frame comes a second time, late: it is let go.
                    if (number % 3 == 2) frame(back, StorySide.Back, nanoseconds(number - 1))
                }
                delay(20)
            }
        }!!
        kept(film.url)
        assertEquals(0.5, Read(film.url).length, 0.002)
        assertEquals("no frame twice", 15, Read(film.url).moments().size)

        // Its length may be reckoned from the first frame; frames dropped at its end do not shorten it, nor the story made of it.
        val gappy = stage.filmed(lasts = { 0.9 }) {
            for (number in listOf(0, 1, 2, 3, 6, 10, 15, 28)) {
                hand { frame(back, StorySide.Back, nanoseconds(number)) }
                delay(20)
            }
        }!!
        kept(gappy.url)
        assertEquals(0.9, Read(gappy.url).length, 0.002)
        val story = StoryWriter.write(appContext, gappy.url, kept(temporary("gappy.mp4")), chime = { StoryWriter.Passing(NodeChime.Rare, at = 0.45) })
        assertEquals(0.9, story.duration, 0.03)

        assertNull("nothing came", stage.filmed { delay(50) })
        // Cameras that fall silent do not leave it running for ever.
        assertNull(stage.film(lasts = { 0.1 }))
    }

    /**
     * An alarm takes the microphone and the cameras for a while: the film goes on, and what comes after stands at its own moment,
     * in picture and in sound (the owner, 2026-12-23: a story does not end by itself).
     */
    @Test
    fun aFilmOutlastsAnInterruption() = runBlocking {
        val stage = StoryStage(width = 360, height = 804)
        stage.set(hears = true, clock = null)
        // Heard and seen to 1.0; nothing at all to 2.5; seen alone to 4.0; then both again, to 5.0.
        val film = stage.filmed {
            for (number in (0 until 30) + (75 until 150)) {
                hand {
                    frame(if (number < 30) back else front, StorySide.Back, nanoseconds(number))
                    if (number < 30 || number >= 120) sound(tone(from = number * 1600L, count = 1600), nanoseconds(number))
                }
                delay(12)
            }
        }!!
        val story = StoryWriter.write(appContext, kept(film.url), kept(temporary("whole.mp4")))
        assertTrue(story.hasSound)
        for (file in listOf(film.url, story.url)) {
            val read = Read(file)
            assertEquals(5.0, read.length, 0.1)
            for ((at, tint) in listOf(0.5 to Tint.Back, 1.5 to Tint.Back, 2.6 to Tint.Front, 4.5 to Tint.Front)) {
                val picture = read.frame(at)
                assertEquals("$at", tint, picture.tint(picture.width / 2, picture.height * 600 / 804))
            }
            // In twentieths of a second: heard, silent, heard again at its own time.
            val loud = read.loudness()
            assertTrue("${loud.size}", loud.size > 95)
            assertTrue("$loud", loud.subList(2, 18).min() > 0.02f)
            assertTrue("$loud", loud.subList(24, 76).max() < 0.01f)
            assertTrue("$loud", loud.subList(84, 95).min() > 0.02f)
        }
    }

    /** A disk that is nearly full ends the film before it is spoilt: what there is of it is kept. */
    @Test
    fun aFullDiskEndsAFilmAndKeepsIt() = runBlocking {
        val room = AtomicLong(100_000_000_000)
        val stage = StoryStage(width = 360, height = 804, free = room::get)
        val film = stage.filmed {
            for (number in 0 until 40) {
                // A frame every half second: the disk is looked at every five.
                if (number == 25) room.set(400_000_000)
                hand { frame(back, StorySide.Back, nanoseconds(number, perSecond = 2)) }
                delay(20)
            }
        }!!
        assertTrue("${Read(kept(film.url)).length}", Read(film.url).length in 12.0..16.0)
        // On a disk that is full already there is none.
        assertNull(stage.filmed { hand { frame(back, StorySide.Back, 0) } })
    }

    /** Whoever filmed has gone: what was filmed goes too. */
    @Test
    fun aFilmThatIsGivenUpLeavesNoFile() = runBlocking {
        val folder = File(System.getProperty("java.io.tmpdir")!!)
        fun films() = folder.list().orEmpty().filter { it.startsWith("film-") }.toSet()
        val before = films()
        val stage = StoryStage(width = 360, height = 804)
        val film = async(Dispatchers.Default) { stage.film() }
        delay(200)
        repeat(10) { number -> stage.hand { frame(back, StorySide.Back, nanoseconds(number)) } }
        film.cancel()
        eventually("its file goes") { films() == before }
    }

    /** Whole pictures of both cameras at their own pace. How many come through is the machine's; the size is ours. */
    @Test
    fun bothCamerasAtFullSize() = runBlocking {
        val stage = StoryStage(StoryStrip(clock, theme) { a })
        val back = plate(1080, 1920, Tint.back)
        val front = plate(1080, 1920, Tint.front)
        stage.set(hears = false, clock = System::nanoTime)
        stage.turn(StoryCameras.Both)
        val film = stage.filmed {
            val first = System.nanoTime()
            for (number in 0 until 60) {
                val at = first + nanoseconds(number)
                delay(((at - System.nanoTime()) / 1_000_000).coerceAtLeast(0))
                hand {
                    frame(front, StorySide.Front, at)
                    frame(back, StorySide.Back, at)
                }
            }
        }!!
        val story = StoryWriter.write(appContext, kept(film.url), kept(temporary("story.mp4")))
        val type = Read(story.url).run { type(picture) }
        note("full size: ${story.width} × ${story.height}, ${story.frames} of 60 frames, ${story.url.length()} bytes, $type")
        assertEquals("the shape is kept", 0, story.width * StoryFrame.PIXELS_HEIGHT - story.height * StoryFrame.PIXELS_WIDTH)
        assertTrue("${story.width}", story.width >= 720)
        assertTrue("${story.frames}", story.frames > 10)
        assertEquals("the front camera above, the back one below", listOf(Tint.Front, Tint.Back),
            listOf(700, 1800).map { story.poster.tint(story.width / 2, story.height * it / 2412) })
        assertTrue(story.poster.brightest(0, 0, story.width, story.height * 250 / 2412) > 170)
    }

    // The writer

    /** The movie in the cameras' place runs the phone's whole way. */
    @Test
    fun aMovieStandsInForTheCameras() = runBlocking {
        val movie = kept(MadeMovie.make(540, 960, frames = 30, sound = false))
        val stage = StoryStage(width = 360, height = 804)
        val cameras = StoryStandIn(stage, movie)
        assertTrue(cameras.start())
        stage.turn(StoryCameras.Both)
        delay(500)
        val begun = CompletableDeferred<Unit>()
        val film = stage.filmed(began = { begun.complete(Unit) }) {
            begun.await()
            delay(1500)
        }!!
        val picture = Read(kept(film.url)).run {
            assertTrue("$length", length in 1.0..2.5)
            frame(0.5)
        }
        // The front camera's square is the movie's negative.
        val below = picture.light(picture.width / 2, picture.height * 650 / 804)
        val above = picture.light(picture.width / 2, picture.height * 300 / 804)
        assertEquals("$above $below", 255f, above + below, 24f)
        val still = stage.still(StorySide.Back)!!
        assertEquals(540 to 960, still.width to still.height)
        assertNotNull(stage.still(StorySide.Front))
        cameras.stop()
        assertNull("nothing is seen any more", stage.still(StorySide.Back))
        assertFalse("a file that is no movie stands for none",
            StoryStandIn(stage, kept(temporary("nothing.mov")).apply { writeText("not a movie") }).start())
    }

    @Test
    fun aStoryIsTheFilmLaidOutToPlayWhileItIsFetched() = runBlocking {
        val plain = kept(MadeMovie.make(540, 960, frames = 60, sound = true))
        val told = ArrayList<Double>()
        val story = StoryWriter.write(appContext, plain, kept(temporary("story.mp4"))) { told += it }
        assertEquals(Triple(540, 960, 60), Triple(story.width, story.height, story.frames))
        assertEquals(2.0, story.duration, 0.1)
        assertTrue(story.hasSound)
        assertEquals(1.0, told.last(), 0.0)
        assertEquals(told.sorted(), told)

        val read = Read(story.url)
        assertTrue(read.type(read.picture) in listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC))
        assertEquals(MediaFormat.MIMETYPE_AUDIO_AAC, read.type(read.sound))
        // Every picture as it was, at its moment.
        assertEquals(Read(plain).moments(), read.moments())
        for (at in listOf(0.0, 1.0, 1.9)) assertEquals("$at", MadeMovie.LIGHT, read.frame(at).light(270, 700), 14f)
        // The still is the first of them.
        assertEquals(540 to 960, story.poster.width to story.poster.height)
        assertEquals(MadeMovie.LIGHT, story.poster.light(270, 700), 10f)

        // The kind of file, its table, then the pictures: and nothing in it of where or with what it was filmed.
        val bytes = story.url.readBytes()
        val text = String(bytes, Charsets.ISO_8859_1)
        assertEquals("ftyp", text.substring(4, 8))
        assertTrue(text.indexOf("moov") in 1 until text.indexOf("mdat"))
        for (word in listOf("udta", "meta", "com.android", "©xyz")) assertFalse(word, word in text.substring(0, text.indexOf("mdat")))
        assertFalse("nothing is left beside it", File(story.url.path + ".part").exists())
    }

    @Test
    fun aMovieWithoutSoundOrWithoutPicture() = runBlocking {
        val silent = kept(MadeMovie.make(360, 640, frames = 12, sound = false))
        val story = StoryWriter.write(appContext, silent, kept(temporary("story.mp4")))
        assertFalse(story.hasSound)
        assertEquals(12, story.frames)

        val nothing = kept(temporary("nothing.mov")).apply { writeText("not a movie") }
        val out = kept(temporary("none.mp4"))
        val failure = runCatching { StoryWriter.write(appContext, nothing, out) }.exceptionOrNull()
        assertEquals("the movie has no picture", (failure as StoryWriter.Failure).said)
        assertFalse(out.exists())
        assertNull(StoryWriter.look(nothing))
    }

    // The sound at a node

    @Test
    fun theTwoSoundsAreShortAndLoudEnough() {
        for (chime in NodeChime.entries) {
            val samples = chime.samples(appContext, 48_000)
            assertTrue("$chime ${samples.size}", samples.size in 4_800..96_000)
            assertTrue("$chime", samples.maxOf(::abs) > 0.3f)
        }
    }

    /** It is laid over what was heard at its place, and the rest is left as it was. */
    @Test
    fun theSoundOfANodeIsLaidOverWhatWasHeard() = runBlocking {
        for (heard in listOf(true, false)) {
            val plain = kept(MadeMovie.make(360, 640, frames = 90, sound = heard))
            val (without, with) = listOf(null, NodeChime.Epic).map { chime ->
                val story = StoryWriter.write(appContext, plain, kept(temporary("story.mp4")), chime = { length ->
                    assertEquals(3.0, length, 0.1)
                    chime?.let { StoryWriter.Passing(it, at = 1.5) }
                })
                assertEquals(heard || chime != null, story.hasSound)
                assertEquals(3.0, story.duration, 0.1)
                story
            }
            val before = if (heard) Read(without.url).loudness() else List(60) { 0f }
            val after = Read(with.url).loudness()
            assertTrue("${after.size}", after.size > 55)
            for (part in 1 until 28) assertEquals("$heard, before: $part", before[part], after[part], 0.02f)
            assertTrue("$heard: it is heard as the node passes: $after", (30 until 36).maxOf { after[it] - before[it] } > 0.05f)

            // To the millisecond: the encoder begins with two pieces of nothing, which are left out.
            if (!heard) {
                val (samples, rate) = Read(with.url).samples()
                val chime = NodeChime.Epic.samples(appContext, rate)
                val loud = chime.maxOf(::abs) * NodeChime.LEVEL * 0.1f
                val ownStart = chime.indexOfFirst { abs(it) * NodeChime.LEVEL > loud }
                val late = (samples.indexOfFirst { abs(it) > loud } - ownStart - 1.5 * rate) / rate * 1000
                assertEquals("milliseconds after its place", 0.0, late, 3.0)
            }
        }
    }

    // The journal

    private suspend fun journal(): JournalModel = withContext(Dispatchers.Main) { JournalModel(JournalSource.Empty, a, appContext, main) }

    /** The journal finds the node that passes in a story by itself. */
    @Test
    fun aStoryFilmedOverANodeHasItsSound() = runBlocking {
        val node = NodeAlarms.upcoming(clock, after = a, count = 1, quiet = QuietHours(isOn = false), zone = utc).single()
        val journal = journal()
        for ((before, sounds) in listOf(0.5 to true, 5.0 to false)) {
            val plain = MadeMovie.make(360, 640, frames = 30, sound = false)
            val made = journal.addStory(plain, start = StoryFrame.moment(node.instant, after = -before), clock)!!
            assertEquals("$before", sounds, Read(journal.files.localURL(made.first())!!).sound != null)
        }
    }

    @Test
    fun theJournalKeepsAStoryWithItsStillAndNotThePlainMovie() = runBlocking {
        val journal = journal()
        val plain = MadeMovie.make(540, 960, frames = 30, sound = true)
        val blobs = journal.addStory(plain, start = a, clock) ?: throw AssertionError(journal.problem)
        val (video, poster) = blobs
        assertEquals(listOf("video", "poster"), blobs.map { it.role })
        assertEquals("video/mp4", video.type)
        assertEquals(540 to 960, video.width to video.height)
        assertEquals(1.0, video.duration!!, 0.1)
        assertEquals(poster.hash, video.poster)
        assertEquals("image/jpeg", poster.type)
        assertEquals(540 to 960, poster.width to poster.height)
        // Both are among the journal's own files, named by their bytes.
        val file = journal.files.localURL(video)!!
        assertEquals("mp4", file.extension)
        assertEquals(video.hash, SHA256Text.hex(ofFileAt = file))
        assertEquals(video.size, file.length())
        assertNotNull(journal.files.localURL(poster))
        assertEquals(file, journal.file(video))
        assertFalse("the clean footage is not kept", plain.exists())

        // The entry bears the moment the filming began, whenever it is saved.
        val later = Instant(a.microseconds + 90_000_000)
        withContext(Dispatchers.Main) {
            assertTrue(journal.save(EntryDraft(blobs = blobs, time = a), later, utc))
            journal.activate()
        }
        eventually("it is among the entries") { journal.entries.size == 1 }
        val record = journal.entries.first().record
        assertEquals(RecordTime.seconds(a), record.time, 0.0)
        assertEquals(RecordTime.seconds(later), record.created, 0.0)
        assertEquals(blobs, record.blobs)

        // A story filmed and not kept leaves no file; the kept one's stay.
        val dropped = journal.addStory(MadeMovie.make(360, 640, frames = 12, sound = false), start = later, clock)!!
        assertNotEquals(video.hash, dropped[0].hash)
        assertNotNull(journal.files.localURL(dropped[0]))
        journal.forgetStory(dropped)
        eventually("its files go") { dropped.all { journal.files.localURL(it) == null } }
        journal.forgetStory(listOf(BlobRef("a", "image/heic", 1, "photo")))
        assertTrue(blobs.all { journal.files.localURL(it) != null })

        // A movie that cannot be read leaves a word of why, and nothing else.
        val broken = temporary("broken.mov").apply { writeText("not a movie") }
        assertNull(journal.addStory(broken, start = a, clock))
        assertEquals("The story could not be written: the movie has no picture", journal.problem)
        assertFalse(broken.exists())
        withContext(Dispatchers.Main) { journal.rest() }
    }

    // Playing

    @Test
    fun aStoryPlaysToItsEndAndStandsAtItsBeginningAgain() = runBlocking {
        val movie = kept(MadeMovie.make(360, 640, frames = 45, sound = false))
        val nothing = kept(temporary("nothing.mp4")).apply { writeText("not a movie") }
        withContext(Dispatchers.Main) {
            val playback = StoryPlayback(appContext, main)
            // Nothing is open: nothing happens.
            playback.toggle()
            assertFalse(playback.isPlaying)
            // Somewhere to show its picture: without one the system's player stands still.
            val screen = ImageReader.newInstance(360, 640, ImageFormat.PRIVATE, 3)
            screen.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, StoryStage.queue)
            playback.show(screen.surface)
            playback.open(movie)
            assertTrue(playback.isOpen)
            assertFalse(playback.isPlaying)
            playback.toggle()
            assertTrue(playback.isPlaying)
            eventually("it runs") { playback.part > 0.2f }
            // A press stops it where it is, and another plays on.
            playback.toggle()
            assertFalse(playback.isPlaying)
            assertTrue(playback.part > 0)
            playback.toggle()
            eventually("it ends") { !playback.isPlaying }
            assertEquals(0f, playback.part)
            assertFalse(playback.hasFailed)
            assertEquals(360f, playback.size?.width)
            // A file that is no movie says so.
            playback.open(nothing)
            playback.toggle()
            eventually("it says so") { playback.hasFailed }
            assertFalse(playback.isPlaying)
            playback.close()
            assertFalse(playback.isOpen || playback.hasFailed)
            screen.close()
        }
    }
}
