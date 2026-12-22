#if os(iOS)
import AVFoundation
import os
import FractonicaNode

/// The phone's own cameras and microphone, lent to the hub.
final class PhoneDevices: LiveDevices {
    private let cameras: LiveCameras
    private let microphone: LiveMicrophone

    init(feed: NodeFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        cameras = LiveCameras(feed: feed, tell: tell)
        microphone = LiveMicrophone(feed: feed, tell: tell)
    }

    var runsBoth: Bool { PhoneCamera.runsBoth }

    func has(_ instrument: LiveInstrument) -> Bool {
        switch instrument {
        case .back: return PhoneCamera.device(.back) != nil
        case .front: return PhoneCamera.device(.front) != nil
        case .mic:
            // A simulator's microphone is the Mac's, which nobody lent.
            #if targetEnvironment(simulator)
            return false
            #else
            return AVCaptureDevice.default(for: .audio) != nil
            #endif
        }
    }

    func permission(for instrument: LiveInstrument) -> LivePermission {
        switch AVCaptureDevice.authorizationStatus(for: instrument.isCamera ? .video : .audio) {
        case .authorized: return .allowed
        case .notDetermined: return .notAsked
        default: return .refused
        }
    }

    func ask(for instrument: LiveInstrument) async -> Bool { await PhoneCamera.allowed(instrument.isCamera ? .video : .audio) }
    func film(_ wishes: [LiveInstrument: CameraWish]) { cameras.film(wishes) }
    func hear(at rate: Int) { microphone.hear(at: rate) }

    func settled() async {
        await cameras.settled()
        await microphone.settled()
    }
}

