package org.fractonica.clock

import androidx.compose.ui.geometry.Rect
import org.fractonica.clock.journal.EntryDraft
import org.fractonica.clock.journal.JournalDemo
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.journal.RecordTime
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.EntryReading
import org.fractonica.clock.model.readings.HubReading
import org.fractonica.clock.model.readings.JournalReading
import org.fractonica.clock.screens.chrome.ChromePlaces
import org.fractonica.clock.screens.hub.HubPlaces
import org.fractonica.clock.screens.journal.JournalPlaces
import org.fractonica.clock.screens.journal.spoken
import org.fractonica.instruments.PairingDraft
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Unit
import org.fractonica.kit.attempt
import org.fractonica.link.client.PairingLink
import org.fractonica.link.client.SyncEngine
import org.fractonica.link.records.JournalEntry
import org.fractonica.link.records.ParkedRecord
import org.fractonica.link.records.RemoteLink
import org.fractonica.link.records.StoredRecord
import org.fractonica.look.LayoutClass
import org.fractonica.look.rect
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId

/**
 * JOURNAL and HUB: which journal a launch shows, the timeline's reading (every Fractonica word the core's, no Earth text in pure
 * mode), the hub's words, the journal's model on a store in memory, and where the two screens sit in the chrome.
 *
 * Nothing here talks to a hub.
 */
class JournalTests : PairedAppTest() {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneId.of("UTC")

    /** The journal's own: what the boards sent is [FeedTests]' matter. */
    private val demo = JournalDemo.records(around = a).filter { it.kind == JournalEntry.kind }.map { StoredRecord(it) }
        .sortedWith(compareByDescending(StoredRecord::time).thenByDescending(StoredRecord::id))

    private fun journal(source: JournalSource) = JournalModel(source, a, null, scope)

    private fun later(seconds: Long): Instant = Instant(a.microseconds + seconds * 1_000_000)

    // Which journal

    @Test
    fun aLaunchThatPinsAnythingNeverShowsThePersonsJournal() {
        fun source(vararg arguments: String, isTest: Boolean = false) = JournalSource.of(LaunchArguments.of(arguments.toList()), isTest)
        assertEquals(JournalSource.Live(null), source())
        assertEquals("an app under test shows none", JournalSource.Empty, source(isTest = true))
        assertEquals(JournalSource.Demo, source("--t", VECTOR_A))
        assertEquals(JournalSource.Demo, source("--screen", "journal"))
        assertEquals(JournalSource.Empty, source("--journal", "empty"))
        assertEquals(JournalSource.Live(null), source("--journal", "live"))
        assertEquals(JournalSource.Demo, source("--journal", "nonsense", "--mode", "earth"))
        assertEquals(JournalSource.Live(File("/tmp/somewhere")), source("--journal-home", "/tmp/somewhere"))
        assertEquals(JournalSource.Demo, source("--journal-home", "/tmp/somewhere", "--journal", "demo"))
        assertEquals(Screen.Hub, LaunchArguments.of(listOf("--screen", "hub")).screen)
        assertEquals(Screen.Journal, LaunchArguments.of(listOf("--screen", "journal")).screen)
    }

    // The timeline

    @Test
    fun theTimelineIsReadByTheCore() {
        val reading = JournalReading.read(demo, clock, DisplayMode.Pure, utc)
        assertEquals(8, reading.sections.sumOf { it.rows.size })
        // Newest first: the Helion of vector A leads, with its name.
        val first = reading.sections.first()
        val date = clock.date(a)
        assertEquals("34η", first.helion)
        assertEquals(date.term(Unit.Helion), first.helion)
        assertEquals("Jesse", first.name)
        assertEquals(date.helionName, first.name)
        assertEquals("δ#2 ε#7", first.nuclide)
        assertEquals(clock.pentad(a).name, first.pentad)
        assertEquals(listOf("demo-8", "demo-7", "demo-6"), first.rows.map { it.id })
        // Every row's place is the core's reading of its own time.
        val entries = demo.associateBy { it.id }
        for (section in reading.sections) for (row in section.rows) {
            val written = clock.date(RecordTime.instant(entries.getValue(row.id).time))
            assertEquals(row.id, "${written.term(Unit.Preon)} ${written.term(Unit.Flavon)}", row.place)
            assertEquals(row.id, written.term(Unit.Helion), section.helion)
            assertEquals(row.id, written.helionName, section.name)
        }
        // Helions run downwards, and a band stands only where it changes.
        assertEquals(listOf("34η", "33η", "31η", "29η", "24η"), reading.sections.map { it.helion })
        assertNull(reading.sections[1].nuclide)
        assertNull(reading.sections[1].pentad)
        var pentad = ""
        for (section in reading.sections) {
            val name = clock.pentad(RecordTime.instant(entries.getValue(section.rows.first().id).time)).name
            assertEquals(section.helion, name.takeIf { it != pentad }, section.pentad)
            pentad = name
        }
        // What the rows carry of the entries.
        val walk = first.rows[0]
        assertEquals("🌙", walk.emoji)
        assertEquals("Night walk", walk.title)
        assertEquals(2, walk.blobs.size)
        assertNull(first.rows[1].title)
    }

