package org.fractonica.instruments

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.fractonica.instruments.LiveInstrument.Haptic
import org.fractonica.instruments.LiveInstrument.Torch
import org.fractonica.link.attempt
import org.fractonica.link.client.NodeBlock
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonOf
import org.fractonica.node.FleetNode
import org.fractonica.node.NodeAccess
import org.fractonica.node.VibrationStep
import org.fractonica.testhub.TestHub
import org.fractonica.testhub.eventually
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The flashlight and the vibration of a phone, lent to the hub (docs/design/device-app.md, §8): who may use them and when, what
 * ends them, and what the page says. No lamp shines and nothing shakes: the devices here only write down what they are asked.
 */
class OutputTests : ModelTest() {
    private val owner = LiveModel.Owner(hub = "one", client = "a")
    private val pulse = VibrationStep(level = 0.6, seconds = 0.5)
    private val devices = FakeDevices()

    @Before
    fun nothingIsLive() = Awake.shared.set(Awake.Reason.Live, false)

    private suspend fun model(on: List<LiveInstrument> = listOf(Torch, Haptic)): LiveModel =
        LiveModel(LiveSource.Made, null, LiveTable.phone, devices, scope).also { model ->
            model.belongs(to = owner)
            on.forEach { model.setSwitch(true, of = it) }
        }

    private fun access(model: LiveModel) = model.access(of = Torch) to model.access(of = Haptic)

    private fun said(model: LiveModel, of: LiveInstrument) = DeviceReading.read(model, isLent = true).lines.first { it.instrument == of }.state

    // Who may, and when

    @Test
    fun bothAreOffAtFirst() = test {
        val model = model(on = emptyList())
        assertEquals(NodeAccess.Off to NodeAccess.Off, access(model))
        // A wish that comes all the same does nothing.
        model.wantsLight(of = 1.0)
        model.wantsVibration(pulse)
        assertTrue(devices.shines.isEmpty() && devices.shakes.isEmpty() && model.live.isEmpty())
        assertTrue("the system has no question for them", devices.asked.isEmpty())
    }

    @Test
    fun theLampFollowsTheHub() = test {
        val model = model()
        model.wantsLight(of = 0.5)
        model.wantsLight(of = 1.0)
        assertEquals(listOf(Torch), model.live)
        assertEquals(listOf("Flashlight"), LiveInstrument.words(model.live))
        assertEquals("Lit by the hub", said(model, Torch))
        model.wantsLight(of = 0.0)
        assertEquals(listOf(0.5, 1.0, 0.0), devices.shines)
    }

    /** Each step is played, also one like the one before: two taps are two. */
    @Test
    fun eachStepOfAVibrationIsPlayed() = test {
        val model = model()
        for (step in listOf(pulse, pulse, null, pulse)) model.wantsVibration(step)
        assertEquals(listOf(pulse, pulse, null, pulse), devices.shakes)
        assertEquals("Vibrates for the hub", said(model, Haptic))
    }

    /** Nothing on the screen blinks: the line names a lamp that does until some time after its last light. */
    @Test
    fun theLineDoesNotBlinkWithTheLamp() = test {
        val model = model()
        val said = HashSet<List<LiveInstrument>>()
        repeat(4) {
            for (brightness in listOf(1.0, 0.0)) {
                model.wantsLight(of = brightness)
                delay(50)
                said += model.live
            }
        }
        assertEquals(setOf(listOf<LiveInstrument>(Torch)), said)
        assertEquals(List(4) { listOf(1.0, 0.0) }.flatten(), devices.shines)
        eventually("the line goes", within = LiveModel.lingers + 3) { model.live.isEmpty() }
        assertFalse(Awake.Reason.Live in Awake.shared.reasons)
    }

    @Test
    fun stopAndTheSwitchEndThem() = test {
        val model = model()
        model.wantsLight(of = 1.0)
        model.wantsVibration(pulse)
        model.stop()
        assertEquals(0.0, devices.shines.last(), 0.0)
        assertEquals(listOf(pulse, null), devices.shakes)
        assertTrue("at once", model.live.isEmpty())
        // The node says that both are over. The next wish is a new one.
        model.wantsLight(of = 0.0)
        model.wantsVibration(null)
        model.wantsLight(of = 0.3)
        model.wantsVibration(pulse)
        assertEquals(0.3, devices.shines.last(), 0.0)
        assertEquals(pulse, devices.shakes.last())
        for (output in listOf(Torch, Haptic)) model.setSwitch(false, of = output)
        assertEquals(0.0, devices.shines.last(), 0.0)
        assertEquals(null, devices.shakes.last())
        assertTrue(model.live.isEmpty())
    }

