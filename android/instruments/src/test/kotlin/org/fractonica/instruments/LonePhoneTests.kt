package org.fractonica.instruments

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import org.fractonica.link.client.HubError
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The small app as a phone on a private hub, with what a phone may lend (docs/design/device-app.md, §3): what is read there, in
 * the units people read. What the sensors measure is made up, and takes the way of the real ones ([MadeDevices], [Samples]).
 */
class LonePhoneTests : LoneDeviceTest() {
    private var alias = ""

    private fun paired(body: suspend CoroutineScope.() -> Unit) = atAHub {
        pair()
        alias = isDevice()
        // The app hears it a moment before the hub has it online.
        ask("wait_for_device", "selector" to alias, "state" to "online", "timeout_s" to 10)
        body()
    }

    /** What `fr sensor read` shows: `az -9.81 m/s²`. */
    private suspend fun read(sensor: LiveInstrument): Map<String, Double> {
        val channels = ask("sensor_read", "device" to alias, "instance" to sensor.name)["channels"]?.array.orEmpty()
        assertEquals(sensor.channels.map { it.name }, channels.map { it["name"]?.string })
        return channels.mapNotNull { channel -> channel["value"]?.number?.let { channel["name"]!!.string!! to it } }.toMap()
    }

    private suspend fun refuses(sensor: LiveInstrument): Boolean = try {
        ask("sensor_read", "device" to alias, "instance" to sensor.name)
        false
    } catch (_: HubError) {
        true
    }

    @Test
    fun whatItsSensorsSay() = paired {
        // From the start on, without a switch: how it moves and which way it points.
        eventually("it measures", within = 10.0) { !refuses(LiveInstrument.Motion) }
        val motion = read(LiveInstrument.Motion)
        assertEquals("it lies on its back", -9.8, motion["az"]!!, 0.2)
        assertEquals(0.0, motion["ay"]!!, 0.0)
        assertTrue(abs(motion["roll"]!!) <= 10)
        // Its right side down: gravity pulls to the right.
        assertEquals(9.807 * sin(motion["roll"]!! * PI / 180), motion["ax"]!!, 0.05)
        assertEquals(mapOf("heading" to 90.0, "mx" to -20.0, "my" to 0.0, "mz" to -44.0), read(LiveInstrument.Compass))
        // What the system would ask about, or a person would not expect, waits for its switch.
        for (sensor in listOf(LiveInstrument.Air, LiveInstrument.Near, LiveInstrument.Light, LiveInstrument.Place)) {
            assertTrue(sensor.name, refuses(sensor))
            app.live.setSwitch(true, of = sensor)
        }
        eventually("they measure", within = 10.0) { listOf(LiveInstrument.Air, LiveInstrument.Near, LiveInstrument.Light).none { refuses(it) } }
        val air = read(LiveInstrument.Air)
        assertEquals(1013.25, air["pressure"]!!, 0.01)
        assertEquals(1.5, air["height"]!!, 0.001)
        assertEquals(726.0, read(LiveInstrument.Light)["light"]!!, 1.0)
        assertTrue(read(LiveInstrument.Near)["near"] in setOf(0.0, 1.0))
        assertEquals("nobody asked for the place yet", emptySet<LiveInstrument>(), app.live.asked)
        val place = read(LiveInstrument.Place)
        assertEquals(51.4779, place["lat"]!!, 1e-6)
        assertEquals(-0.0015, place["lon"]!!, 1e-6)
        assertEquals(47.0, place["height"]!!, 0.0)
        assertEquals(5.0, place["accuracy"]!!, 0.0)
        assertFalse("it stands: there is none to say", "speed" in place)
        assertEquals("the page says so", setOf(LiveInstrument.Place), app.live.asked)
        assertEquals("and nothing streams", emptyList<LiveInstrument>(), app.live.live)
    }

    /**
     * The hub takes the right to be a device away and gives it back: nobody to lend to in between, and after it the switches are
     * as at first, and what the person switches then is kept.
     */
    @Test
    fun theRightIsTakenAndGivenBack() = paired {
        app.live.setSwitch(true, of = LiveInstrument.Near)
        val client = app.pairing.link!!.client
        val kept = home.resolve("lent.json")
        ask("client_update", "id" to client, "scopes" to listOf("read"))
        app.rest()
        app.activate()
        eventually("it is no device") { app.device.standing?.mayBeDevice == false }
        eventually("nothing is on") { app.live.switches.isEmpty() }
        // Coming to the front once more changes nothing.
        app.rest()
        app.activate()
        delay(1000)
        assertTrue(app.live.switches.isEmpty())
        assertFalse(kept.exists())
        ask("client_update", "id" to client, "scopes" to listOf("node"))
        app.rest()
        app.activate()
        eventually("it is one again") { app.device.isDevice }
        assertEquals(setOf(LiveInstrument.Button, LiveInstrument.Motion, LiveInstrument.Compass, LiveInstrument.Screen), app.live.switches)
        app.live.setSwitch(true, of = LiveInstrument.Near)
        assertTrue(kept.exists())
        app.rest()
        app.activate()
        delay(1000)
        assertTrue("it stays as the person left it", LiveInstrument.Near in app.live.switches)
    }

    @Test
    fun itsMotionIsWatchedAndStopped() = paired {
        val viewer = watch("motion", measures = true, start = jsonObjectOf("rate_hz" to 100))
        eventually("samples come") { viewer.seen.measured > 150 }
        assertEquals(listOf(LiveInstrument.Motion), app.live.live)
        assertEquals(9, viewer.seen.values.size)
        app.live.stop()
        eventually("it was stopped") { viewer.seen.said.last() == "waiting stopped" }
        assertEquals(emptyList<LiveInstrument>(), app.live.live)
        // Switched off it says nothing more.
        app.live.setSwitch(false, of = LiveInstrument.Motion)
        eventually("the hub knows", within = 10.0) { refuses(LiveInstrument.Motion) }
    }

    /** `near` changes seldom: its state is there from the stream's first moment on. */
    @Test
    fun somethingNearIsWatched() = paired {
        app.live.setSwitch(true, of = LiveInstrument.Near)
        val viewer = watch("near", measures = true)
        eventually("it says something") { viewer.seen.measured > 0 }
        val first = viewer.seen.values
        eventually("and something else", within = 10.0) { viewer.seen.values != first }
    }

    @Test
    fun itsButtonIsAClickThere() = paired {
        suspend fun heard(what: String): Int =
            ask("events_read", "types" to "button.*", "max_events" to 50)["events"]?.array.orEmpty().count { it["type"]?.string == what }
        assertTrue(LiveInstrument.Button in app.live.switches)
        app.live.press(true)
        delay(60)
        app.live.press(false)
        eventually("the hub hears it") { heard("button.click") == 1 }
        // Held while its switch goes off: let go. After that it says nothing.
        app.live.press(true)
        delay(800)
        app.live.setSwitch(false, of = LiveInstrument.Button)
        eventually("a long press") { heard("button.long_press") == 1 }
        app.live.press(true)
        app.live.press(false)
        delay(1000)
        assertEquals(1, heard("button.click"))
    }

    /** Its name stands on the screen for a while when somebody looks for it, and it is the name it has at the hub now. */
    @Test
    fun somebodyLooksForIt() = paired {
        ask("command_send", "selector" to alias, "instance" to "node", "command" to "identify")
        eventually("its name stands there") { app.device.identity != null }
        assertEquals(alias, app.device.identity)
        assertNotNull(app.device.standing)
        eventually("and goes again") { app.device.identity == null }
    }
}
