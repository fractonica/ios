#if os(macOS)
import AVFoundation

/// The cameras connected to a Mac, for whoever films or streams with one.
public enum MacCameras {
    static let kinds: [AVCaptureDevice.DeviceType] = [.builtInWideAngleCamera, .external]

    /// What is connected now, the one to begin with first. It asks the
    /// system, which takes a moment: not on the main thread, and not before
    /// somebody needs to know.
    public static var connected: [LiveCamera] {
        ordered(AVCaptureDevice.DiscoverySession(deviceTypes: kinds, mediaType: .video, position: .unspecified).devices)
    }

    /// One that sees something before one that does not, the Mac's own before others.
    static func ordered(_ devices: [AVCaptureDevice]) -> [LiveCamera] {
        let all = offered(devices).map { (camera: LiveCamera(id: $0.uniqueID, name: $0.localizedName, isShut: $0.isSuspended), isBuiltIn: $0.deviceType == .builtInWideAngleCamera) }
        return [(false, true), (false, false), (true, true), (true, false)].flatMap { isShut, isBuiltIn in
            all.filter { $0.camera.isShut == isShut && $0.isBuiltIn == isBuiltIn }.map(\.camera)
        }
    }

    /// An iPhone beside the Mac shows up as its camera too. It has the app
    /// itself, with its own switches.
    static func offered(_ devices: [AVCaptureDevice]) -> [AVCaptureDevice] { devices.filter { !$0.isContinuityCamera } }

    /// The camera with this name of the system's, or, where none was chosen,
    /// the one to begin with; `nil` where it is not connected or sees nothing
    /// (its lid is closed). No other takes the place of one that was chosen.
    public static func device(_ id: String?) -> AVCaptureDevice? {
        guard let id = id ?? connected.first?.id, let device = AVCaptureDevice(uniqueID: id), !device.isSuspended else { return nil }
        return device
    }

    /// Asks a session's camera for so many lines, or for what it has nearest
    /// to them, and for no more than thirty pictures a second.
    public static func fit(_ lines: Int, _ session: AVCaptureSession) {
        let sizes: [AVCaptureSession.Preset] = lines > 720 ? [.hd1920x1080, .hd1280x720, .high] : [.hd1280x720, .high]
        session.beginConfiguration()
        if let size = sizes.first(where: session.canSetSessionPreset) { session.sessionPreset = size }
        session.commitConfiguration()
        for case let input as AVCaptureDeviceInput in session.inputs where input.device.hasMediaType(.video) { slow(input.device) }
    }

    /// Thirty pictures a second are plenty: a camera that makes more is asked for those.
    private static func slow(_ device: AVCaptureDevice) {
        let paces = device.activeFormat.videoSupportedFrameRateRanges.map {
            MacCamera.Pace(least: $0.minFrameRate, most: $0.maxFrameRate, shortest: $0.minFrameDuration)
        }
        guard let step = MacCamera.Pace.step(of: paces), (try? device.lockForConfiguration()) != nil else { return }
        device.activeVideoMinFrameDuration = step
        device.unlockForConfiguration()
    }

    /// What a picture is taken as: the camera's own kind where it is one of these.
    public static func settings(for output: AVCaptureVideoDataOutput) -> [String: Any]? {
        let kinds = output.availableVideoPixelFormatTypes
        let wanted = [kCVPixelFormatType_420YpCbCr8BiPlanarFullRange, kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange, kCVPixelFormatType_32BGRA]
        return wanted.first(where: kinds.contains).map { [kCVPixelBufferPixelFormatTypeKey as String: $0] }
    }
}
#endif
