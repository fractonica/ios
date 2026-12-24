package org.fractonica.clock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.alarms.AlarmModel
import org.fractonica.clock.alarms.AlarmPermission
import org.fractonica.clock.alarms.AlarmSource
import org.fractonica.clock.alarms.MemoryAlarmCentre
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.alarms.NodeRank
import org.fractonica.clock.alarms.PeriodEvents
import org.fractonica.clock.alarms.QueuedAlarm
import org.fractonica.clock.alarms.QuietHours
import org.fractonica.clock.alarms.WaitingAlarm
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.alarms.AlarmsPlaces
import org.fractonica.clock.screens.alarms.AlarmsReading
import org.fractonica.clock.screens.chrome.ChromePlaces
import org.fractonica.kit.Catalogue
import org.fractonica.kit.CivilTime
import org.fractonica.kit.DateForm
import org.fractonica.kit.Instant
import org.fractonica.kit.Quarter
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.look.LayoutClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/**
 * The alarms at Helion nodes (docs/design/tabs-alarms-stories.md, stage B), at SPEC vector A. Every test has a queue kept in
 * memory: none reaches the system's notifications, and none asks the person for anything.
 */
class AlarmTests {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneId.of("UTC")
    private val noQuiet = QuietHours(isOn = false)
    private fun upcoming(count: Int, after: Instant = a, quiet: QuietHours = noQuiet) = NodeAlarms.upcoming(clock, after, count, quiet, utc)
    private val MemoryAlarmCentre.nodes: List<QueuedAlarm> get() = alarms.filter { !it.isEvent }

    // Which nodes ring, and when

    @Test
    fun theStartAndTheNodeOfEveryHelionRing() {
        val nodes = upcoming(40)
        assertEquals(40, nodes.size)
        assertEquals(32, NodeAlarms.BUDGET)
        // A is in 34η: the first to ring is the start of 35η, then its Node, then the start of 36η, and so on; no Peak and no Valley.
        assertEquals(List(40) { if (it % 2 == 0) NodeKind.Start else NodeKind.Node }, nodes.map { it.kind })
        val here = clock.cycle(Unit.Helion.level, at = a).index
        assertEquals(List(40) { here + 1 + it / 2 }, nodes.map { it.helion })
        for (node in nodes) {
            // Each is where the core says that Helion's point is.
            val points = clock.points(Unit.Helion.level, index = node.helion)
            assertEquals(node.id, if (node.kind == NodeKind.Start) points.start else points.node, node.instant)
            // It rings a Flavon before, as the core steps back.
            assertEquals(clock.instant(byStepping = Unit.Flavon, by = -1, from = node.instant), node.rings)
            assertTrue(node.rings < node.instant)
            assertEquals("1λ", clock.span(node.rings, node.instant).text())
        }
        assertEquals(nodes.map { it.instant }.sorted(), nodes.map { it.instant })
        assertEquals(40, nodes.map { it.id }.toSet().size)
        assertEquals(1, NodeAlarms.LEAD_FLAVONS)
        assertEquals("1λ", NodeAlarms.lead(clock, at = a))
    }

    @Test
    fun theWordsOfANodeAreTheCores() {
        val (start, node, third) = upcoming(3)
        assertEquals("node.${start.helion}.start", start.id)
        assertEquals("35η David", start.title)
        assertEquals("Begins in 1λ", start.subtitle)
        assertEquals("δ#2 ε#7 35η 0ι", start.stamp)
        assertEquals("Begins", start.what)
        assertEquals("node.${start.helion}.node", node.id)
        assertEquals("35η David", node.title)
        assertEquals("Node in 1λ", node.subtitle)
        assertEquals("δ#2 ε#7 35η 18ι", node.stamp)
        assertEquals(Quarter.Node.name, node.what)
        assertEquals("36η Nathan", third.title)
        // The title is the core's term and name for the Helion at the node.
        val date = clock.date(at = node.instant)
        assertEquals("${date.term(Unit.Helion)} ${date.helionName}", node.title)
        assertEquals(date.text(DateForm.ShortLetters, finest = Unit.Preon), node.stamp)
        // The same node, asked for by its moment, is the same.
        assertEquals(node, NodeAlarms.node(clock, NodeKind.Node, node.instant))
        // A node whose ring has passed is not queued, though it is still ahead.
        assertEquals(node.id, upcoming(1, after = start.rings.advanced(1)).first().id)
    }

