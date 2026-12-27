package org.fractonica.clock

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.alarms.AlarmModel
import org.fractonica.clock.alarms.AlarmPermission
import org.fractonica.clock.alarms.AlarmSettings
import org.fractonica.clock.alarms.AlarmsPage
import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.MemoryAlarmCentre
import org.fractonica.clock.alarms.MemoryRingingAlarms
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.NodePress
import org.fractonica.clock.alarms.NodeRank
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.alarms.RingGroup
import org.fractonica.clock.alarms.RingTone
import org.fractonica.clock.alarms.RingingPermission
import org.fractonica.clock.calls.CallCameras
import org.fractonica.clock.calls.CallEntry
import org.fractonica.clock.calls.CallHands
import org.fractonica.clock.calls.CallLog
import org.fractonica.clock.calls.CallModel
import org.fractonica.clock.calls.CallOutcome
import org.fractonica.clock.calls.CallPhoto
import org.fractonica.clock.calls.CallPicture
import org.fractonica.clock.calls.CallReading
import org.fractonica.clock.calls.CallSession
import org.fractonica.clock.calls.CallShelf
import org.fractonica.clock.calls.EmojiCatalog
import org.fractonica.clock.calls.callNow
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.PhotoEncoder
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.screens.alarms.AlarmsReading
import org.fractonica.clock.standby.StandbyModel
import org.fractonica.clock.standby.StandbyShot
import org.fractonica.clock.stories.StoryCameras
import org.fractonica.clock.stories.StoryFilming
import org.fractonica.clock.stories.StoryFrame
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.link.records.BlobRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

/**
 * The nodes as calls (docs/design/calls.md), with made-up cameras and a clock the test sets: nothing rings, no camera and no
 * microphone is used, and the journal is one kept in memory.
 */
class CallTests {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneId.of("UTC")
    private val noQuiet = QuietHours(isOn = false)

    private fun nodes(count: Int) = NodeAlarms.upcoming(clock, a, count, noQuiet, utc)
    private fun moved(instant: Instant, seconds: Double) = StoryFrame.moment(instant, after = seconds)
    private fun seconds(from: Instant, to: Instant) = to.microseconds(since = from) / 1_000_000.0

