import CoreImage
import CoreVideo
import VideoToolbox

/// Makes a picture as large as another one. What does not fit the shape is cut
/// off, the same on both sides. A JPEG's colours are BT.601's; a camera's are
/// BT.709's, and would shift: they are turned into the former.
protocol Scaler: AnyObject {
    func scale(_ picture: CVPixelBuffer, into scaled: CVPixelBuffer) -> Bool
}

enum Scalers {
    static func make() -> (any Scaler)? {
        if #available(iOS 16.0, macOS 13.0, *) { SystemScaler() } else { ImageScaler() }
    }
}

/// The system's own, in its video hardware.
@available(iOS 16.0, macOS 13.0, *)
final class SystemScaler: Scaler {
    private let session: VTPixelTransferSession

    init?() {
        var made: VTPixelTransferSession?
        VTPixelTransferSessionCreate(allocator: nil, pixelTransferSessionOut: &made)
        guard let made else { return nil }
        session = made
        VTSessionSetProperty(session, key: kVTPixelTransferPropertyKey_ScalingMode, value: kVTScalingMode_Trim)
        VTSessionSetProperty(session, key: kVTPixelTransferPropertyKey_DestinationYCbCrMatrix, value: kCVImageBufferYCbCrMatrix_ITU_R_601_4)
        VTSessionSetProperty(session, key: kVTPixelTransferPropertyKey_RealTime, value: kCFBooleanTrue)
    }

    deinit { VTPixelTransferSessionInvalidate(session) }

    func scale(_ picture: CVPixelBuffer, into scaled: CVPixelBuffer) -> Bool {
        VTPixelTransferSessionTransferImage(session, from: picture, to: scaled) == noErr
    }
}

/// Core Image's, before iOS 16.
final class ImageScaler: Scaler {
    private let context = CIContext(options: [.cacheIntermediates: false])
    private let colours = CGColorSpace(name: CGColorSpace.sRGB)

    func scale(_ picture: CVPixelBuffer, into scaled: CVPixelBuffer) -> Bool {
        let image = CIImage(cvPixelBuffer: picture), from = image.extent
        let to = CGRect(x: 0, y: 0, width: CVPixelBufferGetWidth(scaled), height: CVPixelBufferGetHeight(scaled))
        let by = max(to.width / from.width, to.height / from.height)
        // Said before it is drawn into: Core Image writes the colours that the picture is marked with.
        CVBufferSetAttachment(scaled, kCVImageBufferYCbCrMatrixKey, kCVImageBufferYCbCrMatrix_ITU_R_601_4, .shouldPropagate)
        let placed = image
            .transformed(by: CGAffineTransform(scaleX: by, y: by))
            .transformed(by: CGAffineTransform(translationX: (to.width - from.width * by) / 2, y: (to.height - from.height * by) / 2))
        context.render(placed, to: scaled, bounds: to, colorSpace: colours)
        return true
    }
}
