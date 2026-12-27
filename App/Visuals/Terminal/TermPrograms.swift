import Foundation
import FractonicaKit

/// What a page of the terminal is made from: the moment, the level, and how
/// many columns there are. `zone` is Earth mode's; `nil` in pure mode, and
/// then no Earth text is built.
struct TermContext {
    let clock: Catalogue
    let instant: Instant
    let focus: Level
    let rung: Level
    let zone: TimeZone?
    let columns: Int
}

/// The terminal's pages: each reads what the instrument's page of that name
/// reads (`Model/Readings`) and sets it in lines. No words or numbers of
/// their own, no view: a page is text.
enum TermPrograms {
    typealias Unit = FractonicaKit.Unit

    // MARK: NOW

    static func now(_ context: TermContext, picture: CentreEarth = .whole) -> [TermLine] {
        let columns = context.columns
        let reading = NowReading.read(context.clock, at: context.instant, focus: context.focus)
        guard let live = reading.live else { return [TermLine(), TermLine(reading.outOfCatalogue, .red)] }
        let earth = context.zone.map { NowEarth.read(reading, at: context.instant, zone: $0) }
        var lines = [TermLine()]
        lines += TermPicture.large(live.terms.dropFirst().prefix(2).joined(separator: " ")).map {
            var line = TermLine($0, .bright).centred(columns)
            line.isPicture = true
            return line
        }
        lines.append(TermLine())
        lines.append(TermLine(live.date.text(.letters, finest: .flavon), .bright).centred(columns))
        lines.append(TermLine([reading.pentad?.name, live.helionName, live.helionMeaning].compactMap { $0 }.filter { !$0.isEmpty }
            .joined(separator: " / ")).centred(columns))
        if let earth { lines.append(TermLine(Ink.earth(earth.dateLine), .earth).centred(columns)) }
        lines.append(TermLine())
        lines += TermGlobe.lines(context.clock, at: context.instant, picture: picture, columns: min(columns - 6, 44)).map {
            var line = TermLine($0, .plain).centred(columns)
            line.isPicture = true
            line.command = "turn"
            return line
        }
        lines.append(TermLine())
        // The level and what is nested in it, each with its bar.
        lines.append(.rule("RUNNING", columns))
        var level: Level? = context.focus
        for _ in 0 ..< 3 {
            guard let shown = level, shown.isClockLevel, let cycle = try? context.clock.cycle(shown, at: context.instant) else { break }
            let place = cycle.placeText
            let name = shown.name.padding(toLength: 3, withPad: " ", startingAt: 0)
            lines.append(TermLine([
                TermSpan(name, .bright), TermSpan(TermPicture.bar(cycle.phase.value, columns - 4 - 10)), TermSpan(" " + leading(place, 10), .bright),
            ]))
            level = shown.child
        }
        lines.append(.rule("NEXT", columns))
        for (index, next) in live.countdowns.enumerated() {
            lines.append(.row("\(next.level.name) \(next.threshold.quarter.name)", next.span, columns))
            if let earth, earth.countdownTimes.indices.contains(index) { lines.append(trailing(Ink.earth(earth.countdownTimes[index]), columns, .earth)) }
        }
        for (index, next) in live.upcoming.enumerated() {
            lines.append(.row("\(next.level?.name ?? "Sun") \(next.threshold.quarter.name)", next.span, columns, next.level == nil ? .sun : .bright))
            if let earth, earth.upcoming.indices.contains(index) { lines.append(trailing(Ink.earth(earth.upcoming[index]), columns, .earth)) }
        }
        if let octant = live.octant {
            lines.append(.rule("OCTANT", columns))
            lines.append(.row("Octant", octant.ordinal, columns))
            lines.append(.row("Phase", octant.phase, columns))
            lines.append(.row("Slip", octant.slip, columns))
        }
        return lines
    }

    // MARK: CLOCK

    static func clock(_ context: TermContext) -> [TermLine] {
        [TermLine(), TermLine("SELECT A PROGRAM", .bright), TermLine()] + Screen.pentagon.enumerated().map { index, screen in
            menu("\(index + 1)", screen.word, about(screen), context.columns, command: screen.rawValue)
        }
    }

    /// `1) LADDER ...... all 63 rungs`.
    static func menu(_ key: String, _ word: String, _ about: String, _ columns: Int, chosen: Bool = false, command: String) -> TermLine {
        var line = TermLine.row("\(key)) \(word)", about, columns, .plain, command: command)
        if chosen { line.spans[0].tone = .inverse } else { line.spans[0].tone = .bright }
        return line
    }

