#if os(iOS)
import AVFoundation
import FractonicaEarlier
import FractonicaNode

/// The phone's own cameras, microphone, sensors, lamp and vibration, lent to the hub.
final class PhoneDevices: LiveDevices {
    private let cameras: LiveCameras
    private let microphone: LiveMicrophone
    private let sensors: PhoneSensors
    private let torch: Torch
    private let vibrator: Vibrator

    /// Whether this phone has it. It is the same all its life; a camera or a
    /// microphone that is missing is listed all the same (`has`).
    @MainActor
    static func isThere(_ instrument: LiveInstrument) -> Bool {
        switch instrument {
        case .haptic: return Vibrator.isThere
        case .torch: return Torch.isThere
        default: return PhoneSensors.has(instrument)
        }
    }

    @MainActor
    init(feed: LiveFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        cameras = LiveCameras(feed: feed, tell: tell)
        microphone = LiveMicrophone(feed: feed, tell: tell)
        sensors = PhoneSensors(feed: feed)
        torch = Torch(queue: cameras.queue) { tell(.lampOut) }
        vibrator = Vibrator()
    }

    var runsBoth: Bool { PhoneCamera.runsBoth }

    func has(_ instrument: LiveInstrument) -> Bool {
        switch instrument {
        case .back: return PhoneCamera.device(.back) != nil
        case .front: return PhoneCamera.device(.front) != nil
        case .cam: return false
        case .mic:
            // A simulator's microphone is the Mac's, which nobody lent.
            #if targetEnvironment(simulator)
            return false
            #else
            return AVCaptureDevice.default(for: .audio) != nil
            #endif
        // One that is not there is not in the table.
        case .button, .motion, .compass, .air, .near, .light, .place, .haptic, .torch, .screen: return true
        }
    }

    /// What of the system's own list an instrument needs; the light is told by a camera.
    private static func medium(_ instrument: LiveInstrument) -> AVMediaType? {
        switch instrument {
        case .back, .front, .cam, .light: return .video
        case .mic: return .audio
        case .button, .motion, .compass, .air, .near, .place, .haptic, .torch, .screen: return nil
        }
    }

    func permission(for instrument: LiveInstrument) -> LivePermission {
        guard let medium = PhoneDevices.medium(instrument) else { return PhoneSensors.permission(for: instrument) }
        switch AVCaptureDevice.authorizationStatus(for: medium) {
        case .authorized: return .allowed
        case .notDetermined: return .notAsked
        default: return .refused
        }
    }

    func ask(for instrument: LiveInstrument) async -> Bool {
        guard let medium = PhoneDevices.medium(instrument) else { return await sensors.ask(for: instrument) }
        return await CaptureAccess.allowed(medium)
    }

    func film(_ wishes: [LiveInstrument: CameraWish], light: Int) { cameras.film(wishes, light: light) }
    func hear(at rate: Int) { microphone.hear(at: rate) }
    func measure(_ wishes: [LiveInstrument: SensorWish]) { sensors.measure(wishes) }
    func shine(_ brightness: Double) { torch.shine(brightness) }
    func vibrate(_ step: VibrationStep?) { vibrator.play(step) }

    func settled() async {
        await cameras.settled()
        await microphone.settled()
    }
}

