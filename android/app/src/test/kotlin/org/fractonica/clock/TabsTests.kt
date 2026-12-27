package org.fractonica.clock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.fractonica.clock.drawing.ClockMark
import org.fractonica.clock.model.LaunchArguments
import org.fractonica.clock.model.Screen
import org.fractonica.clock.screens.chrome.BackSwipe
import org.fractonica.clock.screens.chrome.ChromePlaces
import org.fractonica.clock.screens.clock.ClockPlaces
import org.fractonica.clock.screens.clock.ClockReading
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.LayoutClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.min

/**
 * The tabs (docs/design/tabs-alarms-stories.md, stage A): NOW, JOURNAL, CLOCK and the small SETTINGS; which tab a screen
 * lights; what a press on a tab opens; CLOCK's pentagon and the small pentagon in the head of each of its five; where they
 * all sit.
 */
class TabsTests {
    /** How small the design is drawn at the least: on a small phone, on a small upright tablet. */
    private val smallest = mapOf(LayoutClass.Phone to 0.88f, LayoutClass.Desktop to 0.58f)

    private fun assertPressable(frame: Rect, layout: LayoutClass, message: String) =
        assertAtLeast(44f, min(frame.width, frame.height) * smallest.getValue(layout), "$layout $message")

    // Which tab

    @Test
    fun fourTabsAndWhatEachHolds() {
        assertEquals(listOf(Screen.Now, Screen.Journal, Screen.Clock, Screen.Settings), Screen.tabs(boards = false))
        assertEquals(listOf(Screen.Now, Screen.Journal, Screen.Clock, Screen.Boards, Screen.Settings), Screen.tabs(boards = true))
        assertEquals(listOf(Screen.Ladder, Screen.Lens, Screen.Wave, Screen.Sequence, Screen.Nuclide), Screen.pentagon)
        for (screen in Screen.entries) {
            // Exactly one sigil is lit, in the row and in the rail alike.
            for (layout in LayoutClass.entries) {
                val places = ChromePlaces(layout, hasBoards = screen.tab == Screen.Boards)
                assertEquals("$layout $screen", listOf(screen.tab), places.sigils.filter { places.isLit(it, screen) })
                assertEquals(places.sigil(screen.tab), places.sigil(screen))
            }
        }
    }

    @Test
    fun everyScreenButWhatSettingsAndBoardsHoldHasAKeyOfItsOwn() {
        val keys = Screen.entries.mapNotNull { it.key }
        assertEquals(Screen.entries.size - 6, keys.size)
        assertEquals(keys.size, keys.toSet().size)
        for (screen in listOf(Screen.Hub, Screen.Alarms, Screen.Standby, Screen.Device)) assertNull(screen.key)
        assertEquals("12345678", (listOf(Screen.Now, Screen.Journal, Screen.Clock) + Screen.pentagon).joinToString("") { it.key.toString() })
        assertEquals(',', Screen.Settings.key)
        // Not the keys the instrument has taken: Ctrl+E the mode, Ctrl+0 back to now.
        assertFalse('e' in keys || '0' in keys)
    }

    @Test
    fun launchArgumentsNameEveryScreen() {
        for (screen in Screen.entries) assertEquals(screen, LaunchArguments.parse("--screen ${screen.rawValue}").screen)
    }

    // What a press opens

    @Test
    fun clockOpensItsPageThenTheOneLastShown() {
        val model = launched("--t", VECTOR_A)
        assertEquals(Screen.Now, model.screen)
        assertNull(model.lastOfPentagon)
        fun opens(tab: Screen, shown: Screen) {
            model.openTab(tab)
            assertEquals(shown, model.screen)
        }
        // The first time: the pentagon.
        opens(Screen.Clock, Screen.Clock)
        // One of the five is opened from it, and remembered.
        model.screen = Screen.Wave
        assertEquals(Screen.Wave, model.lastOfPentagon)
        // CLOCK pressed while one of its five is shown: the pentagon. Pressed again on its own page: it stays.
        opens(Screen.Clock, Screen.Clock)
        assertEquals(Screen.Wave, model.lastOfPentagon)
        opens(Screen.Clock, Screen.Clock)
        // From another tab CLOCK opens the one last shown.
        opens(Screen.Journal, Screen.Journal)
        opens(Screen.Clock, Screen.Wave)
        opens(Screen.Now, Screen.Now)
        opens(Screen.Settings, Screen.Settings)
        model.screen = Screen.Hub
        opens(Screen.Settings, Screen.Settings)
        opens(Screen.Clock, Screen.Wave)
    }