    static func about(_ screen: Screen) -> String {
        switch screen {
        case .ladder: return "all 63 rungs"
        case .lens: return "one rung"
        case .wave: return "through time"
        case .sequence: return "the names"
        case .nuclide: return "its phase"
        default: return ""
        }
    }

    // MARK: LADDER

    static func ladder(_ context: TermContext) -> [TermLine] {
        let reading = LadderReading.read(context.clock, at: context.instant, earth: context.zone != nil)
        var lines = [TermLine()], band: Band?
        for rung in reading.rungs {
            if rung.band != band {
                band = rung.band
                lines.append(.rule(rung.band.name.uppercased(), context.columns))
            }
            let here = rung.level == context.rung
            let name = "\(leading("\(rung.level.index)", 2)) \([rung.name, rung.unitName].compactMap { $0 }.joined(separator: " "))"
            // The longest wording of its size that leaves room for its name.
            let sizes = rung.sizeWordings, size = sizes.first { $0.count <= context.columns - name.count - 4 } ?? sizes.last ?? ""
            var line = TermLine.row(name, size, context.columns, command: "lens \(rung.level.index)")
            line.isHere = here
            if here { line.spans[0].tone = .inverse }
            if rung.isVisibleLight { line.spans[2].tone = .red }
            lines.append(line)
            if let earth = rung.earth { lines.append(trailing("\(earth.period) / \(earth.frequency)", context.columns, .earth)) }
        }
        return lines
    }

    // MARK: LENS

    static func lens(_ context: TermContext) -> [TermLine] {
        let columns = context.columns
        let reading = LensReading.read(context.clock, at: context.instant, level: context.rung, zone: context.zone)
        var lines = [TermLine(), TermLine([TermSpan(" \(reading.rung.name) ", .inverse), TermSpan(" \(reading.rung.level.title)", .bright)]),
                     TermLine(reading.ordinalLine), TermLine(reading.kindLine)]
        if let epithet = reading.epithet {
            lines.append(TermLine(epithet.text, epithet.tone == .sun ? .sun : epithet.tone == .visibleLight ? .red : .bright))
        }
        lines.append(TermLine())
        lines += TermLine.wrapped("\(reading.prefixLabel) = \(reading.prefix.first ?? "")", columns)
        lines.append(.rule("FACTS", columns))
        for row in reading.rows {
            if !row.pure.isEmpty { lines.append(.row(row.label, fitting(row.pure, columns - row.label.count - 3), columns)) }
            if !row.earth.isEmpty { lines.append(trailing(fitting(row.earth, columns), columns, .earth)) }
        }
        if let ring = reading.ring {
            lines.append(.rule("THRESHOLDS", columns))
            for row in ring.thresholds {
                lines.append(.row((row.isNext ? "> " : "  ") + row.quarter.name, row.span ?? "", columns, row.isNext ? .bright : .plain))
                if let earth = row.earth { lines.append(trailing(Ink.earth(earth), columns, .earth)) }
            }
        }
        lines.append(.rule(reading.travelTitle.uppercased(), columns))
        for medium in reading.media {
            lines.append(.row(medium.name, "\(medium.span) \(medium.word)", columns))
            if let earth = medium.earth { lines.append(trailing(earth, columns, .earth)) }
        }
        lines.append(.rule("LINEAGE", columns))
        lines += TermLine.wrapped(reading.lineage.map(\.name).joined(separator: " > "), columns)
        return lines
    }

    // MARK: WAVE