    @Test
    fun pureModeCarriesNoEarthText() {
        val pure = JournalReading.read(demo, clock, DisplayMode.Pure, utc)
        for (section in pure.sections) {
            assertNull(section.earth)
            for (row in section.rows) {
                assertNull(row.earth)
                assertFalse(row.spoken, ":" in row.spoken)
            }
        }
        val earth = JournalReading.read(demo, clock, DisplayMode.Earth, utc)
        assertEquals("THU 8 OCT 2026", earth.sections.first().earth)
        assertEquals("11:56", earth.sections.first().rows.first().earth)
        assertEquals("TUE 6 OCT 2026", earth.sections.last().earth)
        // The same Fractonica in both modes.
        assertEquals(pure.sections.map { it.helion }, earth.sections.map { it.helion })
        assertEquals(pure.sections.flatMap { it.rows }.map { it.place }, earth.sections.flatMap { it.rows }.map { it.place })

        val entry = StoredRecord(JournalEntry("🌙", "At A", "Text").record(id = "at-a", time = RecordTime.seconds(a), now = 0.0))
        val opened = EntryReading.read(entry, clock, DisplayMode.Pure, utc)
        assertEquals("α#6 β#4 γ#4 δ#2 ε#7 34η 29ι 8λ", opened.stamp)
        assertEquals("Jesse", opened.name)
        assertEquals(clock.pentad(a).name, opened.pentad)
        assertNull(opened.earth)
        val inEarth = EntryReading.read(entry, clock, DisplayMode.Earth, utc)
        assertEquals(opened.stamp, inEarth.stamp)
        assertEquals(EarthText.dateLine(a, utc), inEarth.earth)
        assertTrue("2026" in inEarth.earth.orEmpty())
    }

    @Test
    fun anEntryOutsideTheCatalogueIsSaidSo() {
        // A thousand years ago: before the catalogue's first eclipse.
        val old = StoredRecord(JournalEntry(markdown = "Long ago").record(id = "old", time = -30_000_000_000.0, now = 0.0))
        assertNull(attempt { clock.date(RecordTime.instant(old.time)) })
        val reading = JournalReading.read(listOf(old), clock, DisplayMode.Pure, utc)
        assertEquals(1, reading.sections.size)
        assertEquals("", reading.sections[0].helion)
        assertTrue(reading.sections[0].name, reading.sections[0].name.startsWith("OUT OF CATALOGUE"))
        assertEquals("", reading.sections[0].rows.first().place)
        assertTrue(EntryReading.read(old, clock, DisplayMode.Pure, utc).stamp.startsWith("OUT OF CATALOGUE"))
    }

    // The hub's words

