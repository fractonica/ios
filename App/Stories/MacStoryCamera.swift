#if os(macOS)
import AVFoundation
import FractonicaInstruments

/// The Mac's camera and microphone, for the events that film themselves in
/// standby (docs/design/standby.md §5). It hands its frames to the
/// ``StoryStage`` as the front camera of a phone does: the person stands
/// before it and sees themself in it.
///
/// One session holds both, so that sound and picture go by one clock. The
/// microphone is the one the Mac's settings name.
final class StoryCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, AVCaptureAudioDataOutputSampleBufferDelegate, @unchecked Sendable {
    enum State: Equatable, Sendable {
        case refused, none
        /// Runs, and can show these.
        case ready([StoryCameras])
    }

    /// A Mac may be given a camera at any moment: ``start(_:)`` says whether it has one.
    static let exists = true

    private let stage: StoryStage
    /// The camera the person's switch was given to; `nil`: the one to begin with.
    private let chosen: String?
    private let queue = DispatchQueue(label: "org.fractonica.story.session")
    // The rest is touched on `queue` only.
    private var session: AVCaptureSession?
    /// Between a start and a stop: nothing else starts the camera.
    private var isWanted = false
    private var watch: (any NSObjectProtocol)?

    init(stage: StoryStage, camera: String?) {
        (self.stage, chosen) = (stage, camera)
    }

    /// Asks for the camera and the microphone where it must, and starts the
    /// picture. A refused microphone films a story without sound.
    func start(_ cameras: StoryCameras) async -> State {
        guard await CaptureAccess.allowed(.video) else { return .refused }
        let hears = await CaptureAccess.allowed(.audio)
        return await withCheckedContinuation { continuation in
            queue.async {
                if self.session == nil { self.setUp(hears: hears) }
                guard let session = self.session else { return continuation.resume(returning: .none) }
                self.isWanted = true
                if !session.isRunning { session.startRunning() }
                continuation.resume(returning: .ready([.front]))
            }
        }
    }

    /// Ends the picture, and returns when the camera is free for someone
    /// else. The stage ends a filming that runs.
    func stop() async {
        stage.stop()
        await withCheckedContinuation { done in
            queue.async {
                self.isWanted = false
                if self.session?.isRunning == true { self.session?.stopRunning() }
                self.stage.forget()
                done.resume()
            }
        }
    }

    /// A Mac films with one camera, and nothing turns it.
    func turn(to cameras: StoryCameras) { stage.turn(to: .front) }

    deinit { watch.map(NotificationCenter.default.removeObserver) }

    private func setUp(hears: Bool) {
        guard let device = MacCameras.device(chosen), let input = try? AVCaptureDeviceInput(device: device) else { return }
        let session = AVCaptureSession(), output = AVCaptureVideoDataOutput()
        session.beginConfiguration()
        guard session.canAddInput(input), session.canAddOutput(output) else { return session.commitConfiguration() }
        session.addInput(input)
        session.addOutput(output)
        if let settings = MacCameras.settings(for: output) { output.videoSettings = settings }
        // A frame that cannot be taken in time is let go: queued frames hold the camera's buffers.
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: stage.queue)
        // As in a mirror, which is how a person knows their own face.
        if let connection = output.connection(with: .video), connection.isVideoMirroringSupported {
            connection.automaticallyAdjustsVideoMirroring = false
            connection.isVideoMirrored = true
        }
        let heard = hears && addMicrophone(to: session)
        session.commitConfiguration()
        MacCameras.fit(1080, session)
        let clock = session.synchronizationClock
        stage.queue.async { self.stage.set(hears: heard, clock: clock) }
        watch = NotificationCenter.default.addObserver(forName: AVCaptureSession.runtimeErrorNotification, object: session, queue: nil) { [weak self] _ in
            self?.queue.asyncAfter(deadline: .now() + 0.5) { [weak self] in
                guard let self, let session = self.session, isWanted, !session.isRunning else { return }
                session.startRunning()
            }
        }
        self.session = session
    }

    private func addMicrophone(to session: AVCaptureSession) -> Bool {
        let output = AVCaptureAudioDataOutput()
        guard let microphone = AVCaptureDevice.default(for: .audio), let input = try? AVCaptureDeviceInput(device: microphone),
              session.canAddInput(input), session.canAddOutput(output) else { return false }
        session.addInput(input)
        session.addOutput(output)
        // Whatever the microphone gives, in one shape: what a silence is made up in too.
        output.audioSettings = [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 48_000, AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false,
        ]
        output.setSampleBufferDelegate(self, queue: stage.queue)
        return true
    }

    // MARK: What comes in (on the stage's queue)

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard output is AVCaptureVideoDataOutput else { return stage.sound(sampleBuffer) }
        guard let frame = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        stage.frame(frame, from: .front, at: CMSampleBufferGetPresentationTimeStamp(sampleBuffer))
    }
}
#endif
