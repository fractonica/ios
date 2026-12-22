import CoreText
import Foundation

/// Every emoji a call can bear: App/Resources/emoji.txt, the first
/// Fractonica app's table (all of Emoji 16.0 that stand for themselves, skin
/// tones left out). One is drawn as a call rings, each as likely as the
/// next; it is the caller's picture, and then the entry's.
enum EmojiCatalog {
    static let all: [String] = {
        guard let url = Bundle.main.url(forResource: "emoji", withExtension: "txt"), let text = try? String(contentsOf: url, encoding: .utf8)
        else { return [] }
        return text.split(separator: "\n").filter { !$0.hasPrefix("#") || $0.hasPrefix("#\u{FE0F}") }
            .flatMap { $0.split(separator: " ").map(String.init) }
    }()

    static func random() -> String {
        var generator = SystemRandomNumberGenerator()
        return random(using: &generator)
    }

    /// Any of them that this system can draw: an older one lacks the newest.
    static func random(using generator: inout some RandomNumberGenerator) -> String {
        for _ in 0 ..< 40 {
            if let emoji = all.randomElement(using: &generator), isDrawn(emoji) { return emoji }
        }
        return "🌒"
    }

    /// Whether the system's emoji font has it as one picture. What it lacks
    /// comes out as several, or as an empty box of another font.
    static func isDrawn(_ emoji: String) -> Bool {
        let font = CTFontCreateWithName("AppleColorEmoji" as CFString, 20, nil)
        let line = CTLineCreateWithAttributedString(
            NSAttributedString(string: emoji, attributes: [NSAttributedString.Key(kCTFontAttributeName as String): font]))
        guard let runs = CTLineGetGlyphRuns(line) as? [CTRun], runs.count == 1, let run = runs.first, CTRunGetGlyphCount(run) == 1,
              let used = (CTRunGetAttributes(run) as NSDictionary)[kCTFontAttributeName]
        else { return false }
        return (CTFontCopyPostScriptName(used as! CTFont) as String).contains("AppleColorEmoji")
    }
}
