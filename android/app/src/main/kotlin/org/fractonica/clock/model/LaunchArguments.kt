package org.fractonica.clock.model

import org.fractonica.clock.standby.SaverVariant
import org.fractonica.kit.Instant
import org.fractonica.kit.Level
import org.fractonica.look.LayoutClass
import java.time.ZoneId

/**
 * The launch arguments that pin the app's state for tests and pictures. Everything is optional; with none the app is the
 * live clock. They come as one string, and only a debuggable build reads it:
 *
 *     adb shell am start -n org.fractonica.clock/.MainActivity --es args "--t 1791460800 --screen lens --mode earth --zone UTC"
 *
 *     --t <unix seconds>     freezes time at that instant (SPEC vector A: 1791460800)
 *     --cursor <unix seconds> a scrubbed cursor: the moment shown, away from now (clamped to the catalogue)
 *     --mode pure|earth
 *     --screen now|journal|clock|boards|settings, one of CLOCK's five (ladder|lens|wave|sequence|nuclide), hub, alarms,
 *                            standby, device, board or instrument
 *     --focus <level>        0...13 (level, not depth: the Helion is 6)
 *     --rung <level>         0...62: the rung the lens inspects and the ladder is turned to
 *     --figure flower|earth  what NUCLIDE's figure shows: the flower, or the Earth's path in the Moon's frame
 *     --theme astrolabe|basalt
 *     --layout phone|desktop forces the arrangement (otherwise chosen from the view's size)
 *     --zone <identifier>    Earth-mode time zone, e.g. UTC or Europe/Paris (default: the device's)
 *     --journal live|demo|empty  which journal is shown: the device's own, a made-up one kept in memory
 *                            round the moment shown, or none. A launch that pins anything shows the
 *                            made-up one unless told otherwise, so a test never reads or writes the
 *                            person's journal
 *     --alarms off|on|system  the alarms at Helion nodes: off, shown switched on with a queue kept in
 *                            memory, or the system's own notifications. A launch that pins anything
 *                            has them in memory unless `system` is asked for: it never rings and
 *                            never asks the person for anything
 *     --boards off|demo      which boards are shown: none, or made-up ones kept in memory. A launch that
 *                            pins anything has none, and the made-up ones when it opens a screen of
 *                            BOARDS; with `--journal-home` they are the hub's that journal is paired with
 *     --live made|shown      what stands behind the instruments of DEVICE: made pictures and a tone, sent to
 *                            the hub as the phone's own are, or all three shown as live with nothing sent. A
 *                            launch that pins anything never uses the device's own cameras and microphone
 *     --screen-page <address> with `--boards demo`: the page that is the screen of DEVICE, in the place of a hub's
 *     --story-film <movie>   a movie file that stands in for the camera when a story is filmed: pressing the record
 *                            button "films" it. The file is copied first and stays where it is
 *     --call ring            the next node after the moment shown rings as the app opens, without a sound: the
 *                            cameras are the movie of `--story-film`, or none
 *     --call count           the same, in standby: the countdown to its film begins as the app opens, the film follows, and
 *                            then the screen saver comes
 *     --standby on|off       STANDBY shown switched on or off, also where nothing can film; it captures nothing
 *     --saver <variant>      the screen saver stands there as the app opens: ring, reading, earths, flower, sky, glyphs, one
 *                            of them alone, or `on`, all in their turn
 *     --journal-home <folder> keeps the journal (records, files, the hub's token) in that folder
 *                            instead of the app's own: with it the journal is the live one
 *
 * When any of them is present nothing is written back to the preferences, so a test launch never changes what the person
 * sees next time.
 */
