package org.fractonica.link.client

import org.fractonica.link.records.JSONObject
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonObjectOf
import org.fractonica.link.records.jsonOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The picture of the fleet made from a hub's frames, and the catalog's rules. No hub is needed. */
class FleetTests {
    /** A catalog as the hub sends it, cut down to what the rules need. */
    private val catalog = Catalog(
        hash = 7,
        json = JSONValue.parse(
            """
            {"capabilities": [
              {"name": "fr.led", "summary": "A light.", "types": {},
               "properties": [
                 {"name": "on", "type": "bool"},
                 {"name": "brightness", "type": "u8", "requires": {"trait": "dimmable"}},
                 {"name": "color", "type": "rgb", "requires": {"trait": "color", "eq": "rgb"}}],
               "commands": [
                 {"name": "set", "visibility": "public", "fields": [
                   {"name": "on", "type": "bool", "optional": true}, {"name": "brightness", "type": "u8", "optional": true},
                   {"name": "color", "type": "rgb", "optional": true}]},
                 {"name": "blink", "visibility": "public", "fields": [
                   {"name": "on_ms", "type": "u16", "unit": "ms", "default": 200, "range": [20, 5000]}]},
                 {"name": "inject", "visibility": "test", "fields": []}]},
              {"name": "fr.buzzer", "types": {"Sound": {"melody": 2, "tone": 0, "beep": 1}},
               "properties": [
                 {"name": "volume", "type": "u8", "range": [0, 100], "unit": "%"}, {"name": "sound", "type": "Sound"}, {"name": "serial", "type": "u64"}],
               "commands": [
                 {"name": "set_volume", "visibility": "public", "fields": [{"name": "volume", "type": "u8", "range": [0, 100], "unit": "%"}]}]}]}
            """,
        ),
    )
    private val led = catalog.capabilities.getValue("fr.led")
    private val buzzer = catalog.capabilities.getValue("fr.buzzer")

    private val hall = "02f200000002"
    private val attic = "02f200000001"

    private fun welcome(may: JSONValue? = null): JSONValue {
        val frame = JSONValue.parse(
            """
            {"t": "welcome", "devices": [
              {"id": "$hall", "alias": "hall", "presence": "online", "caps": [
                {"port": 2, "name": "status", "cap": "fr.led", "v": "1.0", "traits": {"color": "mono", "dimmable": false}},
                {"port": 1, "name": "boot", "cap": "fr.button", "v": "1.0", "traits": null}], "props": {"status": {"on": false}}},
              {"id": "$attic", "alias": "attic", "presence": "offline", "caps": [], "props": {}}]}
            """,
        ).`object`!!
        return JSONValue.Object(frame.with("may", may?.let { jsonOf("commands" to it) }))
    }

    @Test
    fun theWelcomeIsTheWholePicture() {
        val fleet = Fleet(boards = listOf(Board(id = "gone", alias = "gone"), Board(id = attic, alias = "old", lastSeen = 5.0)))
            .take(welcome(), now = 100.0)!!
        assertEquals("those that are there come first", listOf("hall", "attic"), fleet.list.map { it.alias })
        assertEquals("the welcome does not say when, so what was known stays", 5.0, fleet.boards[attic]?.lastSeen)
        val board = fleet.boards.getValue(hall)
        assertEquals("by port", listOf("boot", "status"), board.instruments.map { it.name })
        assertNull(board.instrument("boot")?.traits)
        assertEquals(JSONValue.Bool(false), board.values["status"]?.get("on"))
    }

    @Test
    fun statesPresenceAndNames() {
        var fleet = Fleet().take(welcome(), now = 100.0)!!
        fun take(now: Double, vararg frame: Pair<String, Any>) {
            fleet = fleet.take(jsonOf(*frame), now)!!
        }
        val on = arrayOf("t" to "state", "dev" to hall, "inst" to "status", "prop" to "on", "value" to true)
        take(101.0, *on)
        assertEquals(JSONValue.Bool(true), fleet.boards[hall]?.values?.get("status")?.get("on"))
        assertNull("nothing changed", fleet.take(jsonOf(*on), now = 102.0))
        take(103.0, "t" to "presence", "dev" to hall, "state" to "offline", "reason" to "sleep")
        assertEquals(103.0, fleet.boards[hall]?.lastSeen)
        assertEquals("sleep", fleet.boards[hall]?.reason)
        take(104.0, "t" to "registry.drift", "registry_rev" to "x", "dev" to hall, "alias" to "lobby")
        assertEquals("lobby", fleet.boards[hall]?.alias)
        take(105.0, "t" to "device.removed", "dev" to attic)
        assertEquals(1, fleet.boards.size)
        val strays = listOf(
            jsonOf("t" to "state", "dev" to "nobody", "inst" to "a", "prop" to "b", "value" to 1), jsonOf("t" to "novelty"), jsonOf("t" to "presence"),
            JSONValue.of(4),
        )
        for (stray in strays) assertNull(fleet.take(stray, now = 106.0))
        val row = mapOf("device_id" to hall, "last_seen" to "1970-01-01T00:01:44.500Z", "board" to JSONValue.Null, "chip" to "esp32c6")
        fleet = fleet.take(list = jsonOf("devices" to listOf(row)))
        assertEquals(104.5, fleet.boards[hall]?.lastSeen)
        assertEquals("esp32c6", fleet.boards[hall]?.kind)
        // A board the hub names again keeps what only its list knows.
        take(107.0, "t" to "device.added", "device" to mapOf("id" to hall, "alias" to "hall", "presence" to "online"))
        assertEquals(104.5, fleet.boards[hall]?.lastSeen)
        assertEquals("esp32c6", fleet.boards[hall]?.kind)
    }

