package org.fractonica.node

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf
import org.fractonica.testhub.eventually
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Sensors and a button of the node, read, watched and pressed on a private hub. */
class NodeSensorTests : NodeTest(
    NodeBlock(deviceID = "02a0b1c2d3e6", board = "android-phone", profile = "device"),
    listOf(
        NodeInstrument("button", NodeInstrument.Kind.Button),
        NodeInstrument(
            "motion",
            NodeInstrument.Kind.Sensor(
                listOf(
                    NodeChannel("ax", NodeChannel.Quantity.Acceleration), NodeChannel("ay", NodeChannel.Quantity.Acceleration),
                    NodeChannel("az", NodeChannel.Quantity.Acceleration), NodeChannel("turn", NodeChannel.Quantity.TurnRate),
                ),
                most = 100,
            ),
        ),
        NodeInstrument(
            "place",
            NodeInstrument.Kind.Sensor(
                listOf(
                    NodeChannel("lat", NodeChannel.Quantity.Position), NodeChannel("lon", NodeChannel.Quantity.Position),
                    NodeChannel("height", NodeChannel.Quantity.Length),
                ),
                isQuiet = true,
            ),
        ),
    ),
) {
    /** What each sensor says, always the same. */
    private val samples = mapOf(1 to intArrayOf(0, 120, -9807, -45_000), 2 to intArrayOf(515_000_000, -1_000_000, NodeChannel.noValue))

    init {
        node.onSensor = { number, wish ->
            wishes += "$number " + (wish?.let { "${if (it.isStreaming) "streams " else ""}at ${it.rate}" } ?: "rests")
            measure(number, wish, samples.getValue(number))
        }
    }

    /** The hub answers when the sensor has: the main thread has to be free for it. */
    private suspend fun read(sensor: String): List<JSONValue> = withContext(Dispatchers.IO) {
        hub.op("sensor_read", jsonOf("device" to "test-phone", "instance" to sensor))["channels"]?.array.orEmpty()
    }

    @Test
    fun aSensorIsReadAndWatched() = test(scopes = listOf("node")) {
        node.setAccess(NodeAccess.Open, of = 1)
        start()
        eventually("it tells a value a second by itself") { wishes == listOf("1 at 1") }
        delay(1000)
        val channels = read("motion")
        assertEquals(listOf("ax", "ay", "az", "turn"), channels.map { it["name"]?.string })
        assertEquals(listOf("m/s²", "m/s²", "m/s²", "°/s"), channels.map { it["unit"]?.string })
        assertEquals(listOf(0.0, 0.12, -9.807, -45.0), channels.map { it["value"]?.number })

        val viewer = watch("motion", measures = true, start = jsonObjectOf("rate_hz" to 100))
        eventually("samples come") { viewer.seen.measured > 100 }
        assertEquals("1 streams at 100", wishes.last())
        assertArrayEquals(samples[1], viewer.seen.values.toIntArray())
        // STOP: it goes on telling its value a second, and the window waits.
        node.stopStream(of = 1)
        eventually("it was stopped") { viewer.seen.said.last() == "waiting stopped" }
        eventually("no stream") { wishes.last() == "1 at 1" }
        // Switched off it rests.
        node.setAccess(NodeAccess.Off, of = 1)
        eventually("it rests") { wishes.last() == "1 rests" }
        assertFalse("nobody wants one now", node.feed.give(sample = samples.getValue(1), of = 1))
    }

    @Test
    fun aQuietSensorSpeaksOnlyWhenItIsAsked() = test(scopes = listOf("node")) {
        node.setAccess(NodeAccess.Open, of = 2)
        start()
        delay(2000)
        assertEquals("nobody asked", emptyList<String>(), wishes)
        assertEquals("a value it cannot say is none", listOf(51.5, -0.1, null), read("place").map { it["value"]?.number })
        assertEquals(listOf("2 at 1"), wishes)
        val events = hub.op("events_read", jsonOf("max_events" to 500)).text
        assertFalse("the hub keeps nothing of it", "515000000" in events || "51.5" in events)
        eventually("it rests again", within = 25.0) { wishes.last() == "2 rests" }
    }

    @Test
    fun aPressIsAClickAndALongOne() = test(scopes = listOf("node")) {
        node.feed.press(true, of = 0)
        start()
        fun heard(what: String): Int =
            hub.op("events_read", jsonOf("types" to "button.*", "max_events" to 50))["events"]?.array.orEmpty().count { it["type"]?.string == what }
        suspend fun pressed(milliseconds: Long, says: String) {
            val before = heard(says)
            node.feed.press(true, of = 0)
            delay(milliseconds)
            node.feed.press(false, of = 0)
            eventually("the hub hears of $says") { heard(says) == before + 1 }
        }
        pressed(80, "button.click")
        pressed(900, "button.long_press")
        // It has no switch at the node: nothing breaks, and it goes on.
        node.setAccess(NodeAccess.Off, of = 0)
        pressed(80, "button.click")
        assertFalse("a button measures nothing", node.feed.give(sample = intArrayOf(1), of = 0))
        assertFalse("nor does a sensor have a hundred channels", node.feed.give(sample = IntArray(100), of = 1))
    }

    /** What still measures when the node ends is told to rest. */
    @Test
    fun theEndLetsThemRest() = test(scopes = listOf("node")) {
        node.setAccess(NodeAccess.Open, of = 1)
        start()
        eventually("it measures") { wishes == listOf("1 at 1") }
        node.stop(FleetNode.Goodbye.Sleep)
        eventually("it rests") { wishes.last() == "1 rests" }
        assertFalse(node.feed.give(sample = samples.getValue(1), of = 1))
    }
}
