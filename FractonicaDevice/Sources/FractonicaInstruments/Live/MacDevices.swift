#if os(macOS)
import AVFoundation
import CoreAudio
import FractonicaEarlier
import FractonicaNode

/// The Mac's camera and microphone, lent to the hub (docs/design/mac-devices.md).
final class MacDevices: LiveDevices {
    private let camera: MacCamera
    private let microphone: MacMicrophone
    private let connected: MacConnected

    init(feed: LiveFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        let microphone = MacMicrophone(feed: feed)
        self.microphone = microphone
        camera = MacCamera(feed: feed, tell: tell)
        connected = MacConnected(sound: { microphone.follow() }, tell: { tell(.equipment($0)) })
    }

    var runsBoth: Bool { true }
    /// What there is comes with ``LiveEvent/equipment(_:)``, once someone looked.
    func has(_ instrument: LiveInstrument) -> Bool { true }

    func permission(for instrument: LiveInstrument) -> LivePermission {
        switch AVCaptureDevice.authorizationStatus(for: instrument.isCamera ? .video : .audio) {
        case .authorized: return .allowed
        case .notDetermined: return .notAsked
        default: return .refused
        }
    }

    func ask(for instrument: LiveInstrument) async -> Bool { await AVCaptureDevice.requestAccess(for: instrument.isCamera ? .video : .audio) }
    func film(_ wishes: [LiveInstrument: CameraWish], light: Int) { camera.film(wishes[.cam]) }
    func hear(at rate: Int) { microphone.hear(at: rate) }
    func look() { connected.look() }
    func use(camera: String?) { self.camera.use(camera) }

    func settled() async {
        await camera.settled()
        await microphone.settled()
    }
}

/// Which cameras are connected, and which microphone the Mac's settings name.
/// Nothing is asked of the system before the first look.
private final class MacConnected: @unchecked Sendable {
    private let sound: @Sendable () -> Void
    private let tell: @Sendable (LiveEquipment) -> Void
    private let queue = DispatchQueue(label: "org.fractonica.live.connected", qos: .userInitiated)
    // The rest is touched on `queue` only.
    private var cameras: AVCaptureDevice.DiscoverySession?
    private var list: NSKeyValueObservation?
    /// Each one's lid or cover.
    private var lids: [NSKeyValueObservation] = []
    private var told: LiveEquipment?

    /// - Parameters:
    ///   - sound: another microphone may be the Mac's now.
    ///   - tell: other cameras, or another microphone, are connected.
    init(sound: @escaping @Sendable () -> Void, tell: @escaping @Sendable (LiveEquipment) -> Void) {
        (self.sound, self.tell) = (sound, tell)
    }

    func look() { queue.async { self.begin() } }

    private func begin() {
        guard cameras == nil else { return }
        let cameras = AVCaptureDevice.DiscoverySession(deviceTypes: MacCameras.kinds, mediaType: .video, position: .unspecified)
        self.cameras = cameras
        list = cameras.observe(\.devices) { [weak self] _, _ in self?.changed() }
        var input = AudioObjectPropertyAddress(
            mSelector: kAudioHardwarePropertyDefaultInputDevice, mScope: kAudioObjectPropertyScopeGlobal, mElement: kAudioObjectPropertyElementMain)
        AudioObjectAddPropertyListenerBlock(AudioObjectID(kAudioObjectSystemObject), &input, queue) { [weak self] _, _ in
            // The capture devices hear of it a little later than the sound system.
            self?.changed(after: 0.3, sound: true)
        }
        count()
    }

    private func changed(after delay: Double = 0, sound: Bool = false) {
        queue.asyncAfter(deadline: .now() + delay) { [weak self] in
            if sound { self?.sound() }
            self?.count()
        }
    }

