import SwiftUI
import FractonicaRecords

/// One entry opened: its moment written out, all of its text, its files at
/// their full width, and the two things that can be done to it. What a board
/// sent says who sent it and what it measured, and is the hub's to change.
struct JournalEntryView: View {
    let reading: EntryReading
    let scribe: Scribe
    /// Whether it covers the list (phone) and so needs a way back to it.
    let covers: Bool
    let close: () -> Void
    let edit: () -> Void
    let delete: () -> Void

    @State private var asksDelete = false

    var body: some View {
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: 0) {
            if covers {
                Button(action: close) {
                    scribe.engraved("‹  Journal", 7.5, palette.ash)
                        .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Back to the journal")
                .accessibilityIdentifier("entry.close")
                .padding(.horizontal, scribe.length(20))
            }
            Scroll {
                VStack(alignment: .leading, spacing: scribe.length(12)) {
                    VStack(alignment: .leading, spacing: scribe.length(5)) {
                        scribe.value(reading.stamp, 12.5)
                            .accessibilityIdentifier("entry.stamp")
                        scribe.engraved([reading.pentad, reading.name].filter { !$0.isEmpty }.joined(separator: " · "), 6.8, palette.ash)
                        if let earth = reading.earth { scribe.earth(Ink.earth(earth), 9) }
                    }
                    Rectangle().fill(palette.etch2).frame(height: 1)
                    if let source = reading.source {
                        scribe.engraved(source, 6.8, palette.ash)
                            .accessibilityIdentifier("entry.source")
                    }
                    if reading.emoji != nil || reading.title != nil {
                        HStack(alignment: .firstTextBaseline, spacing: scribe.length(8)) {
                            if let emoji = reading.emoji { Text(emoji).font(scribe.font(24)) }
                            if let title = reading.title { scribe.letter(title, 21, palette.bone, weight: scribe.theme.type.readingWeight) }
                        }
                    }
                    if !reading.text.isEmpty {
                        scribe.prose(reading.text)
                            .font(scribe.font(14))
                            .foregroundStyle(palette.bone)
                            .lineSpacing(scribe.length(4))
                            .textSelection(.enabled)
                            .accessibilityIdentifier("entry.text")
                    }
                    if let feed = reading.words.feed {
                        if let measure = feed.measure { MeasureView(measure: measure, span: feed.span, large: true, scribe: scribe) }
                        if feed.measure == nil, feed.levels.isEmpty, feed.pictures != nil || feed.span != nil {
                            // What a film is made of, and how long the filming was.
                            HStack(alignment: .firstTextBaseline, spacing: scribe.length(8)) {
                                if let pictures = feed.pictures { scribe.engraved(pictures, 6.8, palette.ash) }
                                if let span = feed.span { scribe.value(span, 12, digits: palette.ash, letters: palette.etch3) }
                            }
                        }
                    }
                    EntryFiles(reading: reading, scribe: scribe)
                    if let transcript = reading.transcript {
                        // What was said in the voice, as a client wrote it down.
                        Text(transcript)
                            .font(scribe.font(12.5))
                            .foregroundStyle(palette.listText)
                            .lineSpacing(scribe.length(3))
                            .textSelection(.enabled)
                            .accessibilityIdentifier("entry.transcript")
                    }
                    if reading.canDelete {
                        HStack(spacing: scribe.length(10)) {
                            if reading.canEdit { EngravedButton(title: "Edit", scribe: scribe, identifier: "entry.edit", action: edit) }
                            EngravedButton(title: "Delete", scribe: scribe, identifier: "entry.delete") { asksDelete = true }
                            Spacer(minLength: 0)
                        }
                        .padding(.top, scribe.length(6))
                    } else {
                        scribe.letter("The hub wrote this entry: it is deleted there.", 11, palette.etch3)
                            .fixedSize(horizontal: false, vertical: true)
                            .accessibilityIdentifier("entry.hubs")
                    }
                }
                .padding(.horizontal, scribe.length(20))
                .padding(.bottom, scribe.length(24))
            }
        }
        .background(palette.void)
        .confirmationDialog("Delete this entry?", isPresented: $asksDelete, titleVisibility: .visible) {
            // Not the word on the entry's own button: on a wide screen
            // both are on screen at once and must be told apart.
            Button("Delete entry", role: .destructive, action: delete)
            Button("Keep", role: .cancel) {}
        } message: {
            Text("It is deleted on the hub and on every device too.")
        }
    }
}

/// The files of an opened entry at their full width: stories and films that
/// play over the whole screen, voices, pictures.
struct EntryFiles: View {
    let reading: EntryReading
    let scribe: Scribe

    var body: some View {
        ForEach(Array(reading.blobs.shown.enumerated()), id: \.offset) { _, file in
            VStack(alignment: .leading, spacing: scribe.length(5)) {
                if file.isVideo {
                    // A story plays over the whole screen.
                    StoryTile(
                        story: WatchedStory(
                            blob: file.blob, poster: file.poster, emoji: reading.emoji, title: reading.title, caption: file.caption),
                        word: reading.words.feed == nil ? "Story" : "Film", scribe: scribe)
                        .aspectRatio(BlobTile.shape(file.blob), contentMode: .fit)
                        .frame(maxHeight: scribe.length(520))
                } else if file.isVoice {
                    VoicePlayer(
                        blob: file.blob, word: reading.words.feed == nil ? "Voice" : "Recording",
                        levels: reading.words.feed?.levels ?? [], span: reading.words.feed?.span, scribe: scribe)
                } else {
                    BlobTile(blob: file.blob, large: true, scribe: scribe)
                        .aspectRatio(BlobTile.shape(file.blob), contentMode: .fit)
                }
                // Which camera's it is, where the entry says so.
                if let caption = file.caption {
                    scribe.engraved(caption, 6.5, scribe.palette.etch3)
                        .accessibilityIdentifier("entry.caption")
                }
            }
        }
    }
}
