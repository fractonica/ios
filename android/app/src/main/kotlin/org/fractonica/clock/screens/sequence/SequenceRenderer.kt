package org.fractonica.clock.screens.sequence

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.PI_F
import org.fractonica.clock.model.EarthText
import org.fractonica.clock.model.Screen
import org.fractonica.clock.model.readings.SequenceReading
import org.fractonica.clock.screens.ladder.LadderRenderer
import org.fractonica.clock.screens.ladder.LadderRenderer.row
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.TextAnchor
import org.fractonica.look.TextPiece
import org.fractonica.look.earthText
import org.fractonica.look.engraved
import org.fractonica.look.letter
import org.fractonica.look.line
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.look.width
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.fractonica.kit.Unit as ClockUnit

/**
 * Draws the SEQUENCE: the title, the LADDER's rim with a rail broken at every ζ, the entries in the window (term, name, place in
 * the ζ; the one at the middle enlarged) and all of them at once: the spine on the phone, the dial on the desktop. The entry that
 * closes the circle (`Jesus · God`) is drawn in the one red, `hAlpha`, on the rim, the rail, the spine and in its words.
 *
 * `earth` is 0 in pure mode and 1 in Earth mode; in between the Earth times (when each Helion starts in the Nuclide listed) fade
 * in beside the entries. They are made only while `earth > 0`, for the rows in view.
 */
object SequenceRenderer {
    fun draw(reading: SequenceReading, geometry: SequenceGeometry, position: Double, earth: Float, zone: ZoneId, ink: Ink) {
        if (reading.entries.isEmpty()) return
        val wheel = geometry.wheel
        drawTitle(reading, geometry, earth, ink)
        LadderRenderer.drawRim(wheel, ink)

        val rows = geometry.rows(position).mapNotNull { row -> reading.entryIndex(row.place)?.let { Shown(row, reading.entries[it], it == reading.running) } }
        drawRail(rows, geometry, ink)
        for ((row, entry, isRunning) in rows) {
            val focus = LadderRenderer.handOver(wheel.focus(row.offset))
            val x = wheel.rimX(row.y)
            ink.row(row.y, 24f, wheel.rowOpacity(row.offset) * (1 - focus)) {
                drawListRow(entry, reading, isRunning, x, row.y, geometry, zone, earth, ink = this)
            }
            ink.row(row.y, LadderRenderer.GLOW_REACH, focus) { drawFocusedRow(entry, reading, isRunning, x, row.y, geometry, zone, earth, ink = this) }
        }
        if (geometry.dial != null) drawDial(reading, geometry.dial, position, ink) else drawSpine(reading, geometry, position, ink)
    }

    /** An entry in the window. */
    private data class Shown(val row: SequenceGeometry.Row, val entry: SequenceReading.Entry, val isRunning: Boolean)

    /** The name as the entry shows it: `Jesse`, or `YHWH` for the one that closes the circle. */
    fun displayName(entry: SequenceReading.Entry): String = entry.closing ?: entry.name

    /**
     * `Adam to YHWH · Luke 3.23–38`: the names' order, as the entries show them, and where they are written (Luke lists them from
     * Jesus back to Adam and God). The verse is set with a point, not a colon, so pure mode shows nothing like a clock.
     */
    fun subtitle(reading: SequenceReading): String {
        val first = reading.entries.firstOrNull() ?: return ""
        return "${displayName(first)} to ${displayName(reading.entries.last())} · Luke 3.23–38"
    }

    // Furniture

    private fun drawTitle(reading: SequenceReading, g: SequenceGeometry, earth: Float, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val wheel = g.wheel
        ink.text("Helion names", Offset(wheel.titleX + ClockMark.TITLE_SHIFT, wheel.titleY), theme.engraved(8.5f, palette.ash))
        ink.text(subtitle(reading), Offset(wheel.titleX, wheel.titleY + 14), theme.engraved(6.5f, palette.etch3))
        // The Earth column: when each Helion starts, one Earth sign in its heading.
        if (earth <= 0) return
        val style = theme.engraved(6.3f, palette.etch3)
        val y = wheel.headingY + if (g.layout == LayoutClass.Desktop) 11 else 0
        ink.text("starts", Offset(g.columnX, y), style, TextAnchor.End, opacity = earth)
        Marks.earthSign(Offset(g.columnX - ink.width("starts", style) - 7, y - 2.4f), earth, ink)
    }

