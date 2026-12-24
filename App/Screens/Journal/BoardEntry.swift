import SwiftUI
import FractonicaRecords

/// What a board measured, in a row of the timeline or an opened entry: its
/// name, then the value, or the curve with its least and greatest under it.
struct MeasureView: View {
    let measure: FeedReading.Measure
    /// How long a curve is: the core's span.
    var span: String?
    var large = false
    let scribe: Scribe

    var body: some View {
        let palette = scribe.palette
        VStack(alignment: .leading, spacing: scribe.length(large ? 8 : 4)) {
            scribe.engraved(measure.name, large ? 7.5 : 6.5, palette.ash)
            if !measure.curve.isEmpty {
                CurveLine(parts: measure.curve, palette: palette)
                    .frame(maxWidth: .infinity)
                    .frame(height: scribe.length(large ? 120 : 34))
            }
            HStack(alignment: .firstTextBaseline, spacing: scribe.length(8)) {
                if let share = measure.share {
                    ShareLine(share: share, scribe: scribe)
                } else if let text = measure.text {
                    scribe.value(text, measure.curve.isEmpty ? (large ? 26 : 17) : (large ? 14 : 10.5))
                }
                if let earth = measure.earth { scribe.earth(earth, large ? 11 : 9) }
                if !measure.curve.isEmpty, let span {
                    Spacer(minLength: 0)
                    scribe.value(span, large ? 12 : 9.5, digits: palette.ash, letters: palette.etch3)
                }
            }
            .lineLimit(1)
            .minimumScaleFactor(0.7)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel([measure.name, measure.spoken, measure.curve.isEmpty ? nil : span].compactMap { $0 }.joined(separator: ", "))
        .accessibilityIdentifier("entry.measure")
    }
}

/// A value over a stretch of time: the mean of each part as one lit
/// hairline, its least to its greatest as a faint stroke behind, a gap where
/// the board was away. The scale is the curve's own, said under it.
struct CurveLine: View {
    /// 0 at the curve's least, 1 at its greatest.
    let parts: [FeedEntry.Point?]
    let palette: Palette

    var body: some View {
        GeometryReader { box in
            let size = box.size, step = size.width / CGFloat(max(parts.count, 1)), margin: CGFloat = 2
            let height: (Double) -> CGFloat = { size.height - margin - CGFloat($0) * (size.height - 2 * margin) }
            ZStack {
                Path { path in
                    path.move(to: CGPoint(x: 0, y: size.height))
                    path.addLine(to: CGPoint(x: size.width, y: size.height))
                }
                .stroke(palette.etch1, lineWidth: 1)
                Path { path in
                    for (index, part) in parts.enumerated() {
                        guard let part, part.least != part.greatest else { continue }
                        let x = (CGFloat(index) + 0.5) * step
                        path.move(to: CGPoint(x: x, y: height(part.least)))
                        path.addLine(to: CGPoint(x: x, y: height(part.greatest)))
                    }
                }
                .stroke(palette.etch3, lineWidth: 1)
                Path { path in
                    for (index, part) in parts.enumerated() {
                        guard let part else { continue }
                        let y = height(part.mean), follows = index > 0 && parts[index - 1] != nil
                        let goesOn = index + 1 < parts.count && parts[index + 1] != nil
                        if !follows, !goesOn {
                            // Heard once between two silences: a stroke of its own, so it is seen.
                            path.move(to: CGPoint(x: CGFloat(index) * step, y: y))
                            path.addLine(to: CGPoint(x: CGFloat(index + 1) * step, y: y))
                            continue
                        }
                        let point = CGPoint(x: (CGFloat(index) + 0.5) * step, y: y)
                        if follows { path.addLine(to: point) } else { path.move(to: point) }
                    }
                }
                .stroke(palette.lumen, style: StrokeStyle(lineWidth: 1.2, lineCap: .round, lineJoin: .round))
            }
        }
    }
}

/// Whose entries the timeline shows: three words over it, the chosen one
/// lit. It stands there only where boards have sent something.
struct TimelineFilter: View {
    @Binding var showing: JournalModel.Showing
    let scribe: Scribe

    var body: some View {
        let palette = scribe.palette
        HStack(spacing: 0) {
            ForEach(JournalModel.Showing.allCases, id: \.self) { which in
                let isChosen = which == showing
                Button { showing = which } label: {
                    scribe.engraved(which.word, 7.2, isChosen ? palette.lumen : palette.etch3)
                        .padding(.vertical, scribe.length(4))
                        .overlay(alignment: .bottom) { Rectangle().fill(isChosen ? palette.lumenDim : .clear).frame(height: 1) }
                        // The words stand as far apart as each is wide to the finger.
                        .padding(.horizontal, scribe.length(11))
                        .frame(maxHeight: .infinity)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(which.word)
                .accessibilityAddTraits(isChosen ? .isSelected : [])
                .accessibilityIdentifier("journal.show.\(which.rawValue)")
            }
            Spacer(minLength: 0)
        }
        .padding(.leading, -scribe.length(11))
    }
}