    /** All of it on one thread, as the app has it on its main one. What still runs at the end is ended. */
    private fun calls(body: suspend CoroutineScope.() -> kotlin.Unit) = runBlocking<kotlin.Unit> {
        val work = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            work.body()
        } finally {
            work.cancel()
        }
    }

    // How rare a node is

    @Test
    fun aNodeBearsTheLongestPeriodThatHasItThere() {
        val rarities = listOf(
            NodeRank.Nuclide to "epic", NodeRank.Delta to "epic", NodeRank.Gamma to "legendary", NodeRank.Beta to "mythic",
            NodeRank.Alpha to "cosmic",
        )
        // A longer period's start and Node fall on a Helion's own.
        for ((rank, rarity) in rarities) {
            assertEquals(rarity, rank.rarity)
            val points = clock.points(rank.unit.level, index = clock.cycle(rank.unit.level, at = a).index + 1)
            for ((kind, instant) in listOf(NodeKind.Start to points.start!!, NodeKind.Node to points.node!!)) {
                val helion = clock.cycle(Unit.Helion.level, at = instant)
                assertEquals("$rank $kind", instant, if (kind == NodeKind.Start) helion.start else clock.points(helion).node)
                val node = NodeAlarms.node(clock, kind, instant)!!
                // An odd number of shorter periods each time: it may be a still longer one's too.
                for (longer in NodeRank.entries - NodeRank.Helion) {
                    val cycle = clock.cycle(longer.unit.level, at = instant)
                    val isHere = (if (kind == NodeKind.Start) cycle.start else clock.points(cycle).node) == instant
                    if (longer > node.rank) assertFalse("$longer", isHere)
                    if (longer == node.rank || longer == rank) assertTrue("$longer", isHere)
                }
            }
        }
        assertEquals("rare", NodeRank.Helion.rarity)
        // Over a Nuclide of nodes: exactly two of them are more than a Helion's.
        val many = nodes(154)
        val more = many.filter { it.rank != NodeRank.Helion }
        assertEquals(2, more.size)
        assertEquals("Begins", many[0].whatOfRank)
        val (begins, node) = more.sortedBy { it.kind }
        assertEquals("${node.rank.unit.name} Node", node.whatOfRank)
        assertEquals("${begins.rank.unit.name} begins", begins.whatOfRank)
    }

    /** It rings a Flavon before the node, a third of a minute: three were too early (the owner, 2026-12-23). */
    @Test
    fun aNodeRingsForFourFlavons() {
        val node = nodes(1)[0]
        assertEquals("4λ", clock.span(node.rings, node.ends).text())
        assertEquals("1λ", clock.span(node.rings, node.instant).text())
        assertEquals(20.2, seconds(node.rings, node.instant), 0.5)
        assertFalse(node.isRinging(moved(node.rings, -0.001)))
        assertTrue(node.isRinging(node.rings))
        assertFalse(node.isRinging(node.ends))
        fun ringing(at: Instant) = NodeAlarms.ringing(clock, at, noQuiet, utc)
        assertEquals(node, ringing(node.rings))
        assertEquals(node, ringing(moved(node.ends, -0.001)))
        assertNull(ringing(node.ends))
        assertNull(ringing(a))
        val four = nodes(4)
        assertEquals(four.take(3), NodeAlarms.rungOut(clock, from = a, to = four[2].ends, noQuiet, utc))
        assertEquals(emptyList<HelionNode>(), NodeAlarms.rungOut(clock, from = a, to = moved(four[0].ends, -1.0), noQuiet, utc))
        // One rung to try it is no node of the clock.
        val test = NodeAlarms.madeUp(clock, ringing = a)!!
        assertEquals(a, test.rings)
        assertEquals(NodeAlarms.TEST_ID, test.id)
        assertEquals("A test", test.what)
    }

    @Test
    fun theDistanceIsTheCores() {
        val node = nodes(1)[0]
        assertEquals("in 1λ", CallReading.distance(clock, to = node.instant, from = node.rings))
        assertEquals("now", CallReading.distance(clock, to = node.instant, from = node.instant))
        val after = clock.instant(byStepping = Unit.Flavon, by = 3, from = node.instant)
        assertEquals("3λ ago", CallReading.distance(clock, to = node.instant, from = after))
    }

    // The emoji and the sounds

    @Test
    fun theTableOfEmojiIsWhole() {
        EmojiCatalog.load { File("src/main/assets/emoji.txt").readText() }
        val all = EmojiCatalog.all
        assertEquals(1906, all.size)
        assertEquals(1906, all.toSet().size)
        assertTrue("🌒" in all)
        assertTrue("#️⃣" in all)
        // Drawn from the whole table, not from one part of it.
        val random = Random(1)
        val drawn = List(400) { EmojiCatalog.random(random) { true } }.toSet()
        assertTrue("${drawn.size}", drawn.size > 300)
        assertTrue(all.containsAll(drawn))
        // What the phone cannot draw is passed over; where it can draw none, there is one it always has.
        assertEquals("🌒", EmojiCatalog.random(random) { false })
        assertTrue(EmojiCatalog.random(random) { it in all.take(953) } in all.take(953))
    }

    /** The first eleven Helions of a Nuclide have the first sound, the next eleven the second, and so on (the owner, 2026-12-22). */
    @Test
    fun eachZetaRingsWithASoundOfItsOwn() {
        assertEquals(11, RingTone.chosen.size)
        assertEquals(RingTone.entries.toList(), RingTone.chosen + RingTone.own)
        assertEquals(RingTone.chosen, List(11) { RingTone.of(group = it, among = RingTone.entries.toSet()) })
        // Without the files the app's own ring in turn.
        assertEquals(
            listOf(RingTone.Helion, RingTone.Bell, RingTone.Marimba, RingTone.Pulse, RingTone.Helion),
            List(5) { RingTone.of(group = it, among = RingTone.own.toSet()) })
        // The app's own are always there.
        for (tone in RingTone.own) assertTrue("$tone", File("src/main/res/raw/${tone.file}.ogg").isFile)
        // ALARMS lists the seven, with the Helions the core puts in each.
        val groups = RingGroup.all(clock, at = a)
        assertEquals(listOf("1η", "12η", "23η", "34η", "45η", "56η", "67η"), groups.map { it.first })
        assertEquals(listOf("11η", "22η", "33η", "44η", "55η", "66η", "77η"), groups.map { it.last })
        // Every node of a Nuclide, its start and its Node, has the sound of its Helion.
        val nuclide = clock.cycle(Unit.Nuclide.level, at = a)
        val before = clock.instant(byStepping = Unit.Flavon, by = -4, from = nuclide.start)
        val all = NodeAlarms.upcoming(clock, before, 156, noQuiet, utc).filter { it.instant >= nuclide.start && it.instant < nuclide.end }
        assertEquals(154, all.size)
        for (node in all) {
            assertEquals(node.title, (clock.date(at = node.instant).eta - 1) / 11, node.group)
            assertEquals(RingTone.of(group = node.group), node.tone)
        }
        assertEquals("34η: a test rings as a node of its Helion", 3, NodeAlarms.madeUp(clock, ringing = a)!!.group)
    }

    @Test
    fun whatAnotherVersionKeptStillHolds() {
        val read = AlarmSettings.parse("""{"isOn":true,"quiet":{"isOn":false,"from":22,"to":6}}""")!!
        assertEquals(AlarmSettings(isOn = true, quiet = QuietHours(isOn = false, from = 22, to = 6)), read)
        assertTrue("the events are told of unless switched off", read.tellsEvents)
        val kept = AlarmSettings(isOn = true, quiet = QuietHours(isOn = true, from = 1, to = 2), tellsEvents = false)
        assertEquals(kept, AlarmSettings.parse(kept.text))
        assertEquals(AlarmSettings(isOn = true), AlarmSettings.parse("""{"isOn":true,"tone":"marimba"}"""))
        assertNull(AlarmSettings.parse("no"))
    }

    // One call

    @Test
    fun anAnsweredCallFilmsUntilItIsHungUpAndWritesItsEntry() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = node.rings)
        val call = world.session(node)
        call.open(CallSession.Start.Ringing)
        assertEquals(CallSession.Phase.Ringing, call.phase)
        assertTrue(world.isRinging)
        // The cameras run from the first ring, and nobody is asked for them.
        eventually { call.isPictureKnown }
        assertEquals(listOf(false), world.cameras.asked)
        call.answer()
        assertFalse(world.isRinging)
        assertEquals(CallSession.Phase.Filming, call.phase)
        assertEquals(listOf(CallOutcome.Answered), world.taken)
        eventually { call.isFilming }
        // A second answer changes nothing.
        call.answer()
        call.decline()
        call.hangUp()
        eventually { world.over.size == 1 }
        assertEquals(listOf(CallOutcome.Answered), world.over)
        assertEquals(CallSession.Phase.Ended(CallOutcome.Answered), call.phase)
        val entry = world.entries.single()
        assertEquals(CallOutcome.Answered, entry.outcome)
        assertEquals("🌒", entry.emoji)
        assertEquals(node, entry.node)
        assertEquals(listOf("reel", null), entry.blobs.map { it.name })
        assertEquals(1, world.cameras.stops)
        assertFalse("the clean footage is not kept", world.cameras.url.exists())
    }

    @Test
    fun photosTakenWhileItFilmsFollowTheStory() = calls {
        val world = MadeWorld(this, now = nodes(1)[0].rings)
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Answered)
        call.takePhoto(StorySide.Back)
        assertTrue("nothing is filmed yet", call.photos.isEmpty())
        eventually { call.isFilming }
        call.takePhoto(StorySide.Back)
        call.takePhoto(StorySide.Front)
        assertEquals(listOf(StorySide.Back, StorySide.Front), call.photos.map { it.side })
        assertEquals("2 photos kept", CallReading.kept(call.photos.size))
        call.hangUp()
        eventually { world.entries.size == 1 }
        assertEquals(listOf("reel", null, "back", "front"), world.entries[0].blobs.map { it.name })
    }

    /** It films from the pick-up on, and until it is hung up, for a Preon at the longest (the owner, 2026-12-26). */
    @Test
    fun anAnsweredCallFilmsAtOnceAndEndsOnlyWhenItIsHungUp() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = node.rings)
        val call = world.session(node)
        assertNull("nothing is filmed yet", call.balance(at = node.instant))
        call.open(CallSession.Start.Answered)
        eventually { call.isFilming }
        val longest = world.cameras.lasts!!(Instant.now)
        assertEquals(StoryFilming.longest(clock, from = node.rings), longest, 2.0)
        assertTrue(longest > 24 * StoryFilming.flavon(clock, from = node.rings))
        // The ring round the button: half full at the node, full once the node is in the middle.
        val began = call.began!!
        assertEquals(0.0, seconds(node.rings, began), 2.0)
        assertEquals(0.0, call.balance(at = began)!!, 0.0)
        assertEquals(0.5, call.balance(at = node.instant)!!, 1e-6)
        assertEquals(1.0, call.balance(at = moved(node.instant, 21.0))!!, 0.0)
        // While its cameras film, so does it.
        world.now = moved(node.instant, 3_600.0)
        delay(50)
        assertEquals(CallSession.Phase.Filming, call.phase)
        assertTrue(call.isFilming)
        assertEquals(1.0, call.balance(at = world.now)!!, 0.0)
        call.hangUp()
        eventually { world.entries.size == 1 }

        // Begun after the node, it has no node to stand in its middle.
        world.now = moved(node.instant, 5.0)
        val late = world.session(node)
        late.open(CallSession.Start.Answered)
        eventually { late.isFilming }
        assertNull(late.balance(at = world.now))
        late.hangUp()
        eventually { world.entries.size == 2 }
    }

    /** An alarm may come late on a phone that sleeps: its Answer films. */
    @Test
    fun anAlarmAnsweredLateStillFilms() = calls {
        val (first, second) = nodes(2)
        val world = MadeWorld(this, now = moved(first.ends, 30.0))
        assertTrue(world.now < first.closes)
        val calls = world.model(clock, utc)
        calls.take(press(first, NodePress.Act.Answer))
        val call = calls.session!!
        assertEquals(CallSession.Phase.Filming, call.phase)
        eventually { call.isFilming }
        assertNotNull((call.cameras as MadeCameras).lasts)
        call.hangUp()
        eventually { world.entries.map { it.outcome } == listOf(CallOutcome.Answered) && calls.session == null }
        // Later than a Preon after the node it does not: the journal says what became of it.
        world.now = moved(second.closes, 1.0)
        val shown = world.shown
        calls.take(press(second, NodePress.Act.Answer))
        assertNull(calls.session)
        assertEquals(shown + 1, world.shown)
    }

    private fun press(node: HelionNode, act: NodePress.Act) = NodePress(node.instant.microseconds, node.kind, act)

    /** Nobody looks at a muted call: its film ends a Flavon after the node, as the first app's did. */
    @Test
    fun aMutedCallEndsByItselfAFlavonAfterTheNode() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = node.rings)
        val call = world.session(node)
        call.open(CallSession.Start.Ringing)
        call.mute()
        assertTrue(call.isMuted)
        assertFalse(world.isRinging)
        eventually { call.isFilming }
        val flavon = StoryFilming.flavon(clock, from = node.instant)
        val lead = seconds(node.rings, node.instant)
        assertEquals(lead + flavon, call.mutedLength(node.rings), 1e-5)
        assertEquals("a Flavon's length varies a little", flavon, call.mutedLength(moved(node.instant, 7.0)), 0.3)
        // It is reckoned from the first frame, wherever it falls.
        assertEquals(lead + flavon - 5, world.cameras.lasts!!(moved(Instant.now, 5.0)), 0.5)
        world.cameras.stopFilming()
        eventually { world.entries.size == 1 }
        assertEquals(CallOutcome.Muted, world.entries[0].outcome)
        assertEquals(listOf(CallOutcome.Muted), world.taken)
    }

    @Test
    fun aDeclinedCallKeepsAPhotoFromEachCamera() = calls {
        val world = MadeWorld(this, now = nodes(1)[0].rings)
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Ringing)
        call.decline()
        assertEquals(CallSession.Phase.Ended(CallOutcome.Declined), call.phase)
        assertFalse(world.isRinging)
        eventually { world.over == listOf(CallOutcome.Declined) }
        assertEquals(listOf(CallOutcome.Declined), world.entries.map { it.outcome })
        assertEquals(listOf("front", "back"), world.entries[0].blobs.map { it.name })
        assertFalse(world.cameras.hasFilmed)
    }

    @Test
    fun aCallNobodyTakesRingsOut() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = moved(node.ends, -0.05))
        val call = world.session(node)
        call.open(CallSession.Start.Ringing)
        assertEquals(CallSession.Phase.Ringing, call.phase)
        world.now = node.ends
        eventually { world.over == listOf(CallOutcome.Missed) }
        assertEquals(CallSession.Phase.Ended(CallOutcome.Missed), call.phase)
        assertFalse(world.isRinging)
        assertTrue(world.taken.isEmpty())
        assertTrue("the missed calls are written together (CallModel)", world.entries.isEmpty())
        // Pressed on the alarm long after it rang out: the same.
        world.now = node.closes
        val late = world.session(node)
        late.open(CallSession.Start.Answered)
        assertEquals(CallSession.Phase.Ended(CallOutcome.Missed), late.phase)
    }

    @Test
    fun aCallHungUpAtOnceStillWritesItsEntry() = calls {
        val world = MadeWorld(this, now = nodes(1)[0].rings, settle = 60.0)
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Answered)
        call.hangUp()
        eventually { world.entries.size == 1 }
        assertEquals(CallOutcome.Answered, world.entries[0].outcome)
        assertTrue(world.entries[0].blobs.isEmpty())
        assertFalse(world.cameras.hasFilmed)
    }

    @Test
    fun withoutACameraTheEntryIsWrittenWithoutAFilm() = calls {
        for (picture in listOf(CallPicture.None, CallPicture.Refused)) {
            val world = MadeWorld(this, now = nodes(1)[0].rings)
            world.cameras.picture = picture
            val call = world.session(nodes(1)[0])
            call.open(CallSession.Start.Answered)
            eventually { call.isPictureKnown }
            assertEquals(picture, call.picture)
            assertNotNull(CallReading.said(call))
            delay(50)
            assertEquals("it goes on until it is hung up", CallSession.Phase.Filming, call.phase)
            call.hangUp()
            eventually { world.entries.size == 1 }
            assertTrue(world.entries[0].blobs.isEmpty())
        }
    }

    @Test
    fun theCamerasAreAskedForWhenItIsPickedUp() = calls {
        val world = MadeWorld(this, now = nodes(1)[0].rings)
        world.cameras.wasAsked = false
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Ringing)
        eventually { world.cameras.asked == listOf(false) }
        delay(30)
        assertFalse(call.isPictureKnown)
        call.answer()
        eventually { call.isFilming }
        assertEquals(listOf(false, true), world.cameras.asked)
        call.hangUp()
        eventually { world.entries.size == 1 }
    }

    @Test
    fun aFilmThatMakesNoStoryIsKeptAsItIs() = calls {
        val world = MadeWorld(this, now = nodes(1)[0].rings)
        world.writes = false
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Answered)
        eventually { call.isFilming }
        call.hangUp()
        eventually { world.entries.size == 1 }
        assertEquals("it is tried once more first", 2, world.tries)
        assertEquals(listOf("plain"), world.entries[0].blobs.map { it.name })
    }

    /** Held while its story is written, a call is let go at once: no entry, no film, nothing for the next launch. */
    @Test
    fun aCallIsLetGoWhileItsStoryIsWritten() = calls {
        val folder = Files.createTempDirectory("fx-shelf").toFile()
        val world = MadeWorld(this, now = nodes(1)[0].rings)
        world.shelf = CallShelf(folder)
        world.isStuck = true
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Answered)
        eventually { call.isFilming }
        call.takePhoto(StorySide.Back)
        call.discard()
        assertEquals("only a story that is written is let go", CallSession.Phase.Filming, call.phase)
        call.hangUp()
        eventually { world.tries == 1 }
        assertEquals(1, world.shelf.waiting(clock).size)
        call.discard()
        assertEquals(listOf<CallOutcome?>(null), world.over)
        call.discard()
        world.isStuck = false
        delay(100)
        assertEquals(1, world.over.size)
        assertEquals(1, world.tries)
        assertTrue(world.entries.isEmpty())
        assertEquals(emptyList<String>(), folder.list()!!.toList())
        folder.deleteRecursively()
    }

    @Test
    fun anEntryThatCouldNotBeKeptIsTriedAgainOrDropped() = calls {
        val world = MadeWorld(this, now = nodes(1)[0].rings)
        world.keeps = false
        val call = world.session(nodes(1)[0])
        call.open(CallSession.Start.Answered)
        eventually { call.isFilming }
        call.takePhoto(StorySide.Back)
        call.hangUp()
        eventually { call.phase == CallSession.Phase.Failed }
        assertTrue("the call stays on screen and says so", world.over.isEmpty())
        world.keeps = true
        call.again()
        eventually { world.over == listOf(CallOutcome.Answered) }
        // The film was not written twice, and nothing of it is lost.
        assertEquals(1, world.tries)
        assertEquals(listOf(listOf("reel", null, "back")), world.entries.map { entry -> entry.blobs.map { it.name } })

        world.keeps = false
        val other = world.session(nodes(1)[0])
        other.open(CallSession.Start.Declined)
        eventually { other.phase == CallSession.Phase.Failed }
        other.giveUp()
        assertEquals(listOf(CallOutcome.Answered, null), world.over)
        assertEquals(1, world.entries.size)
    }

    // All of them

    @Test
    fun inFrontTheAppRingsANodeItselfAndOnce() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = a)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { world.alarms?.next == node }
        assertTrue(calls.willRing)
        assertNull(calls.session)
        world.now = node.rings
        calls.look()
        val call = calls.session!!
        assertEquals(node, call.node)
        assertTrue(world.isRinging)
        // Another look opens no second one.
        calls.look()
        assertEquals(call.id, calls.session?.id)
        call.answer()
        assertEquals(CallOutcome.Answered, calls.log[node]?.outcome)
        eventually { call.isFilming }
        call.hangUp()
        eventually { calls.session == null }
        assertEquals("the journal shows it", 1, world.shown)
        calls.look()
        assertNull("it was taken", calls.session)
        world.now = node.ends
        calls.sweepMissed()
        delay(50)
        assertEquals(listOf(CallOutcome.Answered), world.entries.map { it.outcome })
        calls.rest()
        assertFalse(calls.willRing)
    }

    @Test
    fun aCallWaitsForAStoryThatIsFilmed() = calls {
        val (first, second) = nodes(2)
        val world = MadeWorld(this, now = a)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { world.alarms?.next == first }
        world.isBusy = true
        world.now = moved(first.rings, 1.0)
        calls.look()
        assertNull(calls.session)
        // The cameras are free again while it still rings.
        world.isBusy = false
        calls.look()
        calls.session!!.decline()
        eventually { calls.session == null }
        // Or they are not: the person was filming at the node, and missed nothing.
        world.isBusy = true
        world.now = second.rings
        calls.look()
        world.now = second.ends
        world.isBusy = false
        calls.look()
        delay(50)
        assertNull(calls.session)
        assertEquals(listOf(CallOutcome.Declined), world.entries.map { it.outcome })
        calls.rest()
    }

    @Test
    fun whatRangOutWhileTheAppWasAwayIsWrittenAsMissed() = calls {
        val four = nodes(4)
        val world = MadeWorld(this, now = a)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { calls.log.since == a }
        calls.rest()
        // Another device took the second; the fourth still rings.
        world.captured = listOf(four[1].instant)
        world.now = moved(four[3].rings, 2.0)
        calls.activate()
        eventually { world.entries.size == 2 && calls.session != null }
        assertEquals(four[3], calls.session?.node)
        assertEquals(listOf(four[0], four[2]), world.entries.map { it.node })
        assertTrue(world.entries.all { it.outcome == CallOutcome.Missed && it.emoji == "🔴" && it.blobs.isEmpty() })
        calls.session?.decline()
        eventually { calls.session == null }
        // Nothing is written twice.
        calls.sweepMissed()
        delay(50)
        assertEquals(3, world.entries.size)
        // Switched off and on again, what rang before is no longer looked for.
        world.now = moved(nodes(8)[7].ends, 1.0)
        calls.beginAnew()
        calls.sweepMissed()
        delay(50)
        assertEquals(3, world.entries.size)
        calls.rest()
    }

    /** On screen a call that nobody takes is written too, and said to whoever takes up the phone later. */
    @Test
    fun aCallThatRangOutOnScreenIsTold() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = a)
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { calls.log.since == a }
        world.now = moved(node.ends, -0.05)
        calls.look()
        assertNotNull(calls.session)
        world.now = node.ends
        eventually { calls.session == null && world.entries.size == 1 }
        assertEquals(listOf(node), world.missed)
        assertEquals(CallOutcome.Missed, world.entries[0].outcome)
        assertEquals("nothing is shown of it", 0, world.shown)
        calls.rest()
    }

    @Test
    fun aCallTheAppDidNotComeToWriteIsWrittenAtTheNextLaunch() = calls {
        val folder = createTempDirectory("fx-shelf").toFile()
        val node = nodes(1)[0]
        // Hung up, and the app is ended while the story is being made.
        val ended = MadeWorld(this, now = node.rings)
        ended.shelf = CallShelf(folder)
        ended.isStuck = true
        val calls = ended.model(clock, utc)
        assertTrue(calls.open(node, CallSession.Start.Answered))
        val call = calls.session!!
        eventually { call.isFilming }
        call.takePhoto(StorySide.Front)
        call.hangUp()
        eventually { ended.tries == 1 }
        assertEquals(0, ended.entries.size)

        // The next launch, long after the node.
        val next = MadeWorld(this, now = moved(node.ends, 50_000.0))
        next.shelf = CallShelf(folder)
        assertEquals(1, next.shelf.waiting(clock).size)
        val again = next.model(clock, utc)
        again.activate()
        eventually { next.entries.any { it.node == node } }
        val entry = next.entries.first { it.node == node }
        assertEquals(CallOutcome.Answered, entry.outcome)
        assertEquals(call.emoji, entry.emoji)
        assertEquals(listOf("reel", null, "front"), entry.blobs.map { it.name })
        assertEquals("the very film", listOf("film"), next.films)
        eventually { again.session == null }
        assertEquals(0, next.shelf.waiting(clock).size)
        assertEquals(0, folder.list()!!.size)
        folder.deleteRecursively()
    }

    @Test
    fun anAlarmPressedWhileTheLastCallIsWrittenWaitsForIt() = calls {
        val two = nodes(2)
        val world = MadeWorld(this, now = two[0].rings)
        world.isStuck = true
        val calls = world.model(clock, utc)
        calls.open(two[0], CallSession.Start.Answered)
        val first = calls.session!!
        eventually { first.isFilming }
        first.hangUp()
        eventually { world.tries == 1 }
        world.now = two[1].rings
        calls.take(press(two[1], NodePress.Act.Answer))
        assertEquals(first.id, calls.session?.id)
        world.isStuck = false
        eventually { calls.session?.node == two[1] }
        val second = calls.session!!
        assertEquals("it was answered on the alarm", CallSession.Phase.Filming, second.phase)
        eventually { second.isFilming }
        second.hangUp()
        eventually { world.entries.size == 2 }
        assertEquals(two, world.entries.map { it.node })
    }

    @Test
    fun onlyOneDeviceWritesWhatWasMissed() = calls {
        val world = MadeWorld(this, now = a)
        world.writesMissed = false
        val calls = world.model(clock, utc)
        calls.activate()
        eventually { calls.log.since == a }
        world.now = nodes(3)[2].instant
        calls.sweepMissed()
        delay(50)
        assertTrue(world.entries.isEmpty())
        calls.rest()
    }

    @Test
    fun aPressedAlarmOpensItsCallWhileItRings() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = moved(node.rings, 3.0))
        val calls = world.model(clock, utc)
        // Its page comes up over the lock screen: the call rings on in the app.
        calls.take(press(node, NodePress.Act.Open))
        val call = calls.session!!
        assertEquals(CallSession.Phase.Ringing, call.phase)
        // The notification's own Answer, a moment later, answers that same call.
        calls.take(press(node, NodePress.Act.Answer))
        assertEquals(call.id, calls.session?.id)
        assertEquals(CallSession.Phase.Filming, call.phase)
        // A decline that comes after it is none.
        calls.take(press(node, NodePress.Act.Decline))
        assertEquals(CallSession.Phase.Filming, call.phase)
        call.hangUp()
        eventually { calls.session == null }
        // Pressed once more, long after: the journal, where its entry is.
        world.now = moved(node.ends, 60.0)
        val shown = world.shown
        calls.open(alarmAt = node.instant.microseconds, node.kind)
        assertNull(calls.session)
        assertEquals(shown + 1, world.shown)
    }

    @Test
    fun aDeclineOnTheAlarmDeclinesTheCall() = calls {
        val node = nodes(1)[0]
        val world = MadeWorld(this, now = moved(node.rings, 3.0))
        val calls = world.model(clock, utc)
        calls.take(press(node, NodePress.Act.Decline))
        calls.activate()
        eventually { calls.session == null && world.entries.size == 1 }
        assertEquals(CallOutcome.Declined, world.entries[0].outcome)
        calls.look()
        assertNull("it is not rung again", calls.session)
        calls.rest()
    }

    /** A test rings after the system ended the app: its node is made up once more from the moment it rang. */
    @Test
    fun aTestIsTakenThoughTheAppWasEnded() = calls {
        val world = MadeWorld(this, now = moved(a, 3.0))
        val calls = world.model(clock, utc)
        assertNull(world.alarms?.tried)
        calls.take(NodePress(node = 0, NodeKind.Node, NodePress.Act.Open, rang = a.microseconds / 1000))
        assertTrue(calls.session!!.node.isTest)
        assertEquals(a, calls.session!!.node.rings)
        assertNull("it is taken", world.alarms?.tried)
        calls.session!!.decline()
        eventually { calls.session == null }
        assertNull("a test is not a node", calls.log[world.entries.single().node])
    }

    @Test
    fun theLogKeepsWhatBecameOfTheLatestCalls() {
        val log = CallLog(null)
        val many = nodes(130)
        assertNull(log.since)
        many.forEach { log.mark(it, CallOutcome.Answered) }
        assertNull("the oldest are let go", log[many[0]])
        assertEquals(CallLog.Mark(CallOutcome.Answered, many[129].instant.microseconds), log[many[129]])
        val test = NodeAlarms.madeUp(clock, ringing = a)!!
        log.mark(test, CallOutcome.Answered)
        assertNull("a test is not a node", log[test])
    }

    // The system's alarms

    @Test
    fun allTheNodesRingAsAlarms() = calls {
        val ringing = MemoryRingingAlarms()
        val centre = MemoryAlarmCentre()
        val alarms = AlarmModel(clock, centre, ringing, asCalls = true)
        var askedToFilm = 0
        alarms.askToFilm = { askedToFilm += 1 }
        alarms.setQuiet(noQuiet, a, utc)
        alarms.setOn(true, a, utc)
        assertEquals("all is asked when the alarms are switched on", 1, askedToFilm)
        assertTrue(alarms.ringsAsAlarms)
        val all = nodes(32)
        fun set() = ringing.alarms.map { it.id }
        assertEquals(all.map { it.id }, set())
        assertTrue("the events alone are notifications", centre.alarms.all { it.isEvent })
        assertEquals("each with the sound of its Helion", all.map { it.tone }, ringing.alarms.map { it.tone })
        assertEquals(seconds(all[0].rings, all[0].ends), ringing.alarms[0].lasts, 1e-6)
        // In front, the app takes back what rings next, just before it does.
        alarms.isInFront = true
        alarms.refill(moved(all[0].rings, -10.0), utc)
        assertEquals(all.drop(1).map { it.id }, set())
        // Left meanwhile, the system rings it after all.
        alarms.isInFront = false
        alarms.refill(moved(all[0].rings, -8.0), utc)
        assertEquals(all.map { it.id }, set())
        // One rung to hear it is an alarm too.
        alarms.test(a, utc)
        assertEquals(NodeAlarms.TEST_ID, set().last())
        assertEquals(clock.instant(byStepping = Unit.Flavon, by = 1, from = a), alarms.tried?.rings)
        alarms.setOn(false, a, utc)
        assertTrue(centre.alarms.isEmpty())
        assertEquals("the test still rings", listOf(NodeAlarms.TEST_ID), set())
    }

    @Test
    fun alarmsRefusedStillComeAsNotifications() = calls {
        val centre = MemoryAlarmCentre()
        val alarms = AlarmModel(clock, centre, MemoryRingingAlarms(RingingPermission.Refused), asCalls = true)
        alarms.setOn(true, a, utc)
        assertFalse(alarms.ringsAsAlarms)
        assertTrue(alarms.rings)
        assertEquals(32, alarms.queued)
        assertEquals(32, centre.alarms.count { !it.isEvent })
        fun read(ringing: RingingPermission?, permission: AlarmPermission = AlarmPermission.Allowed, fillsScreen: Boolean = true) =
            AlarmsReading.read(
                AlarmSettings(isOn = true), permission, next = null, queued = 0, testLead = null, clock, now = a, DisplayMode.Pure,
                ringing = ringing, fillsScreen = fillsScreen,
            )
        assertNull("without a camera it does not call", read(null).how)
        assertEquals(AlarmsPage.Alarms, read(RingingPermission.Refused).page)
        assertNull(read(RingingPermission.Allowed).page)
        assertEquals(AlarmsPage.FullScreen, read(RingingPermission.Allowed, fillsScreen = false).page)
        assertEquals("nobody could answer without its notification", "REFUSED", read(RingingPermission.Allowed, AlarmPermission.Refused).state)
        assertTrue(read(RingingPermission.Allowed).what.startsWith("A call 1λ before each Helion begins"))
    }

    // The entry

    @Test
    fun theEntryOfACallIsTheOldJournals() = calls {
        val journal = JournalModel(JournalSource.Empty, a, context = null, scope = this)
        val node = nodes(154).first { it.rank != NodeRank.Helion }
        val now = moved(node.instant, 60.0)
        for (outcome in CallOutcome.entries) assertTrue(journal.keep(CallEntry(node, outcome, "🦑"), now, utc))
        journal.activate()
        eventually { journal.entries.size == CallOutcome.entries.size }
        for (stored in journal.entries) {
            val record = stored.record
            val capture = record.data["capture"]?.`object`!!
            val outcome = capture["outcome"]?.string!!
            // It stands at the node, not where it was filmed.
            assertEquals(RecordTime.seconds(node.instant), record.time, 0.0)
            assertEquals(record.time, capture["at"]?.number)
            assertEquals(RecordTime.seconds(now), record.created, 0.0)
            assertEquals(CallOutcome.of(outcome)?.title, record.data["title"]?.string)
            assertEquals("🦑", record.data["emoji"]?.string)
            assertEquals(setOf("at", "level", "boundary", "rarity", "outcome"), capture.keys.toSet())
            assertEquals(node.rank.rawValue, capture["level"]?.string)
            assertEquals(node.kind.rawValue, capture["boundary"]?.string)
            assertEquals(if (outcome == "missed") "common" else "epic", capture["rarity"]?.string)
        }
        assertEquals(List(CallOutcome.entries.size) { node.instant }, journal.captured(since = a))
        assertTrue(journal.captured(since = moved(node.instant, 1.0)).isEmpty())
        // One rung to try it is written, and says nothing of a node.
        val test = NodeAlarms.madeUp(clock, ringing = a)!!
        journal.keep(CallEntry(test, CallOutcome.Answered, "🦑"), now, utc)
        eventually { journal.entries.size == CallOutcome.entries.size + 1 }
        assertNull(journal.entries.first { it.time == RecordTime.seconds(test.instant) }.record.data["capture"])
        journal.rest()
    }

    @Test
    fun aPinnedLaunchCanRingACallThatStandsStillUntilItDoes() {
        val model = launched("--t", VECTOR_A, "--zone", "UTC", "--call", "ring", "--journal", "empty")
        assertEquals(nodes(1)[0], model.pinnedCall)
        assertTrue(model.callNow >= nodes(1)[0].rings)
        assertTrue(model.callNow < nodes(1)[0].instant)
        assertFalse(model.calls.willRing)
        assertFalse(model.alarms.reachesSystem)
        assertNull(LaunchArguments.of(listOf("--call", "loud")).call)
        // Without it a frozen moment stands still for the calls too.
        assertEquals(a, launched("--t", VECTOR_A).callNow)
        assertNull(launched().pinnedCall)
    }

    private suspend fun eventually(holds: () -> Boolean) {
        repeat(1_000) {
            if (holds()) return
            delay(10)
        }
        throw AssertionError("it never came to hold")
    }
}

