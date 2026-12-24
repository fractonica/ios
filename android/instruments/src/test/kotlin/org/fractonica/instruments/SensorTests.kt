package org.fractonica.instruments

import kotlin.math.PI
import kotlin.math.abs
import org.fractonica.instruments.LiveInstrument.Air
import org.fractonica.instruments.LiveInstrument.Button
import org.fractonica.instruments.LiveInstrument.Compass
import org.fractonica.instruments.LiveInstrument.Front
import org.fractonica.instruments.LiveInstrument.Light
import org.fractonica.instruments.LiveInstrument.Mic
import org.fractonica.instruments.LiveInstrument.Motion
import org.fractonica.instruments.LiveInstrument.Place
import org.fractonica.instruments.Samples.Vector
import org.fractonica.node.CameraWish
import org.fractonica.node.NodeAccess
import org.fractonica.node.NodeChannel
import org.fractonica.node.SensorWish
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * A phone's sensors and its button, lent to the hub (docs/design/device-app.md): what the hub knows them by, their units, who may
 * use what and when. Nothing here measures anything real. Their signs: [HeldTests].
 */
class SensorTests : ModelTest() {
    private val idle = SensorWish(isStreaming = false, rate = 1)
    private val owner = LiveModel.Owner(hub = "one", client = "a")
    private val folder = temporaryFolder("fx-sensors")
    private val devices = FakeDevices()

    @Before
    fun nothingIsLive() {
        Awake.shared.set(Awake.Reason.Live, false)
        teardown.add { folder.deleteRecursively() }
    }

    private fun plain(devices: FakeDevices = FakeDevices()) = LiveModel(LiveSource.Made, folder, LiveTable.phone, devices, scope)

    /** A phone that is paired, with these switched on as well as those that are from the start. */
    private suspend fun model(vararg on: LiveInstrument): LiveModel = plain(devices).also { model ->
        model.belongs(to = owner)
        on.forEach { model.setSwitch(true, of = it) }
    }

    private fun said(model: LiveModel, of: LiveInstrument) = DeviceReading.read(model, isLent = true).lines.first { it.instrument == of }.state

    // What the hub knows them by

    /** The hub, its dashboard and people's flows go by these: a change here breaks them. An iPhone's are the same. */
    @Test
    fun namesOrderAndUnitsStay() {
        val all = LiveTable.phone.instruments
        assertEquals(
            "the order is the port: new ones at the end",
            listOf("back", "front", "mic", "button", "motion", "compass", "air", "near", "light", "place", "haptic", "torch", "screen"),
            all.map { it.name },
        )
        assertTrue("the node takes no more", all.size <= 14)
        fun channels(sensor: LiveInstrument) = sensor.channels.map { "${it.name} ${it.quantity}" }
        assertEquals(
            listOf(
                "ax Acceleration", "ay Acceleration", "az Acceleration", "gx TurnRate", "gy TurnRate", "gz TurnRate",
                "roll Angle", "pitch Angle", "yaw Angle",
            ),
            channels(Motion),
        )
        assertEquals(listOf("heading Angle", "mx MagneticField", "my MagneticField", "mz MagneticField"), channels(Compass))
        assertEquals(listOf("pressure Pressure", "height Length"), channels(Air))
        assertEquals(listOf("near Near"), channels(LiveInstrument.Near))
        assertEquals(listOf("light Illuminance"), channels(Light))
        assertEquals(listOf("lat Position", "lon Position", "height Length", "speed Speed", "accuracy Length"), channels(Place))
        assertEquals(listOf(100, 50, 1, 10, 5, 1), all.filter { it.kind == LiveInstrument.Kind.Sensor }.map { it.most })
        assertEquals("where the person is, the hub is told only when it asks", listOf(Place), all.filter { it.isQuiet })
    }

    // Units