/// The cameras that stream, in one session. One joins or leaves while the
/// other goes on (with a short gap); another size, quality or pace is the
/// encoder's to follow, not the camera's.
///
/// The front one also tells how bright it is (``LightMeter``). For that it runs
/// as it does for a stream, and none of its pictures is used.
final class LiveCameras: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    /// One camera in the session.
    private final class Part {
        let input: AVCaptureDeviceInput
        let output: AVCaptureVideoDataOutput
        let connection: AVCaptureConnection
        let level: any Level
        var watches: [NSKeyValueObservation] = []

        init(input: AVCaptureDeviceInput, output: AVCaptureVideoDataOutput, connection: AVCaptureConnection, level: any Level) {
            (self.input, self.output, self.connection, self.level) = (input, output, connection, level)
        }
    }

    /// Whose frames an output brings, and whether they may be shown yet.
    private struct Source {
        let camera: LiveInstrument
        let device: AVCaptureDevice
        var light = FirstLight()
    }

    private let feed: LiveFeed
    private let tell: @Sendable (LiveEvent) -> Void
    private let encoders: [LiveInstrument: PictureEncoder]
    /// The lamp's as well: it belongs to the back camera.
    let queue = DispatchQueue(label: "org.fractonica.live.cameras", qos: .userInitiated)
    private let frames = DispatchQueue(label: "org.fractonica.live.frames", qos: .userInitiated)
    private let sources = Locked<[ObjectIdentifier: Source]>([:])
    // The rest is touched on `queue` only.
    private var session: AVCaptureSession?
    private var parts: [LiveInstrument: Part] = [:]
    private var wishes: [LiveInstrument: CameraWish] = [:]
    /// How often a second the light is told; 0: not at all.
    private var light = 0
    private var meter: (any DispatchSourceTimer)?
    /// The lines each camera gives: 720, or 1080 once a stream wanted more.
    private var height = 0
    private var watches: [any NSObjectProtocol] = []
    private var warm: Set<LiveInstrument> = []

    init(feed: LiveFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        (self.feed, self.tell) = (feed, tell)
        encoders = Dictionary(uniqueKeysWithValues: feed.table.cameras.map { camera in
            (camera, PictureEncoder { feed.give(picture: $0, of: camera, age: $1) })
        })
    }

    func film(_ wishes: [LiveInstrument: CameraWish], light: Int) {
        queue.async {
            self.wishes = wishes
            for (camera, encoder) in self.encoders { encoder.set(wishes[camera]) }
            if light != self.light {
                self.light = light
                self.meter?.cancel()
                self.meter = light > 0 ? self.telling(light) : nil
            }
            self.follow()
        }
    }

    func settled() async {
        await withCheckedContinuation { done in queue.async { done.resume() } }
    }

    // MARK: The session

    /// Those that have to run.
    private var wanted: Set<LiveInstrument> { Set(wishes.keys).union(light > 0 ? [.front] : []) }

    private func follow() {
        let cameras = wanted
        guard !cameras.isEmpty else { return end() }
        // A size that shrinks is left to the encoder: a new format shows as a gap.
        let wanted = wishes.values.contains { $0.shortSide > 720 } ? 1080 : 720
        let lines = max(wanted, height)
        if session == nil { begin() }
        guard let session else { return }
        if Set(parts.keys) != cameras || lines != height {
            session.beginConfiguration()
            for camera in parts.keys where !cameras.contains(camera) { remove(camera, from: session) }
            for camera in LiveTable.phone.cameras where cameras.contains(camera) && parts[camera] == nil { add(camera, to: session) }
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
        if #available(iOS 16.0, *), session.isMultitaskingCameraAccessSupported { session.isMultitaskingCameraAccessEnabled = true }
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
        sources.withLock { $0[ObjectIdentifier(output)] = Source(camera: camera, device: device) }
        let level = Levels.level(of: device) { [weak self] in
            self?.queue.async { [weak self] in self?.turn(camera) }
        }
        let part = Part(input: input, output: output, connection: connection, level: level)
        parts[camera] = part
        turn(camera)
        part.watches = [
            device.observe(\.systemPressureState, options: [.initial]) { [weak self] device, _ in
                let isWarm = [.serious, .critical, .shutdown].contains(device.systemPressureState.level)
                self?.queue.async { [weak self] in self?.feels(camera, isWarm) }
            },
        ]
    }

    private func remove(_ camera: LiveInstrument, from session: AVCaptureSession) {
        guard let part = parts.removeValue(forKey: camera) else { return }
        part.watches.forEach { $0.invalidate() }
        sources.withLock { $0[ObjectIdentifier(part.output)] = nil }
        session.removeConnection(part.connection)
        session.removeOutput(part.output)
        session.removeInput(part.input)
        feels(camera, false)
    }

    /// Upright, however the phone is held.
    private func turn(_ camera: LiveInstrument) {
        guard let part = parts[camera] else { return }
        part.level.turn(part.connection)
    }

    private func feels(_ camera: LiveInstrument, _ isWarm: Bool) {
        let before = warm.isEmpty
        if isWarm, parts[camera] != nil { warm.insert(camera) } else { warm.remove(camera) }
        if warm.isEmpty != before { tell(.warm(!warm.isEmpty)) }
    }

    // MARK: The light

    private func telling(_ rate: Int) -> any DispatchSourceTimer {
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: 1 / Double(rate), leeway: .milliseconds(20))
        timer.setEventHandler { [weak self] in self?.tellLight() }
        timer.resume()
        return timer
    }

    /// How bright it is now, once the camera has looked at it. Nothing while
    /// the system has the cameras: what it was set to before says nothing now.
    private func tellLight() {
        guard let part = parts[.front], let session, session.isRunning, !session.isInterrupted,
              sources.withLock({ $0[ObjectIdentifier(part.output)]?.light.isSettled }) == true else { return }
        let device = part.input.device
        let lux = LightMeter.lux(
            aperture: Double(device.lensAperture), seconds: device.exposureDuration.seconds, sensitivity: Double(device.iso),
            off: Double(device.exposureTargetOffset - device.exposureTargetBias))
        feed.give(Samples.light(lux), of: .light, age: 0)
    }

    // MARK: What comes in (on `frames`)

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let picture = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let time = CMSampleBufferGetPresentationTimeStamp(sampleBuffer).seconds
        let camera: LiveInstrument? = sources.withLock { sources in
            let key = ObjectIdentifier(output)
            guard var source = sources[key] else { return nil }
            defer { sources[key] = source }
            let device = source.device
            return source.light.isGood(at: time, adjusts: device.isAdjustingExposure || device.isAdjustingWhiteBalance) ? source.camera : nil
        }
        guard let camera else { return }
        // The session's clock is the host's, whichever camera it is.
        let age = CMClockGetTime(CMClockGetHostTimeClock()).seconds - time
        encoders[camera]?.offer(picture, at: time, age: max(0, age))
    }
}

/// The microphone that streams.
final class LiveMicrophone: @unchecked Sendable {
    private let feed: LiveFeed
    private let tell: @Sendable (LiveEvent) -> Void
    private let queue = DispatchQueue(label: "org.fractonica.live.microphone", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private var engine: AVAudioEngine?
    private var rate = 0
    private var watches: [any NSObjectProtocol] = []

    init(feed: LiveFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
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
            turner.turn(block) { feed.give(sound: $0) }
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
