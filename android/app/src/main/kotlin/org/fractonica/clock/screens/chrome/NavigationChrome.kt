package org.fractonica.clock.screens.chrome

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.drawing.Marks
import org.fractonica.clock.drawing.SigilRenderer
import org.fractonica.clock.model.DisplayMode
import org.fractonica.clock.model.LocalAppModel
import org.fractonica.clock.model.Screen
import org.fractonica.look.DesignCanvas
import org.fractonica.look.Ink
import org.fractonica.look.LayoutClass
import org.fractonica.look.LocalDesignSpace
import org.fractonica.look.Motion
import org.fractonica.look.MotionCanvas
import org.fractonica.look.TextAnchor
import org.fractonica.look.capitalized
import org.fractonica.look.designFrame
import org.fractonica.look.engraved
import org.fractonica.look.pressed
import org.fractonica.look.rect
import org.fractonica.look.text

/**
 * The navigation every screen shares (DESIGN.md §8): the sigils of the tabs (NOW, JOURNAL, CLOCK, BOARDS while a hub lets the
 * app see them, and the small SETTINGS: the bottom row on the phone, the left rail on the desktop), the mode toggle (top right
 * on the phone, top of the rail on the desktop), and on each of CLOCK's five the small pentagon before the title that leads
 * back to CLOCK's page. Drawn with the instrument's own line: no bar, no background, no badge.
 *
 * @param travel how far a swipe back has moved the screen in front, in pixels: the small pentagon belongs to its title and
 *   goes with it.
 */
@Composable
fun NavigationChrome(travel: () -> Float) {
    val model = LocalAppModel.current
    val active = model.screen
    val places = ChromePlaces(LocalDesignSpace.current.layout, hasBoards = model.fleet.showsTab)
    MotionCanvas(if (model.mode == DisplayMode.Earth) 1f else 0f, Motion.Mode) { earth -> chrome(places, active, earth) }
    for (tab in places.sigils) {
        Box(
            Modifier.designFrame(places.hitFrame(tab)).pressed(tab.word.capitalized, identifier = "sigil.${tab.rawValue}", role = Role.Tab) { model.openTab(tab) }
                .semantics { selected = places.isLit(tab, active) })
    }
    // On one of CLOCK's five: the pentagon before the title, back to the page.
    if (active.isOfPentagon) {
        DesignCanvas(Modifier.graphicsLayer { translationX = travel() }) { ClockMark.draw(places.clockMark, lit = active, ink = this) }
        Box(
            Modifier.designFrame(places.clockMarkFrame).pressed("Clock", identifier = "clock.back") { model.screen = Screen.Clock }.semantics {
                stateDescription = active.word.capitalized
                onClick("Shows the five screens of the clock", null)
            })
    }
    // The toggle says the mode it is in; pure and Earth are the only words.
    Box(
        Modifier.designFrame(places.modeHitFrame(active)).pressed("Mode", identifier = "mode", action = model::toggleMode)
            .semantics { stateDescription = model.mode.word.capitalized })
}

private fun Ink.chrome(places: ChromePlaces, active: Screen, earth: Float) {
    for (tab in places.sigils) {
        val center = places.sigil(tab)
        val isActive = places.isLit(tab, active)
        SigilRenderer.draw(tab, center, if (isActive) palette.lumen else palette.etch3, ink = this)
        text(tab.word, Offset(center.x, center.y + places.nameOffset), theme.engraved(6.5f, if (isActive) palette.ash else palette.etch3), TextAnchor.Middle)
    }
    for ((from, to) in listOfNotNull(places.railRule, places.tabRule)) line(from, to, palette.etch1, width = 1f)
    Marks.modeSign(places.mode, earth, ink = this)
    // PURE fades out as EARTH fades in: same place, 200 ms.
    for ((mode, opacity) in listOf(DisplayMode.Pure to 1 - earth, DisplayMode.Earth to earth)) {
        val isLit = mode == DisplayMode.Earth && places.modeLabelLitInEarth
        text(
            mode.word, places.modeLabel, theme.engraved(places.modeLabelSize, if (isLit) palette.ash else palette.etch3), places.modeLabelAnchor,
            opacity = opacity)
    }
}

/**
 * Where the chrome sits in each arrangement (design coordinates).
 *
 * @property hasBoards whether BOARDS is among the tabs.
 */
data class ChromePlaces(val layout: LayoutClass, val hasBoards: Boolean = false) {
    private val isPhone get() = layout == LayoutClass.Phone

    /** The screens that have a sigil: the tabs, in the row and in the rail alike. */
    val sigils: List<Screen> get() = Screen.tabs(hasBoards)

