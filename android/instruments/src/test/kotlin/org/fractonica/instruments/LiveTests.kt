package org.fractonica.instruments

import org.fractonica.instruments.LiveInstrument.Back
import org.fractonica.instruments.LiveInstrument.Front
import org.fractonica.instruments.LiveInstrument.Mic
import org.fractonica.node.CameraWish
import org.fractonica.node.NodeAccess.Off
import org.fractonica.node.NodeAccess.Open
import org.fractonica.node.NodeAccess.Taken
import org.fractonica.testhub.temporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The phone's cameras and microphone, lent to the hub: who may use what and when. Nothing here opens a real one. */
class LiveTests : ModelTest() {
    /** A phone without its button and its sensors, which have tests of their own ([SensorTests]). */
    private val eyesAndEars = LiveTable(listOf(Back, Front, Mic))
    private val hd = CameraWish(longSide = 1280, shortSide = 720, quality = 80)
    private val devices = FakeDevices()

    @Before
    fun nothingIsLive() = Awake.shared.set(Awake.Reason.Live, false)

    private fun plain(devices: FakeDevices = this.devices) = LiveModel(LiveSource.Made, null, eyesAndEars, devices, scope)

    private suspend fun model(on: List<LiveInstrument> = eyesAndEars.instruments): LiveModel =
        plain().also { model -> on.forEach { model.setSwitch(true, of = it) } }

    private fun access(model: LiveModel) = eyesAndEars.instruments.map(model::access)

    // Who may, and when

    @Test
    fun allAreOffUntilThePersonSaysSo() = test {
        val model = plain()
        assertEquals("the order is the port", listOf("back", "front", "mic"), LiveTable.phone.instruments.take(3).map { it.name })
        assertEquals(listOf(Off, Off, Off), access(model))
        // A wish that comes all the same starts nothing.
        model.wants(Back, hd)
        model.wantsSound(at = 48_000)
        assertTrue(devices.films.isEmpty() && devices.rates.isEmpty())
        model.setSwitch(true, of = Back)
        assertEquals(Open, model.access(of = Back))
        assertEquals(listOf(mapOf(Back to hd)), devices.films)
        assertEquals(listOf(Back), model.live)
        model.setSwitch(false, of = Back)
        assertEquals(emptyMap<LiveInstrument, CameraWish>(), devices.films.last())
        assertEquals(emptyList<LiveInstrument>(), model.live)
    }

    @Test
    fun aRefusalStandsAsOff() = test {
        val model = plain()
        devices.permissions = mapOf(Back to LivePermission.NotAsked, Mic to LivePermission.Refused)
        devices.says = false
        model.setSwitch(true, of = Back)
        model.setSwitch(true, of = Mic)
        assertEquals("who refused once is not asked again", listOf(Back), devices.asked)
        assertEquals(setOf(Back, Mic), model.refused)
        assertTrue(model.switches.isEmpty())
        assertEquals(Off, model.access(of = Back))
        val reading = DeviceReading.read(model, isLent = true)
        assertEquals(listOf("Refused by the system", "Off", "Refused by the system"), reading.lines.map { it.state })
        assertTrue(reading.isRefused)
        // Allowed in the system's settings since: it may be switched on, and is not on by itself.
        devices.permissions = emptyMap()
        model.activate()
        assertTrue(model.refused.isEmpty() && model.switches.isEmpty())
    }

    @Test
    fun aPermissionThatWasWithdrawnSwitchesOff() = test {
        val model = model()
        devices.permissions = mapOf(Mic to LivePermission.Refused)
        model.activate()
        assertEquals(setOf(Back, Front), model.switches)
        devices.permissions = emptyMap()
        model.activate()
        assertEquals("it stays off when it is allowed again", setOf(Back, Front), model.switches)
    }

