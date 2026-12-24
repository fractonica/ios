package org.fractonica.clock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.fractonica.clock.fleet.ControlKey
import org.fractonica.clock.fleet.FleetDemo
import org.fractonica.clock.fleet.FleetModel
import org.fractonica.clock.fleet.FleetSource
import org.fractonica.clock.fleet.InstrumentWords
import org.fractonica.clock.fleet.QuantityText
import org.fractonica.clock.fleet.SliderScale
import org.fractonica.clock.fleet.liveSource
import org.fractonica.clock.journal.JournalSource
import org.fractonica.clock.model.AppModel
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.BoardReading
import org.fractonica.clock.model.readings.BoardsReading
import org.fractonica.clock.model.readings.CommandForm
import org.fractonica.clock.model.readings.Control
import org.fractonica.clock.model.readings.PartReading
import org.fractonica.clock.model.readings.RightsReading
import org.fractonica.clock.model.readings.words
import org.fractonica.clock.screens.boards.typed
import org.fractonica.clock.screens.boards.written
import org.fractonica.instruments.DeviceModel
import org.fractonica.instruments.LiveSource
import org.fractonica.kit.BlinkRate
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Level
import org.fractonica.link.client.Catalog
import org.fractonica.link.client.CatalogField
import org.fractonica.link.client.CommandAnswer
import org.fractonica.link.client.Fleet
import org.fractonica.link.client.FleetLink
import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.look.LampColour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZoneOffset
import kotlin.math.roundToLong

/**
 * BOARDS: which boards a launch shows, what the pages say in each mode, how a value is set and a command given, and what the hub lets
 * the app do.
 *
 * Nothing here talks to a hub or a board: the link is tested in `:link`, the app as a device in `:instruments`.
 */
class BoardsTests {
    private val clock = Catalogue.saros141
    private val a = vectorA
    private val utc = ZoneOffset.UTC
    private val desk = "02d000000001"

    private fun model(vararg more: String): AppModel = launched("--t", VECTOR_A, "--screen", "boards", *more)

    private fun field(capability: String, name: String): CatalogField = FleetDemo.catalog.capabilities.getValue(capability).property(name)!!

    private fun write(value: JSONValue, capability: String, name: String, mode: DisplayMode = DisplayMode.Pure): QuantityText =
        QuantityText.write(value, of = field(capability, name), capability, clock, now = a, mode)

    private fun write(value: Long, capability: String, name: String, mode: DisplayMode = DisplayMode.Pure): QuantityText =
        write(JSONValue.of(value), capability, name, mode)

    // Which boards

    @Test
    fun aLaunchThatPinsAnythingNeverSeesARealBoard() {
        fun source(vararg words: String): FleetSource {
            val arguments = LaunchArguments.of(words.toList())
            return FleetSource.of(arguments, journal = JournalSource.of(arguments, isTest = false))
        }
        assertEquals(FleetSource.Live, source())
        assertEquals(FleetSource.Off, source("--t", VECTOR_A))
        assertEquals(FleetSource.Off, source("--screen", "journal"))
        assertEquals(FleetSource.Demo, source("--screen", "boards"))
        assertEquals(FleetSource.Demo, source("--screen", "instrument"))
        assertEquals(FleetSource.Off, source("--screen", "boards", "--boards", "off"))
        assertEquals(FleetSource.Demo, source("--boards", "demo"))
        assertEquals(FleetSource.Off, source("--boards", "nonsense", "--mode", "pure"))
        assertEquals(FleetSource.Live, source("--journal-home", "/tmp/somewhere"))
        assertEquals(FleetSource.Off, source("--journal-home", "/tmp/somewhere", "--boards", "off"))
        // A model that a test makes has none, and is no device.
        assertEquals(FleetSource.Off, launched().fleet.source)
    }