/// The cameras that stream, in one session. One joins or leaves while the
/// other goes on (with a short gap); another size, quality or pace is the
/// encoder's to follow, not the camera's.
final class LiveCameras: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    /// One camera in the session.
    private final class Part {
        let input: AVCaptureDeviceInput
        let output: AVCaptureVideoDataOutput
        let connection: AVCaptureConnection
        /// Tells how the phone is held.
        let level: AVCaptureDevice.RotationCoordinator
        var watches: [NSKeyValueObservation] = []

        init(input: AVCaptureDeviceInput, output: AVCaptureVideoDataOutput, connection: AVCaptureConnection) {
            (self.input, self.output, self.connection) = (input, output, connection)
            level = AVCaptureDevice.RotationCoordinator(device: input.device, previewLayer: nil)
        }
    }

    /// Whose frames an output brings, and whether they may be shown yet.
    private struct Source {
        let camera: LiveInstrument
        let device: AVCaptureDevice
        var first: Double?
        var count = 0
        var isSettled = false
    }

    private let tell: @Sendable (LiveEvent) -> Void
    private let encoders: [LiveInstrument: PictureEncoder]
    private let queue = DispatchQueue(label: "org.fractonica.live.cameras", qos: .userInitiated)
    private let frames = DispatchQueue(label: "org.fractonica.live.frames", qos: .userInitiated)
    private let sources = OSAllocatedUnfairLock<[ObjectIdentifier: Source]>(uncheckedState: [:])
    // The rest is touched on `queue` only.
    private var session: AVCaptureSession?
    private var parts: [LiveInstrument: Part] = [:]
    private var wishes: [LiveInstrument: CameraWish] = [:]
    /// The lines each camera gives: 720, or 1080 once a stream wanted more.
    private var height = 0
    private var watches: [any NSObjectProtocol] = []
    private var warm: Set<LiveInstrument> = []

    init(feed: NodeFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        self.tell = tell
        encoders = Dictionary(uniqueKeysWithValues: LiveInstrument.cameras.map { camera in
            (camera, PictureEncoder { feed.give(picture: $0, of: camera.rawValue, age: $1) })
        })
    }

    func film(_ wishes: [LiveInstrument: CameraWish]) {
        queue.async {
            self.wishes = wishes
            for (camera, encoder) in self.encoders { encoder.set(wishes[camera]) }
            self.follow()
        }
    }

    func settled() async {
        await withCheckedContinuation { done in queue.async { done.resume() } }
    }

    // MARK: The session

    private func follow() {
        guard !wishes.isEmpty else { return end() }
        // A size that shrinks is left to the encoder: a new format shows as a gap.
        let wanted = wishes.values.contains { $0.shortSide > 720 } ? 1080 : 720
        let lines = max(wanted, height)
        if session == nil { begin() }
        guard let session else { return }
        if Set(parts.keys) != Set(wishes.keys) || lines != height {
            session.beginConfiguration()
            for camera in parts.keys where wishes[camera] == nil { remove(camera, from: session) }
            for camera in LiveInstrument.cameras where wishes[camera] != nil && parts[camera] == nil { add(camera, to: session) }
            session.commitConfiguration()
            fit(lines, session)
        }
        if !session.isRunning { session.startRunning() }
    }

    /// Asks `lines` of every camera, or fewer where the phone cannot give so many of both.
    private func fit(_ lines: Int, _ session: AVCaptureSession) {
        let together = session is AVCaptureMultiCamSession
        for lines in lines > 720 ? [lines, 720] : [lines] {
            session.beginConfiguration()
            let set = parts.values.map { PhoneCamera.set($0.input, height: lines, together: together) }
            session.commitConfiguration()
            guard let both = session as? AVCaptureMultiCamSession else { break }
            if !set.contains(false), both.hardwareCost <= 1, both.systemPressureCost <= 1 { break }
        }
        // What was asked for, whatever the phone could give of it: it is not tried again at every wish.
        height = lines
    }

    private func begin() {
        let session = PhoneCamera.runsBoth ? AVCaptureMultiCamSession() : AVCaptureSession()
        session.automaticallyConfiguresApplicationAudioSession = false
        if session.canSetSessionPreset(.inputPriority) { session.sessionPreset = .inputPriority }
        // An iPad that shows two apps side by side keeps its camera, where the system allows that.
        if session.isMultitaskingCameraAccessSupported { session.isMultitaskingCameraAccessEnabled = true }
        self.session = session
        let center = NotificationCenter.default
        watches = [
            center.addObserver(forName: AVCaptureSession.wasInterruptedNotification, object: session, queue: nil) { [weak self] note in
                // The app left the screen: the node says that itself.
                let why = (note.userInfo?[AVCaptureSessionInterruptionReasonKey] as? Int).flatMap(AVCaptureSession.InterruptionReason.init)
                if why != .videoDeviceNotAvailableInBackground { self?.tell(.camerasTaken(true)) }
            },
            center.addObserver(forName: AVCaptureSession.interruptionEndedNotification, object: session, queue: nil) { [weak self] _ in
                self?.tell(.camerasTaken(false))
            },
            center.addObserver(forName: AVCaptureSession.runtimeErrorNotification, object: session, queue: nil) { [weak self] _ in
                // Built anew, a moment later, if it is still wanted.
                self?.queue.asyncAfter(deadline: .now() + 0.5) { [weak self] in
                    guard let self, self.session != nil else { return }
                    self.end()
                    self.follow()
                }
            },
        ]
    }

    private func end() {
        guard let session else { return }
        watches.forEach(NotificationCenter.default.removeObserver)
        watches = []
        if session.isRunning { session.stopRunning() }
        for camera in Array(parts.keys) { remove(camera, from: session) }
        self.session = nil
        height = 0
    }

    private func add(_ camera: LiveInstrument, to session: AVCaptureSession) {
        guard let device = PhoneCamera.device(camera == .front ? .front : .back), let input = try? AVCaptureDeviceInput(device: device),
              session.canAddInput(input) else { return }
        session.addInputWithNoConnections(input)
        let output = AVCaptureVideoDataOutput()
        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarFullRange]
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: frames)
        guard let port = input.ports(for: .video, sourceDeviceType: device.deviceType, sourceDevicePosition: device.position).first,
              session.canAddOutput(output)
        else { return session.removeInput(input) }
        session.addOutputWithNoConnections(output)
        let connection = AVCaptureConnection(inputPorts: [port], output: output)
        guard session.canAddConnection(connection) else {
            session.removeOutput(output)
            return session.removeInput(input)
        }
        session.addConnection(connection)
        // Whoever watches sees what stands before the camera, not a mirror.
        if connection.isVideoMirroringSupported {
            connection.automaticallyAdjustsVideoMirroring = false
            connection.isVideoMirrored = false
        }
        sources.withLockUnchecked { $0[ObjectIdentifier(output)] = Source(camera: camera, device: device) }
        let part = Part(input: input, output: output, connection: connection)
        parts[camera] = part
        turn(camera)
        part.watches = [
            part.level.observe(\.videoRotationAngleForHorizonLevelCapture) { [weak self] _, _ in
                self?.queue.async { [weak self] in self?.turn(camera) }
            },
            device.observe(\.systemPressureState, options: [.initial]) { [weak self] device, _ in
                let isWarm = [.serious, .critical, .shutdown].contains(device.systemPressureState.level)
                self?.queue.async { [weak self] in self?.feels(camera, isWarm) }
            },
        ]
    }

    private func remove(_ camera: LiveInstrument, from session: AVCaptureSession) {
        guard let part = parts.removeValue(forKey: camera) else { return }
        part.watches.forEach { $0.invalidate() }
        sources.withLockUnchecked { $0[ObjectIdentifier(part.output)] = nil }
        session.removeConnection(part.connection)
        session.removeOutput(part.output)
        session.removeInput(part.input)
        feels(camera, false)
    }

    /// Upright, however the phone is held.
    private func turn(_ camera: LiveInstrument) {
        guard let part = parts[camera] else { return }
        let angle = part.level.videoRotationAngleForHorizonLevelCapture
        if part.connection.videoRotationAngle != angle, part.connection.isVideoRotationAngleSupported(angle) {
            part.connection.videoRotationAngle = angle
        }
    }

    private func feels(_ camera: LiveInstrument, _ isWarm: Bool) {
        let before = warm.isEmpty
        if isWarm, parts[camera] != nil { warm.insert(camera) } else { warm.remove(camera) }
        if warm.isEmpty != before { tell(.warm(!warm.isEmpty)) }
    }

    // MARK: What comes in (on `frames`)

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let picture = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let time = CMSampleBufferGetPresentationTimeStamp(sampleBuffer).seconds
        let camera: LiveInstrument? = sources.withLockUnchecked { sources in
            let key = ObjectIdentifier(output)
            guard var source = sources[key] else { return nil }
            defer { sources[key] = source }
            if !source.isSettled {
                // The first picture is the one a photograph takes: it waits
                // for the light, a second at the most.
                source.count += 1
                let first = source.first ?? time
                source.first = first
                let adjusts = source.device.isAdjustingExposure || source.device.isAdjustingWhiteBalance
                source.isSettled = (source.count > 4 && !adjusts) || time - first >= 1
            }
            return source.isSettled ? source.camera : nil
        }
        guard let camera else { return }
        // The session's clock is the host's, whichever camera it is.
        let age = CMClockGetTime(CMClockGetHostTimeClock()).seconds - time
        encoders[camera]?.offer(picture, at: time, age: max(0, age))
    }
}

