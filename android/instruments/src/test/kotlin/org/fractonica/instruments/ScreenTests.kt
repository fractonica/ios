package org.fractonica.instruments

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import org.fractonica.link.client.HubError
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import org.fractonica.node.NodeAccess
import org.fractonica.node.NodeShow
import org.fractonica.node.NodeShowed
import org.fractonica.testhub.eventually
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The screen that is lent to the hub (SCREEN-1, docs/design/screen-s1.md): what comes, what is answered, when it is seen. A made
 * page and short times.
 */
class ScreenTests : ModelTest() {
    /** Stands where the hub's page does, and does what it is told to. */
    private class FakePage : ScreenPage {
        override var onEvent: ((ScreenEvent) -> Unit)? = null
        override var lack: String? = null

        /** Whether it comes when it is loaded, and how a thing goes; `null`: it never says. */
        var comes = true
        val how = HashMap<String, NodeShowed?>()
        override var wasTouched = true
        var loads = 0
        var isThere = false
        val shown = ArrayList<NodeShow>()
        val log = ArrayList<String>()
        val voices = HashMap<String, VoiceRecording?>()
        val states = ArrayList<String>()
        private var stuck = ArrayList<CompletableDeferred<NodeShowed?>>()

        override suspend fun load(address: String): Boolean {
            loads += 1
            isThere = comes
            return comes
        }

        override fun drop() {
            if (isThere) log += "drop"
            isThere = false
            stuck.forEach { it.complete(null) }
            stuck.clear()
        }

        override suspend fun show(show: NodeShow): NodeShowed? {
            if (!isThere) return null
            shown += show
            val how = if (show.text in how) how[show.text] else NodeShowed.Up
            if (how == null) return CompletableDeferred<NodeShowed?>().also { stuck += it }.await()
            if (how == NodeShowed.Up) {
                says(ScreenEvent.Showing(if (show.what == NodeShow.What.Widget && show.id == 0) NodeShow.What.Clock else show.what, show.text))
            }
            return how
        }

        override fun set(earth: Boolean) {
            log += if (earth) "earth" else "pure"
        }

        override suspend fun close() {
            log += "close"
            says(CLOCK)
        }

        override fun give(voice: VoiceRecording?, id: String) {
            voices[id] = voice
        }

        override fun tell(state: VoiceState, of: String) {
            states += "$of ${state.word}"
        }

        override fun hush(on: Boolean) {
            val word = if (on) "hush" else "unhush"
            if (log.lastOrNull { it.endsWith("hush") } != word && (on || "hush" in log)) log += word
        }

        override fun erase() {
            log += "erase"
        }

        fun says(event: ScreenEvent) = onEvent?.invoke(event)
        fun voice(id: String, word: ScreenEvent.Voice.Word) = says(ScreenEvent.Voice(id, word))

        fun dies() {
            drop()
            says(ScreenEvent.Gone)
        }

        fun gaveNothing(id: String) = id in voices && voices[id] == null
    }

    private val page = FakePage()
    private lateinit var live: LiveModel
    private lateinit var screen: ScreenModel
    private val voice = MadeVoice { VoiceRecording("....ftyp".encodeToByteArray(), (it * 1000).toInt()) }
    private val answers = ArrayList<String>()
    private val shown = ArrayList<String>()

    /** `null`: as the person has it. */
    private var glass: Double? = null
    private var reach: () -> String? = { "http://hub.test:7424/device#screen=fs_1" }
    private var asksOfHub = 0

    private fun make(place: ScreenModel.Place = ScreenModel.Place.ComesOver, isOn: Boolean = true, hasHub: Boolean = true, longest: Double = 600.0) {
        live = LiveModel(
            LiveSource.Made, folder = null, LiveTable.phone, NoDevices(), scope,
            firstOn = LiveInstrument.harmless + if (isOn) setOf(LiveInstrument.Screen) else emptySet(),
        )
        live.belongs(to = LiveModel.Owner("h", "c"))
        screen = ScreenModel(
            place, live, page, voice, ScreenLight { glass = it }, scope,
            ScreenModel.Pace(answer = 0.4, leave = 0.15, close = 0.3, fade = 0.05, again = 0.1, most = 0.4, voice = longest),
        ) {
            asksOfHub += 1
            reach()
        }
        screen.onAnswer = { show, how -> answers += "${show.text.ifEmpty { show.what.word }}: ${how.rawValue}" }
        screen.onShowing = { what, words -> shown += if (words.isEmpty()) what.word else "${what.word} $words" }
        screen.activate()
        if (hasHub) screen.found(hub = true)
        after {
            screen.rest()
            screen.forget()
            assertFalse(Awake.Reason.Screen in Awake.shared.reasons)
        }
    }