    /** What a rail holds together: the entries of one ζ; the closing one stands alone. */
    private val SequenceReading.Entry.rail: Int get() = if (isClosing) -1 else group

    /**
     * The rail just outside the rim: one arc per run of entries of the same ζ, so the groups of eleven stand apart; the closing
     * entry has its own arc, in red.
     */
    private fun drawRail(rows: List<Shown>, g: SequenceGeometry, ink: Ink) {
        val wheel = g.wheel
        var start = 0
        while (start < rows.size) {
            var end = start
            while (end + 1 < rows.size && rows[end + 1].entry.rail == rows[start].entry.rail) end += 1
            val first = rows[start].row
            val last = rows[end].row
            val closing = rows[start].entry.isClosing
            val leaving = min(1f, 2.5f * max(wheel.rowOpacity(first.offset), wheel.rowOpacity(last.offset)))
            ink.stroke(
                LadderRenderer.rimArc(
                    wheel, wheel.wheelRadius + 9, first.y - wheel.halfHeight(first.offset) + 3, last.y + wheel.halfHeight(last.offset) - 3),
                if (closing) ink.palette.hAlpha else ink.palette.etch3, if (closing) 1.2f else 0.9f, (if (closing) 1f else 0.8f) * leaving)
            start = end + 1
        }
    }

    // A list row

    private fun drawListRow(
        entry: SequenceReading.Entry, reading: SequenceReading, isRunning: Boolean, x: Float, y: Float, g: SequenceGeometry, zone: ZoneId,
        earth: Float, ink: Ink,
    ) {
        val palette = ink.palette
        val theme = ink.theme
        val closing = entry.isClosing
        val mark = Offset(x, y)
        ink.circle(mark, 2.6f, fill = palette.void, stroke = if (closing) palette.hAlpha else palette.etch3, width = 0.9f)
        if (isRunning) ink.circle(mark, 2.2f, fill = palette.lumen)

        ink.text(entry.term, Offset(x + g.termOffset, y + 4), theme.value(13f))
        ink.text(displayName(entry), Offset(x + g.nameOffset, y + 4), theme.engraved(10f, if (closing) palette.hAlpha else palette.bone, tracking = 0.2f))
        // What the name means (its place in the ζ is on the enlarged row).
        ink.text(entry.meaning, Offset(x + g.nameOffset, y + 16), theme.engraved(6.3f, if (closing) palette.hAlpha else palette.ash, tracking = 0.2f))

        // The right column: the ζ's heading beside its first entry, and in Earth mode when every Helion starts.
        if (entry.opensGroup) {
            val heading = listOf(
                TextPiece(reading.groupLetter, theme.letter(11f, palette.ash)),
                TextPiece(entry.groupPlace, theme.engraved(6.3f, palette.ash, tracking = 0.2f), gapBefore = 5f))
            ink.line(heading, Offset(g.columnX, y + 16), TextAnchor.End)
        }
        if (earth > 0) {
            val starts = EarthText.dayClock(entry.start, zone, seconds = false)
            ink.text(starts, Offset(g.columnX, y + 4), theme.earthText(9.5f), TextAnchor.End, opacity = earth)
        }
    }

    // The enlarged entry

    /**
     * The enlarged entry's sizes, and its baselines from the row's middle: title, note, name, meaning, number (the beads beside
     * it), Earth.
     */
    private class FocusMetrics(
        val ringX: Float, val ringRadius: Float, val textX: Float, val titleSize: Float, val nameSize: Float, val meaningSize: Float,
        val valueSize: Float, val titleY: Float, val noteY: Float, val nameY: Float, val meaningY: Float, val termY: Float, val earthY: Float,
    )

    private val phoneFocus = FocusMetrics(
        ringX = 16f, ringRadius = 13f, textX = 62f, titleSize = 8f, nameSize = 36f, meaningSize = 7.5f, valueSize = 19f, titleY = -41f,
        noteY = -28f, nameY = 5f, meaningY = 21f, termY = 46f, earthY = 63f)
    private val desktopFocus = FocusMetrics(
        ringX = 18f, ringRadius = 15f, textX = 68f, titleSize = 8.5f, nameSize = 44f, meaningSize = 8.5f, valueSize = 21f, titleY = -46f,
        noteY = -33f, nameY = 8f, meaningY = 27f, termY = 54f, earthY = 72f)

