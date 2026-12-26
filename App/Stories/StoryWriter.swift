import AVFoundation
import CoreGraphics
import VideoToolbox
import FractonicaKit

/// Writes a story: a plain movie in, the same movie out with the strip
/// drawn on every frame, each frame bearing its own moment
/// (docs/design/tabs-alarms-stories.md, D28, D29).
///
/// The file is MP4 with HEVC picture and AAC sound, laid out to play while
/// it is still being fetched. Nothing but picture and sound is written:
/// where and with what it was filmed is not in it.
enum StoryWriter {
    struct Story: Sendable {
        let url: URL
        /// The first frame, with the band: the story's still.
        let poster: CGImage
        let width: Int
        let height: Int
        /// Seconds.
        let duration: Double
        let frames: Int
        let hasSound: Bool
    }

    enum Failure: Error, Equatable {
        /// The movie has no picture.
        case noPicture
        case cannotRead(String)
        case cannotWrite(String)

        /// Why, in words for the person.
        var said: String {
            switch self {
            case .noPicture: return "the movie has no picture"
            case .cannotRead(let why), .cannotWrite(let why): return why
            }
        }
    }

    /// Bits a second for a picture of 1080 × 1920; others in proportion.
    static let bitRate = 6_000_000

    /// - Parameters:
    ///   - plain: the movie as the camera filmed it.
    ///   - url: where the story is written (an `.mp4`; removed if it fails).
    ///   - start: the moment the first frame was filmed at.
    ///   - band: the strip for a reading, at its moment, and a picture of
    ///     that many pixels (``StoryOverlay/image(_:earths:theme:picture:)``).
    ///   - chime: the sound of a node that passes in the movie, and when it
    ///     does, in seconds from its beginning; told the movie's length.
    ///   - progress: how far the writing is, 0 ... 1.
    static func write(
        plain: URL, to url: URL, start: Instant, clock: Catalogue,
        band: @MainActor @Sendable (StoryReading, Instant, CGSize) -> CGImage?,
        chime: @Sendable (Double) -> (sound: NodeChime, at: Double)? = { _ in nil },
        progress: @Sendable (Double) -> Void = { _ in }
    ) async throws -> Story {
        let asset = AVURLAsset(url: plain)
        guard let picture = try await asset.loadTracks(withMediaType: .video).first else { throw Failure.noPicture }
        let sound = try await asset.loadTracks(withMediaType: .audio).first
        let length = try await asset.load(.duration).seconds
        // The frames come upright, whichever way the camera stored them.
        let composition = try await AVMutableVideoComposition.videoComposition(withPropertiesOf: asset)
        let width = Int(composition.renderSize.width.rounded()), height = Int(composition.renderSize.height.rounded())
        guard width > 0, height > 0 else { throw Failure.noPicture }

        let reader = try AVAssetReader(asset: asset)
        let frames = AVAssetReaderVideoCompositionOutput(
            videoTracks: [picture], videoSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA])
        frames.videoComposition = composition
        guard reader.canAdd(frames) else { throw Failure.cannotRead("the picture cannot be read") }
        reader.add(frames)

