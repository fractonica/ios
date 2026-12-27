import AVFoundation

/// Whether the system lets the app use the cameras, or the microphone.
public enum CaptureAccess {
    /// Whether the person was asked for it, whatever they said.
    public static func wasAsked(_ kind: AVMediaType) -> Bool { AVCaptureDevice.authorizationStatus(for: kind) != .notDetermined }

    /// Whether it may be used. The person is asked where they were not asked yet.
    public static func allowed(_ kind: AVMediaType) async -> Bool {
        switch AVCaptureDevice.authorizationStatus(for: kind) {
        case .authorized: return true
        case .notDetermined: return await AVCaptureDevice.requestAccess(for: kind)
        default: return false
        }
    }
}
