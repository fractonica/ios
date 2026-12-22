import CoreImage
import Foundation
import os
import VideoToolbox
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
        /// When the next picture is due, by the pictures' own clock.
        var due = -Double.infinity
    }

    private let state = OSAllocatedUnfairLock(initialState: State())
    private let queue = DispatchQueue(label: "org.fractonica.live.encoder", qos: .userInitiated)
    private let give: Give
    // The rest is touched on `queue` only.
    private var tools: Tools?
    /// Under 1 while pictures came out larger than a stream carries.
    private var fineness = 1.0

    init(give: @escaping Give) { self.give = give }

    /// What the hub wishes for from now on; `nil`: nothing.
    func set(_ wish: CameraWish?) {
        state.withLock {
            if $0.wish?.mostPerSecond != wish?.mostPerSecond { $0.due = -.infinity }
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
            if wish.mostPerSecond > 0 {
                // A little early counts: the camera's own pace is not exactly even.
                guard time >= $0.due - 0.004 else { return nil }
                let step = 1 / Double(wish.mostPerSecond)
                $0.due = time - $0.due > step ? time + step : $0.due + step
            }
            $0.isBusy = true
            return wish
        }
        guard let wish else { return false }
        let handed = Handed(picture: picture), began = ContinuousClock.now
        queue.async {
            let data = autoreleasepool { self.encode(handed.picture, wish) }
            self.state.withLock { $0.isBusy = false }
            if let data { self.give(data, age + (ContinuousClock.now - began) / .seconds(1)) }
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
        if tools?.size ?? (0, 0) != size { tools = Tools(size: size) }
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

    /// The system's scaler and its JPEG encoder, for pictures of one size.
    private final class Tools {
        let size: (width: Int, height: Int)
        private let scaler: VTPixelTransferSession
        private let pool: CVPixelBufferPool
        /// `nil` where the system has no JPEG encoder of its own; then Core Image writes them.
        private var encoder: VTCompressionSession?
        private var quality = -1.0
        private lazy var writer = CIContext(options: [.cacheIntermediates: false])

        init?(size: (width: Int, height: Int)) {
            var scaler: VTPixelTransferSession?, pool: CVPixelBufferPool?
            VTPixelTransferSessionCreate(allocator: nil, pixelTransferSessionOut: &scaler)
            let kind: [CFString: Any] = [
                kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_420YpCbCr8BiPlanarFullRange, kCVPixelBufferWidthKey: size.width,
                kCVPixelBufferHeightKey: size.height, kCVPixelBufferIOSurfacePropertiesKey: [String: Any](),
            ]
            CVPixelBufferPoolCreate(nil, nil, kind as CFDictionary, &pool)
            guard let scaler, let pool else { return nil }
            (self.size, self.scaler, self.pool) = (size, scaler, pool)
            // What of the picture does not fit the shape is cut off. A JPEG's
            // colours are BT.601's; a camera's are BT.709's, and would shift.
            VTSessionSetProperty(scaler, key: kVTPixelTransferPropertyKey_ScalingMode, value: kVTScalingMode_Trim)
            VTSessionSetProperty(scaler, key: kVTPixelTransferPropertyKey_DestinationYCbCrMatrix, value: kCVImageBufferYCbCrMatrix_ITU_R_601_4)
            VTSessionSetProperty(scaler, key: kVTPixelTransferPropertyKey_RealTime, value: kCFBooleanTrue)
            var encoder: VTCompressionSession?
            VTCompressionSessionCreate(
                allocator: nil, width: Int32(size.width), height: Int32(size.height), codecType: kCMVideoCodecType_JPEG, encoderSpecification: nil,
                imageBufferAttributes: nil, compressedDataAllocator: nil, outputCallback: nil, refcon: nil, compressionSessionOut: &encoder)
            if let encoder { VTSessionSetProperty(encoder, key: kVTCompressionPropertyKey_RealTime, value: kCFBooleanTrue) }
            self.encoder = encoder
        }

        deinit {
            VTPixelTransferSessionInvalidate(scaler)
            if let encoder { VTCompressionSessionInvalidate(encoder) }
        }

        func jpeg(of picture: CVPixelBuffer, quality: Double) -> Data? {
            var scaled: CVPixelBuffer?
            CVPixelBufferPoolCreatePixelBuffer(nil, pool, &scaled)
            guard let scaled, VTPixelTransferSessionTransferImage(scaler, from: picture, to: scaled) == noErr else { return nil }
            guard let encoder else { return written(scaled, quality) }
            if quality != self.quality {
                VTSessionSetProperty(encoder, key: kVTCompressionPropertyKey_Quality, value: quality as CFNumber)
                self.quality = quality
            }
            let made = OSAllocatedUnfairLock<Data?>(initialState: nil)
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