    static func wave(_ context: TermContext) -> [TermLine] {
        let columns = context.columns
        let reading = WaveReading.read(context.clock, at: context.instant, focus: context.focus, reach: 3, depth: 0)
        guard let live = reading.live else { return [TermLine(), TermLine(reading.outOfCatalogue, .red)] }
        let earth = context.zone.map { WaveEarth.read(reading, clock: context.clock, at: context.instant, zone: $0) }
        var lines = [TermLine(), TermLine([TermSpan(reading.title.uppercased(), .bright), TermSpan("  \(reading.madeOf)")])]
        lines += plot(live, columns)
        if let earth { lines.append(TermLine(Ink.earth(earth.dateLine), .earth).centred(columns)) }
        lines.append(.rule("STAMP", columns))
        for term in live.terms {
            let name = term.unit.name.lowercased()
            let label = "\(term.unit.name) ".padding(toLength: max(columns - 22, 10), withPad: ".", startingAt: 0)
            lines.append(TermLine([
                TermSpan(label, .plain), TermSpan(" "), TermSpan("[ - ]", .bright, command: "step \(name) -1"),
                TermSpan(term.text.padding(toLength: 10, withPad: " ", startingAt: 0).centredIn(10), .bright),
                TermSpan("[ + ]", .bright, command: "step \(name) 1"),
            ]))
        }
        lines.append(.rule("NEXT", columns))
        for (index, next) in live.upcoming.enumerated() {
            lines.append(.row("\(next.level?.name ?? "Sun") \(next.threshold.quarter.name)", next.span, columns, next.level == nil ? .sun : .bright))
            if let earth, earth.upcoming.indices.contains(index) { lines.append(trailing(Ink.earth(earth.upcoming[index]), columns, .earth)) }
        }
        return lines
    }

    /// The wave as it runs through the moment, which stands at the middle
    /// column, and the names of its cycles under where each begins.
    static func plot(_ live: WaveReading.Live, _ columns: Int) -> [TermLine] {
        let rows = 11, middle = columns / 2, width = Double(columns) / 1.8, phase = live.cycle.phase.value
        var grid = Array(repeating: Array(repeating: Character(" "), count: columns), count: rows)
        let first = Double(live.laps.first?.offset ?? 0), last = Double(live.laps.last?.offset ?? 0) + 1
        for column in 0 ..< columns { grid[rows / 2][column] = "·" }
        var names = Array(repeating: Character(" "), count: columns)
        for lap in live.laps {
            let column = middle + Int(((Double(lap.offset) - phase) * width).rounded())
            guard (0 ..< columns).contains(column) else { continue }
            for row in 0 ..< rows { grid[row][column] = "┊" }
            for (index, character) in lap.name.enumerated() where column + index < columns { names[column + index] = character }
        }
        for row in 0 ..< rows { grid[row][middle] = "│" }
        func row(_ at: Double) -> Int { min(max(Int(((1 - sin(2 * .pi * at)) / 2 * Double(rows - 1)).rounded()), 0), rows - 1) }
        // Four points a column, so that a steep part has no gaps.
        for step in 0 ..< columns * 4 {
            let along = phase + (Double(step) / 4 - Double(middle)) / width
            guard along >= first, along < last else { continue }
            grid[row(along)][step / 4] = "█"
        }
        let here = row(phase)
        return grid.enumerated().map { index, characters in
            guard index == here else { return TermLine([TermSpan(String(characters))], isPicture: true) }
            return TermLine([TermSpan(String(characters[..<middle])), TermSpan("@", .inverse), TermSpan(String(characters[(middle + 1)...]))], isPicture: true)
        } + [TermLine([TermSpan(String(names), .bright)], isPicture: true)]
    }

    // MARK: SEQUENCE

    static func sequence(_ context: TermContext) -> [TermLine] {
        let reading = SequenceReading.read(context.clock, at: context.instant)
        var lines = [TermLine()]
        for (index, entry) in reading.entries.enumerated() {
            if entry.opensGroup { lines.append(.rule("\(reading.groupLetter) \(entry.groupPlace)", context.columns)) }
            let here = index == reading.running
            var line = TermLine.row("\(leading(entry.term, 4)) \(entry.closing ?? entry.name)", entry.meaning, context.columns, .plain)
            line.spans[0].tone = here ? .inverse : entry.isClosing ? .red : .bright
            line.isHere = here
            lines.append(line)
            if here, let zone = context.zone {
                lines.append(trailing(Ink.earth(EarthText.when(entry.start, from: context.instant, zone: zone, seconds: false)), context.columns, .earth))
            }
        }
        return lines
    }

    // MARK: NUCLIDE