    @Test
    fun aPinnedLaunchNeverUsesTheRealCameras() {
        fun source(fleet: FleetSource, vararg words: String): LiveSource = liveSource(LaunchArguments.of(words.toList()), fleet)
        assertEquals(LiveSource.Demo, source(FleetSource.Demo, "--t", VECTOR_A))
        assertEquals(LiveSource.Demo, source(FleetSource.Live, "--journal-home", "/tmp/x"))
        assertEquals(LiveSource.Made, source(FleetSource.Live, "--journal-home", "/tmp/x", "--live", "made"))
        assertEquals(LiveSource.Shown, source(FleetSource.Off, "--live", "shown"))
        assertNull(LaunchArguments.of(listOf("--live", "device")).live)
        assertEquals(LiveSource.Device, source(FleetSource.Live))
        assertEquals(LiveSource.Demo, source(FleetSource.Off))
    }

    @Test
    fun theTabIsThereOnlyWhileAHubAllowsIt() {
        assertFalse(launched("--screen", "now").fleet.showsTab)
        assertTrue(model().fleet.showsTab)
        assertFalse(model("--boards", "off").fleet.showsTab)
    }

    @Test
    fun aPageOpensTheNextAndLeadsBack() {
        val model = model()
        model.openBoard(desk)
        assertEquals(Screen.Board, model.screen)
        model.openInstrument("status")
        assertEquals(Screen.Instrument, model.screen)
        model.goBack()
        assertEquals(Screen.Board, model.screen)
        // Another board opens without the instrument of the one before.
        model.openBoard("02d000000003")
        assertNull(model.fleet.shownInstrument)
        model.goBack()
        assertEquals(Screen.Boards, model.screen)
        model.goBack()
        assertEquals(Screen.Boards, model.screen)
        // Launched on a page, the page has something on it.
        val fleet = launched("--screen", "instrument").fleet
        assertEquals("fr.stepper", fleet.board(fleet.shownBoard)?.instrument(fleet.shownInstrument.orEmpty())?.capability)
    }

    // What the pages say

    @Test
    fun theListSaysWhoIsHereAndSinceWhenTheOthersAreNot() {
        val fleet = model().fleet
        val pure = BoardsReading.read(fleet.link, fleet.deviceID, clock, now = a, DisplayMode.Pure, utc)
        assertEquals("6 here", pure.state)
        assertEquals(
            listOf("desk-pad", "garden-cam", "kitchen-scale", "pocket", "porch-mic", "turntable", "attic-pad", "spare-one"),
            pure.rows.map { it.name })
        assertEquals(listOf("pocket"), pure.rows.filter { it.isThisDevice }.map { it.name })
        assertEquals("button, light, stepper, buzzer, battery", pure.rows[5].what)
        val away = pure.rows.first { it.name == "attic-pad" }
        val span = clock.span(from = a.advanced(byMicroseconds = -290_000_000_000), to = a)
        assertEquals("Away ${span.text(maxParts = 1)}", away.what)
        assertNull(away.earth)
        assertEquals("Not seen yet", pure.rows.last().what)
        val earth = BoardsReading.read(fleet.link, fleet.deviceID, clock, now = a, DisplayMode.Earth, utc)
        assertEquals("⊕ 5 OCT 03:26", earth.rows.first { it.name == "attic-pad" }.earth)
    }

    @Test
    fun theListSaysHowTheLinkStands() {
        fun state(state: FleetLink.State, problem: String? = null) =
            BoardsReading.read(FleetLink.Status(state, problem = problem), deviceID = "", clock, now = a, DisplayMode.Pure, utc)
        assertEquals("Connecting", state(FleetLink.State.Connecting).state)
        assertEquals("Out of reach", state(FleetLink.State.Away, "no route").state)
        assertEquals("no route", state(FleetLink.State.Away, "no route").problem)
        assertEquals("Not allowed", state(FleetLink.State.Refused, "the app may not").state)
        assertNull(state(FleetLink.State.Connecting, "no route").problem)
    }

