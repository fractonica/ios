package org.fractonica.clock

import androidx.compose.ui.geometry.Size
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeRank
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.calls.CallOutcome
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.stories.NodeChime
import org.fractonica.clock.stories.PictureCodec
import org.fractonica.clock.stories.SoundCodec
import org.fractonica.clock.stories.SoundLine
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StoryReading
import org.fractonica.clock.stories.removing
import org.fractonica.clock.stories.shown
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.link.records.BlobRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * Stories, as far as they need no Android: the words in the strip, the frame's shape, the sound's line. The film itself is
 * `StoryFilmTests`' matter.
 */
class StoryTests {
    private val clock = Catalogue.saros141
    private val a = vectorA

    // The strip

    @Test
    fun theStripSaysTheMomentInTheCoresWords() {
        val reading = StoryReading.read(clock, a)!!
        assertEquals(StoryReading("Jesse", "δ#2 ε#7", "34η 29ι 8λ 8ν"), reading)
        assertEquals("Jesse, δ#2 ε#7, 34η 29ι 8λ 8ν", reading.spoken)
        // No Earth in it, in any mode.
        assertFalse(":" in reading.spoken)
        // It is another a Blink later, and each frame bears its own.
        assertEquals(1_500_000L, StoryFrame.moment(a, after = 1.5).microseconds(since = a))
        val passed = (0 until 60).map { StoryReading.read(clock, StoryFrame.moment(a, after = it / 30.0)) }.distinct()
        assertTrue("two seconds pass through several Blinks: ${passed.size}", passed.size > 5)
        // Outside the catalogue there is nothing to say.
        assertNull(StoryReading.read(clock, RecordTime.instant(-30_000_000_000.0)))
    }

    /** A strip and two squares, whole under the phone's own camera (the owner, 2026-12-23). */
    @Test
    fun aStoryLiesWholeUnderThePhonesCamera() {
        val story = Size(StoryFrame.PIXELS_WIDTH.toFloat(), StoryFrame.PIXELS_HEIGHT.toFloat())
        assertEquals(Size(360f, 804f), StoryFrame.size)
        assertClose(StoryFrame.size.height / StoryFrame.size.width, story.height / story.width, 0f)
        assertEquals(252, StoryFrame.strip(StoryFrame.PIXELS_HEIGHT))
        assertEquals("two squares", 2 * StoryFrame.PIXELS_WIDTH, StoryFrame.PIXELS_HEIGHT - 252)
        for ((width, height, top) in listOf(Triple(402f, 874f, 62f), Triple(393f, 852f, 59f), Triple(412f, 915f, 24f), Triple(375f, 667f, 0f))) {
            val phone = Size(width, height)
            val place = StoryFrame.place(story, on = phone, top = top)
            assertAtLeast(top - 0.001f, place.top)
            assertAtMost(phone.height + 0.001f, place.bottom)
            assertAtLeast(-0.001f, place.left)
            assertClose(phone.width / 2, place.center.x)
            assertClose(story.height / story.width, place.height / place.width)
            if (top > 0) assertAtLeast(0.89f, place.width / phone.width, "nearly as wide as the phone")
        }
        // On a tablet it is as tall as the display.
        assertClose(796f, StoryFrame.place(story, on = Size(1180f, 820f), top = 24f).height)
        // A story filmed before in the shape of the screen still fills it.
        val phone = Size(402f, 874f)
        val before = StoryFrame.place(Size(886f, 1920f), on = phone, top = 62f)
        assertTrue("$before",
            before.left <= 0.001f && before.top <= 0.001f && before.right >= phone.width - 0.001f && before.bottom >= phone.height - 0.001f)
        // Any other shape is shown whole, in the middle.
        val old = StoryFrame.place(Size(1080f, 1920f), on = phone, top = 62f)
        assertClose(402f, old.width)
        assertClose(437f, old.center.y)
        assertClose(402f * 16 / 9, old.height)
        val wide = StoryFrame.place(Size(1280f, 720f), on = phone, top = 62f)
        assertClose(402f, wide.width)
        assertClose(402f * 9 / 16, wide.height)
    }

    /** Nothing says how long a story may run; how long it runs is said by the core. */
    @Test
    fun howLongAStoryRunsIsTheCores() {
        val end = clock.instant(byStepping = Unit.Flavon, by = 1, from = a)
        assertEquals(end.microseconds(since = a) / 1_000_000.0, StoryFilming.flavon(clock, from = a), 1e-6)
        for (seconds in listOf(0.9, 45.0, 3_600.0)) {
            val now = StoryFrame.moment(a, after = seconds)
            val said = StoryFilming.ran(clock, from = a, to = now)
            assertEquals(clock.span(a, now).text(maxParts = 2), said)
            assertTrue(said.isNotEmpty())
        }
        assertEquals("", StoryFilming.ran(clock, from = a, to = a))
        // Where there is no camera and no movie stands in for one, its mark is not in the journal.
        assertFalse(StoryFilming.isOffered(launched("--t", VECTOR_A, "--journal", "empty")))
        assertTrue(StoryFilming.isOffered(launched("--t", VECTOR_A, "--journal", "empty", "--story-film", "/tmp/a.mp4")))
    }

    @Test
    fun theCamerasLastUsedAreKept() {
        // A pinned launch begins with both, and keeps nothing.
        val model = launched("--t", VECTOR_A, "--journal", "empty")
        assertEquals(StoryCameras.Both, model.storyCameras)
        model.storyCameras = StoryCameras.Front
        assertEquals(StoryCameras.Both, launched("--t", VECTOR_A, "--journal", "empty").storyCameras)
        assertEquals(listOf("Back", "Both", "Front"), StoryCameras.entries.map { it.word })
        assertEquals(StoryCameras.entries, StoryCameras.entries.map { StoryCameras.of(it.rawValue) })
    }