    /** STOP in the dark half of a blink: the lamp can be lit again later. */
    @Test
    fun stopBetweenTwoBlinks() = test {
        val model = model()
        model.wantsLight(of = 1.0)
        model.wantsLight(of = 0.0)
        assertEquals(listOf(Torch), model.live)
        model.stop()
        assertTrue(model.live.isEmpty())
        model.wantsLight(of = 1.0)
        assertEquals(1.0, devices.shines.last(), 0.0)
    }

    /** A film is not lit and not shaken by somebody at the hub, and a code is not read by their lamp. */
    @Test
    fun theAppComesFirst() = test {
        val model = model()
        model.wantsLight(of = 1.0)
        model.wantsVibration(pulse)
        model.take(LiveModel.Taker.Story)
        assertEquals(NodeAccess.Taken to NodeAccess.Taken, access(model))
        assertEquals(0.0, devices.shines.last(), 0.0)
        assertEquals(null, devices.shakes.last())
        model.wantsLight(of = 0.0)
        model.wantsVibration(null)
        model.giveBack(LiveModel.Taker.Story)
        assertEquals("and it does not come back by itself", 0.0, devices.shines.last(), 0.0)
        model.take(LiveModel.Taker.Scanner)
        assertEquals(NodeAccess.Taken to NodeAccess.Open, access(model))
    }

    @Test
    fun awayFromTheScreenBothEnd() = test {
        val model = model()
        model.wantsLight(of = 1.0)
        model.wantsVibration(pulse)
        model.rest()
        assertEquals(0.0, devices.shines.last(), 0.0)
        assertEquals(null, devices.shakes.last())
        assertTrue(model.live.isEmpty())
    }

    /** The phone is too hot for its lamp. Later it must not come on by itself. */
    @Test
    fun theSystemPutsTheLampOut() = test {
        val model = model()
        model.wantsLight(of = 1.0)
        model.took(LiveEvent.LampOut)
        assertEquals(listOf(1.0, 0.0), devices.shines)
        assertTrue(model.live.isEmpty())
        assertEquals(NodeAccess.Open, model.access(of = Torch))
        model.wantsLight(of = 0.0)
        model.wantsLight(of = 1.0)
        assertEquals("somebody asks for it anew", 1.0, devices.shines.last(), 0.0)
    }

    // Words and shapes

    @Test
    fun theLineHasRoomForThree() {
        val all = LiveTable.phone.instruments
        assertEquals(listOf("Microphone", "Flashlight", "Motion"), LiveInstrument.words(listOf(LiveInstrument.Mic, LiveInstrument.Motion, Torch)))
        assertEquals(listOf("Both cameras", "Microphone", "2 more"), LiveInstrument.words(all.take(3) + Haptic + Torch))
        assertEquals(listOf("Both cameras", "Microphone", "8 more"), LiveInstrument.words(all - LiveInstrument.Button))
    }

    @Test
    fun aShortStepIsAKnock() {
        assertEquals(VibrationShape.Tap(0.7), VibrationShape.of(VibrationStep(level = 0.7, seconds = 0.015)))
        assertEquals(VibrationShape.Buzz(1.0, seconds = 0.2), VibrationShape.of(VibrationStep(level = 1.0, seconds = 0.2)))
        assertEquals(VibrationShape.Still, VibrationShape.of(null))
    }

    // On a hub