    @Test
    fun pureModeSaysQuantitiesInTheCoresWords() {
        // A time is a span: the board's 1 000 ms, exactly as the core says it.
        val span = clock.span(from = a.advanced(byMicroseconds = -1_000_000), to = a)
        assertEquals(QuantityText(span.text(maxParts = 2)), write(1000, "fr.stepper", "release_ms"))
        assertEquals("⊕ 1\u202F000 ms", write(1000, "fr.stepper", "release_ms", DisplayMode.Earth).earth)
        // A rate is cycles per Blink: as many as hertz times the Blink there.
        val blink = Level.blink.periodSeconds(clock.interval(at = a))
        val rate = BlinkRate((1600 * blink * 1e9).roundToLong(), 1_000_000_000)
        assertEquals(rate.text, write(1600, "fr.stepper", "max_speed_hz").text)
        assertEquals("−${rate.text}", write(-1600, "fr.stepper", "speed_hz").text)
        assertEquals("0", write(0, "fr.stepper", "speed_hz").text)
        assertEquals("⊕ 1\u202F600 steps a second", write(1600, "fr.stepper", "max_speed_hz", DisplayMode.Earth).earth)
        // A share is light and no number.
        assertEquals(QuantityText(share = 0.64), write(64, "fr.battery", "percent"))
        assertEquals(QuantityText(earth = "⊕ 64 %", share = 0.64), write(64, "fr.battery", "percent", DisplayMode.Earth))
        // What the core has no unit for is the bare number.
        assertEquals(QuantityText("3\u202F712"), write(3712, "fr.battery", "mv"))
        assertEquals("⊕ 3\u202F712 mV", write(3712, "fr.battery", "mv", DisplayMode.Earth).earth)
        // Words, yes and no, a colour, nothing told.
        assertEquals("eighth steps", write(JSONValue.String("micro8"), "fr.stepper", "step_mode").text)
        assertEquals("on", write(JSONValue.Bool(true), "fr.led", "on").text)
        assertEquals(0xFFB46BL, write(0xFFB46B, "fr.led", "color").colour)
        assertEquals(QuantityText.untold, write(JSONValue.Null, "fr.led", "on"))
    }

    /**
     * Every page of every made-up board, and every field of every command: pure mode shows no Earth unit and no Earth sign, and Earth
     * mode adds to what pure mode says and changes none of it.
     */
    @Test
    fun noPageShowsAnEarthUnitInPureMode() {
        val fleet = model().fleet
        val forbidden = Regex("""⊕|%|\b(ms|s|Hz|mV|mA|mg|MB|Ω|°C|dBm|second|minute|hour|percent|volt)s?\b""")
        fun check(text: String?, what: String) = assertFalse("$what: $text", text != null && forbidden.containsMatchIn(text))
        for (board in fleet.link.fleet.list) {
            val page = BoardReading.read(
                board, fleet.link.fleet, deviceID = fleet.deviceID, clock = clock, now = a, mode = DisplayMode.Pure, zone = utc)
            assertEquals(board.instruments.map { it.name }, page.rows.map { it.id })
            for (row in page.rows) {
                check(row.kind, board.alias)
                check(row.value?.spoken, "${board.alias} ${row.id}")
            }
            for (instrument in board.instruments) {
                val pure = PartReading.read(instrument, on = board, fleet, clock, now = a, DisplayMode.Pure)
                val earth = PartReading.read(instrument, on = board, fleet, clock, now = a, DisplayMode.Earth)
                for ((value, twin) in (pure.values + pure.others) zip (earth.values + earth.others)) {
                    check(value.words, instrument.name)
                    check(value.text.spoken, "${instrument.name}.${value.id}")
                    assertEquals(value.text.text, twin.text.text)
                    assertEquals(value.text.share, twin.text.share)
                }
                for (command in pure.commands) {
                    check(InstrumentWords.command(instrument.capability, command.name), instrument.name)
                    for (field in command.fields) {
                        check(InstrumentWords.member(instrument.capability, field.name, unit = field.unit).words, "${command.name}.${field.name}")
                        val standing = CommandForm.standing(field, now = null)
                        val text = QuantityText.write(standing, of = field, instrument.capability, clock, now = a, DisplayMode.Pure)
                        check(text.spoken, "${command.name}.${field.name}")
                    }
                }
            }
        }
    }

    // A page of an instrument

    private fun part(board: String, instrument: String, fleet: FleetModel): PartReading {
        val on = fleet.board(board)!!
        return PartReading.read(on.instrument(instrument)!!, on, fleet, clock, now = a, DisplayMode.Pure)
    }