/** Cameras that film nothing: they answer as a test tells them to. */
class MadeCameras(var picture: CallPicture = CallPicture.Ready, var wasAsked: Boolean = true) : CallCameras {
    override val stage = StoryStage()
    override val offers = StoryCameras.entries
    val asked = ArrayList<Boolean>()
    var hasFilmed = false
    var lasts: ((Instant) -> Double)? = null
    var stops = 0
    val url: File = File.createTempFile("fx-call", ".mp4").apply { deleteOnExit() }
    private var filming: CompletableDeferred<StoryStage.Film?>? = null

    override suspend fun start(asks: Boolean): CallPicture {
        asked += asks
        if (!wasAsked && !asks) return CallPicture.NotAsked
        wasAsked = true
        return picture
    }

    override fun turn(to: StoryCameras) {}

    override suspend fun film(lasts: ((Instant) -> Double)?, began: (Instant) -> kotlin.Unit): StoryStage.Film? {
        hasFilmed = true
        this.lasts = lasts
        url.writeText("film")
        began(Instant.now)
        return CompletableDeferred<StoryStage.Film?>().also { filming = it }.await()
    }

    override fun stopFilming() {
        filming?.complete(StoryStage.Film(url, Instant.now))
    }

    override suspend fun photo(side: StorySide) = CallPhoto(side, PhotoEncoder.Photo(byteArrayOf(1, 2), "image/jpeg", 8, 8))