    @Test
    fun nothingRingsInTheQuietHours() {
        val quiet = QuietHours()
        assertTrue(quiet.isOn)
        assertEquals(23 to 7, quiet.from to quiet.to)
        fun at(hour: Int, minute: Int = 0) = CivilTime(year = 2026, month = 10, day = 8, hour = hour, minute = minute, second = 0).instant(utc)!!
        // Over midnight: from 23 up to, not with, 7.
        for ((hour, held) in listOf(22 to false, 23 to true, 0 to true, 6 to true, 7 to false, 12 to false)) {
            assertEquals("$hour", held, quiet.holds(at(hour, 30), utc))
        }
        // Within a day, the same hour twice (none), and switched off.
        val day = QuietHours(isOn = true, from = 1, to = 5)
        assertEquals(listOf(false, true, true, false), listOf(0, 1, 4, 5).map { day.holds(at(it), utc) })
        assertFalse(QuietHours(isOn = true, from = 4, to = 4).holds(at(4), utc))
        assertFalse(noQuiet.holds(at(2), utc))
        // They are the hours of the zone the device is in.
        val tokyo = ZoneId.of("Asia/Tokyo")
        assertTrue("midnight there", quiet.holds(at(15), tokyo))
        assertFalse("eight in the morning there", quiet.holds(at(23), tokyo))

        // The queue is as long, and none of it rings in those hours.
        val all = upcoming(80)
        val kept = upcoming(40, quiet = quiet)
        assertEquals(40, kept.size)
        assertEquals(all.filter { !quiet.holds(it.rings, utc) }.take(40), kept)
        assertNotEquals(all.take(40), kept)
        assertEquals(0, QuietHours.stepped(23, by = 1))
        assertEquals(23, QuietHours.stepped(0, by = -1))
        assertEquals("07:00", QuietHours.text(7))
    }

    // The queue

    @Test
    fun theQueueIsFilledWhenTheyAreSwitchedOn() = runBlocking<kotlin.Unit> {
        val centre = MemoryAlarmCentre()
        val alarms = AlarmModel(clock, centre)
        // Off until the person says otherwise, and filling asks nothing.
        assertFalse(alarms.settings.isOn)
        alarms.refill(a, utc)
        assertTrue(centre.nodes.isEmpty())
        assertFalse(alarms.rings)
        assertNull(alarms.next)

        alarms.setQuiet(noQuiet, a, utc)
        alarms.setOn(true, a, utc)
        val queue = centre.nodes
        assertEquals("the system had allowed it already", 0, centre.asked)
        assertTrue(alarms.rings)
        assertEquals(32, alarms.queued)
        val nodes = upcoming(32)
        assertEquals(nodes[0], alarms.next)
        assertEquals(nodes.map { it.id }, queue.map { it.id })
        val first = queue[0]
        assertEquals(listOf("35η David", "Begins in 1λ", "δ#2 ε#7 35η 0ι"), listOf(first.title, first.subtitle, first.body))
        assertEquals("start", first.kind)
        assertEquals(nodes[0].instant.microseconds, first.node)
        // The system counts seconds from now: the ring is that far off.
        for ((alarm, node) in queue.zip(nodes)) {
            assertEquals(node.rings.microseconds(since = a) / 1_000_000.0, alarm.delay, 1e-6)
            assertTrue(alarm.delay > 0)
        }
        // Only the last one says that the app must be opened.
        assertEquals(listOf(nodes[31].id), queue.filter { AlarmModel.LAST_LINE in it.body }.map { it.id })
    }

