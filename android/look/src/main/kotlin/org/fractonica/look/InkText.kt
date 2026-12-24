package org.fractonica.look

import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

/** How a run of text is set: face, size, colour, tracking. Made by the theme helpers below, never by hand, so no view names a font. */
data class InkTextStyle(
    val face: Face,
    val weight: Int,
    /** In design points. */
    val size: Float,
    val color: Color,
    /** Colour of unit letters and `#` inside a reading; `null` = same as [color]. */
    val letterColor: Color? = null,
    /** Extra advance per character, in points. */
    val tracking: Float = 0f,
    /** Engraved words are capitals; Greek letters inside them stay lowercase because they are symbols (DESIGN.md §3). */
    val uppercase: Boolean = false,
    /** The face for Greek letters when [face] has none, and its size. */
    val greek: Face? = null,
    val greekSize: Float = size,
)

/** Engraved words: capitals in the engraved face, tracked (0.24 em unless told otherwise). Never under [Theme.engravedFloor]. */
fun Theme.engraved(size: Float, color: Color, tracking: Float? = null): InkTextStyle {
    val set = max(size, engravedFloor)
    return InkTextStyle(
        type.engraved, type.engravedWeight, set, color, tracking = set * (tracking ?: type.engravedTracking), uppercase = true,
        greek = if (type.engravedHasGreek) null else type.reading, greekSize = set * 1.15f)
}

/** A reading or a value: numerals in `digits`, unit letters and `#` in `letters` (bone and ash by default). */
fun Theme.value(size: Float, weight: Int? = null, digits: Color? = null, letters: Color? = null): InkTextStyle =
    InkTextStyle(type.reading, weight ?: type.valueWeight, size, digits ?: palette.bone, letterColor = letters ?: palette.ash)

/** A level letter or a plain word in the reading face, one colour. */
fun Theme.letter(size: Float, color: Color, weight: Int? = null): InkTextStyle =
    InkTextStyle(type.reading, weight ?: type.valueWeight, size, color)

/** An Earth translation: always the Earth colour, regular weight. `tracking` is in em. */
fun Theme.earthText(size: Float, tracking: Float = 0f): InkTextStyle =
    InkTextStyle(type.earth, type.earthWeight, size, palette.earth, tracking = size * tracking)

/** Where the given x falls on a line of text. */
enum class TextAnchor { Start, Middle, End }

/** One piece of a line set in several styles (the reading: big terms, then small ones), with the gap before it. */
data class TextPiece(val text: String, val style: InkTextStyle, val gapBefore: Float = 0f)

/** A run of one face and one colour: what a string becomes in its style. */
internal data class TextRun(val text: String, val isLetter: Boolean)

/** Greek letters and `#`: the symbols of the notation, set in ash inside a reading while the numerals are bone. */
fun isUnitLetter(character: Char): Boolean = character == '#' || character in 'Ͱ'..'Ͽ'

/** The string cut into runs, capitals where engraved (ASCII only, so that Greek symbols stay lowercase). */
internal fun runs(text: String, style: InkTextStyle): List<TextRun> {
    val result = mutableListOf<TextRun>()
    val run = StringBuilder()
    var isLetter = false
    for (character in text) {
        val letter = isUnitLetter(character)
        if (letter != isLetter && run.isNotEmpty()) {
            result += TextRun(run.toString(), isLetter)
            run.clear()
        }
        isLetter = letter
        run.append(if (style.uppercase && character.code < 128) character.uppercaseChar() else character)
    }
    if (run.isNotEmpty()) result += TextRun(run.toString(), isLetter)
    return result
}

/** One brush for the texts of a thread: measuring and drawing set it the same way. */
private val brushes = ThreadLocal.withInitial {
    Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply { hinting = Paint.HINTING_OFF }
}

private fun brush(style: InkTextStyle, isLetter: Boolean): Paint {
    val face = if (isLetter) style.greek ?: style.face else style.face
    val size = if (isLetter && style.greek != null) style.greekSize else style.size
    val weight = if (isLetter && style.greek != null) Weight.REGULAR else style.weight
    return brushes.get()!!.apply {
        val typeface: Typeface = face.typeface(weight)
        if (this.typeface !== typeface) this.typeface = typeface
        textSize = size
        letterSpacing = if (style.tracking == 0f) 0f else style.tracking / size
        // Tabular figures: a reading must not shift as its digits change.
        fontFeatureSettings = if (face == Face.System) "tnum" else null
        color = (if (isLetter) style.letterColor ?: style.color else style.color).toArgb()
    }
}

/**
 * From Android 15 on the system leaves the tracking out at both edges of what it measures and draws; before, half of it stood on
 * each side of every letter. The design's lines (and the iPhone's) begin at the first letter and have it after every letter.
 */