    @Test
    fun anInstrumentShowsItsControlsThenItsCommandsThenTheRest() {
        val fleet = model().fleet
        // A coloured light: its three values are set in place, so `set` needs no button.
        val light = part(desk, "status", fleet)
        assertEquals(listOf("on", "brightness", "color"), light.values.map { it.id })
        assertTrue(light.values.all { it.setter?.command == "set" })
        assertEquals(listOf("toggle", "blink", "stop"), light.commands.map { it.name })
        assertTrue(light.others.isEmpty())
        // One of one colour and no dimmer has only its switch.
        assertEquals(listOf("on"), part(FleetDemo.firstBoardID, "status", fleet).values.map { it.id })
        // A motor: how it stands, what can be done, then the long list of its settings.
        val motor = part(FleetDemo.firstBoardID, "motor", fleet)
        assertEquals(listOf("motion"), motor.values.map { it.id })
        // What stops it stands first.
        assertEquals(listOf("stop", "halt", "move_to"), motor.commands.take(3).map { it.name })
        assertTrue(motor.others.any { it.id == "position" })
        // `set_volume` is the volume's own row.
        val buzzer = part(FleetDemo.firstBoardID, "buzzer", fleet)
        assertEquals(listOf("playing", "volume"), buzzer.values.map { it.id })
        assertFalse(buzzer.commands.any { it.name == "set_volume" })
        // A button is only read.
        assertTrue(part(desk, "boot", fleet).commands.isEmpty())
        // What needs a picture or a list has no button.
        assertFalse(part(desk, "screen", fleet).commands.any { it.name in listOf("bitmap", "ui_load") })
    }

    /** A light is switched on the board's own page; what was asked for and not answered is shown so. */
    @Test
    fun aLightHasItsSwitchOnItsLine() {
        val all = model().fleet.link.fleet
        val board = all.boards.getValue(desk)
        fun power(pending: Map<ControlKey, JSONValue> = emptyMap(), fleet: Fleet = all): Map<String, BoardReading.Power?> =
            BoardReading.read(fleet.boards.getValue(desk), fleet, pending, deviceID = "", clock, now = a, DisplayMode.Pure, utc)
                .rows.associate { it.id to it.power }
        assertEquals(listOf(true), power().values.filterNotNull().map { it.isOn })
        assertNull(power()["boot"])
        val asked = power(pending = mapOf(ControlKey(board.id, "status", "on") to JSONValue.Bool(false)))["status"]!!
        assertTrue(asked.isPending)
        assertEquals(false, asked.isOn)
        // One that has not said how it is can be switched all the same.
        val quiet = power(fleet = all.tell(desk, "status", "on", null))["status"]
        assertNotNull(quiet)
        assertNull(quiet?.isOn)
    }

    @Test
    fun eachKindOfValueHasItsControl() {
        assertEquals(Control.Toggle, Control.of(field("fr.led", "on")))
        assertEquals(Control.Slider(0L..255), Control.of(field("fr.led", "brightness")))
        assertEquals(Control.Colour, Control.of(field("fr.led", "color")))
        assertEquals(Control.Choices, Control.of(field("fr.stepper", "step_mode")))
        assertEquals(Control.Slider(0L..100), Control.of(field("fr.buzzer", "volume")))
        val position = FleetDemo.catalog.capabilities.getValue("fr.stepper").command("move_to")!!.fields.first()
        assertEquals(Control.Number(-1_000_000_000L..1_000_000_000), Control.of(position))
        val tone = FleetDemo.catalog.capabilities.getValue("fr.buzzer").command("tone")!!.fields.first()
        assertEquals(Control.Slider(20L..20_000), Control.of(tone))
    }

    @Test
    fun aFormSendsWhatWasTouchedAndWhatMustBeThere() {
        val none = JSONObject()
        val steps = mapOf("steps" to JSONValue.of(200))
        val move = FleetDemo.catalog.capabilities.getValue("fr.stepper").command("move_by")!!
        assertEquals(listOf("steps"), CommandForm.missing(move, emptyMap(), none, "fr.stepper"))
        assertEquals(emptyList<String>(), CommandForm.missing(move, steps, none, "fr.stepper"))
        // The speed and the acceleration were not touched: the board's own stand.
        assertEquals(jsonObjectOf("steps" to 200), CommandForm.arguments(move, steps, none))
        assertEquals(jsonObjectOf("steps" to 200, "speed_hz" to 400), CommandForm.arguments(move, steps + ("speed_hz" to JSONValue.of(400)), none))
        // A field with a standing value is sent with it.
        val blink = FleetDemo.catalog.capabilities.getValue("fr.led").command("blink")!!
        val asked = CommandForm.arguments(blink, mapOf("count" to JSONValue.of(5)), none)
        assertEquals(jsonObjectOf("on_ms" to 200, "off_ms" to 200, "count" to 5), asked)
    }

