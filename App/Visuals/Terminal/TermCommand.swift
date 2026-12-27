import Foundation
import FractonicaKit

/// The terminal's language: what a typed line, or a pressed key, asks for.
enum TermCommand: Equatable, Sendable {
    case open(Screen)
    case lens(Level?)
    case focus(Level?)
    /// Finer (+1) or coarser (−1), as the arrow keys.
    case step(Int)
    /// One term of the stamp by whole units.
    case stamp(FractonicaKit.Unit, Int)
    /// To the threshold before (−1) or after (+1).
    case threshold(Int)
    case go(String)
    case home, back, help, turn, stop
    case mode(DisplayMode?)
    case visual(Visual)
    case new, film, edit, delete, yes, close
    case read(String)
    case find(String)
    case show(JournalModel.Showing)
    case nothing
    /// Not a command, or one that lacks what it needs: what to say.
    case unknown(String)

    /// What `help` shows.
    static let list: [(name: String, what: String)] = [
        ("now log clock boards set", "the pages"), ("ladder lens wave seq nuclide", "the clock's"), ("hub alarms standby device", "what set holds"),
        ("lens η", "look at a rung"), ("focus η", "turn to a level"), ("+  -", "finer, coarser"), ("next  prev", "to a threshold"),
        ("step ι 3", "move by a term"), ("go 34h 29i", "go to a moment"), ("home", "back to now"), ("pure  earth", "the mode"),
        ("turn", "the Earth's halves"), ("new  film", "write, film"), ("find words", "search the log"), ("feed all|journal|boards", "whose entries"),
        ("stop", "end what is live"), ("visual classic", "another visual"), ("back", "a step back"),
    ]

    private static let pages: [String: Screen] = {
        var pages = Dictionary(uniqueKeysWithValues: Screen.allCases.map { ($0.rawValue, $0) })
        pages["log"] = .journal
        pages["seq"] = .sequence
        pages["set"] = .settings
        // These two show what was chosen on the page before them.
        pages["board"] = nil
        pages["instrument"] = nil
        return pages
    }()

    static func parse(_ line: String) -> TermCommand {
        let line = line.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = line.split(separator: " ", maxSplits: 1).map(String.init)
        guard let word = parts.first?.lowercased() else { return .nothing }
        let rest = parts.count > 1 ? parts[1].trimmingCharacters(in: .whitespaces) : ""
        switch word {
        case "lens":
            guard !rest.isEmpty else { return .lens(nil) }
            return level(rest).map { .lens($0) } ?? .unknown("NO SUCH RUNG: \(rest)")
        case "focus":
            guard !rest.isEmpty else { return .focus(nil) }
            return level(rest).map { .focus($0) } ?? .unknown("NO SUCH LEVEL: \(rest)")
        case "+", "finer": return .step(1)
        case "-", "coarser": return .step(-1)
        case "next": return .threshold(1)
        case "prev": return .threshold(-1)
        case "step":
            let words = rest.split(separator: " ").map(String.init)
            guard let name = words.first, let unit = level(name)?.unit, let count = words.count > 1 ? Int(words[1]) : 1 else {
                return .unknown("STEP WHAT? step ι 3")
            }
            return .stamp(unit, count)
        case "go": return rest.isEmpty ? .unknown("GO WHERE? go 34h 29i") : .go(rest)
        case "home": return .home
        case "back", "..": return .back
        case "help", "?": return .help
        case "turn": return .turn
        case "stop": return .stop
        case "mode": return .mode(nil)
        case "pure": return .mode(.pure)
        case "earth": return .mode(.earth)
        case "visual":
            return Visual(rawValue: rest.lowercased()).map { .visual($0) } ?? .unknown("VISUALS: " + Visual.allCases.map(\.rawValue).joined(separator: " "))
        case "new": return .new
        case "film": return .film
        case "edit": return .edit
        case "delete": return .delete
        case "yes": return .yes
        case "close": return .close
        case "read": return rest.isEmpty ? .unknown("READ WHAT? PRESS AN ENTRY") : .read(rest)
        case "find": return .find(rest)
        case "feed":
            return JournalModel.Showing(rawValue: rest.lowercased()).map { .show($0) } ?? .unknown("FEED: all journal boards")
        default:
            return pages[word].map { .open($0) } ?? .unknown("UNKNOWN COMMAND: \(word). TYPE help")
        }
    }