    @Test
    fun aPhoneOnItsBackReadsAsItShould() {
        val none = Vector()
        assertArrayEquals(
            intArrayOf(0, 0, -9807, 0, 0, 0, 0, 0, 0),
            Samples.motion(gravity = Vector(z = -1.0), push = none, turn = none, roll = 0.0, pitch = 0.0, yaw = 0.0),
        )
        // Pushed upwards by half a g, turning a quarter turn a second, its right side down by a right angle.
        assertArrayEquals(
            intArrayOf(9807, 4903, 0, 0, 0, 90_000, 90_000, -45_000, 180_000),
            Samples.motion(gravity = Vector(x = 1.0), push = Vector(y = 0.5), turn = Vector(z = PI / 2), roll = PI / 2, pitch = -PI / 4, yaw = PI),
        )
        assertArrayEquals(
            "a phone with an accelerometer alone", intArrayOf(0, 0, -9807) + IntArray(6) { NodeChannel.noValue },
            Samples.motion(gravity = Vector(z = -1.0), push = none, turn = null, roll = null, pitch = null, yaw = null),
        )
    }

    @Test
    fun theOthersUnits() {
        val none = NodeChannel.noValue
        assertArrayEquals(intArrayOf(359_500, 20_000, -1500, -44_000), Samples.compass(heading = 359.5, field = Vector(20.0, -1.5, -44.0)))
        assertArrayEquals("north is not known yet", IntArray(4) { none }, Samples.compass(heading = -1.0, field = null))
        assertArrayEquals("1013 hPa, half a storey down", intArrayOf(101_325_000, -2500), Samples.air(pressure = 101.325, climbed = -2.5))
        assertEquals(listOf(1, 0), listOf(true, false).map { Samples.near(it).single() })
        assertArrayEquals(intArrayOf(200_000), Samples.light(200.0))
        assertArrayEquals(
            intArrayOf(-338_568_000, 1_512_153_000, none, 1400, 4700),
            Samples.place(latitude = -33.8568, longitude = 151.2153, height = null, speed = 1.4, accuracy = 4.7),
        )
        assertArrayEquals(
            intArrayOf(0, -1_800_000_000, 8_849_000, none, none),
            Samples.place(latitude = 0.0, longitude = -180.0, height = 8849.0, speed = null, accuracy = null),
        )
        // What no number of 32 bits holds is no value, not another one.
        assertArrayEquals(intArrayOf(none), Samples.light(1e9))
        assertArrayEquals(intArrayOf(none), Samples.light(Double.NaN))
    }

    @Test
    fun soManyASecondPass() {
        fun passed(rate: Double, of: Double, seconds: Double = 10.0): Int {
            val pace = Pace()
            return (0 until (of * seconds).toInt()).count { pace.isDue(at = it / of, every = 1 / rate) }
        }
        assertEquals(10, passed(1.0, of = 100.0))
        assertEquals(500, passed(50.0, of = 100.0))
        assertEquals(300.0, passed(30.0, of = 100.0).toDouble(), 3.0)
        assertEquals("what comes slower comes all", 200, passed(50.0, of = 20.0))
        assertEquals("a phone that gives twice what was asked", 1000, passed(100.0, of = 200.0))
    }

    // The switches

    @Test
    fun whatIsOnAtFirst() = test {
        val model = plain(devices)
        assertTrue("with nobody to lend to nothing is on", model.switches.isEmpty())
        model.belongs(to = owner)
        assertEquals(setOf(Button, Motion, Compass), model.switches)
        assertTrue("the system is asked nothing for them", devices.asked.isEmpty())
        // What is switched off stays off, also when it is all of them.
        for (instrument in listOf(Button, Motion, Compass)) model.setSwitch(false, of = instrument)
        val again = plain()
        again.belongs(to = owner)
        assertTrue(again.switches.isEmpty())
        // Another pairing begins as at first; without one all is off.
        again.belongs(to = LiveModel.Owner(hub = "two", client = "b"))
        assertEquals(setOf(Button, Motion, Compass), again.switches)
        again.belongs(to = null)
        assertTrue(again.switches.isEmpty())
    }

