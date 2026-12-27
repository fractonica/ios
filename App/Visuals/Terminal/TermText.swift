import SwiftUI

/// How a run of characters is lit.
enum TermTone: Sendable {
    case dim, plain, bright
    /// Dark on light: a bar, a chosen line.
    case inverse
    /// The Sun's, the one red, and the Earth translations'.
    case sun, red, earth
}

/// Characters lit one way. A span with a command is pressed: pressing it is
/// typing that command.
struct TermSpan: Equatable, Sendable {
    var text: String
    var tone = TermTone.plain
    var command: String?

    init(_ text: String, _ tone: TermTone = .plain, command: String? = nil) {
        (self.text, self.tone, self.command) = (text, tone, command)
    }
}

/// One line of the terminal. Everything it shows is text laid out in
/// columns, so a page is a pure function from readings to lines
/// (``TermPrograms``) and is tested as text.
struct TermLine: Equatable, Sendable {
    var spans: [TermSpan]
    /// What pressing the whole line types.
    var command: String?
    /// The page opens with this line in sight.
    var isHere = false
    /// Drawn with characters: not read out letter by letter.
    var isPicture = false

    init(_ spans: [TermSpan], command: String? = nil, isHere: Bool = false, isPicture: Bool = false) {
        (self.spans, self.command, self.isHere, self.isPicture) = (spans, command, isHere, isPicture)
    }

    init(_ text: String = "", _ tone: TermTone = .plain, command: String? = nil) {
        self.init(text.isEmpty ? [] : [TermSpan(text, tone)], command: command)
    }

    var text: String { spans.map(\.text).joined() }

    /// A line of a picture is pressed with the lines round it, so it needs no more room.
    var isPressed: Bool { !isPicture && (command != nil || spans.contains { $0.command != nil }) }

    /// An entry's words without the marks of their Markdown.
    static func plain(_ text: String) -> String {
        let options = AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        return (try? AttributedString(markdown: text, options: options)).map { String($0.characters) } ?? text
    }

    // MARK: Laying out in columns

    /// `Peak ............ 6ι 16λ`: what it is, dots, how it stands.
    static func row(_ label: String, _ value: String, _ columns: Int, _ tone: TermTone = .bright, command: String? = nil) -> TermLine {
        let label = String(label.prefix(max(columns - 4, 1)))
        let room = columns - label.count - 2
        // A value that does not fit beside its name is cut, never wrapped.
        let value = value.count > room ? String(value.prefix(max(room - 1, 1))) + "…" : value
        let dots = String(repeating: ".", count: max(room - value.count, 0))
        return TermLine([TermSpan(label), TermSpan(" \(dots) ", .dim), TermSpan(value, tone)], command: command)
    }

    /// `── NEXT ─────────`.
    static func rule(_ title: String = "", _ columns: Int) -> TermLine {
        let head = title.isEmpty ? "" : "── "
        let tail = title.isEmpty ? "" : " "
        let rest = max(columns - head.count - title.count - tail.count, 0)
        return TermLine([TermSpan(head, .dim), TermSpan(title, .plain), TermSpan(tail + String(repeating: "─", count: rest), .dim)])
    }

    func centred(_ columns: Int) -> TermLine {
        var line = self
        line.spans.insert(TermSpan(String(repeating: " ", count: max((columns - text.count) / 2, 0))), at: 0)
        return line
    }

    /// Words over as many lines as they need, broken at spaces; a word longer
    /// than a line is cut across lines.
    static func wrapped(_ text: String, _ columns: Int, _ tone: TermTone = .plain) -> [TermLine] {
        guard columns > 0 else { return [] }
        return text.components(separatedBy: "\n").flatMap { paragraph -> [TermLine] in
            var lines: [String] = [], line = ""
            for word in paragraph.split(separator: " ") {
                var word = String(word)
                if !line.isEmpty, line.count + 1 + word.count <= columns {
                    line += " " + word
                    continue
                }
                if !line.isEmpty { lines.append(line) }
                while word.count > columns {
                    lines.append(String(word.prefix(columns)))
                    word = String(word.dropFirst(columns))
                }
                line = word
            }
            lines.append(line)
            return lines.map { TermLine($0, tone) }
        }
    }
}