    @Test
    fun theSwitchesBelongToOneHub() = test {
        val folder = temporaryFolder("fx-live")
        teardown.add { folder.deleteRecursively() }
        fun model() = LiveModel(LiveSource.Made, folder, eyesAndEars, FakeDevices(), scope)
        val here = LiveModel.Owner(hub = "one", client = "a")
        val model = model()
        model.belongs(to = here)
        model.setSwitch(true, of = Front)
        model.setSwitch(true, of = Mic)
        // Another start of the app.
        val again = model()
        assertEquals(setOf(Front, Mic), again.switches)
        again.belongs(to = here)
        assertEquals(setOf(Front, Mic), again.switches)
        // The same hub after it revoked the app: another client, another pairing.
        again.belongs(to = LiveModel.Owner(hub = "one", client = "b"))
        assertTrue(again.switches.isEmpty())
        assertTrue(model().switches.isEmpty())
        // And unpaired there is nobody to lend to.
        again.setSwitch(true, of = Back)
        again.belongs(to = null)
        assertTrue(again.switches.isEmpty())
        assertTrue(model().switches.isEmpty())
    }

    // The app comes first

    @Test
    fun aStoryTakesAllAndGivesThemBack() = test {
        val model = model()
        model.wants(Back, hd)
        model.wantsSound(at = 48_000)
        assertEquals(listOf(Back, Mic), model.live)
        model.take(LiveModel.Taker.Story)
        assertEquals(listOf(Taken, Taken, Taken), access(model))
        assertTrue(devices.running.isEmpty())
        assertEquals(listOf(48_000, 0), devices.rates)
        assertEquals("it returns when the cameras rest", devices.films.size, devices.settledAfter)
        // The wish that crossed it, and the node's word that the stream is over.
        model.wants(Front, hd)
        assertTrue(devices.running.isEmpty())
        model.wants(Back, null)
        model.wants(Front, null)
        model.wantsSound(at = 0)
        model.giveBack(LiveModel.Taker.Story)
        assertEquals(listOf(Open, Open, Open), access(model))
        assertTrue(devices.running.isEmpty())
        // The hub asks again.
        model.wants(Back, hd)
        assertEquals(setOf(Back), devices.running)
    }

    @Test
    fun theScannerLeavesTheMicrophone() = test {
        val model = model()
        model.wantsSound(at = 48_000)
        model.take(LiveModel.Taker.Scanner)
        assertEquals(listOf(Taken, Taken, Open), access(model))
        assertEquals(listOf(Mic), model.live)
    }

    @Test
    fun stopRestsTheCamerasAtOnce() = test {
        val model = model()
        model.wants(Back, hd)
        model.wants(Front, hd)
        model.wantsSound(at = 16_000)
        model.stop()
        assertTrue(devices.running.isEmpty())
        assertEquals(0, devices.rates.last())
        assertTrue(model.live.isEmpty())
        assertEquals("it is stopped, not switched off", Open, model.access(of = Back))
        // Another quality of the stream that was stopped is no new stream.
        model.wants(Back, CameraWish(longSide = 640, shortSide = 360, quality = 60))
        assertTrue(devices.running.isEmpty())
        // The node says it is over; the next wish is a new one.
        model.wants(Back, null)
        model.wants(Back, hd)
        assertEquals(setOf(Back), devices.running)
    }

    @Test
    fun aPhoneWithOneCameraAtATime() = test {
        devices.runsBoth = false
        val model = model()
        assertEquals(Open, model.access(of = Front))
        model.wants(Front, hd)
        assertEquals(Taken to Open, model.access(of = Back) to model.access(of = Front))
        // Both windows were opened in the same moment: the first one keeps it.
        model.wants(Back, hd)
        assertEquals(setOf(Front), devices.running)
        assertEquals(listOf(Front), model.live)
        assertEquals("Waits, it is in use here", DeviceReading.read(model, isLent = true).lines.first().state)
        model.wants(Back, null)
        model.wants(Front, null)
        assertEquals(Open to Open, model.access(of = Back) to model.access(of = Front))
    }

    /** What was asked of the cameras is left as it is, for them to come back by themselves. */
    @Test
    fun anotherAppTakesTheCameras() = test {
        val model = model()
        model.wants(Back, hd)
        model.took(LiveEvent.CamerasTaken(true))
        assertEquals(listOf(Taken, Taken, Open), access(model))
        assertEquals(1, devices.films.size)
        model.took(LiveEvent.CamerasTaken(false))
        assertEquals(listOf(Open, Open, Open), access(model))
        assertEquals(1, devices.films.size)
        // Switched off meanwhile there is nothing to wait for.
        model.took(LiveEvent.CamerasTaken(true))
        model.setSwitch(false, of = Back)
        assertEquals(Off to Open, model.access(of = Back) to model.access(of = Front))
        assertTrue(devices.running.isEmpty())
        // A call has the microphone.
        model.wantsSound(at = 48_000)
        model.took(LiveEvent.MicrophoneTaken(true))
        assertEquals(Taken, model.access(of = Mic))
        assertEquals(listOf(48_000, 0), devices.rates)
        model.took(LiveEvent.MicrophoneTaken(false))
        assertEquals(48_000, devices.rates.last())
    }

