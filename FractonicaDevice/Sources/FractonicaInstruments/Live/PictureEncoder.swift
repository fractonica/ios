import CoreImage
import Foundation
import VideoToolbox
import FractonicaEarlier
import FractonicaNode

/// Turns a camera's pictures into the JPEGs its hub wishes for: cut to the
/// wish's shape, scaled down to its size (never up), at its quality and pace.
///
/// The camera goes on as it is while the wish changes. One picture is made at
/// a time; what comes meanwhile is let go, so nothing queues and none is old.
final class PictureEncoder: @unchecked Sendable {
    /// Takes a finished picture and how long ago it was seen.
    typealias Give = @Sendable (Data, _ age: Double) -> Void

    private struct State {
        var wish: CameraWish?
        var isBusy = false
        var pace = Pace()
    }

    private let state = Locked(State())
    private let queue = DispatchQueue(label: "org.fractonica.live.encoder", qos: .userInitiated)
    private let give: Give
    private let scaler: @Sendable () -> (any Scaler)?
    // The rest is touched on `queue` only.
    private var tools: Tools?
    /// Under 1 while pictures came out larger than a stream carries.
    private var fineness = 1.0

    /// `scaler`: a test's, in the place of what this system has.
    init(scaler: @escaping @Sendable () -> (any Scaler)? = Scalers.make, give: @escaping Give) {
        (self.scaler, self.give) = (scaler, give)
    }

    /// What the hub wishes for from now on; `nil`: nothing.
    func set(_ wish: CameraWish?) {
        state.withLock {
            if $0.wish?.mostPerSecond != wish?.mostPerSecond { $0.pace = Pace() }
            $0.wish = wish
        }
        if wish == nil { queue.async { self.tools = nil } }
    }

    /// A picture as the camera gives it, upright, seen at `time` (seconds of
    /// a clock that runs evenly) and `age` seconds ago. Answers whether it is used.
    @discardableResult
    func offer(_ picture: CVPixelBuffer, at time: Double, age: Double) -> Bool {
        let wish: CameraWish? = state.withLock {
            guard let wish = $0.wish, !$0.isBusy else { return nil }
            if wish.mostPerSecond > 0, !$0.pace.isDue(at: time, every: 1 / Double(wish.mostPerSecond)) { return nil }
            $0.isBusy = true
            return wish
        }
        guard let wish else { return false }
        let handed = Handed(picture: picture), began = Tick.now
        queue.async {
            let data = autoreleasepool { self.encode(handed.picture, wish) }
            self.state.withLock { $0.isBusy = false }
            if let data { self.give(data, age + began.age) }
        }
        return true
    }

    private struct Handed: @unchecked Sendable { let picture: CVPixelBuffer }

    // MARK: Making one

    /// The sides of the JPEG made of a picture so large: the wish's shape,
    /// lying or standing as the picture does, and no larger than the picture.
    static func size(of picture: (width: Int, height: Int), for wish: CameraWish) -> (width: Int, height: Int) {
        let stands = picture.height > picture.width
        let width = stands ? wish.shortSide : wish.longSide, height = stands ? wish.longSide : wish.shortSide
        let scale = min(1, Double(picture.width) / Double(max(width, 1)), Double(picture.height) / Double(max(height, 1)))
        func even(_ side: Int) -> Int { max(2, Int((Double(side) * scale / 2).rounded()) * 2) }
        return (even(width), even(height))
    }

    private func encode(_ picture: CVPixelBuffer, _ wish: CameraWish) -> Data? {
        let size = PictureEncoder.size(of: (CVPixelBufferGetWidth(picture), CVPixelBufferGetHeight(picture)), for: wish)
        if tools?.size ?? (0, 0) != size { tools = Tools(size: size, scaler: scaler()) }
        guard let tools else { return nil }
        guard let data = tools.jpeg(of: picture, quality: max(0.05, Double(wish.quality) / 100 * fineness)) else {
            // The system ends an encoder when the app was away: another one for the next picture.
            self.tools = nil
            return nil
        }
        guard data.count <= NodeFeed.largestPicture else {
            fineness = max(0.1, fineness * 0.7)
            return nil
        }
        // Fine again, step by step, while there is room.
        if fineness < 1, data.count < NodeFeed.largestPicture / 2 { fineness = min(1, fineness * 1.02) }
        return data
    }

