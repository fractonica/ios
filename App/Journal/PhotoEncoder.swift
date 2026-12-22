import CoreGraphics
import Foundation
import ImageIO

/// Pictures in and out of the journal's files.
enum PhotoEncoder {
    struct Photo: Sendable {
        let data: Data
        /// `image/heic`, or `image/jpeg` where this system writes no HEIC.
        let type: String
        let width: Int
        let height: Int
    }

    /// The long side of a kept photo, in pixels.
    static let longSide = 2048

    /// A picked picture as the journal keeps it: upright, its long side at
    /// most ``longSide``, HEIC at quality 0.8 (JPEG where HEIC cannot be
    /// written). Only the pixels are kept: where and with what it was taken
    /// is left out.
    static func encode(_ data: Data) -> Photo? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil), let image = picture(from: source, longSide: longSide) else { return nil }
        return encode(image)
    }

    /// A picture made here (a story's still) as the journal keeps it: its
    /// pixels as they are, HEIC at quality 0.8, or JPEG.
    static func encode(_ image: CGImage) -> Photo? {
        for (type, identifier) in [("image/heic", "public.heic"), ("image/jpeg", "public.jpeg")] {
            let output = NSMutableData()
            guard let destination = CGImageDestinationCreateWithData(output, identifier as CFString, 1, nil) else { continue }
            CGImageDestinationAddImage(destination, image, [kCGImageDestinationLossyCompressionQuality: 0.8] as CFDictionary)
            if CGImageDestinationFinalize(destination), output.length > 0 {
                return Photo(data: output as Data, type: type, width: image.width, height: image.height)
            }
        }
        return nil
    }

    /// The picture in a file, upright and no larger than asked.
    static func picture(at url: URL, longSide: Int) -> CGImage? {
        CGImageSourceCreateWithURL(url as CFURL, nil).flatMap { picture(from: $0, longSide: longSide) }
    }

    private static func picture(from source: CGImageSource, longSide: Int) -> CGImage? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: longSide, kCGImageSourceShouldCacheImmediately: true,
        ]
        return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
    }
}