data class LaunchArguments(
    val frozenInstant: Instant? = null,
    /** A scrubbed cursor to start with. */
    val cursor: Instant? = null,
    val mode: DisplayMode? = null,
    val screen: Screen? = null,
    val focus: Level? = null,
    /** The rung of interest (lens, ladder): any of the 63 levels. */
    val rung: Level? = null,
    /** NUCLIDE's figure. */
    val figure: NuclideFigure? = null,
    val themeName: String? = null,
    val layout: LayoutClass? = null,
    val timeZone: ZoneId? = null,
    /** Which journal is shown: `live`, `demo` or `empty`. */
    val journal: String? = null,
    /** A folder of the caller's own for the live journal. */
    val journalHome: String? = null,
    /** How the alarms stand: `off`, `on` (shown switched on, in memory) or `system` (the system's own notifications, on a pinned launch too). */
    val alarms: String? = null,
    /** Which boards are shown: `off` or `demo`. */
    val boards: String? = null,
    /** What stands behind the instruments the app lends: `made` or `shown`. */
    val live: String? = null,
    /** A page in the place of the hub's, for the screen that is lent to it. */
    val screenPage: String? = null,
    /** A movie that stands in for the camera when a story is filmed. */
    val storyFilm: String? = null,
    /** The next node rings at launch, `ring`, or is captured, `count`. */
    val call: String? = null,
    /** How STANDBY is shown: `on` or `off`. */
    val standby: String? = null,
    /** The screen saver at launch: `on`, or one variant alone. */
    val saver: String? = null,
) {
    /** Whether the launch pins anything (then preferences are left alone). */
    val pinsState: Boolean get() = this != none

    companion object {
        /** No pins: the live clock with the person's preferences. */
        val none = LaunchArguments()

        /** Reads the one string an intent carries. */
        fun parse(text: String?): LaunchArguments = of(text.orEmpty().split(' ', '\n', '\t').filter(String::isNotEmpty))

        /** Reads `--name value` pairs; unknown names and malformed values are ignored. */
        fun of(arguments: List<String>): LaunchArguments {
            var read = none
            var index = 0
            while (index + 1 < arguments.size) {
                val name = arguments[index]
                val value = arguments[index + 1]
                val word = value.lowercase()
                fun oneOf(vararg words: String): String? = word.takeIf { it in words }
                val next = when (name) {
                    "--t" -> read.copy(frozenInstant = instant(value))
                    "--cursor" -> read.copy(cursor = instant(value))
                    "--mode" -> read.copy(mode = DisplayMode.of(word))
                    "--screen" -> read.copy(screen = Screen.of(word))
                    "--focus" -> read.copy(focus = value.toIntOrNull()?.let(Level::of)?.let(AppModel::focusable))
                    "--rung" -> read.copy(rung = value.toIntOrNull()?.let(Level::of))
                    "--figure" -> read.copy(figure = NuclideFigure.of(word))
                    "--theme" -> read.copy(themeName = word)
                    "--layout" -> read.copy(layout = LayoutClass.entries.find { it.word == word })
                    "--zone" -> read.copy(timeZone = runCatching { ZoneId.of(value) }.getOrNull())
                    "--journal" -> read.copy(journal = oneOf("live", "demo", "empty"))
                    "--journal-home" -> read.copy(journalHome = value)
                    "--screen-page" -> read.copy(screenPage = value)
                    "--story-film" -> read.copy(storyFilm = value)
                    "--call" -> read.copy(call = oneOf("ring", "count"))
                    "--standby" -> read.copy(standby = oneOf("on", "off"))
                    "--saver" -> read.copy(saver = word.takeIf { it == "on" || SaverVariant.of(it) != null })
                    "--boards" -> read.copy(boards = oneOf("off", "demo"))
                    "--live" -> read.copy(live = oneOf("made", "shown"))
                    "--alarms" -> read.copy(alarms = oneOf("off", "on", "system"))
                    else -> null
                }
                index += if (next == null) 1 else 2
                read = next ?: read
            }
            return read
        }

        private fun instant(value: String): Instant? = value.toLongOrNull()?.let(Instant::ofUnixSeconds)
    }
}