    @Test
    fun aLaunchPinnedOnOneOfTheFiveIsRemembered() {
        val model = launched("--t", VECTOR_A, "--screen", "sequence")
        assertEquals(Screen.Sequence, model.lastOfPentagon)
        model.openTab(Screen.Now)
        model.openTab(Screen.Clock)
        assertEquals(Screen.Sequence, model.screen)
        // The lens opened from the pentagon closes back to it.
        model.screen = Screen.Clock
        model.screen = Screen.Lens
        model.closeLens()
        assertEquals(Screen.Clock, model.screen)
    }

    /** The swipe from the left edge, Escape and Back go one step back; the tabs have nothing behind them. */
    @Test
    fun backLeadsOneStepUp() {
        val model = launched("--t", VECTOR_A, "--screen", "now")
        for (screen in Screen.tabs(boards = true)) {
            model.screen = screen
            assertNull(screen.word, model.screenBehind)
            model.goBack()
            assertEquals(screen, model.screen)
        }
        val behind = Screen.pentagon.minus(Screen.Lens).associateWith { Screen.Clock } + mapOf(
            Screen.Hub to Screen.Settings, Screen.Alarms to Screen.Settings, Screen.Device to Screen.Settings, Screen.Board to Screen.Boards,
            Screen.Instrument to Screen.Board,
        )
        for ((screen, up) in behind) {
            model.screen = Screen.Now
            model.screen = screen
            assertEquals(screen.word, up, model.screenBehind)
            model.goBack()
            assertEquals(screen.word, up, model.screen)
        }
        // The lens leaves to where it was opened from.
        for (origin in listOf(Screen.Now, Screen.Ladder, Screen.Clock)) {
            model.screen = origin
            model.openLens(on = Level.helion)
            assertEquals(origin, model.screenBehind)
            model.goBack()
            assertEquals(origin, model.screen)
        }
    }

    @Test
    fun aSwipeGoesBackPastAThirdOrWhenThrown() {
        val width = 393f
        assertFalse("let go early", BackSwipe.leaves(60f, thrown = 70f, width))
        assertTrue("past a third", BackSwipe.leaves(140f, thrown = 150f, width))
        assertTrue("thrown", BackSwipe.leaves(50f, thrown = 260f, width))
        assertFalse("brought back", BackSwipe.leaves(200f, thrown = 20f, width))
        assertFalse(BackSwipe.leaves(-20f, thrown = 400f, width))
        // The screen behind slides in as the one in front slides out, and neither goes past the edge.
        val swipe = BackSwipe()
        assertLess(0f, swipe.behind(width))
        swipe.move(999f, width)
        assertTrue(swipe.isMoving)
        assertEquals(0f, swipe.behind(width))
        swipe.reset()
        assertFalse(swipe.isMoving)
        // The strip lies in the margin that every screen keeps clear.
        assertLess(20f, BackSwipe.EDGE)
    }

    @Test
    fun theTwoPagesStepNothing() {
        for (screen in listOf(Screen.Clock, Screen.Settings)) {
            val model = launched("--t", VECTOR_A, "--screen", screen.rawValue)
            model.step(1)
            assertEquals(Level.helion to Level.helion, model.focus to model.lensLevel)
            assertNull(model.cursor)
        }
    }

    // The row and the rail