    /** The app was updated: its switches are as they were, and what is new is as at first. */
    @Test
    fun switchesKeptByTheVersionBefore() = test {
        folder.mkdirs()
        folder.resolve("lent.json").writeText("""{"owner":{"hub":"one","client":"a"},"instruments":["front"],"known":["back","front","mic"]}""")
        val model = plain()
        model.belongs(to = owner)
        assertEquals(setOf(Front, Button, Motion, Compass), model.switches)
        model.setSwitch(false, of = Motion)
        assertEquals(setOf(Front, Button, Compass), plain().switches)
        // What cannot be read is as nothing.
        folder.resolve("lent.json").writeText("{")
        assertTrue(plain().switches.isEmpty())
    }

    @Test
    fun theSystemIsAskedAndMayRefuse() = test {
        val model = model()
        devices.permissions = mapOf(Mic to LivePermission.NotAsked, Place to LivePermission.NotAsked, Front to LivePermission.Refused)
        model.setSwitch(true, of = Mic)
        assertTrue(Mic in model.switches)
        devices.says = false
        for (instrument in listOf(Place, Front)) model.setSwitch(true, of = instrument)
        assertEquals(listOf(Mic, Place), devices.asked)
        assertEquals(setOf(Place, Front), model.refused)
        assertEquals(
            "The system refuses Fractonica Device the camera and the location. Allow it in its settings, then switch it on here.",
            DeviceReading.refusedNote(model.refused, DeviceReading.Teller.Device),
        )
        // Taken back in the system's settings.
        devices.permissions = devices.permissions + (Mic to LivePermission.Refused)
        model.activate()
        assertFalse(Mic in model.switches)
        assertTrue("for this one there is nothing to take back", Motion in model.switches)
    }

    // What runs

    @Test
    fun aValueASecondIsNoStream() = test {
        val model = model()
        model.wantsMeasured(Motion, idle)
        model.wantsMeasured(Air, idle)
        assertEquals("the air is switched off", mapOf(Motion to idle), devices.measures.last())
        assertTrue("nothing to show and to stop", model.live.isEmpty())
        assertFalse(Awake.Reason.Live in Awake.shared.reasons)
        val fast = SensorWish(isStreaming = true, rate = 100)
        model.wantsMeasured(Motion, fast)
        assertEquals(mapOf(Motion to fast), devices.measures.last())
        assertEquals(listOf(Motion), model.live)
        assertTrue(Awake.Reason.Live in Awake.shared.reasons)
        assertEquals("LIVE", DeviceReading.read(model, isLent = true).state)
        // STOP: nothing at all until the node says that the stream is over, then a value a second again.
        model.stop()
        assertTrue(devices.measures.last().isEmpty())
        assertTrue(model.live.isEmpty())
        model.wantsMeasured(Motion, idle)
        assertEquals(mapOf(Motion to idle), devices.measures.last())
        // Off the screen everything rests.
        model.rest()
        assertTrue(devices.measures.last().isEmpty())
        model.activate()
        assertEquals(mapOf(Motion to idle), devices.measures.last())
        model.setSwitch(false, of = Motion)
        assertTrue(devices.measures.last().isEmpty())
        assertEquals(NodeAccess.Off, model.access(of = Motion))
    }

    @Test
    fun thePageSaysWhenThePlaceIsAskedFor() = test {
        val model = model(Place)
        assertEquals("Ready", said(model, Place))
        model.wantsMeasured(Place, idle)
        assertEquals("Asked just now", said(model, Place))
        assertTrue(model.live.isEmpty())
        model.wantsMeasured(Place, SensorWish(isStreaming = true, rate = 1))
        assertEquals("Live", said(model, Place))
        model.wantsMeasured(Place, null)
        assertEquals("Ready", said(model, Place))
        // The one that tells a value each second by itself says nothing of it.
        model.wantsMeasured(Motion, idle)
        assertEquals("Ready", said(model, Motion))
    }

