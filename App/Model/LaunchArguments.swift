import Foundation
import FractonicaKit

/// The launch arguments that pin the app's state for tests, screenshots and
/// snapshots. Everything is optional; with none the app is the live clock.
///
///     --t <unix seconds>     freezes time at that instant (SPEC vector A: 1791460800)
///     --cursor <unix seconds> a scrubbed cursor: the moment shown, away from now (clamped to the catalogue)
///     --mode pure|earth
///     --screen now|journal|clock|boards|settings, one of CLOCK's five (ladder|lens|wave|sequence|nuclide), hub, alarms,
///                            standby, device, board or instrument
///     --focus <level>        0...13 (level, not depth: the Helion is 6)
///     --rung <level>         0...62: the rung the lens inspects and the ladder is turned to
///     --figure flower|earth  what NUCLIDE's figure shows: the flower, or the Earth's path in the Moon's frame
///     --visual astrolabe|classic|terminal  how the app is built on screen (default for a pinned launch: astrolabe)
///     --theme astrolabe|basalt  the token table, whatever the visual
///     --layout phone|desktop forces the arrangement (otherwise chosen from the view's size)
///     --zone <identifier>    Earth-mode time zone, e.g. UTC or Europe/Paris (default: the device's)
///     --snapshot <directory> renders every screen to PNG files there and exits (App/Snapshot)
///     --snapshot-only <text> with --snapshot: only the pictures whose name has that in it
///     --icon <directory>     draws the app icon's master pictures there and exits (Tools/icon.sh)
///     --size <W>x<H>         a view size in points: the Mac window opens at it; with --snapshot the
///                            screens are rendered at that size (how the design fits another window)
///     --journal live|demo|empty  which journal is shown: the device's own, a made-up one kept in memory
///                            round the moment shown, or none. A launch that pins anything shows the
///                            made-up one unless told otherwise, so a test never reads or writes the
///                            person's journal
///     --alarms off|on|system  the alarms at Helion nodes: off, shown switched on with a queue kept in
///                            memory, or the system's own notifications. A launch that pins anything
///                            has them in memory unless `system` is asked for: it never rings and
///                            never asks the person for anything
///     --boards off|demo      which boards are shown: none, or made-up ones kept in memory. A launch that
///                            pins anything has none, and the made-up ones when it opens a screen of
///                            BOARDS; with `--journal-home` they are the hub's that journal is paired with
///     --live made|shown      what stands behind the instruments of DEVICE: made pictures and a tone, sent to
///                            the hub as the phone's own are (a simulator has no camera), or all three shown
///                            as live with nothing sent. A launch that pins anything never uses the
///                            device's own cameras and microphone
///     --screen-page <address> with `--boards demo`: the page that is the screen of DEVICE, in the place of a hub's
///     --story-film <movie>   a movie file that stands in for the camera when a story is filmed (a
///                            simulator has no camera): pressing the record button "films" it. The file
///                            is copied first and stays where it is
///     --call ring            the next node after the moment shown rings as the app opens, without a sound: the
///                            cameras are the movie of `--story-film`, or none
///     --call count           the same, in standby: the countdown to its film begins as the app opens, the film
///                            follows, and then the screen saver comes
///     --standby on|off       STANDBY shown switched on or off, also where nothing can film; it captures nothing
///     --saver <variant>      the screen saver stands there as the app opens: ring, reading, earths, flower, sky,
///                            glyphs, one of them alone, or `on`, all in their turn
///     --journal-home <folder> keeps the journal (records, files, the hub's token) in that folder
///                            instead of the app's own: with it the journal is the live one
///
/// When any of them is present nothing is written back to the preferences, so
/// a test launch never changes what the user sees next time.
struct LaunchArguments: Equatable, Sendable {
    var frozenInstant: Instant?
    /// A scrubbed cursor to start with (snapshots of time travel).
    var cursor: Instant?
    var mode: DisplayMode?
    var screen: Screen?
    var focus: Level?
    /// The rung of interest (lens, ladder): any of the 63 levels.
    var rung: Level?
    /// NUCLIDE's figure.
    var figure: NuclideFigure?
    var visual: Visual?
    var themeName: String?
    var layout: LayoutClass?
    var timeZone: TimeZone?
    var snapshotDirectory: String?
    /// Only the pictures whose name has this in it.
    var snapshotOnly: String?
    /// A view size of the caller's own, in points: the Mac window opens at
    /// it, and snapshot mode renders the screens at it instead of its set.
    var size: CGSize?
    /// Where to draw the app icon's master pictures (Tools/icon.sh).
    var iconDirectory: String?
    /// Which journal is shown: `live`, `demo` or `empty`.
    var journal: String?
    /// A folder of the caller's own for the live journal.
    var journalHome: String?
    /// How the alarms stand: `off`, `on` (shown switched on, in memory) or
    /// `system` (the system's own notifications, on a pinned launch too).
    var alarms: String?
    /// Which boards are shown: `off` or `demo`.
    var boards: String?
    /// What stands behind the instruments the app lends: `made` or `shown`.
    var live: String?
    /// A page in the place of the hub's, for the screen that is lent to it.
    var screenPage: String?
    /// A movie that stands in for the camera when a story is filmed: for a
    /// simulator, which has none.
    var storyFilm: String?
    /// The next node rings at launch, `ring`, or is captured, `count`.
    var call: String?
    /// How STANDBY is shown: `on` or `off`.
    var standby: String?
    /// The screen saver at launch: `on`, or one variant alone.
    var saver: String?

