#if os(iOS)
import AVFoundation
import CoreImage

/// The cameras and the microphone a story is filmed with. They only hand
/// their frames to the ``StoryStage``, which shows and films them.
///
/// Where the device can run both cameras at once (an iPhone XS and later),
/// both run all the time, so turning from one to the other, or to both, is
/// only a matter of which frames are taken: the film has no gap. Elsewhere
/// one camera runs, both are not offered, and turning swaps it, with a
/// short still in a story that runs.
final class StoryCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, AVCaptureAudioDataOutputSampleBufferDelegate, @unchecked Sendable {
    enum State: Equatable, Sendable {
        case refused, none
        /// Runs, and can show these.
        case ready([StoryCameras])
    }

    /// Whether this device has a camera at all (a simulator has none).
    static let exists = AVCaptureDevice.default(for: .video) != nil

    private let stage: StoryStage
    private let queue = DispatchQueue(label: "org.fractonica.story.session")
    // The rest is touched on `queue` only.
    private var session: AVCaptureSession?
    private var offers: [StoryCameras] = []
    /// The one camera's input, where only one runs at a time.
    private var single: AVCaptureDeviceInput?
    private var watches: [any NSObjectProtocol] = []

    init(stage: StoryStage) {
        self.stage = stage
    }

    /// Asks for the camera and the microphone where it must, and starts the
    /// picture. A refused microphone films a story without sound.
    func start(_ cameras: StoryCameras) async -> State {
        guard StoryCamera.exists else { return .none }
        guard await PhoneCamera.allowed(.video) else { return .refused }
        let hears = await PhoneCamera.allowed(.audio)
        return await withCheckedContinuation { continuation in
            queue.async {
                if hears { SoundSession.shared.begin(.story) }
                if self.session == nil { self.setUp(hears: hears, wants: cameras) }
                guard let session = self.session else { return continuation.resume(returning: .none) }
                if !session.isRunning { session.startRunning() }
                continuation.resume(returning: .ready(self.offers))
            }
        }
    }

    /// Ends the pictures, and returns when the cameras are free for someone
    /// else. The stage ends a filming that runs.
    func stop() async {
        stage.stop()
        await withCheckedContinuation { done in
            queue.async {
                if self.session?.isRunning == true { self.session?.stopRunning() }
                SoundSession.shared.end(.story)
                self.stage.forget()
                done.resume()
            }
        }
    }

    /// Shows and films these cameras from here on.
    func turn(to cameras: StoryCameras) {
        stage.turn(to: cameras)
        queue.async { self.swap(to: cameras) }
    }

    // MARK: Setting up

    private func setUp(hears: Bool, wants: StoryCameras) {
        if let session = makeBoth(hears: hears) {
            offers = StoryCameras.allCases
            begin(session)
        } else if let session = makeSingle(hears: hears, wants: wants) {
            begin(session)
        }
    }

    private func begin(_ session: AVCaptureSession) {
        self.session = session
        // The sound has one owner in the app (`SoundSession`), and it is not this one.
        session.automaticallyConfiguresApplicationAudioSession = false
        let clock = session.synchronizationClock
        let heard = session.outputs.contains { $0 is AVCaptureAudioDataOutput }
        stage.queue.async { self.stage.set(hears: heard, clock: clock) }
        // A call, or another app that takes the camera, ends the story that
        // runs: what was filmed is kept.
        let center = NotificationCenter.default
        watches = [
            center.addObserver(forName: AVCaptureSession.wasInterruptedNotification, object: session, queue: nil) { [weak self] _ in
                self?.stage.stop()
            },
            center.addObserver(forName: AVCaptureSession.runtimeErrorNotification, object: session, queue: nil) { [weak self] _ in
                guard let self else { return }
                stage.stop()
                queue.async { self.restart() }
            },
        ]
    }

    private func restart() {
        if let session, !session.isRunning { session.startRunning() }
    }

    deinit { watches.forEach(NotificationCenter.default.removeObserver) }

    private static func device(_ side: StorySide) -> AVCaptureDevice? { PhoneCamera.device(side == .front ? .front : .back) }

