package org.fractonica.node

import kotlinx.coroutines.delay
import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.client.PictureBlock
import org.fractonica.link.client.StreamEvent
import org.fractonica.link.client.StreamLink
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** A device's camera and microphone watched by another app of the same hub, over the client port (WATCH-1). */
class WatchTests : NodeTest(
    NodeBlock(deviceID = "02a0b1c2d3e7", board = "android-phone", profile = "fractonica"),
    listOf(NodeInstrument("cam", NodeInstrument.Kind.Camera()), NodeInstrument("mic", NodeInstrument.Kind.Microphone())),
) {
    /** What a link told, in order: `welcome`, `started`, `waiting off`, …, and how much came. */
    private data class Told(
        val said: List<String> = emptyList(), val pictures: Int = 0, val picture: PictureBlock? = null, val samples: Int = 0, val rate: Int = 0,
    ) {
        fun and(event: StreamEvent): Told = when (event) {
            is StreamEvent.Picture -> copy(pictures = pictures + 1, picture = event.block)
            is StreamEvent.Sound -> copy(samples = samples + event.block.samples.size, rate = event.block.rate)
            is StreamEvent.Welcome -> copy(said = said + "welcome")
            is StreamEvent.Started -> copy(said = said + "started")
            is StreamEvent.Ended -> copy(said = said + "ended ${event.reason}")
            is StreamEvent.Waiting -> copy(said = said + "waiting ${event.reason}")
            is StreamEvent.Gap -> copy(said = said + "gap")
            is StreamEvent.Lost -> copy(said = said + "lost")
            is StreamEvent.Refused -> copy(said = said + "refused ${event.code}")
            StreamEvent.Unpaired -> copy(said = said + "unpaired")
        }
    }

    /** Events come one at a time. */
    private class Watched {
        @Volatile
        var now = Told()
            private set

        fun take(event: StreamEvent) {
            now = now.and(event)
        }
    }

    private val links = ArrayList<StreamLink>()
    private lateinit var watcher: TestHub.OtherClient

    init {
        node.onCamera = { number, wish -> film(number, wish, stands = false) }
        node.onMicrophone = ::sound
    }

    private fun watched(body: suspend () -> Unit) = test {
        start()
        watcher = hub.otherClient("Watcher", listOf("read", "write", "devices"))
        body()
    }

    private suspend fun watched(instrument: String, of: String = "test-phone", by: HubAPI? = null): Watched {
        val told = Watched()
        val link = StreamLink(device = of, instrument = instrument, api = { by ?: watcher.api }, events = told::take)
        links += link
        teardown.add { link.stop() }
        link.start()
        return told
    }

    @Test
    fun aPictureAndASoundComeAndStop() = watched {
        for (number in 0..1) node.setAccess(NodeAccess.Open, of = number)
        val picture = watched("cam")
        val sound = watched("mic")
        eventually("pictures come") { picture.now.pictures > 10 }
        eventually("sound comes") { sound.now.samples > 48_000 }
        assertEquals(48_000, sound.now.rate)
        val last = picture.now.picture!!
        assertEquals(1280 to 720, last.width to last.height)
        assertEquals(listOf<Byte>(-1, 0xD9.toByte()), last.jpeg.takeLast(2))
        // Longer than the six seconds after which the hub drops an app that answers no ping.
        delay(8000)
        val before = picture.now.pictures
        eventually("they still come") { picture.now.pictures > before + 5 }
        assertFalse("${picture.now.said}", "lost" in picture.now.said)
        // Nobody watches any more: the device rests.
        links.forEach { it.stop() }
        eventually("the camera rests") { !isMaking }
        val end = picture.now.said
        delay(1000)
        assertEquals("a stopped link tells nothing", end, picture.now.said)
    }

    @Test
    fun itSaysWhyItWaits() = watched {
        val told = watched("cam")
        eventually("off") { told.now.said.lastOrNull() == "waiting off" }
        node.setAccess(NodeAccess.Open, of = 0)
        eventually("on") { told.now.pictures > 3 }
        node.setAccess(NodeAccess.Taken, of = 0)
        eventually("in use") { told.now.said.last() == "waiting busy" }
        node.setAccess(NodeAccess.Open, of = 0)
        val before = told.now.pictures
        eventually("on again") { told.now.pictures > before + 3 }
        node.stopStream(of = 0)
        eventually("stopped") { told.now.said.last() == "waiting stopped" }
    }

    @Test
    fun whatTheHubRefusesIsNotAskedAgain() = watched {
        val blind = watched("cam", by = hub.otherClient("Blind", listOf("read")).api)
        val none = watched("cam", of = "nobody")
        val other = watched("node")
        val stranger = watched("cam", by = HubAPI(hub.address, token = "wrong"))
        eventually("no scope") { blind.now.said == listOf("refused 4403") }
        eventually("no such device") { none.now.said.lastOrNull()?.startsWith("refused") == true }
        eventually("no such instrument") { other.now.said.lastOrNull()?.startsWith("refused") == true }
        eventually("no such token") { stranger.now.said == listOf("refused 4401") }
        // Revoked while it watches.
        node.setAccess(NodeAccess.Open, of = 0)
        val told = watched("cam")
        eventually("a picture") { told.now.pictures > 3 }
        hub.op("client_revoke", jsonOf("id" to watcher.id))
        eventually("revoked") { told.now.said.last() == "refused 4401" }
    }

    @Test
    fun itComesBackAfterTheHubWasRestarted() = watched {
        node.setAccess(NodeAccess.Open, of = 0)
        val told = watched("cam")
        eventually("a picture") { told.now.pictures > 3 }
        val first = hub
        first.stop()
        eventually("it is lost") { told.now.said.last() == "lost" }
        hub = teardown.closing(TestHub(home = first.home, port = first.clientPort, nodePorts = first.nodePorts))
        val before = told.now.pictures
        eventually("the picture is back", within = 40.0) { told.now.pictures > before + 3 }
    }
}