    @Test
    fun theRowHoldsThreeAndASmallFourthApart() {
        val phone = ChromePlaces(LayoutClass.Phone)
        val frames = phone.sigils.map(phone::hitFrame)
        assertEquals(4, frames.size)
        // Inside the design, clear of each other, 44 dp and more each way on a small phone.
        assertAtLeast(0f, frames.first().left)
        assertAtMost(393f, frames.last().right)
        for ((left, right) in frames.zipWithNext()) assertAtMost(right.left, left.right)
        for (frame in frames) assertPressable(frame, LayoutClass.Phone, "$frame")
        // JOURNAL stands on the design's axis, the three evenly about it.
        val (now, journal, clock) = phone.sigils.map { phone.sigil(it).x }
        assertEquals(196.5f, journal)
        assertEquals(journal - now, clock - journal)
        // The small one stands apart: the hairline is between it and CLOCK, clear of what either answers to, and its name
        // stays on the screen (`SETTINGS` is under 50 points wide).
        val rule = phone.tabRule.first.x
        assertTrue(rule >= frames[2].right && rule <= frames[3].left)
        assertAtMost(393f, phone.sigil(Screen.Settings).x + 25)
        assertLess(frames[2].width, frames[3].width)
    }

    @Test
    fun theRailHoldsThreeAndTheFourthAtItsFoot() {
        val desktop = ChromePlaces(LayoutClass.Desktop)
        val frames = desktop.sigils.map(desktop::hitFrame)
        assertLess(frames.first().top, desktop.modeHitFrame(Screen.Now).bottom)
        assertAtMost(800f, frames.last().bottom)
        for ((upper, lower) in frames.zipWithNext()) assertAtMost(lower.top, upper.bottom)
        // Inside the rail (its rule is at 88), and JOURNAL at its middle.
        assertTrue(frames.all { it.left >= 0 && it.right <= 88 })
        assertEquals(400f, desktop.sigil(Screen.Journal).y)
        val rule = desktop.tabRule.first.y
        assertTrue(rule >= frames[2].bottom && rule <= frames[3].top)
        assertTrue("$frames", frames.all { it.width * 0.58f >= 44 })
    }

    /** With BOARDS the row holds four and the small one, and the rail five. */
    @Test
    fun boardsStandsAfterClockAndNothingTouches() {
        val phone = ChromePlaces(LayoutClass.Phone, hasBoards = true)
        val row = phone.sigils.map(phone::hitFrame)
        assertEquals(5, row.size)
        assertAtLeast(0f, row.first().left)
        assertAtMost(393f, row.last().right)
        for ((left, right) in row.zipWithNext()) assertAtMost(right.left, left.right)
        for (frame in row) assertPressable(frame, LayoutClass.Phone, "$frame")
        assertTrue(phone.tabRule.first.x >= row[3].right && phone.tabRule.first.x <= row[4].left)
        // The small one stays where it is without BOARDS.
        assertEquals(ChromePlaces(LayoutClass.Phone).sigil(Screen.Settings), phone.sigil(Screen.Settings))

        val desktop = ChromePlaces(LayoutClass.Desktop, hasBoards = true)
        val rail = desktop.sigils.map(desktop::hitFrame)
        assertLess(rail.first().top, desktop.modeHitFrame(Screen.Now).bottom)
        for ((upper, lower) in rail.zipWithNext()) assertAtMost(lower.top, upper.bottom)
        assertAtLeast(rail[3].bottom, desktop.tabRule.first.y)
        // The four stand about the rail's middle.
        assertEquals(400f, (desktop.sigil(Screen.Now).y + desktop.sigil(Screen.Boards).y) / 2)
        assertEquals(ChromePlaces(LayoutClass.Desktop).sigil(Screen.Settings), desktop.sigil(Screen.Settings))
    }

    // The pentagon

