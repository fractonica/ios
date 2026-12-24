package org.fractonica.clock

import kotlinx.coroutines.delay
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.watch.TakingOutcome
import org.fractonica.clock.watch.WatchState
import org.fractonica.clock.watch.WatchTarget
import org.fractonica.instruments.LiveInstrument
import org.fractonica.kit.Instant
import org.fractonica.link.records.FeedEntry
import org.fractonica.link.records.StoredRecord
import org.fractonica.link.records.get
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Watching and taking with a private hub (WATCH-1): one app lends made pictures and a tone, another watches them with the app's own
 * models, has a photo, a film and a recording taken, finds them in its journal and deletes them. No real camera or microphone, and no
 * sound.
 */
class WatchHubTests : PairedAppTest() {
    private lateinit var hub: TestHub
    private lateinit var lender: Phone
    private lateinit var phone: Phone

    private fun watched(test: suspend () -> Unit) = onMain {
        hub = startHub()
        lender = Phone()
        phone = Phone()
        lender.give(hub, "Lens")
        eventually("the lender is a device") { lender.fleet.isDevice }
        // What an app needs to watch and to take is `devices`. (A process has room for one node only.)
        phone.give(hub, "Phone", scopes = listOf("read", "write", "devices"))
        eventually("the phone sees the boards") { phone.fleet.showsTab }
        for (instrument in listOf(LiveInstrument.Back, LiveInstrument.Mic)) lender.live.setSwitch(true, of = instrument)
        phone.watch.activate()
        test()
    }

    private val camera: WatchTarget get() = WatchTarget(lender.fleet.deviceID, "back", capability = "fr.camera")
    private val microphone: WatchTarget get() = WatchTarget(lender.fleet.deviceID, "mic", capability = "fr.audio_in")

    /** What was taken is in the phone's journal, and can be deleted there and with it on the hub. */
    private suspend fun isInTheJournalAndDeletable(entry: String?, medium: FeedEntry.Medium): StoredRecord {
        eventually("the $medium is in the journal") { phone.journal.entry(entry!!) != null }
        val record = phone.journal.entry(entry!!)!!
        assertEquals(medium, FeedEntry.of(record.record)?.medium)
        assertEquals("it is this app's to delete", phone.journal.status.link?.client, record.source)
        phone.journal.delete(entry, at = Instant.now)
        eventually("the $medium is gone on the hub") {
            val answer = hub.ask("record_get", "id" to entry)
            answer["record"]["deleted"]?.bool == true || answer["deleted"]?.bool == true
        }
        assertTrue(phone.journal.status.parked.isEmpty())
        return record
    }

    @Test
    fun aPhotoAndAFilmOfWhatIsWatched() = watched {
        val watch = phone.watch
        watch.show(camera)
        eventually("the picture is live") { watch.frame.image != null && watch.state.phase == WatchState.Phase.Live }
        val image = watch.frame.image!!
        assertTrue("it is held upright", image.height > image.width)
        watch.take("photo")
        eventually("a photo", within = 30.0) { watch.outcomes[camera] != null }
        assertNull(watch.outcomes[camera]?.problem)
        assertEquals("the picture goes on", WatchState.Phase.Live, watch.state.phase)
        val photo = isInTheJournalAndDeletable(watch.outcomes[camera]?.entry, FeedEntry.Medium.Photo)
        assertNotNull("a random one", FeedEntry.of(photo.record)?.emoji)

        // The film goes on while the app is left, and is stopped on return.
        watch.take("video")
        eventually("it films") { watch.recording(of = camera) != null }
        delay(2000)
        watch.rest()
        delay(2000)
        watch.activate()
        val film = watch.recording(of = camera)!!
        eventually("the picture is back") { watch.state.phase == WatchState.Phase.Live }
        watch.finish(film)
        eventually("a film", within = 40.0) { watch.outcomes[camera] != null }
        assertNull(watch.outcomes[camera]?.problem)
        val record = isInTheJournalAndDeletable(watch.outcomes[camera]?.entry, FeedEntry.Medium.Video).record
        val lasted = record.end!! - record.time
        assertTrue("also while the app was away: $lasted", lasted > 3 && lasted < 15)
    }