    /** An iPhone's front camera tells it, and is taken for that. Here it is a sensor like the others. */
    @Test
    fun theLightNeedsNoCamera() = test {
        val model = model(Light, Front)
        model.wantsMeasured(Light, idle)
        assertEquals(mapOf(Light to idle), devices.measures.last())
        assertTrue("no camera runs for it", devices.films.isEmpty())
        // Nor has it to wait for one: whoever films or scans leaves it alone.
        model.wants(Front, CameraWish(longSide = 1280, shortSide = 720, quality = 80))
        for (taker in LiveModel.Taker.entries) {
            model.take(taker)
            assertEquals(NodeAccess.Open, model.access(of = Light))
            model.giveBack(taker)
        }
        model.took(LiveEvent.CamerasTaken(true))
        assertEquals(NodeAccess.Taken to NodeAccess.Open, model.access(of = Front) to model.access(of = Light))
        assertEquals(1, devices.measures.size)
    }

    // The button

    @Test
    fun theButtonIsLetGoWhateverHappens() = test {
        val model = model()
        model.press(true)
        assertTrue(model.isPressed)
        assertEquals("Pressed", said(model, Button))
        assertTrue("a press is no stream", model.live.isEmpty())
        model.setSwitch(false, of = Button)
        assertFalse(model.isPressed)
        model.press(true)
        assertFalse("it is switched off", model.isPressed)
        model.setSwitch(true, of = Button)
        model.press(true)
        model.rest()
        assertFalse("the app left the screen under the finger", model.isPressed)
        model.press(true)
        assertFalse(model.isPressed)
        model.activate()
        model.press(true)
        model.belongs(to = null)
        assertFalse(model.isPressed)
    }

    // Words

    @Test
    fun whatIsSaidOfThem() = test {
        assertEquals(listOf("Back camera", "Microphone", "Motion"), LiveInstrument.words(listOf(LiveInstrument.Back, Mic, Motion)))
        assertEquals(
            listOf("Both cameras", "Microphone", "3 sensors"), LiveInstrument.words(listOf(LiveInstrument.Back, Front, Mic, Motion, Compass, Place)),
        )
        assertTrue("At first only button, motion and compass are on." in DeviceReading.read(model(), isLent = true).what)
        assertTrue("The place it tells only when" in DeviceReading.note(LiveTable.phone))
        // Paired with nobody, nothing is on, whatever a made-up device holds.
        val alone = DeviceReading.read(LiveModel(LiveSource.Demo, null, LiveTable.phone, scope = scope), isLent = false)
        assertEquals("NOT PAIRED", alone.state)
        assertFalse(alone.isLit)
        assertFalse(alone.lines.any { it.isOn || it.canSwitch })
    }

    // What the phone's own sensors are put together by

    /** The barometer says ten numbers a second and none is right; the first second is where one stands. */
    @Test
    fun howFarUpItIs() {
        val mean = AirMean()
        mean.begin()
        fun second(from: Int, pressure: Double) = (0..9).mapNotNull { mean.took(pressure + if (it % 2 == 0) 0.04 else -0.04, at = from + it / 10.0) }
        assertArrayEquals(intArrayOf(101_325_000, 0), second(10, 1013.25).single())
        // Eight metres are about one hPa at the sea.
        val (pressure, climbed) = second(11, 1012.25).single()
        assertEquals(101_225_000, pressure)
        assertEquals(8325.0, climbed.toDouble(), 25.0)
        assertTrue(second(12, 1014.25).single()[1] < -8000)
        mean.begin()
        assertEquals("switched on again it counts from there", 0, second(20, 1000.0).single()[1])
    }