/// The microphone that streams.
final class LiveMicrophone: @unchecked Sendable {
    private let feed: NodeFeed
    private let tell: @Sendable (LiveEvent) -> Void
    private let queue = DispatchQueue(label: "org.fractonica.live.microphone", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private var engine: AVAudioEngine?
    private var rate = 0
    private var watches: [any NSObjectProtocol] = []

    init(feed: NodeFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        (self.feed, self.tell) = (feed, tell)
    }

    func hear(at rate: Int) {
        queue.async {
            guard rate != self.rate else { return }
            let before = self.rate
            self.rate = rate
            self.quit()
            if rate > 0 {
                if before == 0 { self.listen() }
                SoundSession.shared.begin(.stream)
                self.begin()
            } else {
                SoundSession.shared.end(.stream)
            }
        }
    }

    func settled() async {
        await withCheckedContinuation { done in queue.async { done.resume() } }
    }

    private func begin() {
        guard rate > 0 else { return }
        let engine = AVAudioEngine(), input = engine.inputNode, format = input.outputFormat(forBus: 0)
        // Without a sound there is nothing to hand over, and the hub asks again.
        guard let turner = SoundTurner(from: format, rate: rate) else { return }
        let feed = feed
        input.installTap(onBus: 0, bufferSize: AVAudioFrameCount(format.sampleRate / 10), format: format) { block, _ in
            turner.turn(block) { _ = feed.give(sound: $0, of: LiveInstrument.mic.rawValue) }
        }
        engine.prepare()
        guard (try? engine.start()) != nil else { return input.removeTap(onBus: 0) }
        self.engine = engine
    }

    private func quit() {
        guard let engine else { return }
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        self.engine = nil
    }

    /// What the system tells of the sound, from the first stream on.
    private func listen() {
        guard watches.isEmpty else { return }
        let center = NotificationCenter.default
        func hears(_ name: Notification.Name, _ body: @escaping @Sendable (LiveMicrophone, Notification) -> Void) {
            watches.append(center.addObserver(forName: name, object: nil, queue: nil) { [weak self] note in
                if let self { body(self, note) }
            })
        }
        hears(AVAudioSession.interruptionNotification) { microphone, note in
            let kind = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt).flatMap(AVAudioSession.InterruptionType.init)
            microphone.tell(.microphoneTaken(kind == .began))
        }
        // Another microphone (a headset put on or off): the sound has another format.
        hears(.AVAudioEngineConfigurationChange) { microphone, note in
            let engine = (note.object as? AVAudioEngine).map(ObjectIdentifier.init)
            microphone.beginAgain(if: engine)
        }
        hears(AVAudioSession.mediaServicesWereResetNotification) { microphone, _ in
            SoundSession.shared.again()
            microphone.beginAgain()
        }
    }

    /// With another engine, or only if the one that runs is `engine`.
    private func beginAgain(if engine: ObjectIdentifier? = nil) {
        queue.async {
            if let engine, self.engine.map(ObjectIdentifier.init) != engine { return }
            self.quit()
            self.begin()
        }
    }

    deinit { watches.forEach(NotificationCenter.default.removeObserver) }
}
#endif