/// Pictures made of characters.
enum TermPicture {
    /// How far a cycle has run: `[██████░░░░░]`. A drawing, never a number.
    static func bar(_ part: Double, _ columns: Int) -> String {
        let room = max(columns - 2, 1)
        let lit = min(max(Int(part * Double(room)), 0), room)
        return "[" + String(repeating: "█", count: lit) + String(repeating: "░", count: room - lit) + "]"
    }

    /// Digits five lines tall. The two letters are the ones the date's finer
    /// terms end with; any other character is set on the last line as it is.
    private static let shapes: [Character: [String]] = [
        "0": ["███", "█ █", "█ █", "█ █", "███"], "1": [" █ ", "██ ", " █ ", " █ ", "███"],
        "2": ["███", "  █", "███", "█  ", "███"], "3": ["███", "  █", "███", "  █", "███"],
        "4": ["█ █", "█ █", "███", "  █", "  █"], "5": ["███", "█  ", "███", "  █", "███"],
        "6": ["███", "█  ", "███", "█ █", "███"], "7": ["███", "  █", "  █", "  █", "  █"],
        "8": ["███", "█ █", "███", "█ █", "███"], "9": ["███", "█ █", "███", "  █", "███"],
        "η": ["   ", "██ ", "█ █", "█ █", "  █"], "ι": ["  ", "█ ", "█ ", "█ ", "██"],
        " ": ["  ", "  ", "  ", "  ", "  "],
    ]

    static func large(_ text: String) -> [String] {
        (0 ..< 5).map { row in
            text.map { shapes[$0]?[row] ?? (row == 4 ? String($0) : " ") }.joined(separator: " ")
        }
    }
}

/// Lines on the screen, each as tall as a character cell; one that is
/// pressed is given more room for a finger.
struct TermText: View {
    @Environment(\.theme) private var theme
    let lines: [TermLine]
    let size: CGFloat
    let run: (String) -> Void

    /// A pressed line's height, in character cells.
    private static let pressed: CGFloat = 1.75

    var body: some View {
        ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
            row(line)
                .frame(height: size * TermFace.leading * (line.isPressed ? TermText.pressed : 1), alignment: .leading)
                .id(index)
        }
    }

    @ViewBuilder private func row(_ line: TermLine) -> some View {
        if let command = line.command {
            Button { run(command) } label: {
                set(line.spans).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(TermText.spoken(line))
            .accessibilityIdentifier("term.\(command)")
            .accessibilityHidden(line.isPicture)
        } else if line.spans.contains(where: { $0.command != nil }) {
            HStack(spacing: 0) {
                ForEach(Array(line.spans.enumerated()), id: \.offset) { _, span in
                    if let command = span.command {
                        Button { run(command) } label: { set([span]).frame(maxHeight: .infinity).contentShape(Rectangle()) }
                            .buttonStyle(.plain)
                            .accessibilityLabel(command)
                            .accessibilityIdentifier("term.\(command)")
                    } else {
                        set([span])
                    }
                }
            }
        } else {
            set(line.spans)
                .accessibilityLabel(TermText.spoken(line))
                .accessibilityHidden(line.isPicture || line.text.isEmpty)
        }
    }

    private func set(_ spans: [TermSpan]) -> some View {
        Text(TermText.lit(spans, theme.palette)).font(TermFace.font(size)).lineLimit(1).fixedSize()
    }

    static func lit(_ spans: [TermSpan], _ palette: Palette) -> AttributedString {
        spans.reduce(into: AttributedString()) { whole, span in
            var run = AttributedString(span.text)
            switch span.tone {
            case .dim: run.foregroundColor = palette.etch3
            case .plain: run.foregroundColor = palette.ash
            case .bright: run.foregroundColor = palette.bone
            case .inverse:
                run.foregroundColor = palette.void
                run.backgroundColor = palette.bone
            case .sun: run.foregroundColor = palette.sol
            case .red: run.foregroundColor = palette.hAlpha
            case .earth: run.foregroundColor = palette.earth
            }
            whole += run
        }
    }

    /// The line without the dots and rules it is laid out with.
    static func spoken(_ line: TermLine) -> String {
        line.spans.map(\.text).joined()
            .replacingOccurrences(of: "[.─│░█\\[\\]]{2,}", with: ", ", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: " ,"))
    }
}
