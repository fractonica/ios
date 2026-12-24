#if os(iOS)
import AVFoundation

/// What the story camera, the code scanner and the live cameras ask of the
/// phone in the same way.
public enum PhoneCamera {
    public static func device(_ position: AVCaptureDevice.Position) -> AVCaptureDevice? {
        AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: position)
    }

    /// The cameras of one side a story is filmed with, the best first: at the
    /// back the widest lens the device has (0.5×; the owner, 2026-12-23), and
    /// the usual one where it has no other. Each square of a story is cut from
    /// the picture's middle, which the usual lens leaves narrow.
    public static func forStories(_ position: AVCaptureDevice.Position) -> [AVCaptureDevice] {
        let kinds: [AVCaptureDevice.DeviceType] = position == .back ? [.builtInUltraWideCamera, .builtInWideAngleCamera] : [.builtInWideAngleCamera]
        return kinds.compactMap { AVCaptureDevice.default($0, for: .video, position: position) }
    }

    /// Whether these two can run at once.
    public static func runTogether(_ one: AVCaptureDevice, _ other: AVCaptureDevice) -> Bool {
        AVCaptureMultiCamSession.isMultiCamSupported
            && AVCaptureDevice.DiscoverySession(deviceTypes: [one.deviceType, other.deviceType], mediaType: .video, position: .unspecified)
            .supportedMultiCamDeviceSets.contains { $0.contains(one) && $0.contains(other) }
    }

    /// Whether the back and the front camera can run at once (an iPhone XS and later).
    public static let runsBoth: Bool = {
        guard AVCaptureMultiCamSession.isMultiCamSupported, let back = device(.back), let front = device(.front) else { return false }
        return AVCaptureDevice.DiscoverySession(deviceTypes: [.builtInWideAngleCamera], mediaType: .video, position: .unspecified)
            .supportedMultiCamDeviceSets.contains { $0.contains(back) && $0.contains(front) }
    }()

    /// Whether the person was asked for it, whatever they said.
    public static func wasAsked(_ kind: AVMediaType) -> Bool { AVCaptureDevice.authorizationStatus(for: kind) != .notDetermined }

    /// Whether the system lets the app use the cameras, or the microphone.
    /// The person is asked where they were not asked yet.
    public static func allowed(_ kind: AVMediaType) async -> Bool {
        switch AVCaptureDevice.authorizationStatus(for: kind) {
        case .authorized: return true
        case .notDetermined: return await AVCaptureDevice.requestAccess(for: kind)
        default: return false
        }
    }

    /// Thirty frames a second of 16 : 9, `height` lines, eight bits a colour.
    public static func set(_ input: AVCaptureDeviceInput, height: Int, together: Bool) -> Bool {
        let device = input.device, rate = CMTime(value: 1, timescale: 30)
        let fits = device.formats.filter { format in
            let size = CMVideoFormatDescriptionGetDimensions(format.formatDescription)
            let kind = CMFormatDescriptionGetMediaSubType(format.formatDescription)
            return (format.isMultiCamSupported || !together) && Int(size.height) == height && Int(size.width) * 9 == height * 16
                && [kCVPixelFormatType_420YpCbCr8BiPlanarFullRange, kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange].contains(kind)
                && format.videoSupportedFrameRateRanges.contains { $0.minFrameRate <= 30 && $0.maxFrameRate >= 30 }
        }
        // The one made for the slowest pace asks the least of the device.
        func pace(_ format: AVCaptureDevice.Format) -> Double { format.videoSupportedFrameRateRanges.map(\.maxFrameRate).max() ?? 0 }
        guard let format = fits.min(by: { pace($0) < pace($1) }), (try? device.lockForConfiguration()) != nil else { return false }
        defer { device.unlockForConfiguration() }
        device.activeFormat = format
        device.activeVideoMinFrameDuration = rate
        device.activeVideoMaxFrameDuration = rate
        if format.supportedColorSpaces.contains(.sRGB) { device.activeColorSpace = .sRGB }
        input.videoMinFrameDurationOverride = rate
        return true
    }
}
#endif
