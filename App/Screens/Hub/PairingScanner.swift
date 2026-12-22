#if os(iOS)
import AVFoundation
import SwiftUI
import FractonicaClient

/// The camera, held to the code a hub shows (`fr records pair`).
///
/// It reads the pairing link and hands it back, and that is all: nothing is
/// paired here. HUB's form then shows the address the code named, and the
/// person presses PAIR (AGENTS.md, rule 11).
///
/// The reading is done in the app, so neither the system's camera nor any
/// other app that claims the link's scheme has a part in it.
struct PairingScanner: View {
    @Environment(\.theme) private var theme
    @Environment(\.dismiss) private var dismiss
    /// The cameras this one takes from the hub while it is open.
    let live: LiveModel
    let found: (PairingLink) -> Void
    @State private var camera = CodeCamera()
    @State private var state = CodeCamera.State.asking

    var body: some View {
        let scribe = Scribe(sheet: theme), palette = theme.palette
        ZStack {
            palette.void.ignoresSafeArea()
            if state == .running {
                CameraPreview(session: camera.session).ignoresSafeArea()
                // Where to hold the code: a hairline square, nothing more.
                RoundedRectangle(cornerRadius: 14)
                    .stroke(palette.lumenMid, lineWidth: 1)
                    .aspectRatio(1, contentMode: .fit)
                    .padding(56)
                    .accessibilityHidden(true)
            }
            VStack(spacing: 14) {
                HStack {
                    EngravedButton(title: "Close", scribe: scribe, identifier: "scan.close") { dismiss() }
                    Spacer()
                    scribe.engraved("Scan the hub's code", 8.5, palette.ash)
                }
                .padding(.horizontal, 8)
                .background(palette.void.opacity(0.72), in: Capsule())
                Spacer()
                VStack(spacing: 12) {
                    scribe.letter(words, 13, palette.bone)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("scan.words")
                    if state == .refused {
                        EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "scan.settings") {
                            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                        }
                    }
                }
                .padding(16)
                .frame(maxWidth: .infinity)
                .background(palette.void.opacity(0.72), in: RoundedRectangle(cornerRadius: 14))
            }
            .padding(20)
            Color.clear
                .frame(width: 1, height: 1)
                .accessibilityElement()
                .accessibilityLabel("Camera")
                .accessibilityValue(state.spoken)
                .accessibilityIdentifier("scan.state")
        }
        // The system's status bar shows an Earth clock: hidden here as on
        // every screen (AGENTS.md, rule 3).
        .statusBarHidden(true)
        .persistentSystemOverlays(.hidden)
        .task {
            await live.take(.scanner)
            guard !Task.isCancelled else { return }
            state = await camera.start()
            // Left while the person was being asked: nobody else would stop it.
            if Task.isCancelled { await camera.stop() }
            guard state == .running, !Task.isCancelled else { return live.giveBack(.scanner) }
            for await link in camera.links {
                found(link)
                dismiss()
                break
            }
        }
        .onDisappear {
            Task {
                await camera.stop()
                live.giveBack(.scanner)
            }
        }
        .leavesBySwipe { dismiss() }
    }

    private var words: String {
        switch state {
        case .asking: return "The camera is being asked for."
        case .running: return "Hold the camera to the code that  fr records pair  shows on the hub's machine."
        case .refused: return "The camera is switched off for Fractonica. Allow it in Settings, or paste the link on the form."
        case .none: return "This device has no camera to read a code with. Paste the link, or type the address and the code."
        }
    }
}

/// The camera's session and the reading of its frames, on a queue of their
/// own: nothing of it runs on the main thread but the picture.
final class CodeCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    enum State: Equatable, Sendable {
        case asking, running, refused, none

        var spoken: String {
            switch self {
            case .asking: return "Asking"
            case .running: return "On"
            case .refused: return "Refused"
            case .none: return "No camera"
            }
        }
    }

    /// The picture is drawn from it (`CameraPreview`).
    let session = AVCaptureSession()
    /// Each pairing link read, once per start.
    let links: AsyncStream<PairingLink>
    private let tell: AsyncStream<PairingLink>.Continuation
    private let queue = DispatchQueue(label: "org.fractonica.scan")
    // The rest is touched on `queue` only.
    private var isSetUp = false
    private var isReading = false
    private var lastLook = Date.distantPast

    override init() {
        (links, tell) = AsyncStream.makeStream(bufferingPolicy: .bufferingNewest(1))
        super.init()
    }

    /// Asks for the camera where it must, and starts it.
    func start() async -> State {
        guard AVCaptureDevice.default(for: .video) != nil else { return .none }
        guard await PhoneCamera.allowed(.video) else { return .refused }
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
    func stop() async {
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

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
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
private struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    func makeUIView(context: Context) -> CameraPreviewView {
        let view = CameraPreviewView()
        view.preview.session = session
        view.preview.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ view: CameraPreviewView, context: Context) {
        view.setNeedsLayout()
    }
}

private final class CameraPreviewView: UIView {
    override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }

    var preview: AVCaptureVideoPreviewLayer {
        // The layer is of `layerClass`, so the cast holds.
        layer as? AVCaptureVideoPreviewLayer ?? AVCaptureVideoPreviewLayer()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        // The picture stays upright whichever way the screen is turned (an
        // iPad's is; the phone's layout is upright only).
        guard let connection = preview.connection else { return }
        let angle: CGFloat
        switch window?.windowScene?.interfaceOrientation {
        case .landscapeRight: angle = 0
        case .landscapeLeft: angle = 180
        case .portraitUpsideDown: angle = 270
        default: angle = 90
        }
        if connection.isVideoRotationAngleSupported(angle), connection.videoRotationAngle != angle {
            connection.videoRotationAngle = angle
        }
    }
}
#endif