    @Test
    fun howHighTheSeaLies() {
        val geoid = Geoid()
        for (other in listOf("", "\$GPRMC,1,2", "\$GPGGA,,,,,,0,,,,,,,*66", "\$GPGGA,1,2,3,4,5,6")) geoid.read(other)
        assertNull(geoid.separation)
        geoid.read("\$GNGGA,123519,4807.038,N,01131.000,E,1,08,0.9,545.4,M,46.9,M,,*47\r\n")
        assertEquals(46.9, geoid.separation!!, 0.0)
        geoid.read("\$GPGGA,170834,4124.8963,N,08151.6838,W,1,05,1.5,280.2,M,-34.0,M,,,*75")
        assertEquals(-34.0, geoid.separation!!, 0.0)
    }

    /** Several sensors are one sample: it waits for all of them, and then keeps the pace. */
    @Test
    fun severalSensorsAreOneSample() {
        val given = ArrayList<Pair<LiveInstrument, IntArray>>()
        val mix = MotionMix { sensor, sample, _ -> given += sensor to sample }
        val flat = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        val down = Vector(z = -1.0)
        mix.begin(mapOf(Motion to 50), isFromNorth = false, hasTurn = true, hasRotation = true, hasField = false)
        mix.accelerated(down, at = 0.0, age = 0.0)
        mix.turns(Vector(x = PI))
        mix.accelerated(down, at = 0.01, age = 0.0)
        assertTrue("how it is held is not known yet", given.isEmpty())
        mix.rotated(flat, at = 0.02, age = 0.0)
        for (i in 2..101) mix.accelerated(down, at = i / 100.0, age = 0.0)
        assertEquals("asked for fifty, given a hundred", 50, given.size)
        assertArrayEquals(intArrayOf(0, 0, -9807, 180_000, 0, 0, 0, 0, 0), given.first().second)
        // The compass beside it: from north, and both at their own pace.
        given.clear()
        mix.begin(mapOf(Motion to 1, Compass to 10), isFromNorth = true, hasTurn = false, hasRotation = true, hasField = true)
        for (i in 0..99) {
            mix.rotated(flat, at = 2 + i / 100.0, age = 0.0)
            if (i > 20) mix.feels(Vector(0.0, 20.0, -44.0))
            mix.accelerated(down, at = 2 + i / 100.0, age = 0.0)
        }
        assertEquals(1, given.count { it.first == Motion })
        assertEquals("a fifth of the second went by without the field", 8, given.count { it.first == Compass })
        assertArrayEquals(intArrayOf(0, 0, 20_000, -44_000), given.last { it.first == Compass }.second)
        // One that never says anything is waited for no longer than a second.
        given.clear()
        mix.begin(mapOf(Motion to 1), isFromNorth = false, hasTurn = true, hasRotation = true, hasField = false)
        for (i in 0..150) mix.accelerated(down, at = 5 + i / 100.0, age = 0.0)
        assertEquals(1, given.size)
        val none = NodeChannel.noValue
        assertArrayEquals("held level, as gravity says", intArrayOf(0, 0, -9807, none, none, none, 0, 0, none), given.single().second)
    }

    /** What the made ones say is what a phone would, rocked on its back. */
    @Test
    fun theMadeOnesAreLikeAPhones() {
        for (time in listOf(0.0, 0.3, 1.1, 4.9)) {
            val (ax, ay, az) = MadeDevices.sample(of = Motion, at = time)
            val roll = MadeDevices.sample(of = Motion, at = time)[6]
            val held = Held.angles(Vector(ax / 9806.65, ay / 9806.65, az / 9806.65))!!
            assertTrue(abs(Math.toDegrees(held.roll) * 1000 - roll) < 20)
            assertEquals(0.0, held.pitch, 1e-6)
        }
        for (sensor in LiveTable.phone.instruments.filter { it.kind == LiveInstrument.Kind.Sensor }) {
            assertEquals(sensor.name, sensor.channels.size, MadeDevices.sample(of = sensor, at = 1.0).size)
        }
    }
}