    private func count() {
        let devices = MacCameras.offered(cameras?.devices ?? [])
        lids = devices.map { $0.observe(\.isSuspended) { [weak self] _, _ in self?.changed() } }
        let now = LiveEquipment(cameras: MacCameras.ordered(devices), microphone: AVCaptureDevice.default(for: .audio)?.localizedName)
        guard now != told else { return }
        told = now
        tell(now)
    }
}

/// The Mac's camera while it streams: one session, with the camera the person chose.
final class MacCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    private struct Source {
        let device: AVCaptureDevice
        /// Many cameras of a Mac do not tell that they adjust to the light.
        var light = FirstLight(least: 0.5)
    }

    private let tell: @Sendable (LiveEvent) -> Void
    private let encoder: PictureEncoder
    private let queue = DispatchQueue(label: "org.fractonica.live.camera", qos: .userInitiated)
    private let frames = DispatchQueue(label: "org.fractonica.live.frames", qos: .userInitiated)
    private let source = Locked<Source?>(nil)
    // The rest is touched on `queue` only.
    private var session: AVCaptureSession?
    private var wish: CameraWish?
    private var chosen: String?
    /// The one in the session.
    private var filmed: String?
    /// The lines it was asked for: 720, or 1080 once a stream wanted more.
    private var height = 0
    private var watches: [any NSObjectProtocol] = []

    init(feed: LiveFeed, tell: @escaping @Sendable (LiveEvent) -> Void) {
        self.tell = tell
        encoder = PictureEncoder { feed.give(picture: $0, of: .cam, age: $1) }
    }

    func film(_ wish: CameraWish?) {
        queue.async {
            self.wish = wish
            self.encoder.set(wish)
            self.follow()
        }
    }

    func use(_ camera: String?) {
        queue.async {
            self.chosen = camera
            self.follow()
        }
    }

    func settled() async {
        await withCheckedContinuation { done in queue.async { done.resume() } }
    }

    private func follow() {
        guard let wish, let chosen else { return end() }
        if filmed != chosen { end() }
        if session == nil { begin(chosen) }
        guard let session else { return }
        // A size that shrinks is left to the encoder: a new format shows as a gap.
        let lines = max(wish.shortSide > 720 ? 1080 : 720, height)
        if lines != height {
            MacCameras.fit(lines, session)
            height = lines
        }
        if !session.isRunning { session.startRunning() }
    }

    private func begin(_ camera: String) {
        guard let device = AVCaptureDevice(uniqueID: camera), let input = try? AVCaptureDeviceInput(device: device) else { return }
        let session = AVCaptureSession(), output = AVCaptureVideoDataOutput()
        session.beginConfiguration()
        guard session.canAddInput(input) else { return session.commitConfiguration() }
        session.addInput(input)
        guard session.canAddOutput(output) else { return session.commitConfiguration() }
        session.addOutput(output)
        if let settings = MacCameras.settings(for: output) { output.videoSettings = settings }
        output.alwaysDiscardsLateVideoFrames = true
        // Whoever watches sees what stands before the camera, not a mirror.
        if let connection = output.connection(with: .video), connection.isVideoMirroringSupported {
            connection.automaticallyAdjustsVideoMirroring = false
            connection.isVideoMirrored = false
        }
        session.commitConfiguration()
        source.withLock { $0 = Source(device: device) }
        output.setSampleBufferDelegate(self, queue: frames)
        self.session = session
        filmed = camera
        let center = NotificationCenter.default
        watches = [
            center.addObserver(forName: AVCaptureSession.wasInterruptedNotification, object: session, queue: nil) { [weak self] _ in self?.tell(.camerasTaken(true)) },
            center.addObserver(forName: AVCaptureSession.interruptionEndedNotification, object: session, queue: nil) { [weak self] _ in self?.tell(.camerasTaken(false)) },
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
        source.withLock { $0 = nil }
        if session.isRunning { session.stopRunning() }
        self.session = nil
        filmed = nil
        height = 0
    }

    /// What a camera offers at one size.
    struct Pace: Sendable {
        let least, most: Double
        let shortest: CMTime

        /// The time between two pictures to ask for, or `nil` to leave the
        /// camera as it is. One that offers a few fixed paces takes no other,
        /// down to the last digit.
        static func step(of paces: [Pace]) -> CMTime? {
            guard paces.contains(where: { $0.most > 31 }) else { return nil }
            if let near = paces.first(where: { abs($0.most - 30) < 1 }) { return near.shortest }
            return paces.contains { $0.least <= 30 && $0.most >= 30 } ? CMTime(value: 1, timescale: 30) : nil
        }
    }

    // MARK: What comes in (on `frames`)

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard let picture = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let time = CMSampleBufferGetPresentationTimeStamp(sampleBuffer).seconds
        let isGood = source.withLock { source in
            guard let device = source?.device else { return false }
            return source?.light.isGood(at: time, adjusts: device.isAdjustingExposure || device.isAdjustingWhiteBalance) ?? false
        }
        guard isGood else { return }
        // A camera with a clock of its own says nothing of how old its picture is.
        let age = CMClockGetTime(CMClockGetHostTimeClock()).seconds - time
        encoder.offer(picture, at: time, age: (0 ... 1).contains(age) ? age : 0)
    }
}

