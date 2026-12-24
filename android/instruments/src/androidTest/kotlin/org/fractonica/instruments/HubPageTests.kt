package org.fractonica.instruments

import androidx.test.platform.app.InstrumentationRegistry
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.link.Tick
import org.fractonica.node.NodeShow
import org.fractonica.node.NodeShowed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The web view itself, with a page that keeps to the contract ([StandInHub]). On a phone or an emulator. */
class HubPageTests {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val hub = StandInHub()
    private lateinit var page: HubPage
    private val events = ArrayList<ScreenEvent>()

    private fun test(body: suspend CoroutineScope.() -> Unit) = runBlocking {
        ThisDevice.load(InstrumentationRegistry.getInstrumentation().targetContext)
        withContext(Dispatchers.Main) {
            assumeTrue("${HubPage.lack}", HubPage.lack == null)
            page = HubPage(keeps = false, scope)
            page.onEvent = { events += it }
            // The emulator of a busy computer takes its time.
            HubPage.patience = 60.0
            try {
                body()
            } finally {
                page.drop()
                hub.close()
                scope.cancel()
                HubPage.patience = 10.0
            }
        }
    }

    /** Empty when nobody answers: a page whose process ended never does. */
    private suspend fun run(script: String): String = withTimeoutOrNull(5000) {
        suspendCancellableCoroutine { done -> page.view?.evaluateJavascript(script) { done.resume(it) } ?: done.resume("") }
    }.orEmpty()

    /** What the page was told, as it wrote it down. */
    private suspend fun said(): String = run("JSON.stringify(said)").replace("\\\"", "\"")

    private suspend fun eventually(what: String, condition: suspend () -> Boolean) {
        val began = Tick.now
        while (began.age < 30) {
            if (condition()) return
            delay(50)
        }
        throw AssertionError("never happened: $what; $events; ${hub.requests}")
    }

    private fun text(text: String) = NodeShow(NodeShow.What.Text, text)

    @Test
    fun itIsLoadedAndTold() = test {
        assertTrue(page.load(hub.address))
        eventually("it says what is there") { events == listOf(CLOCK) }
        val thing = NodeShow(NodeShow.What.Text, "Tea \"now\"\n?", color = 0xFFAA00, emoji = "🫖", milliseconds = 60000)
        assertEquals(NodeShowed.Up, page.show(thing))
        assertEquals(ScreenEvent.Showing(NodeShow.What.Text, thing.text), events.last())
        page.set(earth = true)
        page.close()
        eventually("the clock is there again") { events.last() == CLOCK }
        val said = said()
        for (part in listOf(
            "[\"bare\",true]", "[\"earth\",true]", "\"what\":\"text\"", "\"color\":16755200", "\"emoji\":\"🫖\"", "\"for_ms\":60000", "\"show_id\":0",
        )) assertTrue("$part in $said", part in said)
        // The key is in no request.
        assertEquals("GET /device", hub.requests.first())
        assertFalse("fs_test" in page.view?.url.orEmpty())
    }

    @Test
    fun howAThingWent() = test {
        page.load(hub.address)
        assertEquals(NodeShowed.NotFound, page.show(NodeShow(NodeShow.What.Image, "bad", id = 4)))
        assertEquals(NodeShowed.Failed, page.show(NodeShow(NodeShow.What.Image, "broken", id = 5)))
        // It goes in the middle of one.
        val never = async { page.show(NodeShow(NodeShow.What.Image, "never", id = 6)) }
        delay(200)
        page.drop()
        assertNull(never.await())
    }

    /** As when the hub's address changes. The web view aborted here now and then, and took the app with it. */
    @Test
    fun aPageIsDroppedWhileItStillLoads() = test {
        repeat(40) { round ->
            val began = Tick.now
            val came = page.load(hub.address)
            assertTrue("round $round, after ${began.age} s", came)
            page.drop()
            delay(20)
        }
        assertFalse(ScreenEvent.Gone in events)
    }

    /** A page of somebody's own lies in a frame inside, and reaches for the same door. */
    @Test
    fun aFrameInsideIsNotHeard() = test {
        page.load(hub.address)
        page.show(NodeShow(NodeShow.What.Page, "inside", id = 1))
        eventually("the frame is there") { "GET /inner" in hub.requests }
        delay(500)
        assertFalse(ScreenEvent.Showing(NodeShow.What.Text, "from inside") in events)
        assertEquals(ScreenEvent.Showing(NodeShow.What.Page, "inside"), events.last())
    }

    @Test
    fun thePageGoesNowhere() = test {
        page.load(hub.address)
        run("location.href = 'http://127.0.0.1:9/elsewhere'; 1")
        run("window.open('http://127.0.0.1:9/'); 1")
        run("location.href = '/other'; 1")
        run("location.href = 'tel:123'; 1")
        delay(400)
        assertTrue(page.view?.url.orEmpty().endsWith("/device"))
        assertFalse("GET /other" in hub.requests)
        assertEquals(NodeShowed.Up, page.show(text("still here")))
        assertFalse(ScreenEvent.Gone in events)
        // Loaded anew by itself it would be without its key: the app does that.
        run("location.reload(); 1")
        eventually("the app hears of it") { events.last() == ScreenEvent.Gone }
        assertEquals(1, hub.requests.count { it == "GET /device" })
        assertNull(page.view)
        assertTrue(page.load(hub.address))
    }

    @Test
    fun aPageThatDoesNotCome() = test {
        hub.status = 503
        assertFalse(page.load(hub.address))
        hub.status = 200
        assertTrue(page.load(hub.address))
        // An older hub has another page there, which never says that it is ready.
        HubPage.patience = 0.5
        StandInHub(page = "<!DOCTYPE html><p>START").use { assertFalse(page.load(it.address)) }
        hub.close()
        delay(100)
        assertFalse(page.load(hub.address))
        assertFalse("one that was never there is not gone", ScreenEvent.Gone in events)
    }

    @Test
    fun aVoiceIsHandedOver() = test {
        page.load(hub.address)
        page.give(MadeVoice.tone(seconds = 1.0), id = "v1")
        page.give(null, id = "v2")
        eventually("it has both") { "[\"voice\",\"v2\",null,null,null]" in said() }
        assertTrue(said(), "[\"voice\",\"v1\",\"audio/mp4\",1000," in said())
        // The largest there can be: ten minutes. It is sent, not recorded here.
        page.give(VoiceRecording(ByteArray(5_000_000), 600_000), id = "long")
        eventually("it has it") { "[\"voice\",\"long\",\"audio/mp4\",600000,6666668]" in said() }
    }

    /** The hub's page keeps what it asked for under a number, and finds it under the same one only. */
    @Test
    fun thePagesNameForAVoiceGoesBackAsItCame() = test {
        page.load(hub.address)
        run("el('talk').click(); 1")
        eventually("it asks") { events.last() == ScreenEvent.Voice("1", ScreenEvent.Voice.Word.Start) }
        page.give(MadeVoice.tone(seconds = 1.0), id = "1")
        eventually("it finds it") { "[\"voice\",1,\"audio/mp4\"" in said() }
        page.tell(VoiceState.Runs, of = "1")
        eventually("and hears how it stands") { "[\"recording\",1,\"runs\"]" in said() }
        // A page from before that word.
        run("delete fractonicaScreen.recording; 1")
        page.tell(VoiceState.Over, of = "1")
        page.give(null, id = "1")
        eventually("which misses nothing") { "[\"voice\",1,null" in said() }
        assertFalse("over" in said())
    }

    private companion object {
        val CLOCK = ScreenEvent.Showing(NodeShow.What.Clock, "")
    }
}