    private fun text(text: String) = NodeShow(NodeShow.What.Text, text)
    private fun widget(text: String, id: Int) = NodeShow(NodeShow.What.Widget, text, id = id)

    // Over what the person does

    @Test
    fun whatComesIsShownAndGoesByItself() = test {
        make()
        assertTrue(screen.isOffered)
        assertEquals("nothing is loaded before something comes", 0, page.loads)
        assertFalse(screen.isNeeded)
        screen.take(text("hello"))
        assertTrue("it is there before it is seen", screen.isNeeded)
        assertFalse(screen.isUp)
        eventually("it is up") { screen.isUp }
        assertEquals(listOf("hello: up"), answers)
        assertEquals(listOf("text hello"), shown)
        assertTrue(Awake.Reason.Screen in Awake.shared.reasons)
        // Its time was over: the page says so, and the clock alone goes.
        page.says(CLOCK)
        assertTrue("not at once: another may follow", screen.isUp)
        eventually("it went") { !screen.isUp && !screen.isNeeded }
        assertFalse(page.isThere)
        assertEquals("clock", shown.last())
        assertFalse(Awake.Reason.Screen in Awake.shared.reasons)
    }

    @Test
    fun anotherThatFollowsKeepsItUp() = test {
        make()
        screen.take(widget("one", id = 1))
        eventually("it is up") { screen.isUp }
        page.says(CLOCK)
        screen.take(widget("two", id = 2))
        delay(300)
        assertTrue(screen.isUp)
        assertEquals(1, page.loads)
        assertEquals(2, answers.size)
    }

    @Test
    fun whatCannotBeShownIsNeverSeen() = test {
        make()
        page.how["gone"] = NodeShowed.NotFound
        screen.take(text("gone"))
        eventually("it is answered") { answers == listOf("gone: not_found") }
        eventually("nothing of it is left") { !screen.isNeeded && !page.isThere }
        assertFalse(screen.isUp)
    }

    @Test
    fun oneThatNeverAnswersHasFailed() = test {
        make()
        page.how["stuck"] = null
        screen.take(text("stuck"))
        eventually("its time is over") { answers == listOf("stuck: failed") }
        assertFalse(screen.isUp)
        // Also when the page never came.
        page.comes = false
        screen.take(text("later"))
        eventually("its time is over") { answers.last() == "later: failed" }
        eventually("nobody waits for the page any more") { !screen.isNeeded }
        val loads = page.loads
        delay(500)
        assertEquals(loads, page.loads)
    }

    @Test
    fun whatWaitsForThePageIsReplacedByTheNext() = test {
        make()
        page.comes = false
        screen.take(text("first"))
        screen.take(widget("ask", id = 3))
        screen.take(text("second"))
        assertEquals(listOf("first: busy"), answers)
        page.comes = true
        eventually("both are there") { answers.size == 3 }
        assertEquals("the widget lies over the rest", listOf("second", "ask"), page.shown.map { it.text })
    }

    @Test
    fun theClockAloneNeverComes() = test {
        make()
        screen.take(NodeShow(NodeShow.What.Clock, "earth-phase"))
        screen.take(NodeShow(NodeShow.What.Widget))
        assertEquals(listOf("earth-phase: up", "widget: up"), answers)
        assertEquals(0, page.loads)
        // The face is there when the person looks.
        screen.open()
        assertTrue(screen.isUp)
        eventually("the page has it") { page.shown.map { it.text } == listOf("earth-phase") }
        delay(400)
        assertTrue("opened by the person, the clock stays", screen.isUp)
        // Something comes and goes again under their eyes.
        screen.take(text("hello"))
        eventually("it is there") { screen.showing == NodeShow.What.Text }
        page.says(CLOCK)
        delay(400)
        assertTrue(screen.isUp)
        screen.putAway()
        assertFalse(screen.isUp)
        eventually("it is gone") { !screen.isNeeded }
    }

