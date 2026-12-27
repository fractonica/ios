import SwiftUI

/// How the whole app is built on screen (the owner, 2026-12-26: "switch
/// between visuals, but not just color tint - structurally different").
///
/// A visual is more than a ``Theme``: it has its own pages, its own way of
/// getting about and its own controls (docs/design/visuals.md). What it does
/// NOT have is words or numbers of its own: every visual shows the same
/// readings (`Model/Readings`) of the same ``AppModel``, so a moment, a mode,
/// a rung or an entry chosen in one is what the next one shows.
///
/// What covers the app (a story being filmed or played, a call, a camera's
/// picture, the hub's screen) looks the same in all of them:
/// ``AppModel/coverTheme``.
enum Visual: String, CaseIterable, Sendable {
    /// The instrument: engraving drawn in design coordinates.
    case astrolabe
    /// The first iPhones: bars, grouped tables, wheels, a springboard.
    case classic
    /// A character terminal: lines of text, a prompt, function keys.
    case terminal
    /// The installed system's own controls and nothing drawn.
    case vanilla
    /// A dossier: typed sheets in a folder with index tabs.
    case paper

    var word: String { rawValue.uppercased() }

    /// The token table its pages, and the instrument's pages it carries, are set with.
    var theme: Theme {
        switch self {
        case .astrolabe: return .astrolabe
        case .classic: return .classic
        case .terminal: return .terminal
        case .vanilla: return .vanilla
        case .paper: return .paper
        }
    }
}

/// One of the app's screens as the visual in force builds it, and the
/// navigation that stands over it.
struct VisualPage: View {
    @Environment(AppModel.self) private var model
    let screen: Screen

    var body: some View {
        switch model.visual {
        case .astrolabe: InstrumentPages(screen: screen)
        case .classic: ClassicPages(screen: screen)
        case .terminal: TerminalPages(screen: screen)
        // The system's tabs and stacks hold the pages themselves (`RootView`).
        case .vanilla: EmptyView()
        case .paper: PaperPages(screen: screen)
        }
    }
}

struct VisualChrome: View {
    @Environment(AppModel.self) private var model
    /// How far a swipe back has moved the screen in front.
    var travel: CGFloat = 0

    var body: some View {
        switch model.visual {
        case .astrolabe:
            NavigationChrome(travel: travel)
            ReturnMark()
            LiveMark()
        case .classic: ClassicTabBar()
        case .terminal: TerminalDesk()
        case .vanilla: EmptyView()
        case .paper: PaperTabs()
        }
    }
}

/// The instrument's own pages: the visual the app was designed in. The other
/// visuals carry some of them as they are, in their own tokens
/// (``CarriedPage``).
struct InstrumentPages: View {
    let screen: Screen

    var body: some View {
        switch screen {
        case .now: NowScreen()
        case .ladder: LadderScreen()
        case .lens: LensScreen()
        case .wave: WaveScreen()
        case .sequence: SequenceScreen()
        case .nuclide: NuclideScreen()
        case .journal: JournalScreen()
        case .hub: HubScreen()
        case .alarms: AlarmsScreen()
        case .standby: StandbyScreen()
        case .device: DeviceScreen()
        case .clock: ClockScreen()
        case .settings: SettingsScreen()
        case .boards: BoardsScreen(depth: 0)
        case .board: BoardsScreen(depth: 1)
        case .instrument: BoardsScreen(depth: 2)
        }
    }
}

/// A page of the instrument between another visual's bars: the forms of HUB,
/// ALARMS, STANDBY and DEVICE and the pages of BOARDS, which the other visuals do not
/// build themselves yet.
///
/// On the phone the page keeps its scale and is moved so that the design's
/// head (the screen's name, which the bar says) ends at the bar's foot. A
/// window is wide and low, so there the whole design is fitted between the bars.
struct CarriedPage: View {
    @Environment(\.designSpace) private var space
    let screen: Screen
    /// The heights the visual's bars take, view points.
    let top: CGFloat
    let bottom: CGFloat

    /// Where the design's head ends: the content of every carried page begins under it.
    nonisolated static let head: CGFloat = 100

    var body: some View {
        Group { page }.environment(\.isCarried, true)
    }

    @ViewBuilder private var page: some View {
        if space.layout == .phone {
            InstrumentPages(screen: screen)
                .offset(y: top - space.viewRect(CGRect(x: 0, y: CarriedPage.head, width: 0, height: 0)).minY)
        } else {
            let size = CGSize(width: space.viewSize.width, height: max(space.viewSize.height - top - bottom, 1))
            InstrumentPages(screen: screen)
                .environment(\.designSpace, DesignSpace(viewSize: size, layout: space.layout))
                .frame(width: size.width, height: size.height)
                .clipped()
                .padding(.top, top)
                .frame(maxHeight: .infinity, alignment: .top)
        }
    }
}

extension EnvironmentValues {
    /// Whether the page stands between another visual's bars (``CarriedPage``).
    @Entry var isCarried = false
}

extension View {
    /// The instrument's own way back: another visual that carries the page has one.
    func instrumentsWayBack() -> some View { modifier(InstrumentsWayBack()) }
}

private struct InstrumentsWayBack: ViewModifier {
    @Environment(\.isCarried) private var isCarried

    func body(content: Content) -> some View { content.opacity(isCarried ? 0 : 1) }
}