        try? FileManager.default.removeItem(at: url)
        let writer = try AVAssetWriter(outputURL: url, fileType: .mp4)
        writer.shouldOptimizeForNetworkUse = true
        let pixels = Double(width * height) / Double(1080 * 1920)
        let pictureInput = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.hevc, AVVideoWidthKey: width, AVVideoHeightKey: height,
            AVVideoCompressionPropertiesKey: [
                AVVideoAverageBitRateKey: max(Int(Double(bitRate) * pixels), 400_000), AVVideoExpectedSourceFrameRateKey: 30,
                AVVideoMaxKeyFrameIntervalKey: 60,
                // Eight bits a colour, which everything that plays HEVC plays.
                AVVideoProfileLevelKey: kVTProfileLevel_HEVC_Main_AutoLevel as String,
            ] as [String: Any],
        ])
        pictureInput.expectsMediaDataInRealTime = false
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: pictureInput, sourcePixelBufferAttributes: nil)
        guard writer.canAdd(pictureInput) else { throw Failure.cannotWrite("this system writes no HEVC picture") }
        writer.add(pictureInput)

        // The sound is read as samples and written as AAC, whatever it was,
        // with the node's own laid over it.
        let passes = chime(length)
        var samples: StorySound?
        var soundInput: AVAssetWriterInput?
        var heard: (output: AVAssetReaderTrackOutput, rate: Double, channels: Int)?
        if let sound, let format = try await sound.load(.formatDescriptions).first,
           let described = CMAudioFormatDescriptionGetStreamBasicDescription(format)?.pointee {
            let channels = min(max(Int(described.mChannelsPerFrame), 1), 2), rate = max(described.mSampleRate, 44_100)
            let output = AVAssetReaderTrackOutput(track: sound, outputSettings: [
                AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false,
                AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false, AVNumberOfChannelsKey: channels, AVSampleRateKey: rate,
            ])
            if reader.canAdd(output) {
                reader.add(output)
                heard = (output, rate, channels)
            }
        }
        if heard != nil || passes != nil {
            let channels = heard?.channels ?? 1, rate = heard?.rate ?? 48_000
            let input = AVAssetWriterInput(mediaType: .audio, outputSettings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: rate, AVNumberOfChannelsKey: channels,
                AVEncoderBitRateKey: channels == 1 ? 64_000 : 128_000,
            ])
            input.expectsMediaDataInRealTime = false
            if writer.canAdd(input) {
                writer.add(input)
                soundInput = input
                samples = StorySound(heard: heard?.output, rate: rate, channels: channels, length: length, chime: passes?.sound, at: passes?.at ?? 0)
            }
        }

        guard reader.startReading() else { throw Failure.cannotRead(reader.error?.localizedDescription ?? "the movie cannot be read") }
        guard writer.startWriting() else {
            reader.cancelReading()
            throw Failure.cannotWrite(writer.error?.localizedDescription ?? "the story cannot be written")
        }
        writer.startSession(atSourceTime: .zero)

        var poster: CGImage?
        var shown: (reading: StoryReading, band: CGImage?)?
        var count = 0
        var pictureDone = false, soundDone = soundInput == nil
        // One loop feeds both: the writer takes picture and sound in step,
        // and holds one back until the other has caught up.
        while !(pictureDone && soundDone) {
            var moved = false
            if !pictureDone, pictureInput.isReadyForMoreMediaData {
                moved = true
                if let sample = frames.copyNextSampleBuffer(), let frame = CMSampleBufferGetImageBuffer(sample) {
                    let time = CMSampleBufferGetPresentationTimeStamp(sample)
                    // The frame's own moment, read by the core: a new band
                    // is drawn when the reading changes, each Blink.
                    let moment = StoryFrame.moment(start, after: time.seconds)
                    if let reading = StoryReading.read(clock, at: moment), reading != shown?.reading {
                        shown = (reading, await band(reading, moment, CGSize(width: width, height: height)))
                    }
                    let still = draw(shown?.band, on: frame, keeping: count == 0)
                    if count == 0 { poster = still }
                    guard adaptor.append(frame, withPresentationTime: time) else { break }
                    count += 1
                    if length > 0 { progress(min(time.seconds / length, 1)) }
                } else {
                    pictureInput.markAsFinished()
                    pictureDone = true
                }
            }
            if !soundDone, let soundInput, let samples, soundInput.isReadyForMoreMediaData {
                moved = true
                if let sample = samples.next() {
                    guard soundInput.append(sample) else { break }
                } else {
                    soundInput.markAsFinished()
                    soundDone = true
                }
            }
            // Cancelled, it does not throw: what was begun is cleared away below.
            if !moved { try? await Task.sleep(for: .milliseconds(2)) }
            // A writer or a reader that has failed takes and gives no more.
            if Task.isCancelled || writer.status != .writing || reader.status == .failed { break }
        }
        guard pictureDone, soundDone, reader.status != .failed, writer.status == .writing else {
            let why = reader.error?.localizedDescription ?? writer.error?.localizedDescription ?? "the writing was stopped"
            reader.cancelReading()
            writer.cancelWriting()
            try? FileManager.default.removeItem(at: url)
            throw reader.status == .failed ? Failure.cannotRead(why) : Failure.cannotWrite(why)
        }
        // As long as the movie, whose last picture may stand a while.
        writer.endSession(atSourceTime: CMTime(seconds: length, preferredTimescale: 90_000))
        await writer.finishWriting()
        guard writer.status == .completed, let poster else {
            try? FileManager.default.removeItem(at: url)
            throw Failure.cannotWrite(writer.error?.localizedDescription ?? "the story has no frame")
        }
        progress(1)
        return Story(url: url, poster: poster, width: width, height: height, duration: length, frames: count, hasSound: soundInput != nil)
    }

    /// Draws the band over the top of a frame, in place; answers the frame
    /// as a picture when it is to be `keeping`.
    private static func draw(_ band: CGImage?, on frame: CVPixelBuffer, keeping: Bool) -> CGImage? {
        CVPixelBufferLockBaseAddress(frame, [])
        defer { CVPixelBufferUnlockBaseAddress(frame, []) }
        let width = CVPixelBufferGetWidth(frame), height = CVPixelBufferGetHeight(frame)
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(
                  data: CVPixelBufferGetBaseAddress(frame), width: width, height: height, bitsPerComponent: 8,
                  bytesPerRow: CVPixelBufferGetBytesPerRow(frame), space: space,
                  bitmapInfo: CGBitmapInfo.byteOrder32Little.rawValue | CGImageAlphaInfo.premultipliedFirst.rawValue)
        else { return nil }
        if let band {
            // The band is as wide as the frame; its top is the frame's top.
            let tall = CGFloat(band.height) * CGFloat(width) / CGFloat(band.width)
            context.interpolationQuality = .high
            context.draw(band, in: CGRect(x: 0, y: CGFloat(height) - tall, width: CGFloat(width), height: tall))
        }
        return keeping ? context.makeImage() : nil
    }
}
