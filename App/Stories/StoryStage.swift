import AVFoundation
import CoreImage
import FractonicaKit
import VideoToolbox

/// Which cameras a story shows: one, or both at once, the front one's
/// picture over the back one's as the first Fractonica app filmed a moment
/// (the owner, 2026-12-21). It can be changed while a story runs.
enum StoryCameras: String, CaseIterable, Sendable {
    case back, both, front

    var word: String { rawValue.capitalized }
}

/// One of the two cameras.
enum StorySide: Sendable {
    case back, front
}

/// Puts what the cameras see into one upright picture, a new one for every
/// frame. Used on one queue only.
final class StoryMixer {
    let width: Int
    let height: Int
    private let context = CIContext(options: [.cacheIntermediates: false])
    private let colours = CGColorSpace(name: CGColorSpace.itur_709) ?? CGColorSpaceCreateDeviceRGB()
    private var pool: CVPixelBufferPool?

    init(width: Int, height: Int) {
        (self.width, self.height) = (width, height)
        CVPixelBufferPoolCreate(nil, nil, [
            kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey: width, kCVPixelBufferHeightKey: height,
            kCVPixelBufferIOSurfacePropertiesKey: [String: Any](), kCVPixelBufferMetalCompatibilityKey: true,
        ] as CFDictionary, &pool)
    }

    /// The picture, under the strip at its top, which is left black: one
    /// camera's filling it, or the front one's square and under it the back
    /// one's. `nil` when the camera it is to show has shown nothing yet.
    func picture(_ cameras: StoryCameras, back: CVPixelBuffer?, front: CVPixelBuffer?) -> CVPixelBuffer? {
        let whole = CGRect(x: 0, y: 0, width: width, height: height)
        // Core Image counts from the foot: the strip is the last of it, the upper square the later one.
        let seen = CGRect(x: 0, y: 0, width: whole.width, height: whole.height - StoryFrame.strip(of: whole.height))
        var image = CIImage(color: .black).cropped(to: whole)
        switch cameras {
        case .back, .front:
            guard let one = cameras == .back ? back : front else { return nil }
            image = StoryMixer.fill(seen, with: one).composited(over: image)
        case .both:
            guard back != nil || front != nil else { return nil }
            let (lower, upper) = seen.divided(atDistance: seen.height / 2, from: .minYEdge)
            if let back { image = StoryMixer.fill(lower, with: back).composited(over: image) }
            if let front { image = StoryMixer.fill(upper, with: front).composited(over: image) }
        }
        return draw(image)
    }

    /// Any image as a picture of this size.
    func draw(_ image: CIImage) -> CVPixelBuffer? {
        guard let pool else { return nil }
        var made: CVPixelBuffer?
        CVPixelBufferPoolCreatePixelBuffer(nil, pool, &made)
        guard let made else { return nil }
        context.render(image, to: made, bounds: CGRect(x: 0, y: 0, width: width, height: height), colorSpace: colours)
        CVBufferSetAttachment(made, kCVImageBufferCGColorSpaceKey, colours, .shouldPropagate)
        return made
    }

    /// A camera's whole frame as a picture.
    func still(_ frame: CVPixelBuffer) -> CGImage? {
        let image = CIImage(cvPixelBuffer: frame)
        return context.createCGImage(image, from: image.extent, format: .RGBA8, colorSpace: colours)
    }

    /// A camera's frame filling `frame`: its middle, cut to the frame's shape.
    private static func fill(_ frame: CGRect, with buffer: CVPixelBuffer) -> CIImage {
        let image = CIImage(cvPixelBuffer: buffer), size = image.extent.size
        let scale = max(frame.width / size.width, frame.height / size.height)
        return image
            .transformed(by: CGAffineTransform(scaleX: scale, y: scale))
            .transformed(by: CGAffineTransform(
                translationX: frame.midX - size.width * scale / 2, y: frame.midY - size.height * scale / 2))
            .cropped(to: frame)
    }
}

/// Writes the plain movie as the frames come. Used on one queue only.
private final class StoryRecorder: @unchecked Sendable {
    let url: URL
    private let writer: AVAssetWriter
    private let picture: AVAssetWriterInput
    private let adaptor: AVAssetWriterInputPixelBufferAdaptor
    private let sound: AVAssetWriterInput?
    private(set) var first: CMTime?
    private var last = CMTime.negativeInfinity
    /// Until when the movie has its sound, and how that sound is made up.
    private var heard = CMTime.invalid
    private var format: CMAudioFormatDescription?
    /// How far the sound may be behind the picture before it is silence.
    private static let patience = 0.5

