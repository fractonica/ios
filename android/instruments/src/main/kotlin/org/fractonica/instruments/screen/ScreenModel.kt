package org.fractonica.instruments

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.URI
import kotlin.math.min
import kotlin.math.pow
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.fractonica.link.Tick
import org.fractonica.link.client.HubError
import org.fractonica.node.FleetNode
import org.fractonica.node.NodeAccess
import org.fractonica.node.NodeShow
import org.fractonica.node.NodeShowed

/**
 * The phone's screen, lent to its hub (SCREEN-1, docs/design/screen-s1.md).
 *
 * The app draws nothing of it. The hub's own page does, in a web view, and this stands between the page and the node: it
 * keeps what comes before the page is there, answers for each thing how it went, and says when the page is to be seen.
 */
class ScreenModel internal constructor(
    val place: Place,
    private val live: LiveModel,
    private val page: ScreenPage,
    voice: VoiceRecorder?,
    private val light: ScreenLight,
    private val scope: CoroutineScope,
    private val pace: Pace = Pace(),
    /** Where the page is, with its key; `null`: there is no hub to ask. */
    private val address: suspend () -> String?,
) {
    /** What the screen is to the app. */
    enum class Place {
        /** The app is the screen: the page is always there. */
        IsTheApp,

        /** It comes over what the person does, and goes again. */
        ComesOver,
    }

    /** Whether the page is on the glass. */
    var isUp by mutableStateOf(place == Place.IsTheApp)
        private set

    /** Whether the page needs a place to lie in: from the first thing to show on, before it is up, until it has gone. */
    var isNeeded by mutableStateOf(false)
        private set

    /** Whether the page is there. While it is not, [problem] may say why. */
    var isThere by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    /** What the page shows. */
    var showing by mutableStateOf(NodeShow.What.Clock)
        private set

    /** Whether there is a screen to look at: it is switched on, and the hub has the page. */
    var isOffered by mutableStateOf(false)
        private set

    /** EARTH, or PURE. */
    var isEarth = false
        set(value) {
            if (value == field) return
            field = value
            if (isThere) page.set(earth = value)
        }

    /** What a web view is put in ([ScreenView]); `null` in a test that has none. */
    internal val hubPage: HubPage? get() = page as? HubPage

    /** Times, in seconds. A test has shorter ones. */
    internal data class Pace(
        /** How long a thing may take to be up. */
        val answer: Double = 10.0,
        /** How long the lone clock stays before it goes. */
        val leave: Double = 0.8,
        /** How long the page may take to put things away. */
        val close: Double = 5.0,
        /** How long the page stays in its place when it was put away, for its last picture to fade. */
        val fade: Double = 0.4,
        /** The first wait after a page that did not come. It doubles, up to [most]. */
        val again: Double = 1.0,
        val most: Double = 30.0,
        /** How long a spoken answer may be: ten minutes. */
        val voice: Double = 600.0,
    )

    internal val voice = VoiceAnswer(voice ?: NoVoice(), scope, longest = pace.voice)

    /** A test's own page, loaded in the place of the hub's. The hub is asked for its key all the same. */
    internal var standIn: String? = null

    /** How a thing went, and what is there now: for the node. */
    internal var onAnswer: ((NodeShow, NodeShowed) -> Unit)? = null
    internal var onShowing: ((NodeShow.What, String) -> Unit)? = null

    /** One thing the hub asked for, until it was answered. */
    private class Asked(val show: NodeShow) {
        var limit: Job? = null

        /** Nothing but the clock is left when it was done. */
        val isNothing get() = show.what == NodeShow.What.Clock || show.what == NodeShow.What.Widget && show.id == 0
    }

    private val asked = mutableListOf<Asked>()

    // What waits for the page: the last thing to show, and the last widget, which lies over it.
    private var keptThing: Asked? = null
    private var keptWidget: Asked? = null

    /** The clock's face that was asked for while nobody saw it. */
    private var face: NodeShow? = null
    private var brightness: Double? = null

    /** The hub has the page, and the app among its devices. */
    private var hasHub = false
    private var isFront = false

    /** The person opened it. Then the clock stays, too. */
    private var wasOpened = false

    /** Something came that was not seen yet. */
    private var isDue = false

    /** The hub is gone, and what its page kept here goes with it. */
    private var mustErase = false

    /** The page holds the button down. */
    private var isPressing = false
    private var loading: Job? = null

    /** Whether the loading only waits for its next try. */
    private var isWaiting = false
    private var tries = 0
    private var cameAt: Tick? = null
    private var loaded: String? = null
    private var leaving: Job? = null

    init {
        page.onEvent = ::took
        this.voice.onEnd = { page.tell(VoiceState.Over, it) }
        live.onScreen = { follow() }
    }

    /** The node it is lent through. Before it starts for the first time. */
    internal fun lend(through: FleetNode) {
        val number = live.table.place(LiveInstrument.Screen) ?: return
        onAnswer = { show, how -> through.showed(show, how, of = number) }
        onShowing = { what, words -> through.set(showing = what, words = words, of = number) }
        through.onShow = { _, show -> take(show) }
        through.onBrightness = { _, brightness -> wants(brightness) }
    }

    private val access get() = live.access(LiveInstrument.Screen)

    /** Whether there is a page to be had, and a web view that can hold it. */
    private val hasPage get() = hasHub && page.lack == null

    // The person

    /** Shows the page, whatever is on it, until it is put away. */
    fun open() {
        if (!isOffered) return
        wasOpened = true
        rise()
        follow()
    }

    /**
     * ×: an open question ends as declined, and the hub is told that the clock is there again. Where the screen is the app
     * there is no ×.
     */
    fun putAway() {
        if (place != Place.ComesOver || !isUp) return
        wasOpened = false
        voice.drop()
        answerAll()
        fall()
    }

    /** Where the screen is the app: the switches are looked at. What is shown goes on. */
    fun lookAway() {
        if (place != Place.IsTheApp) return
        isUp = false
        isDue = false
        shine()
    }

    // Front, background, hub

    internal fun activate() {
        isFront = true
        if (isWaiting) hurry() else follow()
    }

    /**
     * The app left the screen. Without its node it is told nothing more, and the brightness begins anew with the next one.
     */
    internal fun rest() {
        isFront = false
        brightness = null
        voice.drop()
        answerAll()
        follow()
    }

    private fun answerAll() {
        asked.toList().forEach { answer(it, NodeShowed.Busy) }
        keptThing = null
        keptWidget = null
    }

    /**
     * The hub took the app among its devices, and has the page or (`false`) is too old for it. [at]: where it is now; the
     * page that is there may be from another place.
     */
    internal fun found(hub: Boolean, at: String? = null) {
        hasHub = hub
        val loaded = loaded
        if (isThere && at != null && loaded != null && !isSamePlace(at, loaded)) {
            isThere = false
            letGo()
            tries = 0
        }
        if (isWaiting) hurry() else follow()
    }

    /** There is no hub any more: nothing of it stays. */
    internal fun forget() {
        hasHub = false
        face = null
        brightness = null
        mustErase = true
        follow()
        if (!isNeeded) erase()
        // The next hub's page is seen from the start.
        if (place == Place.IsTheApp) isUp = true
    }

    private fun erase() {
        if (!mustErase) return
        mustErase = false
        page.erase()
    }

    /** The next try, now, if the loading only waits for it: the network changed, or the hub is there again. */
    internal fun hurry() {
        if (!isWaiting) return
        loading?.cancel()
        loading = null
        isWaiting = false
        tries = 0
        follow()
    }

    // What the hub asks

    /** Something to show. */
    internal fun take(show: NodeShow) {
        val one = Asked(show)
        asked += one
        // It crossed the switch, or the camera, on its way.
        if (access != NodeAccess.Open) return answer(one, NodeShowed.Busy)
        if (!hasPage) return answer(one, NodeShowed.Unsupported)
        if (one.isNothing && !isThere && loading == null && place != Place.IsTheApp) {
            // Nothing is up, and that is what is asked for.
            if (show.what == NodeShow.What.Clock) face = show
            return answer(one, NodeShowed.Up)
        }
        one.limit = scope.launch {
            delay(pace.answer.seconds)
            answer(one, NodeShowed.Failed)
        }
        leaving?.cancel()
        leaving = null
        if (isThere) return hand(one)
        if (show.what == NodeShow.What.Widget) {
            keptWidget?.let { answer(it, NodeShowed.Busy) }
            keptWidget = one
        } else {
            keptThing?.let { answer(it, NodeShowed.Busy) }
            keptThing = one
        }
        follow()
    }

    /** So bright from now on, up to 1. */
    internal fun wants(brightness: Double) {
        this.brightness = brightness
        shine()
    }

    private fun hand(one: Asked) {
        scope.launch {
            val how = page.show(one.show)
            if (how != null) return@launch answer(one, how)
            // The page went in the middle of it. It has the rest of its time.
            if (one !in asked) return@launch
            if (one.show.what == NodeShow.What.Widget) keptWidget = keptWidget ?: one else keptThing = keptThing ?: one
        }
    }

    private fun answer(one: Asked, how: NodeShowed) {
        if (!asked.remove(one)) return
        one.limit?.cancel()
        if (keptThing === one) keptThing = null
        if (keptWidget === one) keptWidget = null
        if (how == NodeShowed.Up && !one.isNothing) isDue = true
        onAnswer?.invoke(one.show, how)
        settle()
    }

    // What the page says

    private fun took(event: ScreenEvent) {
        when (event) {
            is ScreenEvent.Showing -> {
                say(event.what, event.words)
                isDue = event.what != NodeShow.What.Clock
                settle()
            }
            is ScreenEvent.Press -> {
                if (event.isDown && !(isUp && access == NodeAccess.Open)) return
                isPressing = event.isDown
                live.press(event.isDown)
            }
            is ScreenEvent.Voice -> hears(event.id, event.what)
            ScreenEvent.Gone -> {
                isThere = false
                letGo()
                // One that goes as soon as it came is not asked for at once again.
                if (cameAt?.let { it.age > pace.most } != false) tries = 0
                follow()
            }
        }
    }

    private fun say(what: NodeShow.What, words: String) {
        showing = what
        onShowing?.invoke(what, words)
    }

    private fun hears(id: String, what: ScreenEvent.Voice.Word) {
        when (what) {
            ScreenEvent.Voice.Word.Start -> {
                // The hub sent the page, so its word alone is not enough: a finger was there.
                if (!isUp || !isFront || access != NodeAccess.Open || !page.wasTouched) return page.give(null, id)
                page.tell(VoiceState.Wait, id)
                scope.launch { if (voice.begin(id)) page.tell(VoiceState.Runs, id) else page.give(null, id) }
            }
            ScreenEvent.Voice.Word.Stop -> scope.launch { page.give(voice.stop(id), id) }
            ScreenEvent.Voice.Word.Drop -> voice.drop(id)
        }
    }

    /** The page holds nothing any more. */
    private fun letGo() {
        voice.drop()
        if (!isPressing) return
        isPressing = false
        live.press(false)
    }

    // Whether it is seen

    /** It comes when something is there and nothing is still on its way, and goes some time after the last of it. */
    private fun settle() {
        shine()
        if (asked.isNotEmpty()) return
        if (showing != NodeShow.What.Clock) {
            // What came back under the question that was answered: it stays.
            if (isUp) {
                leaving?.cancel()
                leaving = null
            }
            if (isThere && isDue && access != NodeAccess.Off) rise()
        } else if (place == Place.IsTheApp) {
            return
        } else if (isUp && !wasOpened) {
            if (leaving != null) return
            leaving = scope.launch {
                delay(pace.leave.seconds)
                fall()
            }
        } else if (!isUp && isNeeded && leaving == null) {
            // What was asked for could not be shown: nobody saw anything of it.
            end()
        }
    }

    private fun rise() {
        leaving?.cancel()
        leaving = null
        isNeeded = true
        isUp = true
        isDue = false
        shine()
    }

    /** Puts it away: from the glass at once, and then the page. */
    private fun fall() {
        leaving?.cancel()
        isUp = false
        isDue = false
        letGo()
        shine()
        // It says how that ended to the hub itself. Said here, and not from the task below: what comes in this moment is
        // shown after it.
        val closing = scope.launch { page.close() }
        leaving = scope.launch {
            val began = Tick.now
            // A page that hangs is not waited for.
            withTimeoutOrNull(pace.close.seconds) { closing.join() }
            delay((pace.fade - began.age).seconds)
            end()
        }
    }

    /** The page goes, and its place with it. */
    private fun end() {
        leaving?.cancel()
        leaving = null
        loading?.cancel()
        loading = null
        isWaiting = false
        isThere = false
        isNeeded = false
        problem = null
        tries = 0
        loaded = null
        isDue = false
        page.drop()
        say(NodeShow.What.Clock, "")
        erase()
    }

    // What follows from it

    /** Brings the page to where everything says it should be. */
    private fun follow() {
        val access = access
        isOffered = access != NodeAccess.Off && hasPage
        if (!isOffered) {
            // Switched off, or no hub: whoever asked is told, and nothing stays.
            asked.toList().forEach { answer(it, NodeShowed.Busy) }
            wasOpened = false
            if (isThere || loading != null || isNeeded) {
                if (place == Place.ComesOver && isUp && isThere) return fall()
                letGo()
                end()
            }
            if (place == Place.ComesOver) isUp = false
            return shine()
        }
        if (place == Place.IsTheApp || asked.isNotEmpty() || wasOpened) isNeeded = true
        if (access == NodeAccess.Taken) letGo()
        page.hush(access == NodeAccess.Taken)
        shine()
        load()
    }

    private fun shine() {
        val isSeen = isUp && isFront && isNeeded
        Awake.shared.set(Awake.Reason.Screen, isSeen)
        light.set(brightness.takeIf { isSeen && access == NodeAccess.Open })
    }

    /** Loads the page if it is needed and not there, and tries until it is. */
    private fun load() {
        if (!isNeeded || !isFront || isThere || loading != null) return
        loading = scope.launch {
            while (true) {
                if (tries > 0) {
                    isWaiting = true
                    delay(min(pace.most, pace.again * 2.0.pow(min(tries, 10) - 1)).seconds)
                    isWaiting = false
                    // Asked again when the app is back.
                    if (!isFront) break
                }
                tries++
                if (loadOnce()) break
            }
            loading = null
        }
    }

    /** Answers whether the page is there, or none is to be had. */
    private suspend fun loadOnce(): Boolean {
        try {
            val address = address() ?: return true
            loaded = address
            if (!page.load(standIn ?: address)) {
                problem = "The hub's page did not come"
                return false
            }
        } catch (error: HubError) {
            if (error.status == 404) {
                // It said that it has the page, and has it no more: another version runs there now.
                hasHub = false
                loading = null
                follow()
                return true
            }
            problem = if (error.isUnreachable) "The hub does not answer" else error.message
            return false
        }
        came()
        return true
    }

    private fun came() {
        cameAt = Tick.now
        problem = null
        isThere = true
        page.set(earth = isEarth)
        page.hush(access == NodeAccess.Taken)
        val thing = keptThing
        val widget = keptWidget
        keptThing = null
        keptWidget = null
        // The face that was asked for, unless something else was since.
        val face = face
        if (face != null && thing == null) scope.launch { page.show(face) }
        this.face = null
        thing?.let(::hand)
        widget?.let(::hand)
    }

    /** Where nothing records. */
    private class NoVoice : VoiceRecorder {
        override var onTaken: (() -> Unit)? = null
        override suspend fun mayRecord() = false
        override suspend fun begin() = false
        override suspend fun end(): VoiceRecording? = null
    }

    internal companion object {
        /** Makes the page. A test without Android has one of its own. */
        var pages: (keeps: Boolean, scope: CoroutineScope) -> ScreenPage = ::HubPage

        /**
         * The screen of what [by] lends, if it lends one: with the page, the microphone and the glass of this phone, or
         * with nothing behind it where [by] has nothing either.
         */
        fun lent(by: LiveModel, place: Place, scope: CoroutineScope, address: suspend () -> String?): ScreenModel? {
            if (by.table.place(LiveInstrument.Screen) == null) return null
            val isReal = by.source == LiveSource.Device
            val page = pages(isReal, scope)
            val light = if (isReal && page is HubPage) ScreenLight(page::shine) else ScreenLight.none
            return ScreenModel(place, by, page, voice = if (isReal) PhoneVoice() else MadeVoice(), light = light, scope = scope, address = address)
        }

        private fun isSamePlace(one: String, other: String): Boolean {
            val (a, b) = URI(one) to URI(other)
            return a.host == b.host && a.port == b.port
        }
    }
}
