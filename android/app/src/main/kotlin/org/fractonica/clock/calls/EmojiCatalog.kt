package org.fractonica.clock.calls

import android.graphics.Paint
import kotlin.random.Random

/**
 * Every emoji a call can bear: `assets/emoji.txt`, the first Fractonica app's table (all of Emoji 16.0 that stand for
 * themselves, skin tones left out). One is drawn as a node rings, each as likely as the next; it is the caller's picture, and
 * then the entry's.
 */
object EmojiCatalog {
    private var read: () -> String = { "" }

    /** Tells where the table is; it is read when the first emoji is drawn. */
    fun load(read: () -> String) {
        this.read = read
    }

    /** `#` begins a heading, unless it is the emoji of the key. */
    val all: List<String> by lazy {
        read().lines().filter { !it.startsWith("#") || it.startsWith("#\uFE0F") }.flatMap { it.split(" ") }.filter(String::isNotEmpty)
    }

    /** Any of them that this phone can draw: an older one lacks the newest. */
    fun random(random: Random = Random.Default, isDrawn: (String) -> Boolean = ::isDrawn): String =
        generateSequence { all.randomOrNull(random) }.take(40).firstOrNull(isDrawn) ?: "🌒"

    /** Whether the system has it as one picture. What it lacks would come out as several, or as an empty box. */
    fun isDrawn(emoji: String): Boolean = Paint().hasGlyph(emoji)
}
