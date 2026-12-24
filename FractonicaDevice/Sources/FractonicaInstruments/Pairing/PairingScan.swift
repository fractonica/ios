import CoreGraphics
import CoreVideo
import FractonicaClient
import Foundation
import Vision

/// Reading a hub's pairing code from a picture: what the QR codes in it say,
/// and the pairing link among that.
///
/// The code `fr records pair` shows holds the pairing link and nothing else
/// (`fractonica://pair?hub=…&code=…`, devices spec 13). A code that says
/// anything else is not a hub's, and is passed over.
public enum PairingScan {
    /// The pairing link among what was read: the first text that is one.
    public static func link(in payloads: [String]) -> PairingLink? {
        payloads.lazy.compactMap { text in
            URL(string: text.trimmingCharacters(in: .whitespacesAndNewlines)).flatMap(PairingLink.init(url:))
        }.first
    }

    /// What the QR codes in a picture say.
    public static func payloads(in image: CGImage) -> [String] {
        read(VNImageRequestHandler(cgImage: image))
    }

    /// What the QR codes in a frame of the camera say.
    public static func payloads(in frame: CVPixelBuffer) -> [String] {
        read(VNImageRequestHandler(cvPixelBuffer: frame))
    }

    private static func read(_ handler: VNImageRequestHandler) -> [String] {
        let request = VNDetectBarcodesRequest()
        request.symbologies = [.qr]
        guard (try? handler.perform([request])) != nil else { return [] }
        return (request.results ?? []).compactMap(\.payloadStringValue)
    }
}