    @Test
    fun fillingAgainReplacesOnlyWhatDiffers() = runBlocking<kotlin.Unit> {
        val centre = MemoryAlarmCentre()
        val alarms = AlarmModel(clock, centre)
        alarms.setQuiet(noQuiet, a, utc)
        alarms.setOn(true, a, utc)
        val before = centre.nodes
        // Nothing passed: nothing is handed over again (the marks are the same).
        alarms.refill(a.advanced(1_000_000), utc)
        assertEquals(before.map { it.delay }, centre.nodes.map { it.delay })

        // The first has rung: the queue is as long, one further on.
        val first = alarms.next!!
        assertFalse(alarms.isDue(at = a))
        assertTrue(alarms.isDue(at = first.rings))
        val later = first.rings.advanced(1)
        alarms.refill(later, utc)
        var after = centre.nodes
        assertEquals(32, after.size)
        assertEquals(32, alarms.queued)
        assertFalse(after.any { it.id == first.id })
        assertEquals(before[1].id, alarms.next?.id)
        assertEquals(before.drop(1).map { it.id }, after.take(31).map { it.id })
        // What was the last no longer says so; the new last does.
        assertEquals(listOf(after[31].id), after.filter { AlarmModel.LAST_LINE in it.body }.map { it.id })
        assertNotEquals(before[31].id, after[31].id)
        // The others were left as they were handed over.
        assertEquals(before[6].delay, after[5].delay, 0.0)

        // The quiet hours take some out and put later ones in their place.
        alarms.setQuiet(QuietHours(), later, utc)
        after = centre.nodes
        assertEquals(32, after.size)
        assertEquals(upcoming(32, after = later, quiet = QuietHours()).map { it.id }, after.map { it.id })
        // Switched off, nothing waits.
        alarms.setOn(false, later, utc)
        assertTrue(centre.nodes.isEmpty())
        assertEquals(0, alarms.queued)
        assertNull(alarms.next)
    }

    @Test
    fun thePersonIsAskedOnceWhenTheyAreSwitchedOn() = runBlocking<kotlin.Unit> {
        // Allowed when asked: the queue is filled.
        var centre = MemoryAlarmCentre(AlarmPermission.NotAsked, answer = true)
        var alarms = AlarmModel(clock, centre)
        alarms.refill(a, utc)
        assertEquals("nothing is asked before the alarms are switched on", 0, centre.asked)
        assertEquals(AlarmPermission.NotAsked, alarms.permission)
        alarms.setOn(true, a, utc)
        alarms.refill(a, utc)
        assertEquals(1, centre.asked)
        assertTrue(alarms.rings)
        assertEquals(32, alarms.queued)

        // Refused: switched on, yet nothing rings and nothing is queued.
        centre = MemoryAlarmCentre(AlarmPermission.NotAsked, answer = false)
        alarms = AlarmModel(clock, centre)
        alarms.setOn(true, a, utc)
        assertEquals(1, centre.asked)
        assertEquals(AlarmPermission.Refused, alarms.permission)
        assertFalse(alarms.rings)
        assertTrue(centre.nodes.isEmpty())
        val reading = read(alarms)
        assertEquals("REFUSED", reading.state)
        assertTrue(reading.isRefused)
        assertTrue(reading.isOn)
        assertFalse(reading.isAllowed)
    }

    private fun read(alarms: AlarmModel, mode: DisplayMode = DisplayMode.Pure, test: String? = null): AlarmsReading =
        AlarmsReading.read(alarms.settings, alarms.permission, alarms.next, alarms.queued, test, clock, now = a, mode, event = alarms.nextEvent)

    @Test
    fun oneCanBeRungToHearIt() = runBlocking<kotlin.Unit> {
        val centre = MemoryAlarmCentre()
        val alarms = AlarmModel(clock, centre)
        assertNull(alarms.testLead)
        alarms.test(a)
        assertEquals(listOf(NodeAlarms.TEST_ID), centre.nodes.map { it.id })
        assertEquals("1λ", alarms.testLead)
        // A Flavon off, and it names no node.
        val lead = clock.instant(byStepping = Unit.Flavon, by = 1, from = a)
        assertEquals(lead.microseconds(since = a) / 1_000_000.0, centre.nodes[0].delay, 1e-6)
        assertEquals(0, centre.nodes[0].node)
        // Filling the queue leaves it be, switched off or on.
        alarms.refill(a, utc)
        assertEquals(listOf(NodeAlarms.TEST_ID), centre.nodes.map { it.id })
        alarms.setOn(true, a, utc)
        assertEquals(33, centre.nodes.size)
    }