    @Test
    fun theHubsReading() {
        fun read(status: SyncEngine.Status, mode: DisplayMode = DisplayMode.Pure) = HubReading.read(status, demo, clock, now = a, mode, utc)
        val unpaired = read(SyncEngine.Status())
        assertEquals("Not paired", unpaired.state)
        assertFalse(unpaired.isPaired)
        assertTrue(unpaired.isTrouble)
        assertNull(unpaired.lastSync)
        assertEquals("", unpaired.name)

        // In sync, last agreed an hour before A.
        val before = later(-3_600)
        val status = SyncEngine.Status(
            SyncEngine.State.Idle,
            RemoteLink(hub = "h1", name = "study", address = "http://hub.test:7424", client = "c1", cursor = 9, synced = RecordTime.seconds(before)),
            pending = 2, parked = listOf(ParkedRecord("demo-8", "x", "forbidden", "this client may not write journal.entry")))
        val pure = read(status)
        assertEquals("In sync", pure.state)
        assertTrue(pure.isPaired)
        assertFalse(pure.isTrouble)
        assertEquals("study", pure.name)
        assertEquals("http://hub.test:7424", pure.address)
        assertEquals(2, pure.waiting)
        // Pure: a span the core wrote, nothing of Earth.
        assertEquals(clock.span(before, a).text(maxParts = 2), pure.lastSync)
        assertFalse(":" in pure.lastSync.orEmpty() || "⊕" in pure.lastSync.orEmpty())
        assertEquals(listOf(HubReading.Refused("demo-8", "🌙 Night walk", "this client may not write journal.entry")), pure.refused)
        assertEquals("⊕ 11:00", read(status, DisplayMode.Earth).lastSync)

        val states = listOf(
            Triple(SyncEngine.State.Syncing, "Syncing", false), Triple(SyncEngine.State.Offline, "Offline", true),
            Triple(SyncEngine.State.Revoked, "Revoked", true), Triple(SyncEngine.State.OtherHub, "Another hub", true))
        for ((state, word, trouble) in states) {
            val reading = read(status.copy(state = state, problem = "the hub's own words"))
            assertEquals(word, reading.state)
            assertEquals(word, trouble, reading.isTrouble)
            val told = state == SyncEngine.State.Offline || state == SyncEngine.State.Revoked
            assertEquals(word, if (told) "the hub's own words" else null, reading.problem)
        }
    }

    // The model, on a store in memory

    @Test
    fun theDemoJournalIsWrittenAndCorrectedInMemory() = onMain {
        val journal = journal(JournalSource.Demo)
        assertFalse(journal.isLive)
        assertEquals("shown at once, before the store has them", 13, journal.entries.size)
        journal.activate()
        eventually("the store has them") { journal.count == 13 }

        assertTrue(EntryDraft().isEmpty)
        val draft = EntryDraft(emoji = " 🔭 ", text = "  Clear sky tonight.  ")
        assertFalse(draft.isEmpty)
        assertTrue(journal.save(draft, a, utc))
        eventually("it is kept") { journal.count == 14 }
        val made = journal.entries.first()
        assertEquals(RecordTime.seconds(a), made.time, 0.0)
        assertEquals("UTC", made.zone)
        assertEquals(JournalEntry(emoji = "🔭", markdown = "Clear sky tonight."), JournalEntry(made.data))

        // Correcting keeps the time and the id, and moves the version on.
        val later = later(600)
        assertTrue(journal.save(EntryDraft(made.id, "🔭", "Sky", "Clear sky tonight."), later, utc))
        eventually("it is corrected") { journal.entry(made.id)?.updated == RecordTime.seconds(later) }
        val now = journal.entry(made.id)!!
        assertEquals(made.time, now.time, 0.0)
        assertEquals("Sky", JournalEntry(now.data).title)
        assertEquals(14, journal.count)

        // Search narrows what is shown, not what is counted.
        journal.search = "clear SKY"
        eventually("one is found") { journal.entries.size == 1 }
        assertEquals(made.id, journal.entries.first().id)
        assertEquals(14, journal.count)
        journal.search = ""
        eventually("all are back") { journal.entries.size == 14 }

        journal.delete(made.id, later)
        eventually("it is gone") { journal.count == 13 }
        assertNull(journal.entry(made.id))
        // A made-up journal has no hub and asks for no network.
        assertEquals(SyncEngine.State.Unpaired, journal.status.state)
        journal.lookNearby()
        assertTrue(journal.nearby.isEmpty())
        journal.rest()
    }

    @Test
    fun thePairingFormIsFilledAndNeverPairsByItself() = onMain {
        val journal = journal(JournalSource.Empty)
        // What was read fills the form and takes an earlier try's words with it.
        journal.pairing = journal.pairing.copy(problem = "an earlier try")
        journal.take(scanned = PairingLink.of("fractonica://pair?hub=http%3A%2F%2Fhub.test%3A7424&code=W9SR-JDWZ")!!)
        assertEquals(PairingDraft("http://hub.test:7424", "W9SR-JDWZ"), journal.pairing)
        assertEquals(SyncEngine.State.Unpaired, journal.status.state)

        // What `fr records pair` prints, pasted whole.
        journal.pairing = PairingDraft()
        journal.take(
            pasted = "code 2345-6789 (good for 10 min)\n  hub  http://other.test:7424\n" +
                "  link fractonica://pair?hub=http%3A%2F%2Fother.test%3A7424&code=2345-6789\n")
        assertEquals("http://other.test:7424", journal.pairing.address)
        assertEquals("2345-6789", journal.pairing.code)
        journal.take(pasted = "w9srjdwz")
        assertEquals("W9SR-JDWZ", journal.pairing.code)
        journal.take(pasted = "what is this")
        assertNotNull(journal.pairing.problem)

        // A form that cannot be right says why and asks no hub.
        journal.pairing = PairingDraft("", "W9SR-JDWZ")
        journal.pair()
        assertEquals("That is not an address", journal.pairing.problem)
        journal.pairing = PairingDraft("hub.test", "123")
        journal.pair()
        assertEquals("A code is 8 letters and digits", journal.pairing.problem)
        assertFalse(journal.pairing.isBusy)
    }