private val leavesEdgesOut = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

private fun Paint.advance(text: String, style: InkTextStyle): Float = measureText(text) + if (leavesEdgesOut) style.tracking else 0f

/** The width a string takes in a style, tracking after its last character included. */
fun textWidth(text: String, style: InkTextStyle): Float =
    runs(text, style).fold(0f) { width, run -> width + brush(style, run.isLetter).advance(run.text, style) }

/**
 * Draws one line of text with its **baseline** at `at.y`, like an SVG `<text>`: the design's coordinates are baselines.
 *
 * @param rotation radians, about `at`.
 * @param knockout clears a pad of the void colour this much larger than the text behind it (letters standing on a ring).
 */
fun Ink.text(
    text: String, at: Offset, style: InkTextStyle, anchor: TextAnchor = TextAnchor.Start, rotation: Float? = null, knockout: Float? = null,
    opacity: Float = 1f,
) = line(listOf(TextPiece(text, style)), at, anchor, rotation, knockout, opacity)

/** Draws several pieces on one baseline, anchored as a whole. */
fun Ink.line(
    pieces: List<TextPiece>, at: Offset, anchor: TextAnchor = TextAnchor.Start, rotation: Float? = null, knockout: Float? = null,
    opacity: Float = 1f,
) {
    if (opacity <= 0f || pieces.isEmpty()) return
    val saved = canvas.save()
    if (rotation != null && rotation != 0f) canvas.rotate(Math.toDegrees(rotation.toDouble()).toFloat(), at.x, at.y)
    val width = pieces.fold(0f) { sum, piece -> sum + piece.gapBefore + textWidth(piece.text, piece.style) }
    // Tracking adds its space after the last character too. Like the design's SVG, a centred line is centred on the inked letters.
    val trailing = pieces.last().style.tracking
    var x = when (anchor) {
        TextAnchor.Start -> at.x
        TextAnchor.Middle -> at.x - width / 2 + trailing / 2
        TextAnchor.End -> at.x - width
    }
    if (knockout != null) {
        var ascent = 0f
        var height = 0f
        for (piece in pieces) {
            val metrics = brush(piece.style, isLetter = false).fontMetrics
            ascent = max(ascent, -metrics.ascent)
            height = max(height, metrics.descent - metrics.ascent)
        }
        // The pad hugs the letters' x-height band, not the whole line box.
        val top = at.y - ascent * 0.72f - knockout / 2
        val pad = RectF(x - knockout / 2, top, x + width - trailing + knockout / 2, top + min(height, ascent * 0.86f) + knockout)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.void.copy(alpha = opacity).toArgb() }
        canvas.drawRoundRect(pad, pad.height() / 2, pad.height() / 2, pen)
    }
    for (piece in pieces) {
        x += piece.gapBefore
        for (run in runs(piece.text, piece.style)) {
            val pen = brush(piece.style, run.isLetter)
            if (opacity < 1f) pen.alpha = (pen.alpha * opacity).toInt()
            canvas.drawText(run.text, if (leavesEdgesOut) x else x - piece.style.tracking / 2, at.y, pen)
            x += pen.advance(run.text, piece.style)
        }
    }
    canvas.restoreToCount(saved)
}

/** The width a line would take, for laying out by hand. */
@Suppress("UnusedReceiverParameter")
fun Ink.width(of: String, style: InkTextStyle): Float = textWidth(of, style)

/**
 * The first of `wordings` (longest first) that is no wider than `width` in `style`; the last, shortest one when none is.
 * How a value with several wordings fits its column.
 */
@Suppress("UnusedReceiverParameter")
fun Ink.fitting(wordings: List<String>, style: InkTextStyle, width: Float): String =
    wordings.firstOrNull { textWidth(it, style) <= width } ?: wordings.lastOrNull() ?: ""

/** The string in its style for Compose's own texts (a list, a form): `scale` is sp per design point. */
fun annotated(text: String, style: InkTextStyle, scale: Float = 1f): AnnotatedString = buildAnnotatedString {
    for (run in runs(text, style)) {
        val greek = if (run.isLetter) style.greek else null
        pushStyle(
            SpanStyle(
                color = if (run.isLetter) style.letterColor ?: style.color else style.color,
                fontSize = ((if (greek != null) style.greekSize else style.size) * scale).sp,
                fontFamily = (greek ?: style.face).family(if (greek != null) Weight.REGULAR else style.weight),
                fontFeatureSettings = if ((greek ?: style.face) == Face.System) "tnum" else null,
                letterSpacing = (style.tracking * scale).sp,
            ))
        append(run.text)
        pop()
    }
}
