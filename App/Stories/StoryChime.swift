import AVFoundation
import FractonicaKit

/// The sound a story bears at the very moment its node passes (the owner,
/// 2026-12-22), as the first Fractonica app's did: one for a Helion's own
/// node, another for a node of a longer period too. It is in the story
/// alone: played aloud while it is filmed, the microphone would hear it.
///
/// The two are the owner's choice and are not in the repository
/// (`Tools/import-ringtones.swift`); without them the first stroke of one of
/// the app's own sounds rings in their place.
enum NodeChime: String, CaseIterable, Sendable {
    case rare, epic

    static func of(_ rank: NodeRank) -> NodeChime { rank == .helion ? .rare : .epic }

    var file: String { "mark-\(rawValue).caf" }
    /// The app's own sound that stands in, and how much of it, in seconds.
    private var ownFile: String { (self == .rare ? RingTone.bell : .helion).file }
    private static let stroke = 1.6
    /// How loud it is over what was heard.
    static let level: Float = 0.7

    /// The sound at `rate` samples a second, one channel; empty where neither file can be read.
    func samples(rate: Double) -> [Float] {
        if let url = Bundle.main.url(forResource: file, withExtension: nil), let read = NodeChime.read(url, rate: rate) { return read }
        guard let url = Bundle.main.url(forResource: ownFile, withExtension: nil), let read = NodeChime.read(url, rate: rate) else { return [] }
        let count = min(Int(NodeChime.stroke * rate), read.count), fades = count / 2
        return (0 ..< count).map { read[$0] * min(Float(count - $0) / Float(max(fades, 1)), 1) }
    }

    private static func read(_ url: URL, rate: Double) -> [Float]? {
        guard let file = try? AVAudioFile(forReading: url), file.length > 1,
              let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length)),
              (try? file.read(into: buffer)) != nil, let samples = buffer.floatChannelData?[0], buffer.frameLength > 1
        else { return nil }
        let count = Int(buffer.frameLength), step = file.processingFormat.sampleRate / rate
        return (0 ..< Int(Double(count - 1) / step)).map { index in
            let place = Double(index) * step, before = Int(place)
            return samples[before] + (samples[before + 1] - samples[before]) * Float(place - Double(before))
        }
    }
}

/// A story's sound as it is written: what was heard, with the chime laid
/// over it at its place, or silence with the chime where nothing was heard.
/// Sixteen bits a sample, the channels side by side.
final class StorySound {
    let rate: Double
    let channels: Int
    private let heard: AVAssetReaderTrackOutput?
    private let chime: [Float]
    /// The chime's first sample, counted from the movie's beginning.
    private let first: Int
    /// The silence still to give, and where it stands.
    private var silent: Range<Int>
    private let format: CMAudioFormatDescription?

    /// - Parameters:
    ///   - heard: what gives the movie's own sound; `nil` where it has none.
    ///   - length: the movie's, in seconds.
    init(heard: AVAssetReaderTrackOutput?, rate: Double, channels: Int, length: Double, chime: NodeChime?, at seconds: Double) {
        (self.heard, self.rate, self.channels) = (heard, rate, channels)
        self.chime = chime?.samples(rate: rate) ?? []
        first = Int((seconds * rate).rounded())
        silent = 0 ..< (heard == nil ? Int(length * rate) : 0)
        var made: CMAudioFormatDescription?
        var described = AudioStreamBasicDescription(
            mSampleRate: rate, mFormatID: kAudioFormatLinearPCM, mFormatFlags: kAudioFormatFlagIsSignedInteger | kAudioFormatFlagIsPacked,
            mBytesPerPacket: UInt32(2 * channels), mFramesPerPacket: 1, mBytesPerFrame: UInt32(2 * channels), mChannelsPerFrame: UInt32(channels),
            mBitsPerChannel: 16, mReserved: 0)
        CMAudioFormatDescriptionCreate(
            allocator: nil, asbd: &described, layoutSize: 0, layout: nil, magicCookieSize: 0, magicCookie: nil, extensions: nil,
            formatDescriptionOut: &made)
        format = made
    }

    /// The next piece; `nil` at the end.
    func next() -> CMSampleBuffer? {
        guard let heard else { return silence() }
        guard let sample = heard.copyNextSampleBuffer() else { return nil }
        lay(over: sample)
        return sample
    }

    private func lay(over sample: CMSampleBuffer) {
        guard !chime.isEmpty, let block = CMSampleBufferGetDataBuffer(sample) else { return }
        let start = Int((CMSampleBufferGetPresentationTimeStamp(sample).seconds * rate).rounded()), count = CMSampleBufferGetNumSamples(sample)
        guard start < first + chime.count, start + count > first else { return }
        let length = CMBlockBufferGetDataLength(block)
        var samples = [Int16](repeating: 0, count: length / 2)
        guard CMBlockBufferCopyDataBytes(block, atOffset: 0, dataLength: length, destination: &samples) == noErr else { return }
        lay(over: &samples, from: start)
        CMBlockBufferReplaceDataBytes(with: samples, blockBuffer: block, offsetIntoDestination: 0, dataLength: length)
    }

    private func lay(over samples: inout [Int16], from start: Int) {
        let frames = samples.count / channels
        for frame in max(first - start, 0) ..< max(min(first + chime.count - start, frames), max(first - start, 0)) {
            let added = chime[start + frame - first] * NodeChime.level * Float(Int16.max)
            for channel in 0 ..< channels {
                let both = Float(samples[frame * channels + channel]) + added
                samples[frame * channels + channel] = Int16(min(max(both, Float(Int16.min)), Float(Int16.max)))
            }
        }
    }

    private func silence() -> CMSampleBuffer? {
        guard !silent.isEmpty, let format else { return nil }
        let start = silent.lowerBound, count = min(silent.count, 4_096)
        silent = start + count ..< silent.upperBound
        var samples = [Int16](repeating: 0, count: count * channels)
        lay(over: &samples, from: start)
        let bytes = samples.count * 2
        var block: CMBlockBuffer?
        guard CMBlockBufferCreateWithMemoryBlock(
            allocator: nil, memoryBlock: nil, blockLength: bytes, blockAllocator: nil, customBlockSource: nil, offsetToData: 0, dataLength: bytes,
            flags: kCMBlockBufferAssureMemoryNowFlag, blockBufferOut: &block) == noErr, let block,
            CMBlockBufferReplaceDataBytes(with: samples, blockBuffer: block, offsetIntoDestination: 0, dataLength: bytes) == noErr
        else { return nil }
        var made: CMSampleBuffer?
        CMAudioSampleBufferCreateReadyWithPacketDescriptions(
            allocator: nil, dataBuffer: block, formatDescription: format, sampleCount: count,
            presentationTimeStamp: CMTime(value: CMTimeValue(start), timescale: CMTimeScale(rate)), packetDescriptions: nil, sampleBufferOut: &made)
        return made
    }
}