    /** What waits is kept on the device: a restart of the phone forgets every alarm. */
    @Test
    fun whatWaitsIsReadBackAsItWasKept() {
        val node = upcoming(1)[0]
        val alarm = AlarmModel.alarm(node, now = a, tone = node.tone)
        val waiting = WaitingAlarm.of(alarm, now = 1_000_000)
        assertEquals(1_000_000 + node.rings.microseconds(since = a) / 1000.0, waiting.at.toDouble(), 1.0)
        val read = WaitingAlarm.parse(waiting.json)!!
        assertEquals(waiting.copy(alarm = alarm.copy(delay = 0.0)), read)
        assertEquals(alarm.mark, read.alarm.mark)
        // It rings for four Flavons; what is only told of still means something some minutes later.
        assertEquals(node.ends.microseconds(since = node.rings) / 1000.0, (waiting.ends - waiting.at).toDouble(), 1.0)
        assertEquals(listOf(false, true, true, false), listOf(-1L, 0, 80_000, 82_000).map { waiting.isNow(waiting.at + it) })
        val told = waiting.copy(alarm = alarm.copy(lasts = 0.0))
        assertEquals(listOf(true, false), listOf(300_000L, 700_000).map { told.isNow(told.at + it) })
    }

    // The events that do not ring

    /**
     * Every Helion's Peak and Valley, and all four points of each longer period, each told of once, as it passes (the owner,
     * 2026-12-22).
     */
    @Test
    fun theEventsThatDoNotRingAreToldOf() {
        val events = PeriodEvents.upcoming(clock, after = a, count = 400, quiet = noQuiet, zone = utc)
        assertEquals(400, events.size)
        assertEquals(events.map { it.instant }.sorted(), events.map { it.instant })
        assertEquals(400, events.map { it.id }.toSet().size)
        assertTrue(events.all { it.instant > a })
        // A Helion's own start and Node are never among them: they ring.
        val own = events.filter { it.rank == NodeRank.Helion }
        assertEquals(setOf(Quarter.Peak, Quarter.Valley), own.map { it.quarter }.toSet())
        for (event in own.take(20)) {
            val points = clock.points(Unit.Helion.level, index = event.helion)
            assertEquals(if (event.quarter == Quarter.Peak) points.peak else points.valley, event.instant)
            assertEquals("Helion ${event.quarter.name}", event.title)
        }
        // Each longer period has all four of its own, where the core says.
        val points = clock.points(Unit.Nuclide.level, index = clock.cycle(Unit.Nuclide.level, at = a).index + 1)
        val all = listOf(Quarter.End to points.start, Quarter.Peak to points.peak, Quarter.Node to points.node, Quarter.Valley to points.valley)
        for ((quarter, instant) in all) {
            val event = events.first { it.instant == instant }
            assertEquals(quarter, event.quarter)
            assertNotEquals(NodeRank.Helion, event.rank)
        }
        val end = events.last().instant
        for (rank in NodeRank.entries - NodeRank.Helion) {
            var at = a
            while (true) {
                val (quarter, instant) = attempt { clock.nextThreshold(rank.unit.level, after = at) } ?: break
                if (instant == null || instant > end) break
                assertTrue("$rank $quarter", events.any { it.instant == instant })
                at = instant
            }
        }
        assertTrue(events.any { it.title == "Nuclide begins" })
        assertTrue(events.any { it.title == "Nuclide Node" })
        // The words under it are the core's.
        val first = events[0]
        val date = clock.date(at = first.instant)
        assertEquals("${date.term(Unit.Helion)} ${date.helionName}", first.subtitle)
        assertEquals(date.text(DateForm.ShortLetters, finest = Unit.Preon), first.stamp)
        // None in the quiet hours.
        val quiet = PeriodEvents.upcoming(clock, after = a, count = 30, quiet = QuietHours(), zone = utc)
        assertEquals(events.filter { !QuietHours().holds(it.instant, utc) }.take(30), quiet)
    }