    @Test
    fun aTypedNumberIsReadAndKeptInItsRange() {
        assertEquals(JSONValue.of(-1200), typed(" −1\u202F200 ", range = -5000L..5000))
        assertEquals(JSONValue.of(5000), typed("9000", range = -5000L..5000))
        assertNull(typed("fast", range = 0L..10))
        assertEquals(JSONValue.String("hello"), typed("hello", range = null))
        assertEquals("4\u202F820", written(JSONValue.of(4820)))
    }

    @Test
    fun aSliderReachesBothEndsAndGivesSmallNumbersRoom() {
        for (range in listOf(0L..1, 0L..100, 20L..20_000, -10_000L..10_000, 1L..60_000, -2L..2, 7L..7)) {
            val scale = SliderScale(range)
            assertEquals("$range", range.first, scale.value(at = 0.0))
            assertEquals("$range", range.last, scale.value(at = 1.0))
            val values = (0..200).map { scale.value(at = it / 200.0) }
            assertEquals("$range", values.sorted(), values)
            for (value in listOf(range.first, range.last, (range.first + range.last) / 2)) {
                assertEquals("$range $value", value, scale.value(at = scale.place(of = value)))
            }
            // The arrows always move it, until the end.
            if (range.first < range.last) {
                assertTrue(scale.stepped(range.first, by = 1) > range.first)
                assertTrue(scale.stepped(range.last, by = -1) < range.last)
            }
            assertEquals(range.last, scale.stepped(range.last, by = 1))
        }
        // A motor's stop is in the middle of its speeds; half of the line of a tone is its lower eighth.
        assertEquals(0L, SliderScale(-10_000L..10_000).value(at = 0.5))
        assertTrue(SliderScale(20L..20_000).value(at = 0.5) < 2_600)
    }

    @Test
    fun aLampsColourGoesRoundTheHuesAndBack() {
        for (rgb in listOf(0xFF0000L, 0x00FF00, 0x0000FF, 0xFFFF00, 0x00FFFF, 0xFF00FF, 0xFFFFFF, 0xFF8000, 0x80FF80)) {
            assertEquals(rgb.toString(16), rgb, LampColour.of(rgb).rgb)
        }
        // The brightness of a lamp is a value of its own: a dim red is a red.
        assertEquals(0xFF0000L, LampColour.of(0x400000).rgb)
        assertEquals(0xFFFFFFL, LampColour.of(0).rgb)
    }

    // Setting and commanding

    @Test
    fun aValueIsSetAndACommandGiven() = runBlocking {
        val fleet = model().fleet
        fun lamp() = fleet.board(desk)!!.values.getValue("status")["on"]?.bool
        val status = fleet.board(desk)!!.instrument("status")!!
        val light = part(desk, "status", fleet).values.first()
        fleet.set(light.field, to = JSONValue.Bool(false), with = light.setter!!, of = status, on = fleet.board(desk)!!)
        assertEquals(false, lamp())
        assertTrue(fleet.pending.isEmpty())
        assertNull(fleet.answer(fleet.board(desk)!!, status, "on"))
        fleet.run("toggle", of = status, on = fleet.board(desk)!!)
        assertEquals(true, lamp())
        assertEquals("Done", fleet.answer(fleet.board(desk)!!, status, "toggle")?.words)
        // A refusal is said in the board's own words.
        val scale = fleet.board("02d000000003")!!
        val plate = scale.instrument("plate")!!
        fleet.run("tare", of = plate, on = scale)
        assertEquals("the plate is not still", fleet.answer(scale, plate, "tare")?.words)
        // One that is away is not reached, and nothing of it changes.
        val attic = fleet.board("02d000000004")!!
        val lamp = attic.instrument("status")!!
        assertFalse(fleet.canReach(attic))
        fleet.run("toggle", of = lamp, on = attic)
        assertEquals("attic-pad is offline", fleet.answer(attic, lamp, "toggle")?.words)
        assertEquals(false, fleet.board(attic.id)!!.values.getValue("status")["on"]?.bool)
        fleet.forgetAnswers()
        assertTrue(fleet.answers.isEmpty())
        // Nothing waits, and nothing was started that reaches out.
        assertTrue(fleet.running.isEmpty())
    }

