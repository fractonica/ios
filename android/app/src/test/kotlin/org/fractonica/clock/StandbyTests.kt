package org.fractonica.clock

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.calls.CallEntry
import org.fractonica.clock.calls.CallOutcome
import org.fractonica.clock.calls.CallPicture
import org.fractonica.clock.calls.CallSession
import org.fractonica.clock.calls.CallShelf
import org.fractonica.clock.calls.callNow
import org.fractonica.clock.calls.deviceName
import org.fractonica.clock.fleet.FleetDemo
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.screens.standby.SaverPlace
import org.fractonica.clock.screens.standby.SaverRenderer
import org.fractonica.clock.screens.standby.StandbyReading
import org.fractonica.clock.standby.ClickTrack
import org.fractonica.clock.standby.SaverModel
import org.fractonica.clock.standby.SaverShowing
import org.fractonica.clock.standby.SaverVariant
import org.fractonica.clock.standby.StandbyModel
import org.fractonica.clock.standby.StandbySettings
import org.fractonica.clock.standby.StandbyShot
import org.fractonica.clock.standby.StandbyShots
import org.fractonica.clock.standby.StandbyTrouble
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

/**
 * Standby and the screen saver (docs/design/standby.md), with made-up cameras and a clock the test sets: nothing clicks, nothing
 * is filmed.
 */
class StandbyTests {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneId.of("UTC")
    private val noQuiet = QuietHours(isOn = false)
    private val all = NodeKind.entries.toSet()

    private fun moved(instant: Instant, seconds: Double) = StoryFrame.moment(instant, after = seconds)

    private fun shots(count: Int, events: Set<NodeKind> = all): List<StandbyShot> =
        generateSequence(StandbyShots.next(clock, a, events, noQuiet, utc)) { StandbyShots.next(clock, it.node.instant, events, noQuiet, utc) }
            .take(count).toList()

