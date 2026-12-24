import Foundation
#if os(iOS)
import UIKit
#endif

/// What the app runs on, as a hub is told it.
@MainActor
public enum ThisDevice {
    /// As a board's kind is written: `apple-iphone`, `apple-ipad`, `apple-mac`.
    public static var board: String {
        #if os(macOS)
        return mac
        #else
        return UIDevice.current.userInterfaceIdiom == .pad ? "apple-ipad" : "apple-iphone"
        #endif
    }

    public nonisolated static let mac = "apple-mac"

    /// What the hub will call an app that is paired now.
    public static var name: String {
        #if os(macOS)
        return Host.current().localizedName ?? "Mac"
        #else
        return UIDevice.current.name
        #endif
    }

    /// Its glass, in points, held upright.
    static var glass: (width: Int, height: Int) {
        #if os(iOS)
        let size = UIScreen.main.bounds.size
        return (Int(min(size.width, size.height)), Int(max(size.width, size.height)))
        #else
        // A Mac lends no screen: what a test's phone has.
        return (393, 852)
        #endif
    }

    /// `iOS 26.1`.
    public static var platform: String {
        let version = ProcessInfo.processInfo.operatingSystemVersion
        #if os(macOS)
        let system = "macOS"
        #else
        let system = UIDevice.current.systemName
        #endif
        return "\(system) \(version.majorVersion).\(version.minorVersion)"
    }

    #if os(iOS)
    /// Apple's name for the model: `iPhone9,1` is an iPhone 7. A simulator's is the Mac's processor.
    nonisolated static let model: String = {
        var system = utsname()
        uname(&system)
        return withUnsafeBytes(of: &system.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    }()
    #endif

    /// The app's version, which the hub shows as a board's firmware.
    static var version: String { Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0" }
}