    override suspend fun stop() {
        stops += 1
    }
}

/** What a call asks of the app, as a test has it. */
class MadeWorld(private val scope: CoroutineScope, var now: Instant, private val settle: Double = 0.01) {
    var cameras = MadeCameras()
    var isRinging = false
    var writes = true
    var keeps = true
    var isBusy = false
    var writesMissed = true
    var captured = emptyList<Instant>()

    /** The story's writing does not end while this holds. */
    var isStuck = false
    var shelf = CallShelf(null)
    var tries = 0
    val entries = ArrayList<CallEntry>()
    val taken = ArrayList<CallOutcome>()
    val over = ArrayList<CallOutcome?>()
    val missed = ArrayList<HelionNode>()
    var shown = 0

    /** What was in each film a story was made of. */
    val films = ArrayList<String?>()
    var alarms: AlarmModel? = null

    /** Standby, switched off until a test switches it on. */
    val standby = StandbyModel(Catalogue.saros141, isOffered = true)

    /** The countdowns that clicked, `null` for each end of one. */
    val counted = ArrayList<StandbyShot?>()

    /** The cameras each call asked for. */
    val wanted = ArrayList<StoryCameras?>()
    var savers = 0

    private fun blob(name: String?, role: String) = BlobRef(UUID.randomUUID().toString(), "type", size = 1, role = role, name = name)

