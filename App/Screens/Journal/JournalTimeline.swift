import SwiftUI
import FractonicaRecords

/// The journal's entries, newest first, under their Helions (`JournalReading`).
/// A system list of rows set with the theme's own type: it scrolls like any
/// list, and reads like the instrument.
struct JournalTimeline: View {
    let reading: JournalReading
    let scribe: Scribe
    /// The entry that is open beside the list (desktop), marked in it.
    let opened: String?
    let open: (String) -> Void

    @Environment(AppModel.self) private var model

    var body: some View {
        Scroll {
            Group {
                // A still picture is drawn whole, at once: nothing lazy in it.
                if model.drawsStill {
                    VStack(alignment: .leading, spacing: 0) { rows }
                } else {
                    LazyVStack(alignment: .leading, spacing: 0) { rows }
                }
            }
            .padding(.horizontal, scribe.length(20))
            .padding(.bottom, scribe.length(24))
        }
    }

    @ViewBuilder private var rows: some View {
        ForEach(reading.sections) { section in
            head(section)
            ForEach(section.rows) { row in
                Button { open(row.id) } label: { JournalRow(row: row, scribe: scribe, isOpen: row.id == opened) }
                    .buttonStyle(.plain)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(JournalTimeline.spoken(row))
                    .accessibilityIdentifier("journal.row")
                    .accessibilityAddTraits(.isButton)
            }
        }
    }

    /// The bands and the Helion's own line.
    @ViewBuilder
    private func head(_ section: JournalReading.Section) -> some View {
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: scribe.length(5)) {
            if section.nuclide != nil || section.pentad != nil {
                HStack(spacing: scribe.length(8)) {
                    if let nuclide = section.nuclide { scribe.value(nuclide, 9.5, digits: palette.ash, letters: palette.etch3) }
                    if let pentad = section.pentad { scribe.engraved(pentad, 6.5, palette.solLabel) }
                    Rectangle().fill(palette.etch1).frame(height: 1)
                }
                .padding(.top, scribe.length(10))
            }
            HStack(alignment: .firstTextBaseline, spacing: scribe.length(8)) {
                if !section.helion.isEmpty { scribe.value(section.helion, 15) }
                scribe.engraved(section.name, 7.5, palette.ash)
                Spacer(minLength: 0)
                if let earth = section.earth { scribe.earth(Ink.earth(earth), 8.5) }
            }
            .padding(.top, scribe.length(8))
            Rectangle().fill(palette.etch2).frame(height: 1)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel([section.nuclide, section.pentad, section.helion, section.name, section.earth].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityAddTraits(.isHeader)
    }

    /// What assistive technology says of a row: Fractonica only, unless the
    /// reading carries an Earth text (Earth mode).
    static func spoken(_ row: JournalReading.Row) -> String {
        var parts = [row.place]
        if let earth = row.earth { parts.append(earth) }
        parts += [row.source, row.emoji, row.title, row.text].compactMap { $0 }
        if let measure = row.words.feed?.measure {
            parts += [measure.name, measure.spoken]
            if !measure.curve.isEmpty, let span = row.words.feed?.span { parts.append(span) }
        } else if let feed = row.words.feed, !feed.levels.isEmpty, let span = feed.span {
            parts.append(span)
        }
        let files = row.blobs.shown.count
        if files > 0 { parts.append("\(files) \(files == 1 ? "file" : "files")") }
        return parts.filter { !$0.isEmpty }.joined(separator: ", ")
    }
}

/// One entry in the list: where in its Helion it was written, then what it says.
struct JournalRow: View {
    let row: JournalReading.Row
    let scribe: Scribe
    let isOpen: Bool

    /// How many files a row shows before it counts the rest.
    static let tiles = 3

    var body: some View {
        let palette = scribe.palette
        HStack(alignment: .firstTextBaseline, spacing: scribe.length(10)) {
            VStack(alignment: .leading, spacing: scribe.length(3)) {
                scribe.value(row.place, 10, digits: isOpen ? palette.lumen : palette.ash, letters: palette.etch3)
                if let earth = row.earth { scribe.earth(Ink.earth(earth), 8.5) }
            }
            .frame(width: scribe.length(56), alignment: .leading)
            VStack(alignment: .leading, spacing: scribe.length(5)) {
                if let source = row.source { scribe.engraved(source, 6.5, palette.ash).lineLimit(1) }
                if row.emoji != nil || row.title != nil {
                    HStack(alignment: .firstTextBaseline, spacing: scribe.length(6)) {
                        if let emoji = row.emoji { Text(emoji).font(scribe.font(15)) }
                        if let title = row.title { scribe.letter(title, 15, palette.bone) }
                    }
                }
                if !row.text.isEmpty {
                    scribe.prose(row.text)
                        .font(scribe.font(12.5))
                        .foregroundStyle(palette.listText)
                        .lineSpacing(scribe.length(2.5))
                        .lineLimit(6)
                        .multilineTextAlignment(.leading)
                }
                if let feed = row.words.feed, let measure = feed.measure {
                    MeasureView(measure: measure, span: feed.span, scribe: scribe)
                }
                if let feed = row.words.feed, !feed.levels.isEmpty {
                    // A recording is drawn by its loudness: there is no picture of it.
                    HStack(spacing: scribe.length(8)) {
                        LevelStrokes(levels: feed.levels, palette: palette).frame(height: scribe.length(24))
                        if let span = feed.span { scribe.value(span, 9.5, digits: palette.ash, letters: palette.etch3).lineLimit(1) }
                    }
                } else if !row.blobs.isEmpty {
                    tiles
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, scribe.length(11))
        .overlay(alignment: .bottom) { Rectangle().fill(palette.etch1).frame(height: 1) }
        .contentShape(Rectangle())
    }

    private var tiles: some View {
        let files = row.blobs.shown
        let shown = Array(files.prefix(JournalRow.tiles))
        let more = files.count - shown.count
        return HStack(spacing: scribe.length(6)) {
            ForEach(Array(shown.enumerated()), id: \.offset) { index, file in
                let counts = more > 0 && index == shown.count - 1
                BlobTile(blob: file.blob, poster: file.poster, wordless: counts, scribe: scribe)
                    .frame(width: scribe.length(62), height: scribe.length(62))
                    .overlay {
                        if counts {
                            ZStack {
                                scribe.palette.void.opacity(0.6)
                                scribe.value("+\(more)", 13, digits: scribe.palette.bone)
                            }
                            .clipShape(RoundedRectangle(cornerRadius: scribe.length(3)))
                        }
                    }
            }
        }
        .padding(.top, scribe.length(2))
    }
}