    @Test
    fun putAwayThePageIsToldAndLetGo() = test {
        make()
        screen.take(widget("ask", id = 9))
        eventually("it is up") { screen.isUp }
        screen.putAway()
        assertFalse("at once", screen.isUp)
        assertTrue("the page says how that ended", screen.isNeeded)
        eventually("it is let go") { !page.isThere }
        assertEquals(listOf("close", "drop"), page.log.filter { it != "pure" })
        assertEquals("clock", shown.last())
        screen.take(text("again"))
        eventually("the next one comes") { screen.isUp }
        assertEquals(2, page.loads)
    }

    @Test
    fun whileItGoesTheNextOneBringsItBack() = test {
        make()
        screen.take(text("one"))
        eventually("it is up") { screen.isUp }
        screen.putAway()
        screen.take(text("two"))
        eventually("it is up again") { screen.isUp }
        delay(500)
        assertTrue(screen.isUp && page.isThere)
        assertEquals(listOf("one: up", "two: up"), answers)
    }

    // Switch, takers, hub

    @Test
    fun theSwitchIsTheOnlyConsent() = test {
        make(isOn = false)
        assertFalse(screen.isOffered)
        screen.open()
        assertFalse(screen.isUp)
        screen.take(text("no"))
        assertEquals(listOf("no: busy"), answers)
        assertEquals(0, page.loads)
        live.setSwitch(true, of = LiveInstrument.Screen)
        assertTrue(screen.isOffered)
        screen.take(text("yes"))
        eventually("it is up") { screen.isUp }
        live.setSwitch(false, of = LiveInstrument.Screen)
        assertFalse(screen.isUp)
        eventually("nothing stays") { !screen.isNeeded && !page.isThere }
        assertTrue("a question ends as declined", "close" in page.log)
    }

    @Test
    fun anEntryThatIsWrittenIsNotCovered() = test {
        make()
        for (taker in listOf(LiveModel.Taker.Entry, LiveModel.Taker.Call, LiveModel.Taker.Story, LiveModel.Taker.Scanner)) {
            live.hold(taker)
            assertEquals("$taker", NodeAccess.Taken, live.access(of = LiveInstrument.Screen))
            assertEquals(taker == LiveModel.Taker.Story || taker == LiveModel.Taker.Scanner, live.isFilming)
            live.giveBack(taker)
            assertEquals(NodeAccess.Open, live.access(of = LiveInstrument.Screen))
        }
        // A node calls over what is there: it waits, silent.
        screen.wants(brightness = 0.1)
        screen.take(text("film"))
        eventually("it is up") { screen.isUp }
        assertEquals(0.1, glass)
        live.hold(LiveModel.Taker.Call)
        assertNull("the call's light is the call's", glass)
        assertEquals("hush", page.log.last())
        assertTrue(screen.isUp)
        live.giveBack(LiveModel.Taker.Call)
        assertEquals("unhush", page.log.last())
        assertEquals(0.1, glass)
    }

    @Test
    fun aHubWithoutThePage() = test {
        make(hasHub = false)
        screen.found(hub = false)
        assertFalse(screen.isOffered)
        screen.take(text("x"))
        assertEquals(listOf("x: unsupported"), answers)
        // It had one, and an older version runs there now.
        screen.found(hub = true)
        reach = { throw HubError(404, "not_found", "") }
        screen.take(text("y"))
        eventually("it is told") { answers.last() == "y: busy" }
        assertFalse(screen.isOffered)
    }

    /** An Android whose web view cannot hold the page safely. */
    @Test
    fun aPhoneThatCannotShowThePage() = test {
        page.lack = "Needs a newer Android System WebView"
        make(ScreenModel.Place.IsTheApp)
        assertFalse(screen.isOffered)
        screen.take(text("x"))
        assertEquals(listOf("x: unsupported"), answers)
        assertEquals(0, page.loads)
    }

    @Test
    fun forgottenNothingStays() = test {
        make()
        screen.take(text("x"))
        eventually("it is up") { screen.isUp }
        screen.forget()
        assertFalse(screen.isUp)
        eventually("it is gone") { !screen.isNeeded }
        assertEquals("erased when nothing writes any more", listOf("drop", "erase"), page.log.takeLast(2))
    }

    // Where the screen is the app

