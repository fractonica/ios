import AVFAudio
import CoreMedia

/// Turns a microphone's sound into what a stream carries: 16-bit, one
/// channel, at the rate the hub asked for. In order and from one thread.
final class SoundTurner {
    private let converter: AVAudioConverter
    private let output: AVAudioFormat
    private let ratio: Double

    /// `nil` when sound of that kind cannot be turned (a microphone that is not there has none).
    init?(from input: AVAudioFormat, rate: Int) {
        guard input.sampleRate > 0, input.channelCount > 0, rate > 0,
              let output = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: Double(rate), channels: 1, interleaved: true),
              let converter = AVAudioConverter(from: input, to: output)
        else { return nil }
        // Of several microphones the first is taken: added up they would be dull.
        if input.channelCount > 1 { converter.channelMap = [0] }
        (self.converter, self.output, ratio) = (converter, output, output.sampleRate / input.sampleRate)
    }

    /// Hands over the samples of a block. Their number may differ by a few
    /// from block to block, where the rates differ.
    func turn(_ block: AVAudioPCMBuffer, _ take: (UnsafeBufferPointer<Int16>) -> Void) {
        let room = AVAudioFrameCount((Double(block.frameLength) * ratio).rounded(.up)) + 64
        guard block.frameLength > 0, let turned = AVAudioPCMBuffer(pcmFormat: output, frameCapacity: room) else { return }
        nonisolated(unsafe) var given: AVAudioPCMBuffer? = block
        let status = converter.convert(to: turned, error: nil) { _, state in
            defer { given = nil }
            state.pointee = given == nil ? .noDataNow : .haveData
            return given
        }
        guard status != .error, turned.frameLength > 0, let samples = turned.int16ChannelData?[0] else { return }
        take(UnsafeBufferPointer(start: samples, count: Int(turned.frameLength)))
    }
}

/// Turns the sound of a capture session into what a stream carries, whatever
/// it is made of, and also when that changes on the way. From one thread.
final class SoundReader {
    private var turner: (turner: SoundTurner, format: AVAudioFormat, rate: Int)?

    func read(_ sample: CMSampleBuffer, at rate: Int, _ take: (UnsafeBufferPointer<Int16>) -> Void) {
        guard let block = SoundReader.block(of: sample) else { return }
        if turner?.format != block.format || turner?.rate != rate {
            turner = SoundTurner(from: block.format, rate: rate).map { ($0, block.format, rate) }
        }
        turner?.turner.turn(block, take)
    }

    private static func block(of sample: CMSampleBuffer) -> AVAudioPCMBuffer? {
        guard let kind = CMSampleBufferGetFormatDescription(sample), CMFormatDescriptionGetMediaSubType(kind) == kAudioFormatLinearPCM else { return nil }
        let count = CMSampleBufferGetNumSamples(sample)
        guard count > 0, let block = AVAudioPCMBuffer(pcmFormat: AVAudioFormat(cmAudioFormatDescription: kind), frameCapacity: AVAudioFrameCount(count)) else { return nil }
        block.frameLength = AVAudioFrameCount(count)
        let status = CMSampleBufferCopyPCMDataIntoAudioBufferList(sample, at: 0, frameCount: Int32(count), into: block.mutableAudioBufferList)
        return status == noErr ? block : nil
    }
}
