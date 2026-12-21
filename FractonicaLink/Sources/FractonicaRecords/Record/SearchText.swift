import Foundation

/// The searchable text of a record and the word search over it, as a hub does both (spec 12
/// §12.3, §12.6), so a search on the device finds what the same words find on the hub.
public enum SearchText {
    /// The searchable text of a record as a title and a body:
    ///
    ///     journal.entry   title = emoji + title, body = markdown (+ transcript)
    ///     any other kind  title = data.emoji + data.title, body = text, else data.text, else data.summary
    public static func searchable(kind: String, data: JSONObject, text: String?) -> (title: String, body: String) {
        let title = [data["emoji"]?.string, data["title"]?.string].compactMap(nonBlank).joined(separator: " ")
        if kind == JournalEntry.kind {
            let body = [data["markdown"]?.string, data["transcript"]?.string].compactMap(nonBlank).joined(separator: "\n\n")
            return (title, body)
        }
        let body = [text, data["text"]?.string, data["summary"]?.string].compactMap(nonBlank).first ?? ""
        return (title, body)
    }

    public static func searchable(_ record: Record) -> (title: String, body: String) {
        searchable(kind: record.kind, data: record.data, text: record.text)
    }

    /// What a store keeps to search in: the title and the body, folded. Empty for a tombstone.
    public static func folded(_ record: Record) -> String {
        guard !record.deleted else { return "" }
        let (title, body) = searchable(record)
        return fold(title + "\n" + body)
    }

    /// The case- and accent-insensitive form of a text: compatibility-decomposed, combining
    /// marks removed, lower case.
    public static func fold(_ text: String) -> String {
        var scalars = String.UnicodeScalarView()
        for scalar in text.decomposedStringWithCompatibilityMapping.unicodeScalars {
            switch scalar.properties.generalCategory {
            case .nonspacingMark, .spacingMark, .enclosingMark: continue
            default: scalars.append(scalar)
            }
        }
        return String(scalars).lowercased()
    }

    /// The words of a query, folded, each once, at most 32: runs of letters and digits.
    public static func terms(_ query: String) -> [String] {
        var terms: [String] = []
        var seen = Set<String>()
        var word = String.UnicodeScalarView()
        func close() {
            guard !word.isEmpty else { return }
            let term = String(word)
            if seen.insert(term).inserted { terms.append(term) }
            word = String.UnicodeScalarView()
        }
        for scalar in fold(query).unicodeScalars {
            if isLetterOrNumber(scalar) { word.append(scalar) } else { close() }
        }
        close()
        return Array(terms.prefix(32))
    }

    /// Whether every word of `terms` occurs in a folded text.
    public static func matches(folded text: String, terms: [String]) -> Bool {
        terms.allSatisfy { text.contains($0) }
    }

    private static func nonBlank(_ text: String?) -> String? {
        guard let text, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return text
    }

    private static func isLetterOrNumber(_ scalar: Unicode.Scalar) -> Bool {
        switch scalar.properties.generalCategory {
        case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter,
             .decimalNumber, .letterNumber, .otherNumber:
            return true
        default:
            return false
        }
    }
}