    @Test
    fun asTheAppItIsAlwaysThere() = test {
        make(ScreenModel.Place.IsTheApp)
        assertTrue(screen.isUp)
        eventually("the page is there without being asked for") { screen.isThere }
        // The switches are looked at: what is shown goes on, and does not come back by itself.
        screen.take(text("hello"))
        eventually("it shows") { screen.showing == NodeShow.What.Text }
        screen.lookAway()
        assertFalse(screen.isUp)
        assertTrue(page.isThere)
        screen.wants(brightness = 0.3)
        assertNull("nobody sees it", glass)
        delay(300)
        assertFalse(screen.isUp)
        screen.take(text("news"))
        eventually("something new brings it back") { screen.isUp }
        assertEquals(0.3, glass)
        page.says(CLOCK)
        delay(400)
        assertTrue("the clock is what the app is", screen.isUp && page.isThere)
        screen.putAway()
        assertTrue("there is nothing to put away", screen.isUp)
    }

    @Test
    fun aPageThatDiesComesBack() = test {
        make(ScreenModel.Place.IsTheApp)
        eventually("it is there") { screen.isThere }
        page.dies()
        assertFalse(screen.isThere)
        screen.take(text("kept"))
        eventually("it is there again, with what came meanwhile") { answers == listOf("kept: up") }
        assertEquals(2, page.loads)
        // In the middle of a thing: that one has the rest of its time.
        page.how["stuck"] = null
        screen.take(text("stuck"))
        eventually("it was told") { page.shown.last().text == "stuck" }
        page.how["stuck"] = NodeShowed.Up
        page.dies()
        eventually("it shows after all") { answers.last() == "stuck: up" }
    }

    /** Asked again and again, but later each time. */
    @Test
    fun aHubThatIsAwayIsAskedLaterEachTime() = test {
        reach = { throw HubError(0, "unreachable", "no") }
        make(ScreenModel.Place.IsTheApp)
        eventually("the app says what it waits for") { screen.problem == "The hub does not answer" }
        delay(1000)
        assertTrue("$asksOfHub in a second: at 0, 0.1, 0.3, 0.7, 1.1", asksOfHub in 3..6)
        reach = { "http://hub.test:7424/device#screen=fs_1" }
        val before = asksOfHub
        screen.hurry()
        eventually("asked at once when the hub is there", within = 0.3) { screen.isThere }
        assertEquals(before + 1, asksOfHub)
        assertNull(screen.problem)
        // The address changed: the page there is of no use.
        screen.found(hub = true, at = "http://hub.test:7424")
        assertTrue(screen.isThere)
        screen.found(hub = true, at = "http://192.0.2.7:7424")
        eventually("it is loaded from there") { page.loads == 2 }
    }

    // Brightness, press, voice

    @Test
    fun theBrightnessIsOnlyLent() = test {
        make()
        screen.wants(brightness = 0.2)
        assertNull("nothing lies on the glass", glass)
        screen.take(text("x"))
        eventually("it is up") { screen.isUp }
        assertEquals(0.2, glass)
        screen.wants(brightness = 1.0)
        assertEquals(1.0, glass)
        screen.rest()
        assertNull("the app leaves: as the person had it", glass)
        screen.activate()
        assertNull("the next node has not said anything yet", glass)
        screen.wants(brightness = 0.5)
        screen.putAway()
        assertNull(glass)
    }

    @Test
    fun aPressOnThePageIsTheButton() = test {
        make(ScreenModel.Place.IsTheApp)
        eventually("it is there") { screen.isThere }
        page.says(ScreenEvent.Press(true))
        assertTrue(live.isPressed)
        page.says(ScreenEvent.Press(false))
        assertFalse(live.isPressed)
        page.says(ScreenEvent.Press(true))
        page.dies()
        assertFalse("nobody holds it any more", live.isPressed)
        live.setSwitch(false, of = LiveInstrument.Button)
        eventually("it is there again") { screen.isThere }
        page.says(ScreenEvent.Press(true))
        assertFalse("only while the button is lent", live.isPressed)
    }

