import AVFAudio
import Foundation
import FractonicaInstruments
import FractonicaKit

/// The clicks of a countdown, one where each Blink begins (D4): a sound file
/// made in memory with every click at its own sample, so that they are as
/// even as the Blinks are and nothing has to wake for them.
enum ClickTrack {
    static let rate = 22_050.0
    /// How loud a click is, of 1: softer than a key's.
    static let level = 0.16
    /// How high it sounds, and how soon it has died away, in seconds.
    static let pitch = 1_900.0, fades = 0.004, length = 0.03

    /// One click: a short dying tone, begun softly enough not to crack.
    static let click: [Double] = (0 ..< Int(length * rate)).map { index in
        let at = Double(index) / rate
        return level * min(at / 0.0006, 1) * exp(-at / fades) * sin(2 * .pi * pitch * at)
    }

    /// A WAVE file, sixteen bits a sample, one channel.
    /// - Parameters:
    ///   - ticks: where each click begins, in seconds.
    ///   - lasts: how long the file is, in seconds.
    static func file(ticks: [Double], lasts: Double) -> Data {
        var samples = [Int16](repeating: 0, count: max(Int(lasts * rate), 1))
        for tick in ticks {
            let first = Int((tick * rate).rounded())
            for (index, value) in click.enumerated() where samples.indices.contains(first + index) {
                samples[first + index] = Int16((value * Double(Int16.max)).rounded())
            }
        }
        var data = Data()
        func put(_ word: String) { data.append(contentsOf: Array(word.utf8)) }
        func put(_ number: UInt32) { withUnsafeBytes(of: number.littleEndian) { data.append(contentsOf: $0) } }
        func put(_ number: UInt16) { withUnsafeBytes(of: number.littleEndian) { data.append(contentsOf: $0) } }
        let bytes = UInt32(samples.count * 2)
        put("RIFF"); put(36 + bytes); put("WAVE")
        put("fmt "); put(UInt32(16)); put(UInt16(1)); put(UInt16(1)); put(UInt32(rate)); put(UInt32(rate) * 2); put(UInt16(2)); put(UInt16(16))
        put("data"); put(bytes)
        samples.withUnsafeBufferPointer { pointer in
            pointer.baseAddress.map { data.append(UnsafeBufferPointer(start: $0, count: samples.count)) }
        }
        return data
    }

    /// The track of a capture's countdown.
    static func file(_ clock: Catalogue, of shot: StandbyShot) -> Data {
        file(
            ticks: StandbyShots.ticks(clock, of: shot).map { seconds(from: shot.counts, to: $0) },
            lasts: seconds(from: shot.counts, to: shot.films))
    }

    static func seconds(from start: Instant, to end: Instant) -> Double { Double(end.microseconds - start.microseconds) / 1_000_000 }
}

/// Plays them. A phone's sound has one owner (`SoundSession`); when the
/// cameras change it under the clicks, they are taken up again where they are.
@MainActor
final class BlinkClicks {
    private let clock: Catalogue
    private var player: AVAudioPlayer?
    private var shot: StandbyShot?
    /// The session's changes, one after the other.
    private var changing: Task<Void, Never>?

    init(clock: Catalogue) { self.clock = clock }

    /// Clicks on from where the countdown is at `now`.
    func click(_ shot: StandbyShot, from now: Instant) {
        guard now < shot.films else { return stop() }
        let asked = Date.now
        if self.shot != shot { player = nil }
        self.shot = shot
        change { [weak self] in
            #if os(iOS)
            await Task.detached { _ = SoundSession.shared.begin(.ringing) }.value
            #endif
            guard let self, self.shot == shot else { return }
            if player == nil { player = try? AVAudioPlayer(data: ClickTrack.file(clock, of: shot)) }
            guard let player else { return }
            // Making the sound took a moment, which has passed for the Blinks too.
            player.pause()
            player.currentTime = min(max(ClickTrack.seconds(from: shot.counts, to: now) + Date.now.timeIntervalSince(asked), 0), player.duration)
            player.play()
        }
    }

    func stop() {
        guard shot != nil else { return }
        shot = nil
        player?.stop()
        player = nil
        change { [weak self] in
            guard self?.shot == nil else { return }
            #if os(iOS)
            await Task.detached { SoundSession.shared.end(.ringing) }.value
            #endif
        }
    }

    private func change(_ what: @escaping @MainActor () async -> Void) {
        let before = changing
        changing = Task {
            await before?.value
            await what()
        }
    }
}