    @Test
    fun whatMayBeSent() {
        var fleet = Fleet(catalog = catalog).take(welcome(may = jsonOf("fr.led" to listOf("set"))), now = 1.0)!!
        assertTrue(fleet.may("set", "fr.led"))
        assertFalse(fleet.may("blink", "fr.led"))
        assertFalse("a capability that is not named is closed", fleet.may("set_volume", "fr.buzzer"))
        val light = fleet.boards.getValue(hall).instrument("status")!!
        val (properties, commands) = fleet.members(of = light)
        assertEquals("a light of one colour that cannot be dimmed", listOf("on"), properties.map { it.name })
        assertEquals(listOf("set"), commands.map { it.name })
        assertEquals(listOf("on"), commands[0].fields.map { it.name })
        // A hub that does not say: everything, until it refuses.
        fleet = fleet.take(welcome(), now = 2.0)!!
        assertTrue(fleet.may("blink", "fr.led"))
        fleet = fleet.close("blink", "fr.led")
        assertFalse(fleet.may("blink", "fr.led"))
        // Traits not known: every value, and still no command of a debug build.
        val unknown = fleet.members(of = Instrument(name = "x", capability = "fr.led", port = 1))
        assertEquals(3, unknown.properties.size)
        assertEquals(listOf("set"), unknown.commands.map { it.name })
        assertEquals(Capability.Members(), fleet.members(of = Instrument(name = "x", capability = "fr.new", port = 1)))
    }

    @Test
    fun fieldsAreReadByKind() {
        assertEquals(CatalogField.Kind.Bool, led.property("on")?.kind)
        assertEquals(CatalogField.Kind.Integer(0L..255), led.property("brightness")?.kind)
        assertEquals(CatalogField.Kind.Colour, led.property("color")?.kind)
        val time = led.command("blink")!!.fields.first()
        assertEquals(CatalogField.Kind.Integer(20L..5000), time.kind)
        assertTrue(time.hasRange)
        assertEquals("ms", time.unit)
        assertEquals(JSONValue.of(200), time.standard)
        val sound = buzzer.property("sound")!!
        val choices = listOf("tone", "beep", "melody").mapIndexed { number, name -> CatalogField.Choice(name, number.toLong()) }
        assertEquals(CatalogField.Kind.Choice(choices), sound.kind)
        assertEquals("beep", sound.choice(JSONValue.of(1)))
        assertEquals("melody", sound.choice(JSONValue.of("melody")))
        assertNull(sound.choice(JSONValue.of(9)))
        assertNull(sound.choice(null))
        assertEquals(CatalogField.Kind.Other("u64"), buzzer.property("serial")?.kind)
    }

    @Test
    fun theCommandThatSetsAValue() {
        fun setter(name: String, of: Capability) = PropertySetter.of(of.property(name)!!, among = of.commands, of = of.properties)
        val on = setter("on", led)!!
        assertEquals("set", on.command)
        assertEquals(jsonObjectOf("on" to true), on.arguments(JSONValue.of(true), values = JSONObject()))
        assertEquals("set_volume", setter("volume", buzzer)?.command)
        assertNull(setter("sound", buzzer))
        // What else the command must have is taken from the board, once it has told.
        val both = listOf(mapOf("name" to "low", "type" to "u8"), mapOf("name" to "high", "type" to "u8"))
        val command = mapOf("name" to "set", "visibility" to "public", "fields" to both)
        val low = setter("low", Capability.of(jsonOf("name" to "x", "properties" to both, "commands" to listOf(command)))!!)!!
        assertEquals(listOf("high"), low.fill)
        assertNull(low.arguments(JSONValue.of(1), values = JSONObject()))
        assertEquals(jsonObjectOf("low" to 1, "high" to 9), low.arguments(JSONValue.of(1), values = jsonObjectOf("high" to 9)))
    }

    @Test
    fun aNodeWithNumbersNoNodeCanHaveIsNoNode() {
        val good = jsonObjectOf(
            "device_id" to "02a0b1c2d3e4", "alias" to "phone", "alias_rev" to 2, "addr" to 9, "net" to 42, "epoch_floor" to 3, "host" to "hub.local",
            "ip" to "192.0.2.4", "port" to 7421,
        )
        assertEquals(9, NodeEnrolment.of(JSONValue.Object(good))?.address)
        for ((key, value) in listOf("addr" to 70000, "port" to -1, "net" to JSONValue.Null, "alias" to 4)) {
            assertNull(key, NodeEnrolment.of(JSONValue.Object(good + jsonObjectOf(key to value))))
        }
        assertNull(NodeEnrolment.of(JSONValue.Null))
    }
}