    private fun drawFocusedRow(
        entry: SequenceReading.Entry, reading: SequenceReading, isRunning: Boolean, x: Float, y: Float, g: SequenceGeometry, zone: ZoneId,
        earth: Float, ink: Ink,
    ) {
        val palette = ink.palette
        val theme = ink.theme
        val m = if (g.layout == LayoutClass.Desktop) desktopFocus else phoneFocus
        val closing = entry.isClosing
        val accent = if (closing) palette.hAlpha else palette.lumen
        // The closing entry glows red, as visible light does on the ladder.
        if (closing) LadderRenderer.drawGlow(Offset(x, y), accent, ink)
        val ring = Offset(x + m.ringX, y)
        ink.circle(ring, m.ringRadius, stroke = accent, width = 1.3f)
        if (isRunning) ink.circle(ring, 3f, fill = palette.lumen)

        val left = x + m.textX
        val bright = if (closing) accent else palette.bone
        // What the entry is: a Helion, its place in its ζ, and that ζ's place.
        ink.text("${ClockUnit.Helion.name} · ${entry.place}", Offset(left, y + m.titleY), theme.engraved(m.titleSize, bright, tracking = 0.26f))
        val note = listOfNotNull(
            TextPiece("${reading.groupLetter} ${entry.groupPlace}", theme.engraved(6.5f, palette.ash, tracking = 0.2f)),
            if (isRunning) TextPiece("· ${Screen.Now.word}", theme.engraved(6.5f, palette.lumen, tracking = 0.2f), gapBefore = 4f) else null)
        ink.line(note, Offset(left, y + m.noteY))

        // The name, as large as the room allows.
        val name = displayName(entry)
        val room = g.columnX - left
        val natural = ink.width(name, theme.letter(m.nameSize, bright, theme.type.readingWeight))
        val size = if (natural > room) m.nameSize * room / natural else m.nameSize
        ink.text(name, Offset(left, y + m.nameY), theme.letter(size, bright, theme.type.readingWeight))
        // What it means, under it.
        ink.text(
            entry.meaning, Offset(left + 1, y + m.meaningY), theme.engraved(m.meaningSize, if (closing) accent else palette.ash, tracking = 0.24f))

        // Its number, and the beads of its ζ with it lit.
        val valueStyle = theme.value(m.valueSize, theme.type.readingWeight)
        ink.text(entry.term, Offset(left, y + m.termY), valueStyle)
        val pitch = 9f
        val beads = Offset(left + ink.width(entry.term, valueStyle) + 16 + (entry.siblings - 1) * pitch / 2, y + m.termY - 6)
        Marks.beads(beads, entry.siblings, entry.local, pitch, color = if (closing) palette.hAlpha else null, ink = ink)

        // Earth: when the Helion runs in the Nuclide listed.
        if (earth > 0) {
            val start = EarthText.dayClock(entry.start, zone, seconds = false)
            val end = EarthText.`when`(entry.end, from = entry.start, zone, seconds = false)
            ink.text(Ink.earth("$start – $end"), Offset(left, y + m.earthY), theme.earthText(11f), opacity = earth)
        }
    }

    // The dial