    static func nuclide(_ context: TermContext) -> [TermLine] {
        let columns = context.columns, reading = NuclideReading.read(context.clock, at: context.instant)
        var lines = [TermLine(), TermLine((0 ..< reading.stops).map { $0 == reading.stop ? "@" : "o" }.joined(separator: " "), .bright).centred(columns), TermLine()]
        for period in reading.periods {
            lines.append(TermLine([
                TermSpan("\(period.letter) ", .bright), TermSpan(TermPicture.bar(period.phase, columns - 12)), TermSpan(" " + leading(period.place, 9), .bright),
            ]))
        }
        if let sky = NuclideSky.read(context.clock, at: context.instant) {
            lines += [TermLine(), .rule("EARTH OVER THE MOON", columns)]
            lines += board(sky).map { spans in
                let width = spans.reduce(0) { $0 + $1.text.count }
                return TermLine([TermSpan(String(repeating: " ", count: max((columns - width) / 2, 0)))] + spans, isPicture: true)
            }
        }
        return lines
    }

    /// The Moon's frame as a board of cells: where the Earth has been in the
    /// Nuclide (`#`), where it will be (`.`), and where it is (`@`).
    private static func board(_ sky: NuclideSky) -> [[TermSpan]] {
        let cells = MoonFrame.cells
        let passed = Set(sky.path.prefix(sky.lastPassed + 1).map { $0.cell.index }), coming = Set(sky.path.dropFirst(sky.lastPassed + 1).map { $0.cell.index })
        let rule = Array(repeating: "───", count: cells)
        var lines = [[TermSpan("┌" + rule.joined(separator: "┬") + "┐", .dim)]]
        for row in 0 ..< cells {
            var line = [TermSpan("│", .dim)]
            for column in 0 ..< cells {
                let index = row * cells + column
                if index == sky.cell.index {
                    line.append(TermSpan(" @ ", .inverse))
                } else {
                    line.append(passed.contains(index) ? TermSpan(" # ", .bright) : TermSpan(coming.contains(index) ? " . " : "   "))
                }
                line.append(TermSpan("│", .dim))
            }
            lines.append(line)
            lines.append([TermSpan(row == cells - 1 ? "└" + rule.joined(separator: "┴") + "┘" : "├" + rule.joined(separator: "┼") + "┤", .dim)])
        }
        return lines
    }

    // MARK: JOURNAL

    static func journal(_ reading: JournalReading, columns: Int) -> [TermLine] {
        reading.sections.flatMap { section -> [TermLine] in
            var lines = [TermLine.rule([section.helion, section.name].filter { !$0.isEmpty }.joined(separator: " "), columns)]
            let bands = [section.nuclide, section.pentad].compactMap { $0 }.joined(separator: " / ")
            if !bands.isEmpty { lines.insert(TermLine(bands, .sun), at: 0) }
            if let earth = section.earth { lines.append(trailing(Ink.earth(earth), columns, .earth)) }
            for row in section.rows {
                let what = [row.emoji, row.title ?? (row.text.isEmpty ? row.source : TermLine.plain(row.text).components(separatedBy: "\n").first)].compactMap { $0 }.joined(separator: " ")
                let files = row.blobs.shown.count
                let place = row.place.padding(toLength: max(row.place.count, 8), withPad: " ", startingAt: 0)
                let room = columns - place.count - 1 - (files > 0 ? 4 : 0)
                lines.append(TermLine(
                    [TermSpan(place + " "), TermSpan(what.count > room ? String(what.prefix(room - 1)) + "…" : what, .bright)]
                        + (files > 0 ? [TermSpan(" [\(files)]", .dim)] : []),
                    command: "read \(row.id)"))
            }
            return lines + [TermLine()]
        }
    }

    static func entry(_ reading: EntryReading, columns: Int) -> [TermLine] {
        var lines = [TermLine(), TermLine(reading.stamp, .bright), TermLine([reading.pentad, reading.name].filter { !$0.isEmpty }.joined(separator: " / "))]
        if let earth = reading.earth { lines.append(TermLine(Ink.earth(earth), .earth)) }
        if let source = reading.source { lines.append(TermLine(source)) }
        lines.append(.rule("", columns))
        let title = [reading.emoji, reading.title].compactMap { $0 }.joined(separator: " ")
        if !title.isEmpty { lines += TermLine.wrapped(title.uppercased(), columns, .bright) + [TermLine()] }
        if !reading.text.isEmpty { lines += TermLine.wrapped(TermLine.plain(reading.text), columns, .bright) + [TermLine()] }
        if let transcript = reading.transcript { lines += TermLine.wrapped(transcript, columns) + [TermLine()] }
        return lines
    }

    // MARK: SETTINGS, HELP

