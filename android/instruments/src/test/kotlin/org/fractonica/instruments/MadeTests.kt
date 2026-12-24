package org.fractonica.instruments

import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fractonica.link.attempt
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.jsonOf
import org.fractonica.node.FleetNode
import org.fractonica.testhub.StreamViewer
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The whole way of what is lent: from the made instruments (`--live made`) through the model and the node to a window of a private hub. */
class MadeTests : ModelTest() {
    private val phone = LiveTable.phone

    @Test
    fun whatIsMadeIsSeenHeardAndMeasuredAtTheHub() = test {
        val hub = teardown.closing(TestHub())
        val folder = temporaryFolder("fx-made")
        teardown.add { folder.deleteRecursively() }
        val node = FleetNode(
            folder, board = "android-phone", profile = "device", version = "1", instruments = phone.instruments.map { it.entry }, scope = scope,
        )
        after { node.stop(FleetNode.Goodbye.Shutdown) }
        val model = LiveModel(LiveSource.Made, null, phone, MadeDevices(LiveFeed(node.feed, phone), machineJpeg), scope)
        model.belongs(to = LiveModel.Owner(hub = "one", client = "a"))
        for (instrument in listOf(LiveInstrument.Front, LiveInstrument.Mic)) model.setSwitch(true, of = instrument)
        model.lend(through = node)
        withContext(Dispatchers.IO) { hub.op("network_set", jsonOf("ssid" to "test-net")) }
        val api = hub.otherClient("Pocket", listOf("node")).api
        val enrolment = api.enrol(NodeBlock("02a0b1c2d3e9", board = "android-phone", profile = "device"))
        assertTrue(node.start(with = enrolment, streamPort = api.info().streamPort))
        eventually("linked, and the hub counts it as there") {
            node.isLinked && withContext(Dispatchers.IO) {
                attempt { hub.op("wait_for_device", jsonOf("selector" to "pocket", "state" to "online", "timeout_s" to 5)) } != null
            }
        }
        fun window(of: String, hears: Boolean = false, measures: Boolean = false, start: JSONObject = JSONObject()) =
            teardown.closing(StreamViewer(hub, "pocket", of, hears, measures, start))

        // The switch is the only consent.
        val back = window("back")
        eventually("it is off") { back.seen.said.lastOrNull() == "waiting off" }

        val front = window("front")
        val mic = window("mic", hears = true)
        val motion = window("motion", measures = true)
        eventually("pictures come") { front.seen.pictures > 10 }
        eventually("sound comes") { mic.seen.samples > mic.seen.rate }
        eventually("samples come") { motion.seen.measured > 30 }
        assertEquals("nothing came of the one that is off", 0, back.seen.pictures)
        assertEquals(setOf(LiveInstrument.Front, LiveInstrument.Mic, LiveInstrument.Motion), model.live.toSet())

        // Upright, whole, and the front camera's blue disc in it.
        val seen = front.seen
        val image = ImageIO.read(ByteArrayInputStream(seen.jpeg.toByteArray()))
        assertEquals(seen.width to seen.height, image.width to image.height)
        assertTrue("${image.width} x ${image.height}", image.height > image.width)
        val blue = (0 until image.height step 4).sumOf { y -> (0 until image.width step 4).count { x -> isNear(image.getRGB(x, y), 77, 128, 230) } }
        assertTrue("$blue", blue > 100)

        // 440 waves a second, whatever the rate.
        val sound = mic.seen.sound
        val crossings = sound.zipWithNext().count { (one, next) -> one < 0 && next >= 0 }
        assertEquals(440.0, crossings.toDouble() / sound.size * mic.seen.rate, 440 * 0.1)

        // A phone on its back, rocked.
        val values = motion.seen.values
        assertEquals(LiveInstrument.Motion.channels.size, values.size)
        assertTrue("$values", values[2] in -9900..-9500)

        // STOP on the phone: the windows say so, and nothing more comes.
        model.stop()
        eventually("stopped") { listOf(front, mic, motion).all { it.seen.said.last() == "waiting stopped" } }
        val pictures = front.seen.pictures
        delay(500)
        assertEquals(pictures, front.seen.pictures)
        assertTrue(model.live.isEmpty())
    }

    private fun isNear(colour: Int, red: Int, green: Int, blue: Int) =
        listOf(colour shr 16 and 0xFF to red, colour shr 8 and 0xFF to green, colour and 0xFF to blue).all { (is1, was) -> abs(is1 - was) < 25 }
}
