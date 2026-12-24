package org.fractonica.clock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.fleet.FleetSource
import org.fractonica.clock.journal.JournalModel
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.watch.NoSound
import org.fractonica.clock.watch.PairedWatchHub
import org.fractonica.clock.watch.PictureReader
import org.fractonica.clock.watch.WatchModel
import org.fractonica.clock.watch.WatchedImage
import org.fractonica.instruments.LiveInstrument
import org.fractonica.instruments.LiveModel
import org.fractonica.instruments.LiveSource
import org.fractonica.instruments.LiveTable
import org.fractonica.instruments.PairingDraft
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.Teardown
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertNull
import org.junit.Rule
import java.util.concurrent.Executors

/** Tests with the app's own models at a private hub, all of them on one thread, as an app runs them on its main one. */
abstract class PairedAppTest {
    @get:Rule
    val teardown = Teardown()
    private val main = Executors.newSingleThreadExecutor { Thread(it, "main") }.asCoroutineDispatcher()
    protected val scope = CoroutineScope(SupervisorJob() + main)

    protected fun onMain(test: suspend CoroutineScope.() -> Unit) {
        teardown.add {
            scope.cancel()
            main.close()
        }
        runBlocking(main) { test() }
    }

    protected suspend fun startHub(): TestHub = teardown.closing(TestHub()).also { it.ask("network_set", "ssid" to "test-net") }

    /** One of the hub's ops. The app goes on meanwhile: the hub may wait for its answer. */
    protected suspend fun TestHub.ask(op: String, vararg input: Pair<String, Any>): JSONValue = withContext(Dispatchers.IO) { op(op, jsonOf(*input)) }

    protected suspend fun TestHub.code(name: String, scopes: List<String>? = null): String = withContext(Dispatchers.IO) { pairingCode(name, scopes) }

    /**
     * An app as it is at launch, in a folder of its own. It lends a made camera and a made tone, and opens neither a camera nor a
     * microphone. A process has room for one node only: of two apps in a test one is a device.
     */
    protected inner class Phone {
        private val home = temporaryFolder("fx-phone")
        val journal = JournalModel(JournalSource.Live(home), Instant.now, null, scope)
        val live = LiveModel(LiveSource.Made, FleetModel.folder(journal), LiveTable(listOf(LiveInstrument.Back, LiveInstrument.Mic)), scope = scope)
        val fleet = FleetModel(FleetSource.Live, journal, live, Instant.now, scope = scope)

        /** The pictures are read by their heads: there is no `Bitmap` here. */
        val watch = WatchModel(
            PairedWatchHub { journal.engine.api() }, NoSound, FleetModel.folder(journal), Catalogue.saros141, scope,
            pictures = { PictureReader { WatchedImage(null, it.width, it.height) } },
        ) { fleet.standing?.let { WatchModel.Owner(it.hub, it.client) } }

        init {
            journal.activate()
            fleet.activate()
            teardown.add { withContext(main) { leave() } }
        }

        /** Gives the hub's code to the app's own form. */
        suspend fun give(hub: TestHub, name: String = "Test", scopes: List<String>? = null) {
            journal.pairing = PairingDraft(hub.address.description, hub.code(name, scopes))
            journal.pair()
            assertNull(journal.pairing.problem)
        }

        private suspend fun leave() {
            watch.rest()
            journal.unpair()
            eventually("the node ends") { !fleet.isDevice }
            fleet.rest()
            journal.rest()
            home.deleteRecursively()
        }
    }
}