    static func settings(_ settings: [SettingsLine], mode: DisplayMode, visual: Visual, columns: Int) -> [TermLine] {
        var lines = [TermLine(), TermLine.rule("SETTINGS", columns)]
        lines += settings.enumerated().map { index, line in
            menu("\(index + 1)", line.screen.word, line.state.uppercased(), columns, command: line.screen.rawValue)
        }
        lines += [TermLine(), .rule("MODE", columns)]
        lines += DisplayMode.allCases.map { choice($0.word, $0 == mode, "\($0.rawValue)") }
        lines += [TermLine(), .rule("VISUAL", columns)]
        lines += Visual.allCases.map { choice($0.word, $0 == visual, "visual \($0.rawValue)") }
        return lines
    }

    private static func choice(_ word: String, _ chosen: Bool, _ command: String) -> TermLine {
        TermLine([TermSpan(chosen ? "(*) " : "( ) ", .plain), TermSpan(word, chosen ? .bright : .plain)], command: command)
    }

    static func help(columns: Int) -> [TermLine] {
        [TermLine(), TermLine("EVERY KEY TYPES A COMMAND", .bright), TermLine()] + TermCommand.list.map { name, what in
            TermLine.row(name, what, columns, .plain)
        }
    }

    // MARK: Columns

    /// The text at the right end of `width` columns.
    private static func leading(_ text: String, _ width: Int) -> String {
        String(repeating: " ", count: max(width - text.count, 0)) + text
    }

    private static func trailing(_ text: String, _ columns: Int, _ tone: TermTone) -> TermLine {
        TermLine(leading(text, columns), tone)
    }

    /// The first wording that fits, else the last.
    private static func fitting(_ wordings: [String], _ room: Int) -> String {
        wordings.first { $0.count <= room } ?? wordings.last ?? ""
    }
}

private extension String {
    /// Its words in the middle of `width` columns.
    func centredIn(_ width: Int) -> String {
        let words = trimmingCharacters(in: .whitespaces), left = max((width - words.count) / 2, 0)
        return String(repeating: " ", count: left) + words + String(repeating: " ", count: max(width - left - words.count, 0))
    }
}

/// The Earth from the Moon in characters: the core's raster (SPEC §19), a
/// block of its pixels to a character, by the rule of ``Globe``: the day's
/// land and the night's ocean light, the others dark.
enum TermGlobe {
    private static let ramp = Array(".:-=+*%#")
    /// Raster pixels across one character.
    private static let fine = 4

    static func lines(_ clock: Catalogue, at instant: Instant, picture: CentreEarth, columns: Int) -> [String] {
        // One picture a Flavon, as the instrument's.
        let moment = (try? clock.cycle(.flavon, at: instant))?.start ?? instant
        let side = columns * fine
        let style = EarthStyle(draw: [.land, .night, .shadow], mirror: .view, radius: Float(side) / 2, line: 1)
        guard columns > 4, let view = try? MoonView(at: moment) else { return [] }
        let inks: [UInt8]?
        switch picture {
        case .whole: inks = try? view.rasterEarth(width: side, height: side, style: style)
        case .leftHalf, .rightHalf:
            // The core lays each disc of the pair in a box of its own.
            let first = picture == .leftHalf ? 0 : side
            let boxed = EarthStyle(draw: [.land, .night, .shadow], mirror: .view, radius: Float(side) / Float(GlobeRenderer.box), line: 1)
            inks = try? view.rasterMirror(width: side, height: 2 * side, rows: first ..< first + side, style: boxed)
        }
        guard let inks, inks.count == side * side else { return [] }
        // A character is about twice as tall as it is wide.
        let tall = CGFloat(fine) * TermFace.leading / TermFace.advance
        let rows = Int(CGFloat(side) / tall)
        return (0 ..< rows).map { row in
            let from = Int(CGFloat(row) * tall), to = min(Int(CGFloat(row + 1) * tall), side)
            return String((0 ..< columns).map { column -> Character in
                var disc = 0, light = 0
                for y in from ..< to {
                    for x in column * fine ..< (column + 1) * fine {
                        let ink = inks[y * side + x]
                        guard ink != EarthInk.space, ink < EarthInk.firstMark else { continue }
                        disc += 1
                        let dark = ink & (EarthInk.night | EarthInk.umbra) != 0
                        if (ink & EarthInk.land != 0) != dark { light += 1 }
                    }
                }
                guard disc * 2 >= (to - from) * fine else { return " " }
                return ramp[min(light * ramp.count / disc, ramp.count - 1)]
            })
        }
    }
}