    init(width: Int, height: Int, hears: Bool) throws {
        url = FileManager.default.temporaryDirectory.appendingPathComponent("film-\(UUID().uuidString).mov")
        writer = try AVAssetWriter(outputURL: url, fileType: .mov)
        let pixels = Double(width * height) / Double(1080 * 1920)
        picture = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.hevc, AVVideoWidthKey: width, AVVideoHeightKey: height,
            AVVideoColorPropertiesKey: [
                AVVideoColorPrimariesKey: AVVideoColorPrimaries_ITU_R_709_2, AVVideoTransferFunctionKey: AVVideoTransferFunction_ITU_R_709_2,
                AVVideoYCbCrMatrixKey: AVVideoYCbCrMatrix_ITU_R_709_2,
            ],
            AVVideoCompressionPropertiesKey: [
                // Far more than the story's own: it is written once more.
                AVVideoAverageBitRateKey: max(Int(18_000_000 * pixels), 1_000_000), AVVideoExpectedSourceFrameRateKey: 30,
                AVVideoProfileLevelKey: kVTProfileLevel_HEVC_Main_AutoLevel as String,
            ] as [String: Any],
        ])
        picture.expectsMediaDataInRealTime = true
        adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: picture, sourcePixelBufferAttributes: nil)
        guard writer.canAdd(picture) else { throw StoryWriter.Failure.cannotWrite("this system writes no HEVC picture") }
        writer.add(picture)
        var input: AVAssetWriterInput?
        if hears {
            let made = AVAssetWriterInput(mediaType: .audio, outputSettings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 48_000, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 96_000,
            ])
            made.expectsMediaDataInRealTime = true
            if writer.canAdd(made) {
                writer.add(made)
                input = made
            }
        }
        sound = input
        guard writer.startWriting() else {
            throw StoryWriter.Failure.cannotWrite(writer.error?.localizedDescription ?? "the film cannot be written")
        }
    }

    /// Takes a frame; `false` when it was not taken (it is late, or the
    /// writer is behind: a frame is dropped rather than the camera held up).
    @discardableResult
    func take(_ frame: CVPixelBuffer, at time: CMTime) -> Bool {
        guard writer.status == .writing, time > last else { return false }
        if first == nil {
            writer.startSession(atSourceTime: time)
            first = time
        }
        // The microphone is someone else's for a while: the picture goes on in silence.
        if heard.isNumeric, (time - heard).seconds > StoryRecorder.patience { keepSilent(until: time) }
        guard picture.isReadyForMoreMediaData, adaptor.append(frame, withPresentationTime: time) else { return false }
        last = time
        return true
    }

    func hear(_ sample: CMSampleBuffer) {
        let start = CMSampleBufferGetPresentationTimeStamp(sample)
        // The movie begins with its first frame: what was heard before is not in it.
        guard writer.status == .writing, let sound, let first, start >= first else { return }
        if heard.isNumeric {
            // Silence stands there already, or something is missing before it.
            guard (start - heard).seconds > -0.01 else { return }
            if (start - heard).seconds > 0.05 { keepSilent(until: start) }
        }
        guard sound.isReadyForMoreMediaData, sound.append(sample) else { return }
        heard = start + CMSampleBufferGetDuration(sample)
        format = CMSampleBufferGetFormatDescription(sample)
    }

    /// Silence from where the sound ended to `time`, so that what is heard
    /// later stands at its own moment.
    private func keepSilent(until time: CMTime) {
        guard let sound, let format, let described = CMAudioFormatDescriptionGetStreamBasicDescription(format)?.pointee,
              described.mSampleRate > 0, described.mBytesPerFrame > 0
        else { return }
        let rate = described.mSampleRate
        var left = Int((time - heard).seconds * rate)
        while left > 0, sound.isReadyForMoreMediaData {
            let count = min(left, Int(rate))
            guard let silence = StoryRecorder.silence(count, format, bytes: count * Int(described.mBytesPerFrame), at: heard), sound.append(silence)
            else { return }
            heard = heard + CMTime(value: CMTimeValue(count), timescale: CMTimeScale(rate))
            left -= count
        }
    }

    private static func silence(_ count: Int, _ format: CMAudioFormatDescription, bytes: Int, at time: CMTime) -> CMSampleBuffer? {
        var block: CMBlockBuffer?, made: CMSampleBuffer?
        guard CMBlockBufferCreateWithMemoryBlock(
            allocator: nil, memoryBlock: nil, blockLength: bytes, blockAllocator: nil, customBlockSource: nil, offsetToData: 0, dataLength: bytes,
            flags: kCMBlockBufferAssureMemoryNowFlag, blockBufferOut: &block) == noErr, let block,
            CMBlockBufferFillDataBytes(with: 0, blockBuffer: block, offsetIntoDestination: 0, dataLength: bytes) == noErr
        else { return nil }
        CMAudioSampleBufferCreateReadyWithPacketDescriptions(
            allocator: nil, dataBuffer: block, formatDescription: format, sampleCount: count, presentationTimeStamp: time,
            packetDescriptions: nil, sampleBufferOut: &made)
        return made
    }

    /// Whether the disk has room for more of it, and for the story made of
    /// it, a third as large.
    func hasRoom(_ free: Int64) -> Bool {
        let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int64) ?? 0
        return free > StoryRecorder.reserve + size / 2
    }

    /// Bytes that are left to the rest of the phone.
    static let reserve: Int64 = 500_000_000

    /// - Parameter seconds: how long the movie is, where it ran its whole
    ///   length: its last picture stands until then, though the writer may
    ///   have dropped the ones after it. Else it ends with its last frame.
    func finish(after seconds: Double?, _ done: @escaping @Sendable (Bool) -> Void) {
        guard writer.status == .writing, last.isNumeric, let first else {
            writer.cancelWriting()
            return done(false)
        }
        if let seconds {
            let end = first + CMTime(seconds: seconds, preferredTimescale: 90_000)
            if end > last { writer.endSession(atSourceTime: end) }
        }
        picture.markAsFinished()
        sound?.markAsFinished()
        writer.finishWriting { done(self.writer.status == .completed) }
    }
}

