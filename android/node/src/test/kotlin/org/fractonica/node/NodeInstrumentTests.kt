package org.fractonica.node

import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.delay
import org.fractonica.link.Tick
import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.client.PairingCode
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two cameras and a microphone of the node, watched as a window of the hub's dashboard watches them. */
class NodeInstrumentTests : NodeTest(
    NodeBlock(deviceID = "02a0b1c2d3e5", board = "android-phone", profile = "fractonica"),
    listOf(
        NodeInstrument("back", NodeInstrument.Kind.Camera()), NodeInstrument("front", NodeInstrument.Kind.Camera()),
        NodeInstrument("mic", NodeInstrument.Kind.Microphone()),
    ),
) {
    init {
        node.onCamera = { number, wish ->
            wishes += "$number " + (wish?.let { "${it.shortSide}x${it.longSide}" } ?: "rests")
            film(number, wish)
        }
        node.onMicrophone = { number, rate ->
            wishes += "$number " + if (rate > 0) "$rate" else "rests"
            sound(number, rate)
        }
    }

    @Test
    fun bothCamerasAndTheMicrophoneAreSeenAndHeard() = test {
        for (number in 0..2) node.setAccess(NodeAccess.Open, of = number)
        start()
        val back = watch("back")
        val front = watch("front", start = jsonObjectOf("frame_size" to "fhd"))
        val mic = watch("mic", hears = true)
        flows(back)
        flows(front)
        flows(mic, "sound comes")
        assertEquals("upright", listOf(720, 1280), back.seen.let { listOf(it.width, it.height) })
        assertEquals(listOf(1080, 1920), front.seen.let { listOf(it.width, it.height) })
        assertEquals(listOf<Byte>(-1, 0xD9.toByte()), back.seen.jpeg.takeLast(2))
        assertEquals(48_000, mic.seen.rate)
        assertTrue(mic.seen.sound.maxOf { abs(it.toInt()) } > 8_000)

        // One window is closed: that camera rests, the other goes on.
        back.close()
        eventually("the back camera rests") { wishes.last { it.startsWith("0") } == "0 rests" }
        flows(front)
        // The node ends: what still runs is told to rest, and nothing is taken any more.
        node.stop(FleetNode.Goodbye.Sleep)
        eventually("the others rest") { wishes.takeLast(2).sorted() == listOf("1 rests", "2 rests") }
        assertFalse(node.feed.give(picture = jpeg(64, 64), of = 1))
    }

    @Test
    fun theSwitchTheAppsOwnUseAndStop() = test {
        // Off until the person says so.
        start()
        val back = watch("back")
        eventually("it says it is off") { "waiting off" in back.seen.said }
        assertTrue(wishes.isEmpty())
        node.setAccess(NodeAccess.Open, of = 0)
        flows(back)
        // The app takes it, and gives it back.
        node.setAccess(NodeAccess.Taken, of = 0)
        eventually("the camera rests") { wishes.last() == "0 rests" }
        eventually("the window waits") { back.seen.said.last() == "waiting busy" }
        assertTrue("${back.seen.said}", "ended interrupted" in back.seen.said)
        node.setAccess(NodeAccess.Open, of = 0)
        flows(back)
        // STOP: it does not come back by itself.
        node.stopStream(of = 0)
        eventually("it was stopped") { back.seen.said.last() == "waiting stopped" }
        val stopped = wishes.size
        delay(2000)
        assertEquals(stopped, wishes.size)
    }

    /** The app is left and opened again: the window that stayed open has its picture back. */
    @Test
    fun aWindowComesBackAfterTheAppWasLeft() = test {
        node.setAccess(NodeAccess.Open, of = 0)
        start()
        val back = watch("back")
        flows(back)
        node.stop(FleetNode.Goodbye.Sleep)
        eventually("the window says why it waits") { back.seen.said.last() == "waiting sleep" }
        // Switched off while the app was away: it holds for the next start.
        node.setAccess(NodeAccess.Off, of = 0)
        start()
        eventually("still off") { back.seen.said.last() == "waiting off" }
        node.setAccess(NodeAccess.Open, of = 0)
        flows(back)
    }

    /**
     * Left for a moment only: the hub is still ending the stream (it settles that for two seconds) when the app is back. The window
     * that stayed open has its picture again within the five seconds of the design (devices, phone-p1 §7).
     */
    @Test
    fun aWindowComesBackAfterAMomentAway() = test {
        node.setAccess(NodeAccess.Open, of = 0)
        start()
        val back = watch("back")
        flows(back)
        for (away in listOf(0L, 1000L)) {
            node.stop(FleetNode.Goodbye.Sleep)
            delay(away)
            val before = back.seen.pictures
            val began = Tick.now
            start()
            eventually("a picture again") { back.seen.pictures > before }
            assertTrue("a picture ${began.age} s after it was opened; ${back.seen.said}", began.age < 5)
            flows(back)
        }
    }

    /**
     * The hub is ended and started again while a window is open. The app does nothing: its node finds the hub by itself, and the
     * window, which opens itself anew, has its picture again.
     */
    @Test
    fun aWindowComesBackAfterTheHubWasRestarted() = test {
        node.setAccess(NodeAccess.Open, of = 0)
        start()
        flows(watch("back"))
        val first = hub
        first.stop()
        eventually("the camera rests") { wishes.last() == "0 rests" }
        eventually("the node knows") { !node.isLinked }
        hub = teardown.closing(TestHub(home = first.home, port = first.clientPort, nodePorts = first.nodePorts))
        eventually("the node is linked again", within = 40.0) { node.isLinked }
        flows(watch("back"))
    }

    /**
     * The same install pairs again with a code that does not let it be a device. Nobody on this side does anything about it: the hub
     * itself ends what streams, and answers the node no more.
     */
    @Test
    fun aNewCodeWithoutTheRightEndsTheStreams() = test {
        val device = UUID.randomUUID().toString()
        suspend fun pair(scopes: List<String>): HubAPI {
            val code = PairingCode.normalized(hub.pairingCode(scopes = scopes))!!
            val pairing = HubAPI(hub.address).pair(code, name = "Test Phone", kind = "device", platform = "test", device = device)
            return HubAPI(hub.address, pairing.token)
        }
        api = pair(listOf("read", "write", "devices", "node"))
        for (number in listOf(0, 2)) node.setAccess(NodeAccess.Open, of = number)
        start()
        val back = watch("back")
        val mic = watch("mic", hears = true)
        flows(back)
        flows(mic, "sound comes")
        api = pair(listOf("read", "write"))
        eventually("the windows wait", within = 5.0) { back.seen.said.last() == "waiting offline" && mic.seen.said.last() == "waiting offline" }
        eventually("camera and microphone rest") { wishes.takeLast(2).sorted() == listOf("0 rests", "2 rests") }
        val seen = back.seen.pictures to mic.seen.samples
        delay(5000)
        assertEquals("nothing more comes", seen, back.seen.pictures to mic.seen.samples)
        assertFalse("its node knocks and is not answered", node.isLinked)
        // Allowed again and enrolled, the same node is let in, and the windows have it back.
        api = pair(listOf("read", "write", "devices", "node"))
        api.enrol(block)
        eventually("the node is linked again", within = 40.0) { node.isLinked }
        flows(back)
        flows(mic, "sound comes again")
    }

    @Test
    fun aWarmDeviceIsAskedForLess() = test {
        node.setAccess(NodeAccess.Open, of = 0)
        start()
        val back = watch("back")
        flows(back)
        val before = back.seen.quality
        node.set(hot = true)
        eventually("less is asked for", within = 40.0) { back.seen.quality != before || wishes.last() != "0 720x1280" }
        flows(back)
    }

    @Test
    fun whatNoStreamCarriesIsNotTaken() = test {
        val nothing = byteArrayOf(1, 2, 3)
        assertFalse("no node runs", node.feed.give(picture = nothing, of = 0))
        start()
        assertFalse(node.feed.give(picture = ByteArray(NodeFeed.largestPicture + 1), of = 0))
        assertFalse("there is no such instrument", node.feed.give(picture = nothing, of = 7))
        assertFalse(node.feed.give(picture = nothing, of = -1))
        assertFalse(node.feed.give(sound = ShortArray(100), of = 2))
        // Numbers outside the table are nobody's.
        node.setAccess(NodeAccess.Open, of = 9)
        node.stopStream(of = 9)
        node.feed.press(true, of = 9)
    }
}