    /** All of it on one thread, as the app has it on its main one. What still runs at the end is ended. */
    private fun world(now: Instant, body: suspend CoroutineScope.(MadeWorld) -> Unit) = runBlocking<Unit> {
        val work = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            work.body(MadeWorld(work, now))
        } finally {
            work.cancel()
        }
    }

    // Which, and when

    @Test
    fun theFourPointsOfAHelionComeInTurnWithTheFilmAboutThem() {
        val many = shots(9)
        val turn = listOf(NodeKind.Start, NodeKind.Peak, NodeKind.Node, NodeKind.Valley)
        assertEquals(turn + turn + NodeKind.Start, many.map { it.node.kind })
        for (shot in many) {
            val points = clock.points(Level.helion, index = shot.node.helion)
            val own = mapOf(
                NodeKind.Start to points.start, NodeKind.Peak to points.peak, NodeKind.Node to points.node, NodeKind.Valley to points.valley)
            assertEquals(shot.node.id, own[shot.node.kind], shot.node.instant)
            // The event stands in the film's middle, and the countdown is as long as either half.
            assertEquals("1λ", clock.span(shot.films, shot.node.instant).text())
            assertEquals("1λ", clock.span(shot.node.instant, shot.ends).text())
            assertEquals("1λ", clock.span(shot.counts, shot.films).text())
        }
        assertEquals(List(4) { NodeKind.Valley }, shots(4, setOf(NodeKind.Valley)).map { it.node.kind })
        assertNull(StandbyShots.next(clock, a, emptySet(), noQuiet, utc))
        // One that was filmed or let pass is not begun again; the quiet hours hold here too.
        assertEquals(many[1], StandbyShots.next(clock, a, all, noQuiet, utc, done = many[0].node.id))
        val quiet = QuietHours(isOn = true, from = 0, to = 23)
        StandbyShots.next(clock, a, setOf(NodeKind.Start), quiet, utc)?.let { assertFalse(quiet.holds(it.node.rings, utc)) }
        assertEquals(listOf("Ascent", "Peak", "Descent", "Valley"), NodeKind.entries.map { it.way })
    }

    @Test
    fun theCountdownRunsFromSixtyFiveBlinksToOne() {
        for (shot in shots(4)) {
            val ticks = StandbyShots.ticks(clock, shot)
            assertEquals(65, ticks.size)
            assertEquals(shot.counts, ticks.first())
            for ((index, tick) in ticks.withIndex()) {
                assertEquals("${shot.node.id} $index", 65 - index, StandbyShots.blinks(clock, to = shot.films, from = moved(tick, 0.15)))
            }
            assertEquals(0, StandbyShots.blinks(clock, to = shot.films, from = shot.films))
        }
    }

    @Test
    fun theClicksStandWhereTheBlinksBeginAndAreSoft() {
        val shot = shots(1)[0]
        val samples = ClickTrack.samples(clock, shot)
        val lasts = ClickTrack.seconds(shot.counts, shot.films)
        assertEquals(lasts, samples.size.toDouble() / ClickTrack.RATE, 0.001)
        fun loudest(from: Int, until: Int) = (from until min(until, samples.size)).maxOfOrNull { abs(samples[it].toInt()) } ?: 0
        assertTrue(loudest(0, samples.size) <= (ClickTrack.LEVEL * 32_767).toInt() + 1)
        var from = 0
        val ticks = StandbyShots.ticks(clock, shot)
        for (tick in ticks) {
            val first = (ClickTrack.seconds(shot.counts, tick) * ClickTrack.RATE).roundToInt()
            // Silent up to the click, and then it sounds.
            if (from > 0) assertEquals(0, loudest(min(from + ClickTrack.click.size, first), first))
            assertTrue(loudest(first, first + 100) > 1_000)
            from = first
        }
        assertEquals(65, ticks.size)
        // Nothing sounds as the film begins.
        assertEquals(0, loudest(samples.size - 200, samples.size))
    }

    @Test
    fun whatIsSetIsReadBackAndUnknownEventsAreLeftOut() {
        assertEquals(StandbySettings(isOn = false, events = setOf(NodeKind.Start, NodeKind.Node)), StandbySettings())
        val set = StandbySettings(isOn = true, events = setOf(NodeKind.Peak, NodeKind.Valley))
        assertEquals(set, StandbySettings.parse(set.text))
        // Swift's words: what one app wrote the other reads.
        assertEquals("""{"events":["peak","valley"],"isOn":true}""", set.text)
        assertEquals(StandbySettings(true, setOf(NodeKind.Peak)), StandbySettings.parse("""{"isOn":true,"events":["peak","eclipse"]}"""))
        assertEquals(StandbySettings(), StandbySettings.parse("{}"))
        // Without a camera it cannot stand switched on.
        val none = StandbyModel(clock, isOffered = false)
        none.setOn(true)
        assertFalse(none.isOn)
    }

    // One capture

    @Test
    fun itCountsThenFilmsByItselfRoundTheEvent() = shots(2)[1].let { shot ->
        world(moved(shot.films, -0.2)) { world ->
            val call = world.session(shot.node)
            call.open(CallSession.Start.Standby(shot))
            assertEquals(CallSession.Phase.Counting, call.phase)
            assertFalse(world.isRinging)
            eventually { call.picture == CallPicture.Ready }
            assertEquals("nobody is there to be asked", listOf(false), world.cameras.asked)
            assertFalse(world.cameras.hasFilmed)
            world.now = shot.films
            eventually { call.phase == CallSession.Phase.Filming }
            assertEquals(listOf(CallOutcome.Standby), world.taken)
            assertNull("no click is in the film", world.counted.last())
            assertEquals(shot, world.counted.first())
            assertEquals(ClickTrack.seconds(shot.films, shot.ends), world.cameras.lasts!!(Instant.now), 0.5)
            world.cameras.stopFilming()
            eventually { world.over == listOf(CallOutcome.Standby) }
            assertEquals(listOf(shot.node to CallOutcome.Standby), world.entries.map { it.node to it.outcome })
            assertEquals(listOf("reel", null), world.entries[0].blobs.map { it.name })
            assertEquals(1, world.cameras.stops)
        }
    }

    @Test
    fun comeLateItFilmsToTheSameEndOrLetsItPass() = shots(1)[0].let { shot ->
        world(moved(shot.node.instant, -5.0)) { world ->
            val call = world.session(shot.node)
            call.open(CallSession.Start.Standby(shot))
            eventually { call.phase == CallSession.Phase.Filming }
            assertEquals(ClickTrack.seconds(shot.node.instant, shot.ends) + 5, world.cameras.lasts!!(Instant.now), 0.5)
            call.hangUp()
            eventually { world.over == listOf(CallOutcome.Standby) }
            // Hardly anything of it is left: it passes.
            world.now = moved(shot.ends, -0.5)
            world.session(shot.node).open(CallSession.Start.Standby(shot))
            eventually { world.over == listOf(CallOutcome.Standby, null) }
            assertFalse(world.cameras.hasFilmed)
        }
    }

    @Test
    fun oneIsLetPassAndNothingIsWritten() = shots(1)[0].let { shot ->
        world(moved(shot.films, -10.0)) { world ->
            val call = world.session(shot.node)
            call.open(CallSession.Start.Standby(shot))
            eventually { call.picture == CallPicture.Ready }
            call.letPass()
            eventually { world.over == listOf(null) }
            assertNull(call.trouble)
            assertTrue(world.entries.isEmpty())
            assertFalse(world.cameras.hasFilmed)
            assertEquals(1, world.cameras.stops)
            assertNull(world.counted.last())
        }
    }

    @Test
    fun nothingWaitsForAPressWhereNobodyIs() = shots(1)[0].let { shot ->
        world(moved(shot.films, -10.0)) { world ->
            for ((index, both) in listOf(CallPicture.Refused to StandbyTrouble.Refused, CallPicture.None to StandbyTrouble.NoCamera).withIndex()) {
                world.cameras.picture = both.first
                val call = world.session(shot.node)
                call.open(CallSession.Start.Standby(shot))
                eventually { world.over.size == index + 1 }
                assertEquals(both.second, call.trouble)
            }
            assertTrue(world.entries.isEmpty())
            // Not kept: it stays on the shelf for the next launch, and no page waits.
            val folder = createTempDirectory("fx-shelf").toFile()
            try {
                world.shelf = CallShelf(folder)
                world.cameras.picture = CallPicture.Ready
                world.keeps = false
                world.now = shot.films
                val call = world.session(shot.node)
                call.open(CallSession.Start.Standby(shot))
                eventually { call.phase == CallSession.Phase.Filming }
                call.hangUp()
                eventually { world.over.size == 3 }
                assertEquals(StandbyTrouble.NotKept, call.trouble)
                assertEquals(listOf(shot.node to CallOutcome.Standby), world.shelf.waiting(clock).map { it.entry.node to it.entry.outcome })
            } finally {
                folder.deleteRecursively()
            }
        }
    }

    // All of them

    @Test
    fun inStandbyNothingRingsAndTheChosenEventIsCaptured() = world(a) { world ->
        val four = shots(4)
        world.standby.setOn(true)
        world.standby.set(NodeKind.Start, false)
        assertEquals(setOf(NodeKind.Node), world.standby.settings.events)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { calls.log.since == a && world.standby.next == four[2] }
        // The Helion's beginning would ring: it passes in silence, and is not missed.
        world.now = four[0].node.rings
        calls.look()
        assertNull(calls.session)
        world.now = moved(four[0].node.ends, 1.0)
        calls.look()
        // Nothing yet at the Peak, which was not chosen.
        world.now = four[1].films
        calls.look()
        assertNull(calls.session)
        // The Descent, from its countdown on.
        world.now = four[2].counts
        calls.look()
        val call = calls.session!!
        assertEquals(CallSession.Phase.Counting, call.phase)
        assertEquals(listOf(StoryCameras.Front), world.wanted)
        eventually { call.picture == CallPicture.Ready }
        world.now = four[2].films
        eventually(30) { call.phase == CallSession.Phase.Filming }
        assertEquals(CallOutcome.Standby, calls.log[four[2].node]?.outcome)
        call.hangUp()
        eventually { calls.session == null }
        assertEquals("the screen saver, and not the journal", 1 to 0, world.savers to world.shown)
        assertEquals(NodeKind.Node, world.standby.next?.node?.kind)
        assertTrue(world.standby.next!!.node.instant > four[2].node.instant)
        world.now = moved(four[3].node.instant, 1.0)
        calls.sweepMissed()
        delay(80)
        assertEquals(listOf(CallOutcome.Standby), world.entries.map { it.outcome })
        assertFalse(world.isRinging)
        calls.rest()
    }

    @Test
    fun leftInTheCountdownItIsNotDoneWith() = world(a) { world ->
        val shot = shots(1)[0]
        world.standby.setOn(true)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { world.standby.next == shot }
        world.now = moved(shot.counts, 2.0)
        calls.look()
        assertEquals(CallSession.Phase.Counting, calls.session?.phase)
        // The app leaves the front: the system rings that node, as without standby.
        calls.rest()
        eventually { calls.session == null }
        assertNull(calls.log[shot.node])
        assertEquals(0, world.savers)
        // Back in time, it counts on; pressed away, it is over.
        calls.activate()
        eventually { calls.session?.phase == CallSession.Phase.Counting }
        calls.session?.letPass()
        eventually { calls.session == null }
        calls.look()
        assertNull(calls.session)
        assertNotEquals(shot, world.standby.next)
        calls.rest()
    }

    @Test
    fun aNodeTheSystemRangBeforeRingsOnAndCanBeAnswered() = world(a) { world ->
        val shot = shots(1)[0]
        world.standby.setOn(true)
        val calls = world.model(clock, utc)
        world.now = moved(shot.node.instant, 1.0)
        assertTrue(calls.open(shot.node, CallSession.Start.Ringing))
        calls.activate()
        delay(80)
        assertEquals(CallSession.Phase.Ringing, calls.session?.phase)
        assertNull("not marked as passed", calls.log[shot.node])
        calls.session?.decline()
        eventually { calls.session == null }
        calls.rest()
    }

    @Test
    fun switchedOffWhatIsStillToRingRingsAgain() = world(a) { world ->
        val shot = shots(1)[0]
        world.standby.setOn(true)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { world.standby.next == shot }
        world.standby.setOn(false)
        world.now = shot.node.rings
        calls.standbyChanged()
        assertEquals(CallSession.Phase.Ringing, calls.session?.phase)
        calls.session?.decline()
        eventually { calls.session == null }
        calls.rest()
    }

    @Test
    fun itsEntryBearsTheDevicesName() = world(a) {
        val shot = shots(2)[1]
        val journal = JournalModel(JournalSource.Empty, a, context = null, scope = this)
        assertTrue(journal.keep(CallEntry(shot.node, CallOutcome.Standby, "🦑"), shot.ends, utc, title = "pocket"))
        journal.activate()
        eventually { journal.entries.size == 1 }
        val data = journal.entries[0].record.data
        assertEquals("pocket", data["title"]?.string)
        assertEquals("peak", data["capture"]?.`object`?.get("boundary")?.string)
        assertEquals("standby", data["capture"]?.`object`?.get("outcome")?.string)
        journal.rest()
        assertEquals(FleetDemo.thisDevice, launched("--t", VECTOR_A).deviceName)
    }

    @Test
    fun aPinnedLaunchCountsDownToItsCapture() {
        val model = launched("--t", VECTOR_A, "--zone", "UTC", "--call", "count", "--journal", "empty")
        val shot = model.pinnedShot!!
        assertEquals(shots(1, setOf(NodeKind.Start, NodeKind.Node))[0], shot)
        assertTrue(model.callNow >= shot.counts && model.callNow < shot.films)
        assertFalse(model.saver.isUp)
        assertNull(launched("--t", VECTOR_A, "--call", "ring").pinnedShot)
        val shown = launched("--t", VECTOR_A, "--zone", "UTC", "--standby", "on", "--saver", "flower")
        assertTrue(shown.standby.isOn && shown.saver.isUp)
        assertEquals(SaverVariant.Flower, shown.saver.showing(3).variant)
        val reading = StandbyReading.read(shown.standby, "pocket", clock, a)
        assertEquals(listOf("ON", "35η David, Ascent", "pocket"), listOf(reading.state, reading.next, reading.name))
        assertEquals(clock.span(a, shot.films).text(maxParts = 2), reading.filmsIn)
        assertTrue("65ν" in reading.what)
        assertNull(LaunchArguments.parse("--saver clock").saver)
    }

    // The screen saver

    @Test
    fun eachFaceComesToEveryPlaceAndStaysOnTheDisplay() {
        val places = SaverShowing.places.size
        val round = List(SaverVariant.entries.size * places, SaverShowing::at)
        for (variant in SaverVariant.entries) {
            assertEquals(variant.rawValue, places, round.filter { it.variant == variant }.map { it.x to it.y }.toSet().size)
        }
        for ((one, next) in round.zipWithNext()) {
            assertNotEquals(one.variant, next.variant)
            assertNotEquals(one.y, next.y)
        }
        for (display in listOf(Size(393f, 759f), Size(360f, 640f), Size(412f, 915f), Size(1_280f, 800f), Size(1_024f, 1_366f))) {
            for (showing in round) {
                val place = SaverPlace.of(showing, display)
                val frame = SaverRenderer.size(showing.variant, place.wide).let { size ->
                    Rect(
                        place.center.x - size.width * place.scale / 2, place.center.y - size.height * place.scale / 2,
                        place.center.x + size.width * place.scale / 2, place.center.y + size.height * place.scale / 2)
                }
                assertTrue("$display $showing", frame.left >= 0 && frame.top >= 0 && frame.right <= display.width && frame.bottom <= display.height)
                assertAtLeast(0.6f, max(frame.width / display.width, frame.height / display.height), "$display $showing")
            }
        }
    }

    @Test
    fun itComesBackWhenNobodyTouchedTheDisplayForAWhile() = runBlocking {
        val work = CoroutineScope(coroutineContext + SupervisorJob())
        val saver = SaverModel(idle = 200.milliseconds, work)
        var isFree = false
        saver.mayStart = { isFree }
        saver.comesBack(true)
        delay(500)
        assertFalse("something is filmed", saver.isUp)
        isFree = true
        eventually { saver.isUp }
        saver.end()
        assertFalse(saver.isUp)
        eventually { saver.isUp }
        saver.end()
        saver.comesBack(false)
        delay(500)
        assertFalse(saver.isUp)
        work.cancel()
    }

    /** Waits until `holds` does, for some ten seconds or as many as given. */
    private suspend fun eventually(seconds: Int = 10, holds: () -> Boolean) {
        repeat(seconds * 100) {
            if (holds()) return
            delay(10)
        }
        throw AssertionError("it never came to hold")
    }
}
