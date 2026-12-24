package org.fractonica.instruments

import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.link.client.HubError
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.get
import org.fractonica.link.records.jsonOf
import org.fractonica.node.NodeShow
import org.fractonica.node.NodeShowed
import org.fractonica.testhub.eventually
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The screen of Fractonica Device at a private hub (SCREEN-1): the hub's own commands for a screen and for widgets, through the
 * node and the app. The page is a made one that keeps to the contract; the web view and what is said to it has its tests on
 * Android (`HubPageTests`), and what the hub's own page draws is tested where that is made.
 */
class ScreenHubTests : LoneDeviceTest() {
    /** What the hub's page does with what it is told, without drawing it. */
    private class ContractPage(private val scope: CoroutineScope) : ScreenPage {
        override var onEvent: ((ScreenEvent) -> Unit)? = null
        override val wasTouched = true
        private var isThere = false
        private var timer: Job? = null

        override suspend fun load(address: String): Boolean {
            assertTrue(address, URI(address).fragment.startsWith("screen=fs_"))
            isThere = true
            put(NodeShow.What.Clock)
            return true
        }

        override fun drop() {
            isThere = false
            timer?.cancel()
        }

        override suspend fun show(show: NodeShow): NodeShowed? {
            if (!isThere) return null
            if (show.text == "bad") return NodeShowed.NotFound
            timer?.cancel()
            put(if (show.what == NodeShow.What.Widget && show.id == 0) NodeShow.What.Clock else show.what, show.text)
            if (show.milliseconds > 0) {
                timer = scope.launch {
                    delay(show.milliseconds.toLong())
                    put(NodeShow.What.Clock)
                }
            }
            return NodeShowed.Up
        }

        private fun put(what: NodeShow.What, words: String = "") = onEvent?.invoke(ScreenEvent.Showing(what, words))
        override suspend fun close() { put(NodeShow.What.Clock) }
        override fun set(earth: Boolean) = Unit
        override fun tell(state: VoiceState, of: String) = Unit
        override fun give(voice: VoiceRecording?, id: String) = Unit
        override fun hush(on: Boolean) = Unit
        override fun erase() = Unit
    }

    private val screen get() = app.device.screen!!
    private var alias = ""

    @Before
    fun aPageOfOurOwn() {
        ScreenModel.pages = { _, scope -> ContractPage(scope) }
    }

    @After
    fun theHubsAgain() {
        ScreenModel.pages = ::HubPage
    }

    private fun paired(body: suspend CoroutineScope.() -> Unit) = atAHub {
        pair()
        alias = isDevice()
        eventually("the page is there") { screen.isThere }
        ask("wait_for_device", "selector" to alias, "state" to "online", "timeout_s" to 10)
        body()
    }

    /** What `fr screen show` answers: what is shown, or why not. */
    private suspend fun show(what: String, vararg more: Pair<String, Any>): String = try {
        ask("screen_show", "device" to alias, "what" to what, *more)["shown"]?.string ?: "nothing"
    } catch (error: HubError) {
        error.message.orEmpty()
    }

    /** What the hub knows of the screen. */
    private suspend fun told(): JSONValue? =
        ask("capability_list", "device" to alias)["device"]["instances"]?.array?.find { it["name"]?.string == "screen" }