    /// The scaler and the system's JPEG encoder, for pictures of one size.
    private final class Tools {
        let size: (width: Int, height: Int)
        private let scaler: any Scaler
        private let pool: CVPixelBufferPool
        /// `nil` where the system has no JPEG encoder of its own; then Core Image writes them.
        private var encoder: VTCompressionSession?
        private var quality = -1.0
        private lazy var writer = CIContext(options: [.cacheIntermediates: false])

        init?(size: (width: Int, height: Int), scaler: (any Scaler)?) {
            var pool: CVPixelBufferPool?
            let kind: [CFString: Any] = [
                kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_420YpCbCr8BiPlanarFullRange, kCVPixelBufferWidthKey: size.width,
                kCVPixelBufferHeightKey: size.height, kCVPixelBufferIOSurfacePropertiesKey: [String: Any](),
            ]
            CVPixelBufferPoolCreate(nil, nil, kind as CFDictionary, &pool)
            guard let scaler, let pool else { return nil }
            (self.size, self.scaler, self.pool) = (size, scaler, pool)
            var encoder: VTCompressionSession?
            VTCompressionSessionCreate(
                allocator: nil, width: Int32(size.width), height: Int32(size.height), codecType: kCMVideoCodecType_JPEG, encoderSpecification: nil,
                imageBufferAttributes: nil, compressedDataAllocator: nil, outputCallback: nil, refcon: nil, compressionSessionOut: &encoder)
            if let encoder { VTSessionSetProperty(encoder, key: kVTCompressionPropertyKey_RealTime, value: kCFBooleanTrue) }
            self.encoder = encoder
        }

        deinit { if let encoder { VTCompressionSessionInvalidate(encoder) } }

        func jpeg(of picture: CVPixelBuffer, quality: Double) -> Data? {
            var scaled: CVPixelBuffer?
            CVPixelBufferPoolCreatePixelBuffer(nil, pool, &scaled)
            guard let scaled, scaler.scale(picture, into: scaled) else { return nil }
            guard let encoder else { return written(scaled, quality) }
            if quality != self.quality {
                VTSessionSetProperty(encoder, key: kVTCompressionPropertyKey_Quality, value: quality as CFNumber)
                self.quality = quality
            }
            let made = Locked<Data?>(nil)
            let asked = VTCompressionSessionEncodeFrame(
                encoder, imageBuffer: scaled, presentationTimeStamp: .zero, duration: .invalid, frameProperties: nil, infoFlagsOut: nil
            ) { status, _, sample in
                guard status == noErr, let bytes = sample.flatMap(CMSampleBufferGetDataBuffer) else { return }
                let data = try? bytes.dataBytes()
                made.withLock { $0 = data }
            }
            guard asked == noErr, VTCompressionSessionCompleteFrames(encoder, untilPresentationTimeStamp: .invalid) == noErr else { return nil }
            return made.withLock { $0 }
        }

        private func written(_ picture: CVPixelBuffer, _ quality: Double) -> Data? {
            guard let colours = CGColorSpace(name: CGColorSpace.sRGB) else { return nil }
            let option = CIImageRepresentationOption(rawValue: kCGImageDestinationLossyCompressionQuality as String)
            return writer.jpegRepresentation(of: CIImage(cvPixelBuffer: picture), colorSpace: colours, options: [option: quality])
        }
    }
}

/// Whether a camera's pictures may be shown yet. The first one is the one a
/// photograph takes: it waits for the light, a second at the most.
struct FirstLight: Sendable {
    /// A camera that does not tell that it adjusts is given this long, in seconds.
    var least = 0.0
    private var first: Double?
    private var count = 0
    private(set) var isSettled = false

    init(least: Double = 0) { self.least = least }

    /// Asked with every picture, seen at `time` (seconds of an even clock).
    mutating func isGood(at time: Double, adjusts: @autoclosure () -> Bool) -> Bool {
        if isSettled { return true }
        count += 1
        let first = first ?? time
        self.first = first
        isSettled = time - first >= 1 || (count > 4 && time - first >= least && !adjusts())
        return isSettled
    }
}