/// The microphone that streams: the one the Mac's settings name.
final class MacMicrophone: NSObject, AVCaptureAudioDataOutputSampleBufferDelegate, @unchecked Sendable {
    private let feed: LiveFeed
    private let queue = DispatchQueue(label: "org.fractonica.live.microphone", qos: .userInitiated)
    private let blocks = DispatchQueue(label: "org.fractonica.live.sound", qos: .userInitiated)
    /// Touched on `blocks` only.
    private let reader = SoundReader()
    private let wished = Locked(0)
    // The rest is touched on `queue` only.
    private var session: AVCaptureSession?
    /// The one in the session.
    private var heard: String?
    private var rate = 0
    private var watch: (any NSObjectProtocol)?

    init(feed: LiveFeed) { self.feed = feed }

    func hear(at rate: Int) {
        queue.async {
            guard rate != self.rate else { return }
            self.rate = rate
            self.wished.withLock { $0 = rate }
            // Another rate is the reader's to follow, not the microphone's.
            if rate == 0 { self.end() } else if self.session == nil { self.begin() }
        }
    }

    /// The settings may name another one now.
    func follow() {
        queue.async {
            guard self.rate > 0, AVCaptureDevice.default(for: .audio)?.uniqueID != self.heard else { return }
            self.end()
            self.begin()
        }
    }

    func settled() async {
        await withCheckedContinuation { done in queue.async { done.resume() } }
    }

    private func begin() {
        // Without one there is nothing to hand over, until one is connected.
        guard rate > 0, let device = AVCaptureDevice.default(for: .audio), let input = try? AVCaptureDeviceInput(device: device) else { return }
        let session = AVCaptureSession(), output = AVCaptureAudioDataOutput()
        guard session.canAddInput(input), session.canAddOutput(output) else { return }
        session.beginConfiguration()
        session.addInput(input)
        session.addOutput(output)
        session.commitConfiguration()
        output.setSampleBufferDelegate(self, queue: blocks)
        watch = NotificationCenter.default.addObserver(forName: AVCaptureSession.runtimeErrorNotification, object: session, queue: nil) { [weak self] _ in
            self?.queue.asyncAfter(deadline: .now() + 0.5) { [weak self] in
                guard let self, self.session != nil else { return }
                self.end()
                self.begin()
            }
        }
        self.session = session
        heard = device.uniqueID
        session.startRunning()
    }

    private func end() {
        guard let session else { return }
        if let watch { NotificationCenter.default.removeObserver(watch) }
        watch = nil
        if session.isRunning { session.stopRunning() }
        self.session = nil
        heard = nil
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        let rate = wished.withLock { $0 }
        if rate > 0 { reader.read(sampleBuffer, at: rate) { feed.give(sound: $0) } }
    }
}
#endif
