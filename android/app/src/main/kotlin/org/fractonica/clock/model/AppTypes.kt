package org.fractonica.clock.model

/**
 * The screens: the four of design/README.md ruling 4, SEQUENCE (the names of the Helions) and NUCLIDE (the phase of a Nuclide on
 * its flower), the owner's additions, then JOURNAL (what was written down, each entry at its moment) and HUB (the link to the hub
 * that keeps the records, docs/design/unify-u1-stage2.md), and CLOCK and SETTINGS, the pages of the owner's three tabs and a small
 * fourth (docs/design/tabs-alarms-stories.md), STANDBY (the screen saver and the events that film themselves, docs/design/standby.md),
 * DEVICE (what the phone lends its hub, docs/design/phone-p1-stage-a.md), and BOARDS with the pages of a board and of one of its
 * instruments (docs/design/unify-u1-stage3.md). [rawValue] is the word a launch
 * argument and a picture's file name use; [word] is what is engraved.
 */
enum class Screen {
    Now, Ladder, Lens, Wave, Sequence, Nuclide, Journal, Hub, Clock, Settings, Alarms, Standby, Device, Boards, Board, Instrument;

    /** `now`, `ladder`, `lens` ... */
    val rawValue: String get() = name.lowercase()

    /** `NOW`, `LADDER`, `LENS`, `WAVE`, `SEQUENCE`, `NUCLIDE`, `JOURNAL`, `HUB`, `CLOCK`, `SETTINGS` ... */
    val word: String get() = name.uppercase()

    /**
     * The tab a screen belongs to, whose sigil is lit while it is shown: the pentagon and its five are CLOCK's, HUB, ALARMS,
     * STANDBY and DEVICE are SETTINGS's.
     */
    val tab: Screen
        get() = when (this) {
            Now -> Now
            Journal -> Journal
            Clock, Ladder, Lens, Wave, Sequence, Nuclide -> Clock
            Settings, Hub, Alarms, Standby, Device -> Settings
            Boards, Board, Instrument -> Boards
        }

    /** Whether the screen is one of the five round CLOCK's pentagon. */
    val isOfPentagon: Boolean get() = this in pentagon

    /**
     * The key that opens the screen on a keyboard, with Ctrl held; `null` for HUB, ALARMS, STANDBY and DEVICE, which are
     * opened from SETTINGS, and for the pages BOARDS opens.
     */
    val key: Char?
        get() = when (this) {
            Now -> '1'
            Journal -> '2'
            Clock -> '3'
            Ladder -> '4'
            Lens -> '5'
            Wave -> '6'
            Sequence -> '7'
            Nuclide -> '8'
            Boards -> '9'
            Settings -> ','
            Hub, Alarms, Standby, Device, Board, Instrument -> null
        }

    /** What the screen is, for assistive technology. Fractonica words only (it is said in pure mode too). */
    val hint: String
        get() = when (this) {
            Now -> "Now: the instrument at the moment shown"
            Ladder -> "Ladder: the spectral catalogue of all 63 rungs"
            Lens -> "Lens: everything about one rung"
            Wave -> "Wave: the timeline, to move through time"
            Sequence -> "Sequence: the names of a Nuclide's Helions, in a circle"
            Nuclide -> "Nuclide: the phase of a Nuclide on its flower"
            Journal -> "Journal: what was written down, each entry at its moment"
            Hub -> "Hub: the link to the hub that keeps the records"
            Clock -> "Clock: the ladder, the lens, the wave, the sequence and the Nuclide"
            Settings -> "Settings: the hub, the alarms, standby and what this device lends"
            Alarms -> "Alarms: a ring before each node of a Helion"
            Standby -> "Standby: the screen saver, and the events that film themselves"
            Device -> "Device: what this one lends its hub, each with its switch"
            Boards -> "Boards: the devices the hub keeps, and what each one has"
            Board -> "Board: one device and its instruments"
            Instrument -> "Instrument: the values and the commands of one part of a board"
        }

    companion object {
        /** The five that CLOCK holds, in the order they stand round its pentagon: LADDER at the top, then clockwise. */
        val pentagon: List<Screen> = listOf(Ladder, Lens, Wave, Sequence, Nuclide)

        /**
         * The tabs, in the order of the row and the rail: the three the owner named and the small one apart.
         * @param boards whether a paired hub lets the app see its boards: then BOARDS stands after CLOCK.
         */
        fun tabs(boards: Boolean): List<Screen> =
            if (boards) listOf(Now, Journal, Clock, Boards, Settings) else listOf(Now, Journal, Clock, Settings)

        /** The screen a launch argument names; `null` for another word. */
        fun of(rawValue: String): Screen? = entries.find { it.rawValue == rawValue }
    }
}

/**
 * What the NUCLIDE screen's figure shows (a tap on it turns to the other): the Nuclide's flower, or the Earth's path through the
 * Moon's frame of 8 × 8 cells over the running Nuclide (SPEC §19.1), its cell lit.
 */
enum class NuclideFigure {
    Flower, Earth;

    val rawValue: String get() = name.lowercase()

    /** The other one. */
    val other: NuclideFigure get() = if (this == Flower) Earth else Flower

    companion object {
        fun of(rawValue: String): NuclideFigure? = entries.find { it.rawValue == rawValue }
    }
}

/**
 * What NOW shows at the instrument's centre: the Earth seen from the Moon (SPEC §19, the core's rasters), whole or as one disc of
 * the core's mirror pair (`frc_raster_mirror`: the upper disc is the Earth's left half beside its mirror image, the lower its right
 * half beside its own). A tap on it shows the next.
 */
enum class CentreEarth {
    Whole, LeftHalf, RightHalf;

    /** The number the preference keeps. */
    val rawValue: Int get() = ordinal

    /** The one after this, round the three. */
    val next: CentreEarth get() = entries[(ordinal + 1) % entries.size]

    /** What assistive technology says it shows. */
    val spoken: String
        get() = when (this) {
            Whole -> "whole"
            LeftHalf -> "left half beside its mirror image"
            RightHalf -> "right half beside its mirror image"
        }

    companion object {
        fun of(rawValue: Int): CentreEarth? = entries.getOrNull(rawValue)
    }
}

/** Pure shows only Fractonica; Earth adds the Gregorian translation where DESIGN.md §9 says, led by the Earth sign. */
enum class DisplayMode {
    Pure, Earth;

    val rawValue: String get() = name.lowercase()

    /** `PURE`, `EARTH`: the label of the toggle. */
    val word: String get() = name.uppercase()
    val toggled: DisplayMode get() = if (this == Pure) Earth else Pure

    companion object {
        fun of(rawValue: String): DisplayMode? = entries.find { it.rawValue == rawValue }
    }
}
