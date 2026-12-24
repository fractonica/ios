package org.fractonica.clock.calls

import org.fractonica.clock.alarms.HelionNode
import org.fractonica.clock.alarms.NodeAlarms
import org.fractonica.clock.alarms.NodeKind
import org.fractonica.clock.journal.PhotoEncoder
import org.fractonica.clock.stories.StorySide
import org.fractonica.clock.stories.StoryStage
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import org.fractonica.link.records.JSONValue
import org.fractonica.link.records.jsonOf
import java.io.File
import java.io.IOException

/** A call that is over and whose entry is not written yet. */
class UnwrittenCall(val entry: CallEntry, val film: StoryStage.Film?, val photos: List<CallPhoto>)

/**
 * Where such calls lie on disk. The system may end an app that was left right after the call was hung up: what was filmed is
 * then found here at the next launch, and its entry is written after all. A folder for each call; gone once it is written.
 *
 * @param folder `null`: nothing is kept (a pinned launch, a made-up journal).
 */
class CallShelf(private val folder: File?) {
    /** A test call's entry is worth nothing the day after. */
    private fun place(node: HelionNode): File? = folder?.takeUnless { node.isTest }?.resolve("${node.kind.rawValue}-${node.instant.microseconds}")

    /** Puts a call here, its film moved and not copied. Answers where the film is now. */
    fun put(call: UnwrittenCall): StoryStage.Film? {
        val place = place(call.entry.node) ?: return call.film
        var film = call.film
        try {
            place.mkdirs()
            call.film?.let { taken ->
                val url = place.resolve(FILM)
                if (taken.url.absoluteFile != url.absoluteFile) {
                    // The films are written in the cache, which may be on another disk than the journal.
                    if (!taken.url.renameTo(url)) {
                        taken.url.copyTo(url, overwrite = true)
                        taken.url.delete()
                    }
                    film = StoryStage.Film(url, taken.start)
                }
            }
            val photos = call.photos.mapIndexed { index, taken ->
                val name = "photo-$index"
                place.resolve(name).writeBytes(taken.photo.data)
                jsonOf(
                    "file" to name, "side" to if (taken.side == StorySide.Front) "front" else "back", "type" to taken.photo.type,
                    "width" to taken.photo.width, "height" to taken.photo.height,
                )
            }
            val node = call.entry.node
            val filmed = film?.let { listOf("filmed" to it.start.microseconds) }.orEmpty()
            val card = jsonOf(
                "node" to node.instant.microseconds, "kind" to node.kind.rawValue, "outcome" to call.entry.outcome.rawValue,
                "emoji" to call.entry.emoji, "photos" to photos, *filmed.toTypedArray(),
            )
            // Whole or not at all: a call with half a card is not one.
            val written = place.resolve("$CARD.new")
            written.writeBytes(card.data)
            written.renameTo(place.resolve(CARD))
        } catch (_: IOException) {
            // It is written all the same, if the app lives to.
        }
        return film
    }

    /** The calls that wait here, oldest first. One whose node the clock no longer finds, or that has no card, is not one. */
    fun waiting(clock: Catalogue): List<UnwrittenCall> =
        folder?.listFiles().orEmpty().mapNotNull { call(it, clock) }.sortedBy { it.entry.node.instant }

    private fun call(place: File, clock: Catalogue): UnwrittenCall? = attempt {
        val card = JSONValue.parse(place.resolve(CARD).takeIf { it.isFile }?.readBytes() ?: return null)
        val kind = NodeKind.of(card["kind"]?.string) ?: return null
        val outcome = CallOutcome.of(card["outcome"]?.string) ?: return null
        val node = NodeAlarms.node(clock, kind, Instant(card["node"]?.integer ?: return null)) ?: return null
        val url = place.resolve(FILM)
        val film = card["filmed"]?.integer?.takeIf { url.isFile }?.let { StoryStage.Film(url, Instant(it)) }
        val photos = card["photos"]?.array.orEmpty().mapNotNull { photo ->
            val data = attempt { place.resolve(photo["file"]?.string.orEmpty()).readBytes() } ?: return@mapNotNull null
            fun number(key: String) = photo[key]?.integer?.toInt() ?: 0
            CallPhoto(
                if (photo["side"]?.string == "front") StorySide.Front else StorySide.Back,
                PhotoEncoder.Photo(data, photo["type"]?.string.orEmpty(), number("width"), number("height")),
            )
        }
        UnwrittenCall(CallEntry(node, outcome, card["emoji"]?.string.orEmpty()), film, photos)
    }

    /** Its entry is written, or was let go. */
    fun clear(node: HelionNode) {
        place(node)?.deleteRecursively()
    }

    private companion object {
        const val CARD = "call.json"
        const val FILM = "film.mp4"
    }
}