    // The file

    @Test
    fun theSoundStandsAtItsOwnMoment() {
        val given = ArrayList<Pair<Boolean, Int>>()
        val line = SoundLine(rate = 1000) { samples, count -> given += (samples != null) to count }
        fun heard(at: Double, count: Int = 100) = line.hear(ShortArray(count) { 1 }, at)
        // What was heard before the first frame is not in the film; what comes a little into it has silence before it.
        heard(-0.05)
        assertEquals(0L, line.length)
        heard(0.02)
        assertEquals(listOf(false to 20, true to 100), given)
        // The next one follows at once, though its time is a little off; one that comes twice is let go.
        heard(0.13)
        heard(0.13)
        assertEquals(220L, line.length)
        // An alarm takes the microphone: after half a second of picture the silence is written, and what is heard after stands at its place.
        line.follow(picture = 0.6)
        assertEquals(220L, line.length)
        line.follow(picture = 2.5)
        assertEquals(2_500L, line.length)
        heard(2.4)
        assertEquals("silence stands there already", 2_500L, line.length)
        heard(4.0)
        assertEquals(4_100L, line.length)
        assertEquals(4_100, given.sumOf { it.second })
        assertTrue(given.all { it.second <= 1000 })
    }

    /** The encoder begins with two pieces of nothing: the third is the sound's first. */
    @Test
    fun thePiecesOfTheSoundAreCounted() {
        assertEquals(listOf(null, null, 0L, 21_333L, 42_666L), (0L until 5L).map { SoundCodec.time(it, rate = 48_000) })
        // An hour of them stands where it should.
        assertEquals(3_600_000_000L, SoundCodec.time(2 + 48_000L * 3_600 / 1024, rate = 48_000))
    }

    @Test
    fun anEncoderThatRefusesTheWholeSizeIsAskedForTheSameShape() {
        val sizes = PictureCodec.sizes(StoryFrame.PIXELS_WIDTH, StoryFrame.PIXELS_HEIGHT)
        assertEquals(1080 to 2412, sizes.first())
        assertTrue(sizes.size > 3)
        assertTrue(sizes.all { (width, height) -> width % 2 == 0 && height % 2 == 0 && width * 2412 == height * 1080 })
        assertEquals(sizes.sortedByDescending { it.first }, sizes)
        assertAtLeast(360f, sizes.last().first.toFloat())
        assertEquals(listOf(30 to 40, 24 to 32, 18 to 24, 12 to 16), PictureCodec.sizes(30, 40).take(4))
    }

    // The node

    /** A Helion's node has one sound, a longer period's another. */
    @Test
    fun theTwoSoundsOfANode() {
        for (rank in NodeRank.entries) assertEquals(if (rank == NodeRank.Helion) NodeChime.Rare else NodeChime.Epic, NodeChime.of(rank))
    }

    @Test
    fun theNodeThatPassesInAStoryIsFound() {
        val node = node()
        fun passing(from: Double, to: Double) =
            NodeAlarms.passing(clock, from = StoryFrame.moment(node.instant, after = from), to = StoryFrame.moment(node.instant, after = to))
        assertEquals(node, passing(-1.0, 1.0))
        assertNull(passing(-3.0, -1.0))
        assertNull(passing(0.0, 1.0))
    }

    @Test
    fun anEntryAtANodeSaysSoAsTheOldJournalDid() {
        val node = node()
        val capture = JournalModel.capture(of = node)
        assertEquals(RecordTime.seconds(node.instant), capture["at"]?.number)
        assertEquals(node.rank.rawValue, capture["level"]?.string)
        assertEquals(node.kind.rawValue, capture["boundary"]?.string)
        assertEquals(node.rank.rarity, capture["rarity"]?.string)
        assertNull(capture["outcome"])
        val missed = JournalModel.capture(of = node, outcome = CallOutcome.Missed)
        assertEquals("common", missed["rarity"]?.string)
        assertEquals("missed", missed["outcome"]?.string)
    }

    private fun node(): HelionNode =
        NodeAlarms.upcoming(clock, after = a, count = 1, quiet = QuietHours(isOn = false), zone = ZoneId.of("UTC")).single()

    // The entry

    @Test
    fun aVideoIsShownWithItsStillAndTheStillNotByItself() {
        val photo = BlobRef("a", "image/heic", 1, "photo")
        val still = BlobRef("p", "image/heic", 1, "poster")
        val video = BlobRef("v", "video/mp4", 9, "video", poster = "p")
        val old = BlobRef("o", "video/quicktime", 9, "video", poster = "q")
        // Named by a video, whatever its role.
        val oldStill = BlobRef("q", "image/jpeg", 1, "photo")
        val alone = BlobRef("w", "video/mp4", 9, "video")
        val shown = listOf(photo, video, still, old, oldStill, alone).shown
        assertEquals(listOf(photo, video, old, alone), shown.map { it.blob })
        assertEquals(listOf(null, still, oldStill, null), shown.map { it.poster })
        assertEquals(listOf(false, true, true, true), shown.map { it.isVideo })
        // Taking a video out takes its still with it; a photo goes alone.
        assertEquals(listOf(photo), listOf(photo, video, still).removing(video))
        assertEquals(listOf(video, still), listOf(photo, video, still).removing(photo))
        assertTrue(emptyList<BlobRef>().shown.isEmpty())
        // A name that says which camera it was is its caption; a story's own name says nothing.
        val names = listOf("front@-1", "cam-one", "reel", "call", "IMG_1.jpg", null)
        assertEquals(listOf("front", "cam-one", null, null, null, null), names.map { listOf(photo.copy(name = it)).shown.single().caption })
    }
}