    // The chrome

    @Test
    fun theJournalAndTheHubInTheChrome() {
        assertEquals("JOURNAL", Screen.Journal.word)
        assertEquals("HUB", Screen.Hub.word)
        for (layout in LayoutClass.entries) {
            val places = ChromePlaces(layout)
            // JOURNAL is a tab; HUB is one of the things SETTINGS holds, and lights its sigil.
            assertTrue(places.isLit(Screen.Journal, active = Screen.Journal))
            assertTrue(places.isLit(Screen.Settings, active = Screen.Hub))
            assertFalse(places.isLit(Screen.Journal, active = Screen.Hub))
            assertEquals(places.sigil(Screen.Settings), places.sigil(Screen.Hub))

            // What is pressed is clear of the mode control and at least 44 view points each way on a phone drawn at 0.88.
            val journal = JournalPlaces(layout)
            val mode = places.modeHitFrame(on = Screen.Journal)
            val compose = square(journal.compose.x, journal.compose.y)
            val search = journal.search.let { Rect(it.left, it.top - 8, it.right, it.bottom + 8) }
            for (frame in listOf(journal.hubFrame, search, compose)) {
                assertFalse("$layout $frame", frame.overlaps(mode))
                if (layout == LayoutClass.Phone) assertAtLeast(33f, frame.minDimension * 0.88f, "$frame")
            }
            assertFalse(journal.hubFrame.overlaps(search))
            assertAtMost(compose.left, journal.search.right)
            assertAtMost(journal.timeline.top + 4, search.bottom)

            // HUB's way back to SETTINGS.
            val hub = HubPlaces(layout)
            assertFalse("$layout", hub.back.overlaps(places.modeHitFrame(on = Screen.Hub)))
            assertAtLeast(38f, hub.back.height * 0.88f)
            assertAtMost(hub.content.top + 4, hub.back.bottom)
            assertAtMost(hub.content.right, hub.back.right)
        }
    }

    @Test
    fun theCamerasMarkStandsBesideTheComposers() {
        for (layout in LayoutClass.entries) {
            val plain = JournalPlaces(layout)
            val places = JournalPlaces(layout, films = true)
            val compose = square(places.compose.x, places.compose.y)
            val film = square(places.film.x, places.film.y)
            // The composer's mark stays where it was; the camera's is left of it, and the two do not overlap.
            assertEquals(plain.compose, places.compose)
            assertClose(compose.left, film.right)
            assertClose(places.compose.y, places.film.y)
            assertFalse("$layout", film.overlaps(ChromePlaces(layout).modeHitFrame(on = Screen.Journal)))
            if (layout == LayoutClass.Phone) assertAtLeast(33f, film.minDimension * 0.88f)
            // The line to search on is shorter by it, and still a line.
            assertAtMost(film.left, places.search.right)
            assertLess(plain.search.width, places.search.width)
            assertAtLeast(200f, places.search.width)
            assertClose(plain.search.left, places.search.left)
            assertFalse("$layout", places.hubFrame.overlaps(film))
        }
    }

    private fun square(x: Float, y: Float) = rect(x - 24, y - 24, 48f, 48f)

    @Test
    fun theModelStepsNothingOnTheTwoScreens() {
        val model = launched("--t", VECTOR_A, "--screen", "journal")
        assertEquals(Screen.Journal, model.screen)
        assertEquals(JournalSource.Demo, model.journal.source)
        val before = Triple(model.focus, model.lensLevel, model.cursor)
        model.step(by = 1)
        model.screen = Screen.Hub
        model.step(by = -1)
        assertEquals(before, Triple(model.focus, model.lensLevel, model.cursor))
    }
}