    @Test
    fun theEventsWaitBesideTheAlarms() = runBlocking<kotlin.Unit> {
        val centre = MemoryAlarmCentre()
        val alarms = AlarmModel(clock, centre)
        fun told() = centre.alarms.filter { it.isEvent }
        alarms.setQuiet(noQuiet, a, utc)
        assertTrue("nothing is told while the alarms are off", centre.alarms.isEmpty())
        alarms.setOn(true, a, utc)
        assertTrue(alarms.settings.tellsEvents)
        val events = PeriodEvents.upcoming(clock, after = a, count = PeriodEvents.BUDGET, quiet = noQuiet, zone = utc)
        assertEquals(events.map { it.id }, told().map { it.id })
        assertEquals(events[0], alarms.nextEvent)
        for ((alarm, event) in told().zip(events)) {
            assertEquals(event.instant.microseconds(since = a) / 1_000_000.0, alarm.delay, 1e-6)
            assertEquals(listOf(event.title, event.subtitle, event.stamp), listOf(alarm.title, alarm.subtitle, alarm.body))
            assertNull("it does not ring", alarm.tone)
        }
        // One has passed: the queue is filled again, though no node rang.
        assertFalse(alarms.isDue(at = a))
        assertTrue(alarms.isDue(at = minOf(events[0].instant, alarms.next!!.rings)))
        alarms.refill(events[0].instant.advanced(1), utc)
        assertEquals(PeriodEvents.BUDGET, told().size)
        assertEquals(events[1].id, told().first().id)
        // Not told of, the nodes ring on.
        alarms.setTellsEvents(false, a, utc)
        assertEquals(NodeAlarms.BUDGET, centre.alarms.size)
        assertTrue(told().isEmpty())
        assertNull(alarms.nextEvent)
        alarms.setTellsEvents(true, a, utc)
        alarms.setOn(false, a, utc)
        assertTrue(centre.alarms.isEmpty())
    }

    @Test
    fun alarmsSaysWhatIsToldOf() = runBlocking<kotlin.Unit> {
        val alarms = AlarmModel(clock, MemoryAlarmCentre())
        alarms.setQuiet(noQuiet, a, utc)
        alarms.setOn(true, a, utc)
        val event = alarms.nextEvent!!
        var reading = read(alarms)
        assertTrue(reading.tellsEvents)
        assertEquals("${event.title}, ${event.subtitle}", reading.event)
        assertEquals(clock.span(a, event.instant).text(maxParts = 2), reading.eventIn)
        assertTrue("${Quarter.Peak.name} and the ${Quarter.Valley.name} of each Helion" in reading.eventsNote)
        alarms.setTellsEvents(false, a, utc)
        reading = read(alarms)
        assertFalse(reading.tellsEvents)
        assertEquals("Not told", reading.eventsWord)
        assertNull(reading.event)
    }

    // Launches

    @Test
    fun onlyAnUnpinnedLaunchReachesTheSystem() {
        fun source(vararg arguments: String, isTest: Boolean = false) = AlarmSource.of(LaunchArguments.of(arguments.toList()), isTest)
        assertEquals(AlarmSource.System, source())
        // The app that these tests make, and every launch that pins anything.
        assertEquals(AlarmSource.Memory, source(isTest = true))
        assertEquals(AlarmSource.Memory, source("--t", VECTOR_A))
        assertEquals(AlarmSource.Memory, source("--screen", "alarms"))
        assertEquals(AlarmSource.Memory, source("--journal", "empty"))
        assertEquals(AlarmSource.Memory, source("--alarms", "off"))
        assertEquals(AlarmSource.ShownOn, source("--alarms", "on"))
        assertEquals(AlarmSource.System, source("--t", VECTOR_A, "--alarms", "system", isTest = true))
        assertNull(LaunchArguments.of(listOf("--alarms", "loud")).alarms)

        val pinned = launched("--t", VECTOR_A, "--screen", "alarms")
        assertEquals(Screen.Alarms, pinned.screen)
        assertFalse(pinned.alarms.reachesSystem)
        assertFalse(pinned.alarms.settings.isOn)
        assertFalse("a test's app reaches no system", launched().alarms.reachesSystem)
        // Shown switched on: as at that moment, with nothing asked.
        val shown = launched("--t", VECTOR_A, "--zone", "UTC", "--alarms", "on")
        assertFalse(shown.alarms.reachesSystem)
        assertTrue(shown.alarms.rings)
        assertEquals(32, shown.alarms.queued)
        assertNotNull(shown.alarms.nextEvent)
        assertEquals("35η David", shown.alarms.next?.title)
    }

