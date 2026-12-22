import CoreGraphics

/// The screens: the four of design/README.md ruling 4, SEQUENCE (the names
/// of the Helions) and NUCLIDE (the phase of a Nuclide on its flower), the
/// owner's additions, then JOURNAL (what was written down, each entry at its
/// moment) and HUB (the link to the hub that keeps the records), which
/// UNIFY-1 stage 2 brought (docs/design/unify-u1-stage2.md), and CLOCK and
/// SETTINGS, the pages of the owner's three tabs and a small fourth
/// (docs/design/tabs-alarms-stories.md), DEVICE (what the phone lends its
/// hub, docs/design/phone-p1-stage-a.md), and BOARDS with the pages of a board
/// and of one of its instruments (docs/design/unify-u1-stage3.md). The raw value is the word a launch
/// argument and a snapshot file name use; ``word`` is what is engraved.
enum Screen: String, CaseIterable, Sendable {
    case now, ladder, lens, wave, sequence, nuclide, journal, hub, clock, settings, alarms, device, boards, board, instrument

    /// `NOW`, `LADDER`, `LENS`, `WAVE`, `SEQUENCE`, `NUCLIDE`, `JOURNAL`,
    /// `HUB`, `CLOCK`, `SETTINGS`, `ALARMS`, `DEVICE`, `BOARDS`, `BOARD`, `INSTRUMENT`.
    var word: String { rawValue.uppercased() }

    /// The tabs, in the order of the row and the rail: the three the owner
    /// named and the small one apart (the owner, 2026-12-21).
    /// - Parameter boards: whether a paired hub lets the app see its boards:
    ///   then BOARDS stands after CLOCK (the owner, 2026-12-22).
    static func tabs(boards: Bool) -> [Screen] {
        boards ? [.now, .journal, .clock, .boards, .settings] : [.now, .journal, .clock, .settings]
    }

    /// The five that CLOCK holds, in the order they stand round its
    /// pentagon: LADDER at the top, then clockwise (the owner's order).
    static let pentagon: [Screen] = [.ladder, .lens, .wave, .sequence, .nuclide]

    /// The tab a screen belongs to, whose sigil is lit while it is shown:
    /// the pentagon and its five are CLOCK's, HUB, ALARMS and DEVICE are SETTINGS's.
    var tab: Screen {
        switch self {
        case .now: return .now
        case .journal: return .journal
        case .clock, .ladder, .lens, .wave, .sequence, .nuclide: return .clock
        case .settings, .hub, .alarms, .device: return .settings
        case .boards, .board, .instrument: return .boards
        }
    }

    /// Whether the screen is one of the five round CLOCK's pentagon.
    var isOfPentagon: Bool { Screen.pentagon.contains(self) }

    /// The key that opens the screen on a Mac with ⌘ held; `nil` for HUB,
    /// ALARMS and DEVICE, which are opened from SETTINGS, and for the pages BOARDS opens.
    var key: Character? {
        switch self {
        case .now: return "1"
        case .journal: return "2"
        case .clock: return "3"
        case .ladder: return "4"
        case .lens: return "5"
        case .wave: return "6"
        case .sequence: return "7"
        case .nuclide: return "8"
        case .boards: return "9"
        case .settings: return ","
        case .hub, .alarms, .device, .board, .instrument: return nil
        }
    }

    /// The Mac's hover hint on its sigil: what the screen is, and its key.
    /// Fractonica words only (it is shown in pure mode too).
    var hint: String {
        let what: String
        switch self {
        case .now: what = "Now: the instrument at the moment shown"
        case .ladder: what = "Ladder: the spectral catalogue of all 63 rungs"
        case .lens: what = "Lens: everything about one rung"
        case .wave: what = "Wave: the timeline, to move through time"
        case .sequence: what = "Sequence: the names of a Nuclide's Helions, in a circle"
        case .nuclide: what = "Nuclide: the phase of a Nuclide on its flower"
        case .journal: what = "Journal: what was written down, each entry at its moment"
        case .hub: what = "Hub: the link to the hub that keeps the records"
        case .clock: what = "Clock: the ladder, the lens, the wave, the sequence and the Nuclide"
        case .settings: what = "Settings: the hub, the alarms and what this device lends"
        case .alarms: what = "Alarms: a ring before each node of a Helion"
        case .device: what = "Device: what this one lends its hub, each with its switch"
        case .boards: what = "Boards: the devices the hub keeps, and what each one has"
        case .board: what = "Board: one device and its instruments"
        case .instrument: what = "Instrument: the values and the commands of one part of a board"
        }
        return key.map { "\(what) (⌘\($0))" } ?? what
    }
}