    /**
     * Whether a sigil is the lit one: it is the tab of the screen shown. One of CLOCK's five lights CLOCK, HUB lights
     * SETTINGS.
     */
    fun isLit(screen: Screen, active: Screen): Boolean = screen == active.tab

    /**
     * Centre of the sigil of a screen's tab. The three the owner named stand together, JOURNAL on the design's axis (196.5 on
     * the phone, the rail's middle on the desktop); the small one stands apart, at the row's right end and at the rail's foot.
     * With BOARDS the four share the same part of the row, and stand about the rail's middle.
     */
    fun sigil(of: Screen): Offset {
        val index = sigils.indexOf(of.tab).coerceAtLeast(0)
        return when (layout) {
            LayoutClass.Phone -> if (of.tab == Screen.Settings) Offset(357f, 784f) else Offset((if (hasBoards) 46f else 112.5f) + index * phoneSpacing, 784f)
            LayoutClass.Desktop -> if (of.tab == Screen.Settings) Offset(44f, 718f) else Offset(44f, (if (hasBoards) 289f else 326f) + index * 74)
        }
    }

    /** How far apart the phone's three, or four, are. */
    val phoneSpacing: Float get() = if (hasBoards) 77f else 84f

    /** The sigil's name sits this far under its centre. */
    val nameOffset: Float get() = if (isPhone) 22f else 24f

    fun hitFrame(of: Screen): Rect {
        val center = sigil(of)
        if (!isPhone) return rect(center.x - 38, center.y - 22, 76f, 58f)
        // The three have what their spacing leaves; the small one 60, to the design's right edge: 44 dp and more on a small
        // phone, drawn at 0.88.
        val width = if (of.tab == Screen.Settings) 60f else phoneSpacing - 4
        return rect(center.x - width / 2, center.y - 22, width, 56f)
    }

    /** The hairline that sets the small tab apart from the others. */
    val tabRule: Pair<Offset, Offset> get() = if (isPhone) Offset(322f, 772f) to Offset(322f, 800f) else Offset(30f, 684f) to Offset(58f, 684f)

    /** Where the title of one of CLOCK's five begins: every one of them writes it there (`titleX`, `titleY` of its own layout). */
    val title: Offset get() = if (isPhone) Offset(20f, 85f) else Offset(132f, 58f)

    /** Centre of the small pentagon before that title (the title itself stands [ClockMark.TITLE_SHIFT] to the right). */
    val clockMark: Offset get() = Offset(title.x + 6.5f, title.y - 3.2f)

    /**
     * What answers a press on it: the mark and the start of the title. 52 by 50 design points on the phone (44 dp and more on
     * a small one), from the design's left edge, ending above what lies under the head (LENS's swipe area begins at 110); 80
     * by 76 on the desktop, drawn at 0.58 on a small upright tablet, clear of the rail.
     */
    val clockMarkFrame: Rect get() = if (isPhone) rect(0f, 57f, 52f, 50f) else rect(96f, 18f, 80f, 76f)

    /** Centre of the mode toggle's ring. */
    val mode: Offset get() = if (isPhone) Offset(363f, 82f) else Offset(44f, 56f)
    val modeLabel: Offset get() = if (isPhone) Offset(348f, 84.8f) else Offset(44f, 80f)
    val modeLabelAnchor: TextAnchor get() = if (isPhone) TextAnchor.End else TextAnchor.Middle
    val modeLabelSize: Float get() = if (isPhone) 7.5f else 6.5f

    /** On the phone the word EARTH is ash; in the rail both words are engraved. */
    val modeLabelLitInEarth: Boolean get() = isPhone

    /**
     * The whole control, word AND ring, answers a tap: on the phone from left of the word (which ends at 348) to the design's
     * right edge, past the ring (radius 7.5 at 363, 82), and at least 44 dp tall on every phone.
     *
     * It reaches up into the empty safe band (from 43) and down to 110, where the instrument's touch disc on NOW (centre
     * 196.5, 277, reach 194) begins at x 296 and LENS's swipe area begins. On WAVE it ends at 95, above the caption row and
     * its NOW mark. On the desktop the rail's frame holds both, 80 × 84 design points: 44 dp and more on a small upright
     * tablet, where the desktop design is drawn at 0.58.
     */
    fun modeHitFrame(on: Screen): Rect =
        if (isPhone) rect(296f, 43f, 97f, (if (on == Screen.Wave) 95f else 110f) - 43) else rect(4f, 20f, 80f, 84f)

    /** The hairline that closes the left rail. */
    val railRule: Pair<Offset, Offset>? get() = if (isPhone) null else Offset(88f, 40f) to Offset(88f, 760f)

    /** Where the NOW return mark is centred while the cursor is away. */
    val returnMark: Offset get() = if (isPhone) Offset(196.5f, 74f) else Offset(452f, 46f)
}