    @Test
    fun theAppLeavesTheScreen() = test {
        val model = model()
        model.wants(Back, hd)
        assertTrue(Awake.Reason.Live in Awake.shared.reasons)
        model.rest()
        assertTrue(devices.running.isEmpty())
        assertFalse(Awake.Reason.Live in Awake.shared.reasons)
        assertEquals("the node says that it sleeps, not that the camera is taken", Open, model.access(of = Back))
        model.wants(Back, null)
        model.activate()
        assertTrue(devices.running.isEmpty())
        model.wants(Back, hd)
        assertEquals(setOf(Back), devices.running)
    }

    @Test
    fun theScreenStaysOnForWhoeverNeedsIt() {
        val awake = Awake()
        awake.set(Awake.Reason.Story, true)
        awake.set(Awake.Reason.Live, true)
        awake.set(Awake.Reason.Story, false)
        assertEquals("the end of a story is not the end of a stream", setOf(Awake.Reason.Live), awake.reasons)
        awake.set(Awake.Reason.Live, false)
        assertTrue(awake.reasons.isEmpty())
    }

    @Test
    fun oneSoundForAll() {
        fun kind(vararg uses: SoundUse) = SoundUse.kind(uses.toSet())
        assertEquals(SoundUse.Kind.None, kind())
        assertEquals(SoundUse.Kind.Plays, kind(SoundUse.Playing))
        assertEquals(SoundUse.Kind.RecordsBesideOthers, kind(SoundUse.Stream))
        assertEquals("a story that is played does not end the stream", SoundUse.Kind.RecordsBesideOthers, kind(SoundUse.Stream, SoundUse.Playing))
        assertEquals(SoundUse.Kind.RecordsAVoice, kind(SoundUse.Voice, SoundUse.Listening))
        assertEquals(SoundUse.Kind.RecordsAlone, kind(*SoundUse.entries.toTypedArray()))
    }

    @Test
    fun whatIsSaidOfThem() = test {
        assertEquals(listOf("Both cameras", "Microphone"), LiveInstrument.words(listOf(Back, Front, Mic)))
        assertEquals(listOf("Front camera"), LiveInstrument.words(listOf(Front)))
        val model = model(on = listOf(Back, Mic))
        fun reading() = DeviceReading.read(model, isLent = true)
        assertEquals("ON", reading().state)
        model.wants(Back, hd)
        model.take(LiveModel.Taker.Scanner)
        assertEquals(listOf("Waits, it is in use here", "Off", "Ready"), reading().lines.map { it.state })
        model.giveBack(LiveModel.Taker.Scanner)
        assertEquals("LIVE", reading().state)
        assertEquals(listOf("Live", "Off", "Ready"), reading().lines.map { it.state })
        val alone = DeviceReading.read(LiveModel(LiveSource.Demo, null, scope = scope), isLent = false)
        assertEquals("NOT PAIRED", alone.state)
        assertFalse(alone.lines.any { it.canSwitch })
    }

    /** Listed as on every phone, so that a port is the same thing everywhere, and never to be switched on. */
    @Test
    fun whatAPhoneLacksKeepsItsPlace() = test {
        val model = LiveModel(
            LiveSource.Made, null, LiveTable.phone.copy(missing = setOf(LiveInstrument.Compass, LiveInstrument.Air)), devices, scope,
        )
        model.belongs(to = LiveModel.Owner("one", "a"))
        assertEquals(setOf(LiveInstrument.Button, LiveInstrument.Motion), model.switches)
        model.setSwitch(true, of = LiveInstrument.Air)
        assertEquals(Off, model.access(of = LiveInstrument.Air))
        assertTrue("nothing was refused", model.refused.isEmpty())
        assertEquals(9, model.table.place(of = LiveInstrument.Place))
        val air = DeviceReading.read(model, isLent = true).lines[6]
        assertEquals("Not on this device" to false, air.state to air.canSwitch)
    }
}
