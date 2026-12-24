package org.fractonica.clock.screens.clock

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.PlateView
import org.fractonica.clock.drawing.SigilRenderer
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.chrome.ChromePlaces
import org.fractonica.kit.Catalogue
import org.fractonica.kit.DateForm
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import org.fractonica.look.DesignCanvas
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.TextAnchor
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.spoken
import org.fractonica.look.text
import org.fractonica.look.value
import org.fractonica.kit.Unit as ClockUnit

/**
 * CLOCK: the page of the tab, a pentagon with the five screens of the clock at its corners, LADDER at the top and then
 * clockwise LENS, WAVE, SEQUENCE and NUCLIDE (docs/design/tabs-alarms-stories.md).
 *
 * A press on a corner opens that screen. At the centre stands the moment shown, as the core writes it, so the page is a
 * reading and not only a menu. Each of the five has the small pentagon before its title that leads back here
 * (`NavigationChrome`), and CLOCK's sigil does the same.
 */
@Composable
fun ClockScreen() {
    val model = LocalAppModel.current
    val layout = LocalDesignSpace.current.layout
    val places = remember(layout) { ClockPlaces(layout) }
    val reading by remember(model) { derivedStateOf { ClockReading.read(model.clock, model.instant) } }
    Box(Modifier.fillMaxSize()) {
        PlateView(places.center, firstRadius = places.radius * 0.42f)
        DesignCanvas { page(places, reading) }
        Box(Modifier.designFrame(places.center, places.radius * 0.4f).spoken("Moment", "clock.moment") { reading.spoken })
        for (screen in Screen.pentagon) {
            Box(Modifier.designFrame(places.hitFrame(screen)).pressed(screen.word.capitalized, identifier = "clock.${screen.rawValue}") { model.screen = screen })
        }
    }
}

private fun Ink.page(places: ClockPlaces, reading: ClockReading) {
    text(Screen.Clock.word, places.title, theme.engraved(8.5f, palette.ash))
    text("Five views of the moment shown", Offset(places.title.x, places.title.y + 14), theme.engraved(6.5f, palette.etch3))

    stroke(ClockMark.outline(places.center, places.radius), palette.etch2, width = 1f)
    for (screen in Screen.pentagon) {
        val corner = places.corner(screen)
        // The ring cuts the pentagon's line, so each sigil stands on clear ground.
        circle(corner, places.ring, fill = palette.void, stroke = palette.etch2, width = 1f)
        layer(opacity = 1f, scale = places.sigilScale, about = corner) { SigilRenderer.draw(screen, corner, palette.lumen, ink = this) }
        text(screen.word, places.word(screen), theme.engraved(7.5f, palette.ash), TextAnchor.Middle)
    }

    // The moment shown: the date, the Helion, its name. All the core's.
    val center = places.center
    text(
        reading.date, Offset(center.x, center.y - places.radius * 0.2f), theme.value(places.valueSize * 0.5f, digits = palette.ash, letters = palette.etch3),
        TextAnchor.Middle)
    text(reading.helion, Offset(center.x, center.y + places.valueSize * 0.34f), theme.value(places.valueSize), TextAnchor.Middle)
    text(reading.name, Offset(center.x, center.y + places.radius * 0.3f), theme.engraved(8.5f, palette.ash), TextAnchor.Middle)
}

/** What CLOCK's page says at its centre: the moment shown, in the core's words (`Catalogue.date`). Empty outside the catalogue. */
data class ClockReading(
    /** `δ#2 ε#7`. */
    val date: String = "",
    /** `34η`. */
    val helion: String = "",
    /** `Jesse`. */
    val name: String = "",
) {
    /** What assistive technology says. */
    val spoken: String get() = listOf(date, helion, name).filter(String::isNotEmpty).joinToString(", ")

    companion object {
        fun read(clock: Catalogue, at: Instant): ClockReading {
            val date = attempt { clock.date(at) } ?: return ClockReading()
            return ClockReading(date.text(DateForm.ShortLetters, finest = ClockUnit.Nuclide), date.term(ClockUnit.Helion), date.helionName ?: "")
        }
    }
}

/** Where CLOCK's pieces sit in each arrangement (design coordinates). */
class ClockPlaces(val layout: LayoutClass) {
    private val isPhone = layout == LayoutClass.Phone

    /** The page's name, where every screen of the clock writes its own. */
    val title: Offset = ChromePlaces(layout).title

    /** The pentagon's centre and the radius its corners stand at. */
    val center: Offset = if (isPhone) Offset(196.5f, 418f) else Offset(684f, 410f)
    val radius: Float = if (isPhone) 128f else 236f

    /** The ring round a corner's sigil, and how much larger than in the row the sigil is drawn. */
    val ring: Float = if (isPhone) 27f else 38f
    val sigilScale: Float = if (isPhone) 1.7f else 2.3f

    /** The size of the Helion's number at the centre. */
    val valueSize: Float = if (isPhone) 34f else 56f

    fun corner(of: Screen): Offset = ClockMark.corner(of, center, radius) ?: center

    /** The baseline of a corner's word, under its ring. */
    fun word(of: Screen): Offset = corner(of).let { Offset(it.x, it.y + ring + if (isPhone) 15 else 18) }

    /** What answers a press: the ring and its word. */
    fun hitFrame(of: Screen): Rect {
        val corner = corner(of)
        val half = ring + if (isPhone) 11 else 14
        return rect(corner.x - half, corner.y - ring - 6, 2 * half, 2 * ring + if (isPhone) 30 else 36)
    }
}