    /// A rung by its number, its letter (`η`, `ζ1`), the ASCII of it (`h`), or its name (`helion`).
    static func level(_ text: String) -> Level? {
        if let index = Int(text) { return Level(index) }
        let text = text.lowercased()
        return Level.all.first {
            $0.name == text || Fractonica.ascii($0.name).lowercased() == text || $0.word.lowercased() == text || $0.unit?.name.lowercased() == text
        }
    }
}

/// The terminal's prompt: what is being typed, what was last said, and what
/// a command does. It outlives the pages, as a session does.
@MainActor
@Observable
final class TerminalShell {
    var input = ""
    /// The command before, and what came of it.
    private(set) var last = ""
    private(set) var said = ""
    /// HELP stands over the page until the next command.
    private(set) var helps = false
    /// What is open over the log.
    let desk = JournalDesk()
    /// The entry `delete` was asked for, until `yes` or anything else.
    private var asked: String?

    func submit(_ model: AppModel) {
        let line = input
        input = ""
        run(line, model)
    }

    func run(_ line: String, _ model: AppModel) {
        let command = TermCommand.parse(line)
        let deletes = asked
        (last, said, helps, asked) = (line, "", false, nil)
        switch command {
        case .nothing: last = ""
        case .open(let screen):
            if screen == .boards, !model.fleet.showsTab { return say("NO BOARDS: NO HUB SHOWS THEM") }
            if screen == .journal { desk.opened = nil }
            model.screen = screen
        case .lens(let level): model.openLens(on: level ?? model.lensLevel)
        case .focus(let level):
            let level = level ?? model.lensLevel
            guard AppModel.focusRange.contains(level.index) else { return say("\(level.name) HAS NO RING") }
            model.setFocus(level)
            say("TURNED TO \(level.name)")
        case .step(let steps): model.step(by: steps)
        case .stamp(let unit, let count):
            if !model.step(.unit(unit), by: count) { say("OUT OF CATALOGUE") }
        case .threshold(let direction): model.stepThreshold(by: direction)
        case .go(let text): go(text, model)
        case .home: model.returnToNow()
        case .back:
            if model.screen == .journal, desk.opened != nil { desk.opened = nil } else { model.goBack() }
        case .help: helps = true
        case .turn: model.showNextCentreEarth()
        case .stop: model.live.stop()
        case .mode(let mode): model.setMode(mode ?? model.mode.toggled)
        case .visual(let visual): model.setVisual(visual)
        case .new:
            model.screen = .journal
            desk.draft = EntryDraft()
        case .film:
            guard StoryFilming.isOffered(model) else { return say("NO CAMERA HERE") }
            model.screen = .journal
            desk.filming = StoryStart()
        case .read(let id):
            model.screen = .journal
            desk.opened = id
        case .close: desk.opened = nil
        case .edit:
            guard let entry = opened(model) else { return say("NO ENTRY IS OPEN") }
            guard entry.canEdit, entry.canDelete else { return say("THE HUB WROTE THIS ENTRY") }
            desk.edit(entry)
        case .delete:
            guard let entry = opened(model) else { return say("NO ENTRY IS OPEN") }
            guard entry.canDelete else { return say("THE HUB WROTE THIS ENTRY") }
            asked = entry.id
            say("DELETE HERE AND ON THE HUB? yes")
        case .yes:
            guard let deletes, let entry = opened(model), entry.id == deletes else { return say("NOTHING WAS ASKED") }
            desk.delete(entry, model)
            say("DELETED")
        case .find(let words):
            model.screen = .journal
            desk.opened = nil
            model.journal.search = words
        case .show(let showing):
            model.screen = .journal
            desk.opened = nil
            model.journal.showing = showing
        case .unknown(let words): say(words)
        }
    }

    /// Whether `delete` waits for its `yes`.
    var asks: Bool { asked != nil }

    private func say(_ words: String) { said = words }

    func opened(_ model: AppModel) -> EntryReading? {
        model.journal.entry(desk.opened).map {
            EntryReading.read($0, client: model.journal.status.link?.client, clock: model.clock, mode: model.mode, zone: model.timeZone)
        }
    }

    private func go(_ text: String, _ model: AppModel) {
        switch GoTo.resolve(text, clock: model.clock, at: model.instant, earthZone: model.mode == .earth ? model.timeZone : nil) {
        case .moment(let instant): model.scrub(to: instant)
        case .outOfCatalogue(let nearest):
            model.scrub(to: nearest)
            say("OUT OF CATALOGUE")
        case .unreadable: say("NOT A MOMENT: \(text)")
        }
    }
}