    /**
     * The whole circle on the desktop: a tick per entry, a rail broken at every ζ, the names outside the ring reading outwards on
     * the right and inwards on the left, the first term of each ζ inside it, and a hand that points at the entry at the wheel's
     * middle and turns with it. The closing entry is red and meets the first at the top.
     */
    private fun drawDial(reading: SequenceReading, dial: SequenceGeometry.Dial, position: Double, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val entries = reading.entries
        val count = entries.size
        val r = dial.radius
        val focused = reading.entryIndex(position.roundToInt())

        // The rail: one arc per ζ, the closing entry's own in red.
        val rail = Rect(dial.center, r - 9)
        var start = 0
        while (start < count) {
            var end = start
            while (end + 1 < count && entries[end + 1].rail == entries[start].rail) end += 1
            val closing = entries[start].isClosing
            val from = degrees(dial.angle(start - 0.38, count))
            val arc = Path().apply { arcTo(rail, from, degrees(dial.angle(end + 0.38, count)) - from, forceMoveTo = true) }
            ink.stroke(arc, if (closing) palette.hAlpha else palette.etch3, if (closing) 1.4f else 0.9f)
            start = end + 1
        }

        entries.forEachIndexed { index, entry ->
            val angle = dial.angle(index.toDouble(), count)
            val long = entry.opensGroup || entry.isClosing
            val color = if (entry.isClosing) palette.hAlpha else if (long) palette.ash else palette.etch3
            ink.line(
                dial.point(angle, r - if (long) 4 else 1), dial.point(angle, r + if (long) 5 else 3), color,
                if (entry.isClosing) 1.6f else theme.line.tick)
            // The name, outside the ring, set along its ray and readable from the left (turned half round on the left side).
            val onLeft = cos(angle) < 0
            val turn = if (onLeft) angle + PI_F else angle
            val along = dial.point(angle, r + 13)
            val drop = 2.3f
            val nameColor = when {
                entry.isClosing -> palette.hAlpha
                index == focused -> palette.bone
                index == reading.running -> palette.lumen
                else -> palette.ash
            }
            ink.text(
                displayName(entry), Offset(along.x - sin(turn) * drop, along.y + cos(turn) * drop), theme.engraved(6.4f, nameColor, tracking = 0.14f),
                if (onLeft) TextAnchor.End else TextAnchor.Start, rotation = turn)
            // The first term of each ζ, upright inside the ring.
            if (entry.opensGroup) {
                val inside = dial.point(angle, r - 24)
                ink.text(entry.term, Offset(inside.x, inside.y + 3), theme.value(8f, digits = palette.ash), TextAnchor.Middle)
            }
        }
        // The running entry, lit on the rail.
        if (reading.running != null) ink.circle(dial.point(dial.angle(reading.running.toDouble(), count), r - 9), 2.6f, fill = palette.lumen)
        // The hand, turning with the wheel.
        val hand = dial.angle(position.mod(count.toDouble()), count)
        val from = dial.point(hand, 10f)
        val to = dial.point(hand, r - 16)
        val path = Path().apply {
            moveTo(from.x, from.y)
            lineTo(to.x, to.y)
        }
        ink.stroke(path, palette.lumen, 1f, glow = if (theme.glow.arc > 0) 0.6f else null)
        ink.circle(dial.center, 4f, stroke = palette.lumen, width = 1f)
    }

    private fun degrees(radians: Float): Float = radians * 180 / PI_F

    // The spine

    /**
     * All the entries at the right edge: a tick each, the first of every ζ longer and lettered with its term, the closing one red,
     * the running one ringed, and the window of the wheel bracketed (in two pieces when it goes round the circle's ends).
     */
    private fun drawSpine(reading: SequenceReading, g: SequenceGeometry, position: Double, ink: Ink) {
        val palette = ink.palette
        val theme = ink.theme
        val x = g.wheel.spineX
        val count = reading.entries.size
        val terms = theme.value(7.5f, digits = palette.ash)
        reading.entries.forEachIndexed { index, entry ->
            val y = g.spineY(index.toDouble(), count)
            val color = if (entry.isClosing) palette.hAlpha else if (entry.opensGroup) palette.ash else palette.etch3
            ink.line(
                Offset(x - if (entry.opensGroup || entry.isClosing) 7f else 3.5f, y), Offset(x, y), color, if (entry.isClosing) 1.6f else theme.line.tick)
            if (entry.opensGroup) ink.text(entry.term, Offset(x - 11, y + 2.6f), terms, TextAnchor.End)
            if (index == reading.running) ink.circle(Offset(x - 3.5f, y), 2.4f, stroke = palette.lumen, width = 0.9f)
        }
        // The window: a bracket over the entries in view, a notch at the middle.
        val n = count.toDouble()
        val top = (position - g.wheel.span).mod(n)
        val bottom = (position + g.wheel.span).mod(n)
        val bracket = Path()
        fun piece(from: Double, to: Double, closedTop: Boolean, closedBottom: Boolean) {
            val y0 = g.spineY(from, count) - if (closedTop) 4 else 0
            val y1 = g.spineY(to, count) + if (closedBottom) 4 else 0
            bracket.moveTo(x + if (closedTop) 3 else 7, y0)
            if (closedTop) bracket.lineTo(x + 7, y0)
            bracket.lineTo(x + 7, y1)
            if (closedBottom) bracket.lineTo(x + 3, y1)
        }
        if (top <= bottom) {
            piece(top, bottom, closedTop = true, closedBottom = true)
        } else {
            piece(top, n - 1, closedTop = true, closedBottom = false)
            piece(0.0, bottom, closedTop = false, closedBottom = true)
        }
        val middle = g.spineY(min(position.mod(n), n - 1), count)
        bracket.moveTo(x + 7, middle)
        bracket.lineTo(x + 10, middle)
        ink.stroke(bracket, palette.lumen, theme.line.sigil)
    }
}