    /// No pins: the live clock with the user's preferences.
    static let none = LaunchArguments()

    /// The arguments this process was started with.
    static var current: LaunchArguments { LaunchArguments(ProcessInfo.processInfo.arguments) }

    /// Whether the launch pins anything (then preferences are left alone).
    var pinsState: Bool { self != .none }

    init() {}

    /// Reads `--name value` pairs; unknown names and malformed values are
    /// ignored (Xcode and XCTest pass arguments of their own).
    init(_ arguments: [String]) {
        var index = arguments.startIndex
        while index < arguments.endIndex {
            let name = arguments[index]
            let value: String? = arguments.index(after: index) < arguments.endIndex
                ? arguments[arguments.index(after: index)] : nil
            index = arguments.index(after: index)
            guard name.hasPrefix("--"), let value else { continue }
            switch name {
            case "--t":
                frozenInstant = Int64(value).flatMap(Instant.init(unixSeconds:))
            case "--cursor":
                cursor = Int64(value).flatMap(Instant.init(unixSeconds:))
            case "--mode":
                mode = DisplayMode(rawValue: value.lowercased())
            case "--screen":
                screen = Screen(rawValue: value.lowercased())
            case "--focus":
                focus = Int(value).flatMap(Level.init).map(AppModel.focusable)
            case "--rung":
                rung = Int(value).flatMap(Level.init)
            case "--figure":
                figure = NuclideFigure(rawValue: value.lowercased())
            case "--visual":
                visual = Visual(rawValue: value.lowercased())
            case "--theme":
                themeName = value.lowercased()
            case "--layout":
                layout = LayoutClass(rawValue: value.lowercased())
            case "--zone":
                timeZone = TimeZone(identifier: value)
            case "--snapshot":
                snapshotDirectory = value
            case "--snapshot-only":
                snapshotOnly = value
            case "--icon":
                iconDirectory = value
            case "--journal":
                journal = ["live", "demo", "empty"].contains(value.lowercased()) ? value.lowercased() : nil
            case "--journal-home":
                journalHome = value
            case "--screen-page":
                screenPage = value
            case "--story-film":
                storyFilm = value
            case "--call":
                call = ["ring", "count"].contains(value.lowercased()) ? value.lowercased() : nil
            case "--standby":
                standby = ["on", "off"].contains(value.lowercased()) ? value.lowercased() : nil
            case "--saver":
                saver = value.lowercased() == "on" || SaverVariant(rawValue: value.lowercased()) != nil ? value.lowercased() : nil
            case "--boards":
                boards = ["off", "demo"].contains(value.lowercased()) ? value.lowercased() : nil
            case "--live":
                live = ["made", "shown"].contains(value.lowercased()) ? value.lowercased() : nil
            case "--alarms":
                alarms = ["off", "on", "system"].contains(value.lowercased()) ? value.lowercased() : nil
            case "--size":
                let parts = value.lowercased().split(separator: "x").compactMap { Double($0) }
                if parts.count == 2, parts[0] >= 100, parts[1] >= 100 {
                    size = CGSize(width: parts[0], height: parts[1])
                }
            default:
                continue
            }
            index = arguments.index(after: index)
        }
    }
}