/// What the NUCLIDE screen's figure shows (a tap on it turns to the other;
/// the owner, 2026-12-15): the Nuclide's flower, or the Earth's path through
/// the Moon's frame of 8 × 8 cells over the running Nuclide (SPEC §19.1),
/// its cell lit.
enum NuclideFigure: String, CaseIterable, Sendable {
    case flower, earth

    /// The other one.
    var other: NuclideFigure { self == .flower ? .earth : .flower }
}

/// What NOW shows at the instrument's centre: the Earth seen from the Moon
/// (SPEC §19, the core's rasters), whole or as one disc of the core's mirror
/// pair (`frc_raster_mirror`: the upper disc is the Earth's left half beside
/// its mirror image, the lower its right half beside its own). A tap on it
/// shows the next (the owner, 2026-12-15).
enum CentreEarth: Int, CaseIterable, Sendable {
    case whole, leftHalf, rightHalf

    /// The one after this, round the three.
    var next: CentreEarth {
        let all = CentreEarth.allCases
        return all[(all.firstIndex(of: self)! + 1) % all.count]
    }

    /// What assistive technology says it shows.
    var spoken: String {
        switch self {
        case .whole: return "whole"
        case .leftHalf: return "left half beside its mirror image"
        case .rightHalf: return "right half beside its mirror image"
        }
    }
}

/// Pure shows only Fractonica; Earth adds the Gregorian translation where
/// DESIGN.md §9 says, led by the Earth sign.
enum DisplayMode: String, CaseIterable, Sendable {
    case pure, earth

    /// `PURE`, `EARTH`: the label of the toggle.
    var word: String { rawValue.uppercased() }
    var toggled: DisplayMode { self == .pure ? .earth : .pure }
}

/// The two arrangements of DESIGN.md §7. Every screen is drawn in the design
/// space of its class and scaled as a whole (see `Design/DesignSpace.swift`).
enum LayoutClass: String, CaseIterable, Sendable {
    /// 393 × 852, safe areas included (59 top, 34 bottom).
    case phone
    /// 1280 × 800: left rail, instrument, right column. A wide Mac window, an iPad.
    case desktop

    /// The size the design was drawn at, in points.
    var designSize: CGSize {
        switch self {
        case .phone: return CGSize(width: 393, height: 852)
        case .desktop: return CGSize(width: 1280, height: 800)
        }
    }

    /// The safe bands the design itself keeps at its top and bottom: the
    /// phone design is an iPhone 16 Pro's screen, status bar and home
    /// indicator included; the desktop design has none.
    var safeBands: (top: CGFloat, bottom: CGFloat) {
        switch self {
        case .phone: return (59, 34)
        case .desktop: return (0, 0)
        }
    }

    /// The arrangement for a view of `size` (DESIGN.md §7).
    /// - iOS: an iPad full screen, in either orientation, or in a wide part
    ///   of Split View, is the desktop ("on iPad use the desktop
    ///   arrangement"): any view 700 pt wide or more. Anything narrower (a
    ///   phone, which is portrait only, or a narrow split of an iPad) is the
    ///   phone arrangement.
    /// - Mac: a window wider than tall (by 15 %) and at least 700 pt wide is
    ///   the desktop; a narrow or tall window (half of a laptop's screen)
    ///   gets the phone arrangement, a column that fits it.
    static func fitting(_ size: CGSize) -> LayoutClass {
        #if os(macOS)
        return size.width >= size.height * 1.15 && size.width >= 700 ? .desktop : .phone
        #else
        return size.width >= 700 ? .desktop : .phone
        #endif
    }
}