    /// Both cameras in one session, each connected by hand to an output of
    /// its own; `nil` where the device cannot run them together.
    private func makeBoth(hears: Bool) -> AVCaptureSession? {
        guard PhoneCamera.runsBoth, let back = StoryCamera.device(.back), let front = StoryCamera.device(.front) else { return nil }
        let session = AVCaptureMultiCamSession()
        session.beginConfiguration()
        var inputs: [AVCaptureDeviceInput] = []
        for device in [back, front] {
            guard let input = try? AVCaptureDeviceInput(device: device), session.canAddInput(input) else { break }
            session.addInputWithNoConnections(input)
            let output = makeOutput()
            guard let port = input.ports(for: .video, sourceDeviceType: device.deviceType, sourceDevicePosition: device.position).first,
                  session.canAddOutput(output)
            else { break }
            session.addOutputWithNoConnections(output)
            let connection = AVCaptureConnection(inputPorts: [port], output: output)
            guard session.canAddConnection(connection) else { break }
            session.addConnection(connection)
            StoryCamera.upright(connection, mirrored: device.position == .front)
            inputs.append(input)
        }
        if hears { addMicrophone(to: session, byHand: true) }
        session.commitConfiguration()
        guard inputs.count == 2 else { return nil }
        // Whole 1080 for both if the device affords it; else less of the
        // front one, then of both (each half of a picture of both is 960 tall).
        for heights in [(1080, 1080), (1080, 720), (720, 720)] {
            session.beginConfiguration()
            let set = PhoneCamera.set(inputs[0], height: heights.0, together: true) && PhoneCamera.set(inputs[1], height: heights.1, together: true)
            session.commitConfiguration()
            if set, session.hardwareCost <= 1, session.systemPressureCost <= 1 { return session }
        }
        return nil
    }

    /// One camera at a time.
    private func makeSingle(hears: Bool, wants: StoryCameras) -> AVCaptureSession? {
        let sides = [StorySide.back, .front].filter { StoryCamera.device($0) != nil }
        let first: StorySide = wants == .front && sides.contains(.front) ? .front : sides.first ?? .back
        guard let device = StoryCamera.device(first) ?? AVCaptureDevice.default(for: .video),
              let input = try? AVCaptureDeviceInput(device: device) else { return nil }
        let session = AVCaptureSession(), output = makeOutput()
        session.beginConfiguration()
        defer { session.commitConfiguration() }
        guard session.canAddInput(input), session.canAddOutput(output) else { return nil }
        if session.canSetSessionPreset(.hd1920x1080) { session.sessionPreset = .hd1920x1080 }
        session.addInput(input)
        session.addOutput(output)
        if let connection = output.connection(with: .video) { StoryCamera.upright(connection, mirrored: device.position == .front) }
        if hears { addMicrophone(to: session, byHand: false) }
        single = input
        offers = sides.map { $0 == .front ? .front : .back }
        if offers.isEmpty { offers = [.back] }
        return session
    }

    /// Where one camera runs at a time: the other in its place.
    private func swap(to cameras: StoryCameras) {
        guard let session, let old = single, cameras != .both else { return }
        let side: StorySide = cameras == .front ? .front : .back
        guard let device = StoryCamera.device(side), device != old.device, let new = try? AVCaptureDeviceInput(device: device) else { return }
        session.beginConfiguration()
        session.removeInput(old)
        if session.canAddInput(new) {
            session.addInput(new)
            single = new
        } else {
            session.addInput(old)
        }
        for case let output as AVCaptureVideoDataOutput in session.outputs {
            if let connection = output.connection(with: .video) {
                StoryCamera.upright(connection, mirrored: single?.device.position == .front)
            }
        }
        session.commitConfiguration()
    }

    private func makeOutput() -> AVCaptureVideoDataOutput {
        let output = AVCaptureVideoDataOutput()
        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarFullRange]
        // A frame that cannot be taken in time is let go: queued frames hold the camera's buffers.
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: stage.queue)
        return output
    }

    private func addMicrophone(to session: AVCaptureSession, byHand: Bool) {
        let output = AVCaptureAudioDataOutput()
        guard let microphone = AVCaptureDevice.default(for: .audio), let input = try? AVCaptureDeviceInput(device: microphone),
              session.canAddInput(input), session.canAddOutput(output) else { return }
        output.setSampleBufferDelegate(self, queue: stage.queue)
        guard byHand else {
            session.addInput(input)
            session.addOutput(output)
            return
        }
        session.addInputWithNoConnections(input)
        session.addOutputWithNoConnections(output)
        guard let port = input.ports.first(where: { $0.mediaType == .audio }) else { return }
        let connection = AVCaptureConnection(inputPorts: [port], output: output)
        if session.canAddConnection(connection) { session.addConnection(connection) }
    }

    /// Upright, as the device stands on its foot; the front camera's as in a
    /// mirror, which is how a person knows their own face.
    private static func upright(_ connection: AVCaptureConnection, mirrored: Bool) {
        if connection.isVideoRotationAngleSupported(90) { connection.videoRotationAngle = 90 }
        guard connection.isVideoMirroringSupported else { return }
        connection.automaticallyAdjustsVideoMirroring = false
        connection.isVideoMirrored = mirrored
    }

    // MARK: What comes in (on the stage's queue)

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard output is AVCaptureVideoDataOutput else { return stage.sound(sampleBuffer) }
        guard let frame = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let front = connection.inputPorts.first?.sourceDevicePosition == .front
        stage.frame(frame, from: front ? .front : .back, at: CMSampleBufferGetPresentationTimeStamp(sampleBuffer))
    }
}

