import Foundation
import FractonicaKit

/// What VoiceOver says for the SEQUENCE wheel: the entry at its middle, in
/// the words the screen draws. Pure mode (no `zone`) builds no Earth text.
enum SequenceSpeech {
    /// `Helion`: the element's label.
    static var label: String { FractonicaKit.Unit.helion.name }

    /// `34η, Jesse, gift, 1 of 11, ζ 4 of 7, Now`, and in Earth mode the day
    /// and time the Helion runs next. The closing entry says the name it is
    /// shown by: `77η, YHWH, he who is, …`.
    static func value(_ reading: SequenceReading, at place: Int, zone: TimeZone?) -> String {
        guard let index = reading.entryIndex(at: place) else { return "" }
        let entry = reading.entries[index]
        var parts = [entry.term, SequenceRenderer.displayName(entry)]
        if !entry.meaning.isEmpty { parts.append(entry.meaning) }
        parts += [entry.place, "\(reading.groupLetter) \(entry.groupPlace)"]
        if index == reading.running { parts.append(Screen.now.word.capitalized) }
        if let zone {
            parts.append("Earth \(EarthText.dayClock(entry.start, zone: zone, seconds: false))")
        }
        return parts.joined(separator: ", ")
    }
}