    private val hands = CallHands(
        now = { now },
        ring = { isRinging = it != null },
        count = { counted += it },
        write = { film, _, _ ->
            tries += 1
            films += attempt { film.url.readText() }
            while (isStuck) delay(10)
            if (writes) listOf(blob("reel", "video"), blob(null, "poster")) else null
        },
        keepFilm = { listOf(blob("plain", "video")) },
        keepPhotos = { photos -> photos.map { blob(if (it.side == StorySide.Front) "front" else "back", "photo") } },
        keep = {
            if (keeps) entries += it
            keeps
        },
        shelve = { shelf.put(it) },
        unshelve = { shelf.clear(it) },
    )

    fun session(node: HelionNode): CallSession {
        // New ones that answer as the last did.
        cameras = MadeCameras(cameras.picture, cameras.wasAsked)
        val call = CallSession(node, "🌒", cameras, Catalogue.saros141, hands, scope, settle.seconds)
        call.onTaken = { taken += it }
        call.onOver = { over += it }
        return call
    }

    /** The calls with the alarms switched on, and no quiet hours. */
    suspend fun model(clock: Catalogue, zone: ZoneId): CallModel {
        val alarms = AlarmModel(clock, MemoryAlarmCentre(), asCalls = true)
        this.alarms = alarms
        alarms.setQuiet(QuietHours(isOn = false), now, zone)
        alarms.setOn(true, now, zone)
        val world = CallModel.World(
            now = { now }, zone = { zone }, hands = hands,
            makeCameras = {
                wanted += it
                MadeCameras(cameras.picture, cameras.wasAsked)
            },
            isBusy = { isBusy }, captured = { captured }, unwritten = { shelf.waiting(clock) }, writesMissed = writesMissed,
            showJournal = { shown += 1 }, showSaver = { savers += 1 }, emoji = { "🦑" }, tellMissed = { missed += it },
        )
        return CallModel(clock, alarms, standby, CallLog(null), ringsItself = true, world, scope)
    }
}