/// A movie in the cameras' place, for a simulator, which has none
/// (`--story-film`): it runs round and round as the back camera, and its
/// negative, mirrored, as the front one. The rest of the way is the
/// phone's: the same stage, the same film. It has no sound.
final class StoryStandIn: @unchecked Sendable {
    private let stage: StoryStage
    private let movie: URL
    private let queue = DispatchQueue(label: "org.fractonica.story.standin", qos: .userInitiated)
    private let clock = CMClockGetHostTimeClock()
    // The rest is touched on `queue` only.
    private var timer: (any DispatchSourceTimer)?
    private var playing: Playing?
    private var reader: AVAssetReader?
    private var frames: AVAssetReaderTrackOutput?
    private var mixer: StoryMixer?

    init(stage: StoryStage, movie: URL) {
        (self.stage, self.movie) = (stage, movie)
    }

    /// Runs the movie. `false` when it has no picture.
    func start() async -> Bool {
        let asset = AVURLAsset(url: movie)
        guard let track = try? await asset.loadTracks(withMediaType: .video).first else { return false }
        let playing = Playing(asset: asset, track: track)
        return await withCheckedContinuation { continuation in
            queue.async {
                self.playing = playing
                self.stage.queue.async { self.stage.set(hears: false, clock: self.clock) }
                self.run()
                continuation.resume(returning: true)
            }
        }
    }

    private func run() {
        timer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: 1.0 / 30, leeway: .milliseconds(2))
        timer.setEventHandler { [weak self] in self?.next() }
        timer.resume()
        self.timer = timer
    }

    func stop() async {
        stage.stop()
        await withCheckedContinuation { done in
            queue.async {
                self.timer?.cancel()
                self.timer = nil
                self.reader?.cancelReading()
                (self.reader, self.frames) = (nil, nil)
                self.stage.forget()
                done.resume()
            }
        }
    }

    private func next() {
        guard let playing else { return }
        autoreleasepool {
            var sample = frames?.copyNextSampleBuffer()
            if sample == nil {
                // The movie's beginning, again.
                guard let again = try? AVAssetReader(asset: playing.asset) else { return }
                let output = AVAssetReaderTrackOutput(track: playing.track, outputSettings: [
                    kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                ])
                again.add(output)
                guard again.startReading() else { return }
                (reader, frames) = (again, output)
                sample = output.copyNextSampleBuffer()
            }
            guard let sample, let back = CMSampleBufferGetImageBuffer(sample) else { return }
            let width = CVPixelBufferGetWidth(back), height = CVPixelBufferGetHeight(back)
            let mixer = mixer ?? StoryMixer(width: width, height: height)
            self.mixer = mixer
            let negative = CIImage(cvPixelBuffer: back)
                .applyingFilter("CIColorInvert")
                .transformed(by: CGAffineTransform(translationX: CGFloat(width), y: 0).scaledBy(x: -1, y: 1))
            guard let front = mixer.draw(negative) else { return }
            let time = clock.time
            let pair = Pair(back: back, front: front)
            // Handed over whole, and waited for: a simulator behind its time drops frames here.
            stage.queue.sync {
                stage.frame(pair.front, from: .front, at: time)
                stage.frame(pair.back, from: .back, at: time)
            }
        }
    }

    /// The movie and its picture: a track does not keep its movie alive.
    private struct Playing: @unchecked Sendable {
        let asset: AVAsset
        let track: AVAssetTrack
    }

    private struct Pair: @unchecked Sendable {
        let back: CVPixelBuffer
        let front: CVPixelBuffer
    }
}
#endif