    @Test
    fun aRecordingOfWhatIsHeard() = watched {
        val watch = phone.watch
        watch.show(microphone)
        delay(1000)
        assertFalse("nobody asked for it", LiveInstrument.Mic in lender.live.live)
        watch.listen(true)
        eventually("it is heard") { watch.frame.heard > 5 && watch.state.phase == WatchState.Phase.Live }
        assertTrue("the tone is loud", watch.frame.trace.levels.filterNotNull().last() > 0.5)
        watch.take("audio")
        eventually("it records") { watch.recording(of = microphone) != null }
        delay(3000)
        watch.finish(watch.recording(of = microphone)!!)
        eventually("a recording", within = 30.0) { watch.outcomes[microphone] != null }
        assertNull(watch.outcomes[microphone]?.problem)
        val entry = isInTheJournalAndDeletable(watch.outcomes[microphone]?.entry, FeedEntry.Medium.Audio)
        assertTrue("it can be drawn", FeedEntry.of(entry.record)!!.levels.max() > 0.3)
    }

    @Test
    fun theHubIsRestartedWhileItIsWatched() = watched {
        val watch = phone.watch
        watch.show(camera)
        eventually("the picture is live") { watch.state.phase == WatchState.Phase.Live }
        watch.take("video")
        eventually("it films") { watch.recording(of = camera) != null }
        hub.stop()
        eventually("it says so") { watch.state.phase == WatchState.Phase.Lost }
        assertNotNull("the last picture stays", watch.frame.image)
        hub = teardown.closing(TestHub(home = hub.home, port = hub.clientPort, nodePorts = hub.nodePorts))
        eventually("the picture is back by itself", within = 40.0) { watch.state.phase == WatchState.Phase.Live }
        // Nothing is left of the film: it is said, not waited for.
        eventually("the film is over", within = 40.0) { watch.outcomes[camera]?.problem == TakingOutcome.thrownAway }
        assertNull(watch.recording(of = camera))
    }

    @Test
    fun aNamedCaptureIsRunFromItsPage() = watched {
        val watch = phone.watch
        val alias = lender.fleet.standing!!.alias!!
        hub.ask("capture_set", "name" to "sky", "device" to alias, "take" to "photo", "from" to "back", "title" to "The sky")
        watch.show(camera)
        eventually("it is offered") { watch.captures(of = camera).map { it.name } == listOf("sky") }
        watch.run(watch.captures(of = camera).first())
        eventually("it was taken", within = 30.0) { watch.outcomes[camera] != null }
        assertNull(watch.outcomes[camera]?.problem)
        val id = watch.outcomes[camera]!!.entry!!
        eventually("it is in the journal") { phone.journal.entry(id) != null }
        val entry = phone.journal.entry(id)!!
        assertEquals("The sky", FeedEntry.of(entry.record)?.title)
        assertFalse("the owner's capture is the hub's own: it is deleted there", entry.source == phone.journal.status.link?.client)
    }

    /** In BOARDS the one app sees the other, and asks it to show which one it is. */
    @Test
    fun anotherAppIsSeenAndAskedToShowItself() = watched {
        val fleet = phone.fleet
        fleet.activate()
        fleet.isWatched = true
        eventually("the lender is in the list") { fleet.board(lender.fleet.deviceID)?.isHere == true }
        val board = fleet.board(lender.fleet.deviceID)!!
        assertEquals(listOf("back", "mic"), board.instruments.map { it.name }.filter { it in setOf("back", "mic") })
        assertTrue(fleet.canReach(board))
        fleet.identify(board)
        assertEquals(true, fleet.answer(board, FleetModel.itself, "identify")?.ok)
        eventually("it shows its name") { lender.fleet.identity == lender.fleet.standing?.alias }
        fleet.isWatched = false
        eventually("the link rests") { !fleet.canReach(board) }
    }
}