/// Where the cameras' frames and the microphone's sound come together: it
/// shows the picture as it will be filmed, and films it. The cameras shown
/// can change at any moment, and the film runs on (the owner, 2026-12-21).
///
/// It knows no camera: `StoryCamera` feeds it on a phone, `StoryStandIn` in
/// a simulator, and a test by hand.
final class StoryStage: @unchecked Sendable {
    /// A plain movie as filmed, and the moment of its first frame.
    struct Film: Sendable {
        let url: URL
        let start: Instant
    }

    /// Everything here happens on it; the sources hand their frames over on it.
    let queue = DispatchQueue(label: "org.fractonica.story", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private let mixer: StoryMixer
    private var cameras = StoryCameras.back
    private var seen: (back: CVPixelBuffer?, front: CVPixelBuffer?)
    private var show: (@Sendable (CVPixelBuffer) -> Void)?
    private var recorder: StoryRecorder?
    /// How many seconds the film that runs lasts: for ever, but for a muted call's.
    private var longest = Double.infinity
    private var lasts: (@Sendable (Instant) -> Double)?
    /// The bytes the disk has left, asked for every few seconds of a film.
    private let free: @Sendable () -> Int64
    private var looked = CMTime.negativeInfinity
    private var hears = false
    private var clock: CMClock?
    private var start: Instant?
    private var began: (@Sendable (Instant) -> Void)?
    private var ended: CheckedContinuation<Film?, Never>?

    init(
        width: Int = StoryFrame.pixels.width, height: Int = StoryFrame.pixels.height, free: @escaping @Sendable () -> Int64 = StoryStage.freeSpace
    ) {
        mixer = StoryMixer(width: width, height: height)
        self.free = free
    }

    /// The bytes left on the disk the films are written to; as many as one
    /// likes where the system does not say.
    static let freeSpace: @Sendable () -> Int64 = {
        let found = try? FileManager.default.attributesOfFileSystem(forPath: NSTemporaryDirectory())[.systemFreeSize] as? Int64
        return (found ?? nil) ?? .max
    }

    /// What the sources are: whether they hear, and the clock their frames
    /// are timed by. Called on ``queue``.
    func set(hears: Bool, clock: CMClock?) {
        (self.hears, self.clock) = (hears, clock)
    }

    /// Where each finished picture is shown.
    func onPicture(_ show: (@Sendable (CVPixelBuffer) -> Void)?) {
        queue.async { self.show = show }
    }

    /// Shows, and films from here on, these cameras.
    func turn(to cameras: StoryCameras) {
        queue.async { self.cameras = cameras }
    }

    // MARK: What the sources hand over (on `queue`)

    func frame(_ buffer: CVPixelBuffer, from side: StorySide, at time: CMTime) {
        dispatchPrecondition(condition: .onQueue(queue))
        switch side {
        case .back: seen.back = buffer
        case .front: seen.front = buffer
        }
        // One camera's frames set the pace: the back one's where both show,
        // each with the front one's latest.
        let leads: StorySide = cameras == .front ? .front : .back
        guard side == leads else { return }
        autoreleasepool {
            guard let picture = mixer.picture(cameras, back: seen.back, front: seen.front) else { return }
            show?(picture)
            record(picture, at: time)
        }
    }

    func sound(_ sample: CMSampleBuffer) {
        dispatchPrecondition(condition: .onQueue(queue))
        recorder?.hear(sample)
    }

    private func record(_ picture: CVPixelBuffer, at time: CMTime) {
        guard let recorder, ended != nil else { return }
        if let first = recorder.first, (time - first).seconds >= longest { return finish(after: longest) }
        // A disk that fills up would spoil the whole film: what there is of it is kept.
        if (time - looked).seconds >= 5 {
            looked = time
            guard recorder.hasRoom(free()) else { return finish() }
        }
        guard recorder.take(picture, at: time), start == nil else { return }
        // The moment the first frame was seen: a little before it came here.
        let late = clock.map { ($0.time - time).seconds } ?? 0
        let moment = StoryFrame.moment(.now, after: -min(max(late.isFinite ? late : 0, 0), 1))
        start = moment
        if let lasts { longest = lasts(moment) }
        began?(moment)
    }

    // MARK: Filming

    /// Films until ``stop()``, however long that is (the owner, 2026-12-23).
    /// Only a disk that is nearly full ends it before.
    /// - Parameters:
    ///   - lasts: for a film nobody stops: how many seconds it runs, told
    ///     the moment of the first frame.
    ///   - began: told the moment of the first frame, as it is filmed.
    /// - Returns: the plain movie; `nil` when nothing was filmed.
    func film(lasts: (@Sendable (Instant) -> Double)? = nil, began: @escaping @Sendable (Instant) -> Void) async -> Film? {
        await withCheckedContinuation { continuation in
            queue.async {
                guard self.recorder == nil, let recorder = try? StoryRecorder(width: self.mixer.width, height: self.mixer.height, hears: self.hears)
                else { return continuation.resume(returning: nil) }
                (self.recorder, self.ended, self.began) = (recorder, continuation, began)
                (self.start, self.longest, self.lasts, self.looked) = (nil, .infinity, lasts, .negativeInfinity)
                guard let lasts else { return }
                // Were the cameras to fall silent, it still ends.
                self.queue.asyncAfter(deadline: .now() + lasts(.now) + 1) {
                    if self.recorder === recorder { self.finish() }
                }
            }
        }
    }

    func stop() {
        queue.async { self.finish() }
    }

    /// What a camera sees now, as a picture of its own; `nil` when it has
    /// shown nothing.
    func still(_ side: StorySide) async -> CGImage? {
        await withCheckedContinuation { continuation in
            queue.async {
                let frame = side == .front ? self.seen.front : self.seen.back
                continuation.resume(returning: frame.flatMap(self.mixer.still))
            }
        }
    }

    /// Forgets what the cameras last saw (they were stopped).
    func forget() {
        queue.async { self.seen = (nil, nil) }
    }

    private func finish(after seconds: Double? = nil) {
        guard let recorder, let ended else { return }
        let start = start
        (self.recorder, self.ended, self.began, self.lasts, self.start) = (nil, nil, nil, nil, nil)
        recorder.finish(after: seconds) { whole in
            guard whole, let start else {
                try? FileManager.default.removeItem(at: recorder.url)
                return ended.resume(returning: nil)
            }
            ended.resume(returning: Film(url: recorder.url, start: start))
        }
    }
}