    @Test
    fun thePentagonStandsWithTheLadderAtTheTopThenClockwise() {
        for (layout in LayoutClass.entries) {
            val places = ClockPlaces(layout)
            val corners = Screen.pentagon.map { places.corner(it) - places.center }
            // A regular pentagon: every corner as far from the centre, every side as long.
            for (corner in corners) assertClose(places.radius, corner.getDistance(), 0.01f)
            val sides = corners.indices.map { corners[it].distance(corners[(it + 1) % 5]) }
            for (side in sides) assertClose(sides[0], side, 0.01f)
            // LADDER at the top, on the axis; then clockwise as the screen is seen: LENS upper right, WAVE lower right,
            // SEQUENCE lower left, NUCLIDE upper left. The figure is the mirror of itself about the axis.
            assertClose(0f, corners[0].distance(Offset(0f, -places.radius)), 0.01f)
            assertTrue(corners[1].x > 0 && corners[1].y < 0)
            assertTrue(corners[2].x > 0 && corners[2].y > 0)
            assertClose(corners[1].x, -corners[4].x, 0.01f)
            assertClose(corners[2].x, -corners[3].x, 0.01f)
        }
    }

    @Test
    fun whatIsPressedOnThePentagonIsLargeAndClear() {
        for (layout in LayoutClass.entries) {
            val places = ClockPlaces(layout)
            val chrome = ChromePlaces(layout)
            val frames = Screen.pentagon.associateWith(places::hitFrame)
            for ((screen, frame) in frames) {
                assertTrue("$layout $screen", Rect(Offset.Zero, layout.designSize).holds(frame))
                assertPressable(frame, layout, "$screen")
                // The ring and the word are inside what answers.
                assertTrue(frame.holds(Rect(places.corner(screen), places.ring)))
                assertTrue(frame.contains(places.word(screen)))
                // Clear of the mode control and of the tabs.
                for (other in Screen.tabs(boards = false).map(chrome::hitFrame) + chrome.modeHitFrame(Screen.Clock)) assertFalse("$layout $screen", frame.overlaps(other))
            }
            val all = frames.values.toList()
            for ((index, frame) in all.withIndex()) for (other in all.drop(index + 1)) assertFalse("$layout", frame.overlaps(other))
            // The reading at the centre is clear of every corner's ring.
            for (frame in all) assertFalse("$layout", frame.overlaps(Rect(places.center, places.radius * 0.4f)))
        }
    }

    @Test
    fun thePageReadsTheMomentInTheCoresWords() {
        val reading = ClockReading.read(Catalogue.saros141, at = vectorA)
        assertEquals(ClockReading("δ#2 ε#7", "34η", "Jesse"), reading)
        assertEquals("δ#2 ε#7, 34η, Jesse", reading.spoken)
        // Outside the catalogue it says nothing, and nothing is made up.
        assertEquals(ClockReading(), ClockReading.read(Catalogue.saros141, at = Instant.ofUnixSeconds(-20_000_000_000)!!))
        assertEquals("", ClockReading().spoken)
    }

    // The small pentagon in a head

    @Test
    fun theMarkStandsBeforeTheTitleOfEachOfTheFive() {
        for (layout in LayoutClass.entries) {
            val chrome = ChromePlaces(layout)
            assertEquals(chrome.title, ClockPlaces(layout).title)
            // The mark fits between the column's edge and the shifted title.
            assertAtLeast(chrome.title.x, chrome.clockMark.x - ClockMark.RADIUS)
            assertAtMost(chrome.title.x + ClockMark.TITLE_SHIFT, chrome.clockMark.x + ClockMark.RADIUS + 4)
            // What answers holds it, is large enough, and is clear of the mode control and the tabs.
            val frame = chrome.clockMarkFrame
            assertTrue(frame.contains(chrome.clockMark))
            assertTrue(Rect(Offset.Zero, layout.designSize).holds(frame))
            assertPressable(frame, layout, "the mark")
            for (other in Screen.pentagon.map(chrome::modeHitFrame) + Screen.tabs(boards = false).map(chrome::hitFrame)) assertFalse("$layout", frame.overlaps(other))
            if (layout == LayoutClass.Desktop) assertAtLeast(88f, frame.left)
        }
        // Each of the five has a corner of its own on the mark, none other has one.
        val corners = Screen.entries.associateWith { ClockMark.corner(it, Offset.Zero, radius = 1f) }.filterValues { it != null }
        assertEquals(Screen.pentagon.toSet(), corners.keys)
        assertEquals(5, corners.values.toSet().size)
    }
}