    @Test
    fun theHubPutsThingsOnIt() = paired {
        assertEquals(true, app.device.standing?.screens)
        assertEquals(NodeShow.What.Clock, screen.showing)
        val traits = told()["traits"]
        assertEquals(true, traits["page"]?.bool)
        assertEquals(true, traits["lent"]?.bool)
        assertEquals(ThisDevice.glass.width, traits["width"]?.integer?.toInt())
        assertEquals(ThisDevice.glass.height, traits["height"]?.integer?.toInt())

        assertEquals("Dinner", show("text", "value" to "Dinner", "color" to "#ffd000", "emoji" to "🍲"))
        assertEquals(NodeShow.What.Text, screen.showing)
        assertEquals("what lies on the screen is not live", emptyList<LiveInstrument>(), app.live.live)
        // A file: the page fetches it by its number.
        val picture = home.resolve("p.png").apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) }
        assertEquals("p.png", show("image", "file" to picture.path))
        assertEquals(NodeShow.What.Image, screen.showing)
        // For a time, and then the clock by itself.
        show("text", "value" to "short", "for_s" to 1)
        eventually("the clock is there again") { screen.showing == NodeShow.What.Clock }
        // How it went is what the page says.
        val gone = show("text", "value" to "bad")
        assertTrue(gone, "not_found" in gone.lowercase())
        assertEquals("earth-phase", show("clock", "value" to "earth-phase"))
    }

    @Test
    fun aWidgetIsAskedAndTakenAway() = paired {
        show("text", "value" to "under it")
        val widget = jsonOf(
            "title" to "Dinner", "parts" to listOf(jsonOf("choice" to "cook", "ask" to "What?", "options" to listOf("Soup", "Tacos"))))
        val id = ask("widget_show", "device" to alias, "widget" to widget)["widget_id"]!!
        eventually("the hub knows that it is there") { ask("widget_get", "widget_id" to id)["state"]?.string == "shown" }
        assertEquals(NodeShow.What.Widget, screen.showing)
        ask("widget_end", "widget_id" to id)
        eventually("it is taken away") { screen.showing != NodeShow.What.Widget }
        // The app was away, and was another page since: it is asked again when it is back.
        val second = ask("widget_show", "device" to alias, "widget" to widget)["widget_id"]!!
        eventually("it is there") { screen.showing == NodeShow.What.Widget }
        app.device.quit()
        ask("wait_for_device", "selector" to alias, "state" to "offline", "timeout_s" to 20)
        screen.found(hub = true, at = "http://192.0.2.1:7424")
        eventually("a page with nothing on it") { screen.showing == NodeShow.What.Clock && screen.isThere }
        app.device.askAgain()
        eventually("it is asked for again", within = 30.0) { app.device.isDevice && screen.showing == NodeShow.What.Widget }
        assertEquals("shown", ask("widget_get", "widget_id" to second)["state"]?.string)
    }

    @Test
    fun theSwitchAndTheBrightness() = paired {
        val bright = ask("command_send", "selector" to alias, "instance" to "screen", "command" to "set_brightness", "args" to jsonOf("level" to 51))
        assertEquals(bright.text, "ok", bright["results"]?.get(0)["status"]?.string)
        app.live.setSwitch(false, of = LiveInstrument.Screen)
        eventually("the hub knows it") { "switched off on the device" in show("text", "value" to "x") }
        assertFalse(screen.isOffered)
        app.live.setSwitch(true, of = LiveInstrument.Screen)
        eventually("the page is there again") { screen.isThere }
        eventually("and shows") { show("text", "value" to "back") == "back" }
        app.live.take(LiveModel.Taker.Scanner)
        eventually("the camera is in use") { "in use on the device itself" in show("text", "value" to "x") }
        app.live.giveBack(LiveModel.Taker.Scanner)
        eventually("and free") { show("text", "value" to "again") == "again" }
    }

    /** The key the hub gives for its page: it opens nothing but what the screen shows. */
    @Test
    fun thePagesKey() = paired {
        val api = app.pairing.api()!!
        val first = URI(api.screen().toString())
        assertEquals(first, URI(api.screen().toString()))
        assertEquals("/device", first.path)
        assertEquals(hub.clientPort, first.port)
        val key = first.fragment.substringAfter("=")
        assertTrue(key.startsWith("fs_"))
        assertFalse("it is in no request", key in first.toString().substringBefore('#'))
        val answer = withContext(Dispatchers.IO) {
            (URL("http://127.0.0.1:${hub.clientPort}/v1/me").openConnection() as HttpURLConnection).run {
                setRequestProperty("Authorization", "Bearer $key")
                responseCode
            }
        }
        assertEquals(403, answer)
    }
}