    /** The commands a person has for them, on a private hub, down to what the phone is asked. */
    @Test
    fun theHubLightsTheLampAndShakesThePhone() = test {
        val hub = teardown.closing(TestHub())
        suspend fun op(name: String, input: JSONValue) = withContext(Dispatchers.IO) { hub.op(name, input) }
        op("network_set", jsonOf("ssid" to "test-net"))
        val folder = temporaryFolder("fx-out")
        teardown.add { folder.deleteRecursively() }
        val model = model(on = emptyList())
        val node = FleetNode(
            folder, board = "android-phone", profile = "device", version = "1", instruments = model.instruments.map { it.entry }, scope = scope,
        )
        after { node.stop(FleetNode.Goodbye.Shutdown) }
        model.lend(through = node)
        val api = hub.otherClient("Pocket", listOf("node")).api
        val enrolment = api.enrol(NodeBlock("02a0b1c2d3e8", board = "android-phone", profile = "device"))
        assertTrue(node.start(with = enrolment, streamPort = api.info().streamPort))
        eventually("linked, and the hub counts it as there") {
            node.isLinked && attempt { op("wait_for_device", jsonOf("selector" to "pocket", "state" to "online", "timeout_s" to 5)) } != null
        }

        /** What became of the command: `ok`, or why not. */
        suspend fun send(instrument: String, command: String, args: JSONValue): String {
            val answer = op("command_send", jsonOf("selector" to "pocket", "instance" to instrument, "command" to command, "args" to args))
            val result = answer["results"]?.array?.firstOrNull()
            return if (result["status"]?.string == "ok") "ok" else "$result"
        }
        // What the hub offers for them: a brightness, a strength, and the person's switch.
        val told = op("capability_list", jsonOf("device" to "pocket"))["device"]["instances"]?.array.orEmpty()
        fun traits(name: String) = told.first { it["name"]?.string == name }["traits"]
        assertEquals(jsonOf("color" to "mono", "dimmable" to true, "lent" to true), traits("torch"))
        assertEquals(jsonOf("pwm" to true, "lent" to true), traits("haptic"))
        // Off on the phone.
        for (answer in listOf(send("torch", "set", jsonOf("on" to true)), send("haptic", "pulse", jsonOf("ms" to 200)))) {
            assertTrue(answer, "switched off on the device" in answer)
        }
        assertTrue(devices.shines.isEmpty())
        for (output in listOf(Torch, Haptic)) model.setSwitch(true, of = output)
        eventually("they may be used") { send("torch", "set", jsonOf("on" to false)) == "ok" }

        assertEquals("ok", send("torch", "set", jsonOf("on" to true, "brightness" to 51)))
        eventually("it shines") { devices.shines.lastOrNull() == 0.2 }
        send("torch", "set", jsonOf("on" to false))
        eventually("it is out") { devices.shines.last() == 0.0 }
        send("torch", "blink", jsonOf("on_ms" to 100, "off_ms" to 100, "count" to 3))
        eventually("it blinks, and ends dark") { devices.shines.count { it > 0 } >= 3 && devices.shines.last() == 0.0 }

        send("haptic", "pulse", jsonOf("ms" to 300, "level" to 60))
        eventually("one step, and its end") { devices.shakes.size == 2 }
        val step = devices.shakes.first()!!
        assertEquals(0.6, step.level, 0.01)
        assertEquals(0.3, step.seconds, 0.03)
        assertEquals(null, devices.shakes.last())
        // The node keeps the beat: a tap that a busy computer comes to after its end is left out, not played late.
        send("haptic", "tap", jsonOf("period_ms" to 150, "ms" to 30, "level" to 80, "count" to 4))
        fun knocks() = devices.shakes.count { VibrationShape.of(it) == VibrationShape.Tap(0.8) }
        eventually("knocks") { knocks() >= 2 }
        delay(700)
        assertTrue(knocks() <= 4)

        // STOP on the phone reaches the hub: the train is over there too.
        send("haptic", "tap", jsonOf("period_ms" to 100, "ms" to 20, "count" to 0))
        send("torch", "set", jsonOf("on" to true))
        eventually("both run") { model.live == listOf(Haptic, Torch) }
        model.stop()
        eventually("dark") { devices.shines.last() == 0.0 }
        delay(300)
        val steps = devices.shakes.size
        delay(500)
        assertEquals("no knock comes after STOP", steps, devices.shakes.size)
        assertTrue(model.live.isEmpty())
        // In use on the phone itself.
        model.take(LiveModel.Taker.Story)
        eventually("the hub knows it") { "in use on the device itself" in send("torch", "set", jsonOf("on" to false)) }
        val taken = send("haptic", "pulse", jsonOf("ms" to 200))
        assertTrue(taken, "in use on the device itself" in taken)
        model.giveBack(LiveModel.Taker.Story)
        eventually("they are back") { send("torch", "set", jsonOf("on" to false)) == "ok" }
        // And it can be asked for again.
        send("torch", "set", jsonOf("on" to true))
        eventually("it shines again") { devices.shines.last() > 0 }
        node.stop(FleetNode.Goodbye.Sleep)
        eventually("the node's end puts it out") { devices.shines.last() == 0.0 }
    }
}
