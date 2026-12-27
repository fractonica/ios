#if os(iOS)
import AVFoundation
import SwiftUI
import FractonicaClient

/// The camera's session and the reading of its frames, on a queue of their
/// own: nothing of it runs on the main thread but the picture.
public final class CodeCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    public enum State: Equatable, Sendable {
        case asking, running, refused, none

        public var spoken: String {
            switch self {
            case .asking: return "Asking"
            case .running: return "On"
            case .refused: return "Refused"
            case .none: return "No camera"
            }
        }
    }

    /// The picture is drawn from it (`CameraPreview`).
    public let session = AVCaptureSession()
    /// Each pairing link read, once per start.
    public let links: AsyncStream<PairingLink>
    private let tell: AsyncStream<PairingLink>.Continuation
    private let queue = DispatchQueue(label: "org.fractonica.scan")
    // The rest is touched on `queue` only.
    private var isSetUp = false
    private var isReading = false
    private var lastLook = Date.distantPast

    override public init() {
        (links, tell) = AsyncStream.makeStream(bufferingPolicy: .bufferingNewest(1))
        super.init()
    }

    /// Asks for the camera where it must, and starts it.
    public func start() async -> State {
        guard AVCaptureDevice.default(for: .video) != nil else { return .none }
        guard await CaptureAccess.allowed(.video) else { return .refused }
        return await withCheckedContinuation { continuation in
            queue.async {
                guard self.isSetUp || self.setUp() else { return continuation.resume(returning: .none) }
                self.isReading = true
                if !self.session.isRunning { self.session.startRunning() }
                continuation.resume(returning: .running)
            }
        }
    }

    /// Returns when the camera is free for someone else.
    public func stop() async {
        await withCheckedContinuation { done in
            queue.async {
                self.isReading = false
                if self.session.isRunning { self.session.stopRunning() }
                done.resume()
            }
        }
    }

    private func setUp() -> Bool {
        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back) ?? AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device) else { return false }
        let output = AVCaptureVideoDataOutput()
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: queue)
        // It hears nothing, and leaves the app's sound as it is.
        session.automaticallyConfiguresApplicationAudioSession = false
        session.beginConfiguration()
        defer { session.commitConfiguration() }
        guard session.canAddInput(input), session.canAddOutput(output) else { return false }
        session.addInput(input)
        session.addOutput(output)
        isSetUp = true
        return true
    }

    public func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        // A few looks a second read a code as soon as it is held still, and
        // leave the phone cool.
        guard isReading, Date().timeIntervalSince(lastLook) > 0.15, let frame = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        lastLook = Date()
        guard let link = PairingScan.link(in: PairingScan.payloads(in: frame)) else { return }
        isReading = false
        tell.yield(link)
    }
}

/// The camera's picture, filling its view.
public struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    public init(session: AVCaptureSession) { self.session = session }

    public func makeUIView(context: Context) -> CameraPreviewView {
        let view = CameraPreviewView()
        view.preview.session = session
        view.preview.videoGravity = .resizeAspectFill
        return view
    }

    public func updateUIView(_ view: CameraPreviewView, context: Context) {
        view.setNeedsLayout()
    }
}

public final class CameraPreviewView: UIView {
    override public class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }

    var preview: AVCaptureVideoPreviewLayer {
        // The layer is of `layerClass`, so the cast holds.
        layer as? AVCaptureVideoPreviewLayer ?? AVCaptureVideoPreviewLayer()
    }

    override public func layoutSubviews() {
        super.layoutSubviews()
        // The picture stays upright whichever way the screen is turned (an
        // iPad's is; the phone's layout is upright only).
        guard let connection = preview.connection else { return }
        let held = window?.windowScene?.interfaceOrientation ?? .portrait
        if #available(iOS 17.0, *) {
            let angle: CGFloat = switch held {
            case .landscapeRight: 0
            case .landscapeLeft: 180
            case .portraitUpsideDown: 270
            default: 90
            }
            if connection.isVideoRotationAngleSupported(angle), connection.videoRotationAngle != angle { connection.videoRotationAngle = angle }
        } else {
            let way: AVCaptureVideoOrientation = switch held {
            case .landscapeRight: .landscapeRight
            case .landscapeLeft: .landscapeLeft
            case .portraitUpsideDown: .portraitUpsideDown
            default: .portrait
            }
            if connection.isVideoOrientationSupported, connection.videoOrientation != way { connection.videoOrientation = way }
        }
    }
}
#endif