    @Test
    fun whatNeverReachedTheHubIsSaidByTheApp() {
        assertEquals("No link to the hub", CommandAnswer(ok = false, status = "away").words)
        assertEquals("The link ended before the answer: it may have been done", CommandAnswer(ok = false, status = "lost").words)
        assertEquals("steps is needed", CommandAnswer(ok = false, status = "invalid_args", message = "steps is needed").words)
        assertEquals("not ready", CommandAnswer(ok = false, status = "not_ready").words)
    }

    // The app as a device

    @Test
    fun theAppShowsItsOwnNameWhenLookedFor() {
        val fleet = model().fleet
        assertNull(fleet.identity)
        fleet.device.showIdentity()
        assertEquals("pocket", fleet.identity)
    }

    @Test
    fun theHubsRightsAreSaidAndHowTheyAreGiven() {
        val standing = DeviceModel.Standing(hub = "h", client = "c1", scopes = FleetModel.wanted, alias = "pocket")
        assertEquals(RightsReading("Allowed", device = "pocket", note = null), RightsReading.read(standing, isDevice = true, problem = null))
        assertEquals("pocket, not linked", RightsReading.read(standing, isDevice = false, problem = null).device)
        assertEquals("the hub has no key", RightsReading.read(standing, isDevice = false, problem = "the hub has no key").note)
        val old = RightsReading.read(standing.copy(scopes = listOf("read", "write", "search")), isDevice = false, problem = null)
        assertEquals("Not allowed", old.boards)
        assertEquals("Not allowed", old.device)
        val order = "fr records client set c1 --scopes read --scopes write --scopes search --scopes devices --scopes node"
        assertTrue(old.note, old.note.orEmpty().contains(order))
        // A launch with made-up boards, or none, says nothing of rights.
        assertNull(RightsReading.read(model().fleet))
    }

    @Test
    fun aWordTwoListsShareIsToldApart() {
        assertEquals("no card", InstrumentWords.choice("fr.camera", "sd", "none"))
        assertEquals("no", InstrumentWords.choice("fr.camera", "less", "none"))
        assertEquals("in use there", InstrumentWords.choice("fr.camera", "access", "taken"))
        assertEquals("hd", InstrumentWords.choice("fr.camera", "frame_size", "hd"))
    }

    /** Every word is for something the hub's catalog really has (the checkout of `devices` the app is built with). */
    @Test
    fun theWordsNameWhatTheCatalogHas() {
        val file = File(System.getProperty("fractonica.devices").orEmpty(), "packages/protocol/src/gen/catalog.json")
        assumeTrue("no checkout of devices", file.exists())
        val json = JSONValue.parse(file.readBytes())
        val members = mutableSetOf<String>()
        val commands = mutableSetOf<String>()
        for (capability in json["capabilities"]?.array.orEmpty()) {
            val name = capability["name"]?.string ?: continue
            for (part in listOf("properties", "commands", "events")) for (item in capability[part]?.array.orEmpty()) {
                val word = item["name"]?.string ?: continue
                (if (part == "commands") commands else members) += "$name.$word"
                for (field in item["fields"]?.array.orEmpty() + item["result"]?.array.orEmpty()) field["name"]?.string?.let { members += "$name.$it" }
            }
        }
        assertEquals(emptySet<String>(), InstrumentWords.memberKeys - members)
        assertEquals(emptySet<String>(), InstrumentWords.commandKeys - commands)
        // The made-up boards' cut of it says the same as the whole.
        val catalog = Catalog(hash = 0, json)
        for ((name, capability) in FleetDemo.catalog.capabilities) {
            assertEquals(name, catalog.capabilities[name]?.properties?.map { it.kind }, capability.properties.map { it.kind })
        }
    }
}
