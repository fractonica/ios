package org.fractonica.instruments

import org.fractonica.link.records.JSONValue
import org.fractonica.node.NodeShow
import org.fractonica.node.NodeShowed

/** The page that draws what the hub puts on the screen, as [ScreenModel] sees it. */
internal interface ScreenPage {
    /** What it says by itself. */
    var onEvent: ((ScreenEvent) -> Unit)?

    /** What this phone would need to show a page at all; `null`: nothing. */
    val lack: String? get() = null

    /** Loads the page in the place of the one before. Answers whether it can be told what to show. */
    suspend fun load(address: String): Boolean

    /** Lets the page go. */
    fun drop()

    /** Answers how it went, or `null`: the page is gone. */
    suspend fun show(show: NodeShow): NodeShowed?

    /** EARTH, or PURE. */
    fun set(earth: Boolean)

    /** The person put it away: an open question ends as declined, and the clock is there again. */
    suspend fun close()

    /** How a recording it asked for stands. */
    fun tell(state: VoiceState, of: String)

    /** A recording it asked for, or none. */
    fun give(voice: VoiceRecording?, id: String)

    /** Its films and sounds wait, or go on. */
    fun hush(on: Boolean)

    /** Whether a person's finger was on it just now. */
    val wasTouched: Boolean

    /** Forgets all a page ever kept here. */
    fun erase()
}

/** What the page says (spec 13, §13.13). */
internal sealed interface ScreenEvent {
    /** What is on the screen now, and the words for it. */
    data class Showing(val what: NodeShow.What, val words: String) : ScreenEvent

    /** Somebody presses where there is nothing to press, or lets go. */
    data class Press(val isDown: Boolean) : ScreenEvent

    data class Voice(val id: String, val what: Word) : ScreenEvent {
        enum class Word(val word: String) { Start("start"), Stop("stop"), Drop("drop") }
    }

    /** The page is gone: its process ended, the hub did not take its key, it wants to be loaded anew. */
    data object Gone : ScreenEvent

    companion object {
        /** Reads a message of the page's. `null`: one this version does not know, or `ready`. */
        fun of(message: JSONValue): ScreenEvent? = when (message["t"]?.string) {
            "showing" -> message["what"]?.string?.let(NodeShow.What::of)?.let { Showing(it, message["words"]?.string ?: "") }
            "press" -> message["down"]?.bool?.let(::Press)
            "voice" -> {
                val id = message["id"]?.let { it.string ?: it.integer?.toString() }
                val what = Voice.Word.entries.find { it.word == message["do"]?.string }
                if (id != null && what != null) Voice(id, what) else null
            }
            "key" -> Gone
            else -> null
        }
    }
}

/** How a recording stands, in the page's words (spec 13, §13.13): it counts from [Runs] on. */
internal enum class VoiceState(val word: String) {
    /** The microphone is opened, or the system asks the person. */
    Wait("wait"),
    Runs("runs"),

    /** It ended by itself. What there is waits for the page's `stop`. */
    Over("over"),
}

/** A spoken answer: [data] is a whole file, AAC in m4a, mono. */
internal class VoiceRecording(val data: ByteArray, val milliseconds: Int) {
    companion object {
        const val TYPE = "audio/mp4"
    }
}