    @Test
    fun aVoiceNeedsAFinger() = test {
        make(ScreenModel.Place.IsTheApp)
        eventually("it is there") { screen.isThere }
        page.wasTouched = false
        page.voice("a", ScreenEvent.Voice.Word.Start)
        eventually("nothing is recorded") { page.gaveNothing("a") }
        page.wasTouched = true
        page.voice("b", ScreenEvent.Voice.Word.Start)
        delay(300)
        page.voice("b", ScreenEvent.Voice.Word.Stop)
        eventually("it is handed over") { page.voices["b"] != null }
        assertTrue(page.voices["b"]!!.milliseconds > 200)
        // Thrown away: the page is told nothing.
        page.voice("c", ScreenEvent.Voice.Word.Start)
        delay(50)
        page.voice("c", ScreenEvent.Voice.Word.Drop)
        page.voice("d", ScreenEvent.Voice.Word.Stop)
        eventually("one that never ran has nothing") { page.gaveNothing("d") }
        assertFalse("c" in page.voices)
        assertEquals("one it may not record is not waited for", listOf("b wait", "b runs"), page.states.filterNot { it.startsWith("c") })
        // A call takes the microphone, or ten minutes are over: what was said is kept until the page stops it, and until then the
        // page is told only that it is over.
        page.voice("f", ScreenEvent.Voice.Word.Start)
        delay(150)
        voice.onTaken?.invoke()
        delay(100)
        assertFalse("f" in page.voices)
        assertEquals(listOf("f wait", "f runs", "f over"), page.states.takeLast(3))
        page.voice("f", ScreenEvent.Voice.Word.Stop)
        eventually("it has it all the same") { page.voices["f"] != null }
        // Nobody is looking at it.
        screen.lookAway()
        page.voice("e", ScreenEvent.Voice.Word.Start)
        eventually("nothing is recorded") { page.gaveNothing("e") }
    }

    /** The page counts from the moment it records, not from the press. */
    @Test
    fun itSaysHowARecordingStands() = test {
        make(ScreenModel.Place.IsTheApp, longest = 0.3)
        eventually("it is there") { screen.isThere }
        voice.isAsking = true
        page.voice("a", ScreenEvent.Voice.Word.Start)
        delay(200)
        assertEquals("the person is still asked", listOf("a wait"), page.states)
        voice.isAsking = false
        eventually("they said yes") { page.states == listOf("a wait", "a runs") }
        eventually("its longest time is up") { page.states == listOf("a wait", "a runs", "a over") }
        assertFalse("nothing is handed over before it is asked for", "a" in page.voices)
        page.voice("a", ScreenEvent.Voice.Word.Stop)
        eventually("it was kept") { page.voices["a"] != null }
        // The person says no.
        voice.allows = false
        page.voice("b", ScreenEvent.Voice.Word.Start)
        eventually("there is none") { page.gaveNothing("b") }
        assertEquals("it never ran", "b wait", page.states.last())
        // The question goes while they are asked.
        voice.allows = true
        voice.isAsking = true
        page.voice("c", ScreenEvent.Voice.Word.Start)
        delay(50)
        page.voice("c", ScreenEvent.Voice.Word.Drop)
        voice.isAsking = false
        delay(150)
        assertEquals("nor did this one", "c wait", page.states.last())
    }

    @Test
    fun whatThePageSaysIsReadCarefully() {
        fun read(vararg message: Pair<String, Any>) = ScreenEvent.of(jsonOf(*message))
        assertEquals(ScreenEvent.Showing(NodeShow.What.Widget, "Tea?"), read("t" to "showing", "what" to "widget", "words" to "Tea?"))
        assertEquals(CLOCK, read("t" to "showing", "what" to "clock"))
        assertEquals(ScreenEvent.Press(true), read("t" to "press", "down" to true))
        assertEquals(ScreenEvent.Voice("7", ScreenEvent.Voice.Word.Stop), read("t" to "voice", "id" to 7, "do" to "stop"))
        assertEquals(ScreenEvent.Gone, read("t" to "key"))
        assertNull(read("t" to "showing", "what" to "drawing"))
        assertNull(read("t" to "showing"))
        assertNull(read("t" to "voice", "id" to "x", "do" to "play"))
        assertNull(read("t" to "ready", "v" to 1))
        assertNull(read("t" to "later"))
        assertNull(ScreenEvent.of(JSONValue.of("ready")))
        assertNull(ScreenEvent.of(JSONValue.of(3)))
    }

    @Test
    fun aSoundSessionThatServesAVoice() {
        assertEquals(SoundUse.Kind.RecordsAVoice, SoundUse.kind(setOf(SoundUse.Voice)))
        assertEquals("the stream is not begun anew", SoundUse.Kind.RecordsBesideOthers, SoundUse.kind(setOf(SoundUse.Voice, SoundUse.Stream)))
        assertEquals(SoundUse.Kind.RecordsAVoice, SoundUse.kind(setOf(SoundUse.Voice, SoundUse.Playing)))
        assertEquals(SoundUse.Kind.RecordsAlone, SoundUse.kind(setOf(SoundUse.Voice, SoundUse.Story)))
    }

    private companion object {
        val CLOCK = ScreenEvent.Showing(NodeShow.What.Clock, "")
    }
}