    // A pressed alarm and the journal

    @Test
    fun aPressedAlarmOpensTheJournalAtItsNode() {
        val model = launched("--t", VECTOR_A, "--screen", "ladder")
        val node = upcoming(2)[1]
        model.openAlarm(at = node.instant.microseconds, NodeKind.Node)
        assertEquals(Screen.Journal, model.screen)
        assertEquals(node, model.alarms.opened)
        assertEquals(node, model.alarms.node(at = node.instant.microseconds, NodeKind.Node))
    }

    @Test
    fun anEntryWrittenAtANodeSaysWhichOne() = runBlocking<kotlin.Unit> {
        // The journal follows its store for as long as this is not ended.
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val journal = JournalModel(JournalSource.Empty, a, context = null, scope)
        val node = upcoming(2)[1]
        val draft = EntryDraft(capture = node)
        assertTrue("a node alone is not an entry yet", draft.isEmpty)
        val written = node.instant.advanced(5_000_000)
        assertTrue(journal.save(draft.copy(text = "At the node."), written, utc))
        journal.activate()
        eventually { journal.entries.size == 1 }
        val record = journal.entries.first().record
        // The entry stands at its node, as in the old journal, whenever it was written.
        assertEquals(RecordTime.seconds(node.instant), record.time, 0.0)
        val capture = record.data["capture"]?.`object`!!
        assertEquals(listOf("at", "boundary", "level", "rarity"), capture.keys.sorted())
        assertEquals("rare", capture["rarity"]?.string)
        assertEquals("helion", capture["level"]?.string)
        assertEquals("node", capture["boundary"]?.string)
        journal.rest()
        scope.cancel()
    }

    private suspend fun eventually(holds: () -> Boolean) {
        repeat(400) {
            if (holds()) return
            delay(10)
        }
        throw AssertionError("it never came to hold")
    }

    // The screen

    @Test
    fun alarmsIsOneOfTheThingsSettingsHolds() {
        assertEquals("ALARMS", Screen.Alarms.word)
        assertEquals(Screen.Settings, Screen.Alarms.tab)
        for (layout in LayoutClass.entries) {
            val places = AlarmsPlaces(layout)
            assertAtLeast(44f, places.back.height)
            assertFalse(places.back.overlaps(ChromePlaces(layout).modeHitFrame(Screen.Alarms)))
        }
    }

    @Test
    fun theReadingAtVectorA() = runBlocking<kotlin.Unit> {
        val alarms = AlarmModel(clock, MemoryAlarmCentre())
        var pure = read(alarms)
        assertEquals("OFF", pure.state)
        assertFalse(pure.isOn)
        assertEquals("Switch on", pure.switchWord)
        assertEquals("A ring 1λ before each Helion begins, and 1λ before its Node.", pure.what)
        assertNull(pure.next)
        assertNull(pure.ringsIn)
        assertNull(pure.test)
        alarms.setOn(true, a, utc)
        pure = read(alarms, test = "1λ")
        assertEquals("ON", pure.state)
        assertTrue(pure.rings)
        assertEquals("Switch off", pure.switchWord)
        assertEquals("35η David, Begins", pure.next)
        assertEquals("6ι 15λ", pure.ringsIn)
        assertEquals(clock.span(a, alarms.next!!.rings).text(maxParts = 2), pure.ringsIn)
        assertEquals(32, pure.queued)
        assertEquals("A test rings in 1λ.", pure.test)
        assertTrue(pure.quietOn)
        assertEquals("Kept", pure.quietWord)
        // Pure mode shows no hour of the Earth's day; Earth mode shows them, led by its sign.
        assertNull(pure.quietHours)
        for (text in listOfNotNull(pure.what, pure.next, pure.ringsIn, pure.note, pure.quietNote, pure.state)) {
            assertFalse(text, Regex("""\d\d:\d\d|hour of|minute|second""").containsMatchIn(text))
        }
        val earth = read(alarms, DisplayMode.Earth)
        assertEquals("⊕ 23:00 to 07:00", earth.quietHours)
        assertEquals(pure.next, earth.next)
    }
}
