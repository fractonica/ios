import SwiftUI
import FractonicaClient
import FractonicaInstruments

/// Fractonica Device: a phone, also an old one (iOS 15), as a device of a hub
/// and nothing else (docs/design/device-app.md).
///
/// It has pages and nothing more. What it lends, how it is paired and how it
/// comes back is FractonicaInstruments, which the big app stands on too, and
/// the look is the big app's files, compiled into both (project.yml).
@main
struct DeviceApp: App {
    @StateObject private var lone = Holder(DeviceLaunch.current)
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            DevicePages(lone: lone.model)
                .environment(\.theme, .astrolabe)
                .preferredColorScheme(.dark)
                // The system's status bar shows an Earth clock (AGENTS.md, rule 3).
                .statusBarHidden(true)
                .hidesHomeIndicator()
                .onAppear { lone.model.activate() }
        }
        // It is among the hub's devices while it is on screen.
        .onChange(of: scenePhase) { phase in
            if phase == .background { lone.model.rest() } else { lone.model.activate() }
        }
    }

    /// Keeps the model for as long as the app runs.
    @MainActor
    private final class Holder: ObservableObject {
        let model: LoneDevice
        init(_ launch: DeviceLaunch) { model = launch.model() }
    }
}

/// How the app was started. A person gives no arguments; a test and a picture do:
///
///     --demo alone | paired | live    pages with nothing behind them
///     --home <folder>                 a pairing of its own, kept there, with made
///                                     pictures and a tone in the place of the
///                                     camera and the microphone
///     --form <address> <code>         what the pairing form holds at first
///     --page <address>                with `--demo paired | live`: the page that is the screen, in the
///                                     place of a hub's
struct DeviceLaunch: Equatable {
    var demo: String?
    var home: String?
    var form: PairingDraft?
    var page: URL?

    static let current = DeviceLaunch(Array(ProcessInfo.processInfo.arguments.dropFirst()))

    init(_ arguments: [String]) {
        func value(_ name: String, _ after: Int = 1) -> String? {
            arguments.firstIndex(of: name).flatMap { arguments.indices.contains($0 + after) ? arguments[$0 + after] : nil }
        }
        demo = value("--demo")
        home = value("--home")
        page = value("--page").flatMap(URL.init(string:))
        if let address = value("--form"), let code = value("--form", 2) { form = PairingDraft(address: address, code: code) }
    }

    @MainActor
    func model() -> LoneDevice {
        if let demo { return LoneDevice(shownAs: demo == "alone" ? nil : "old-phone", source: demo == "live" ? .shown : .demo, page: page) }
        let model: LoneDevice
        if let home {
            let folder = URL(fileURLWithPath: home, isDirectory: true)
            model = LoneDevice(folder: folder, vault: FileVault(url: folder.appendingPathComponent("vault.json")), source: .made, looks: false)
        } else {
            let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("Device", isDirectory: true)
            model = LoneDevice(
                folder: folder, vault: Vaults.standard(service: "org.fractonica.device", fallback: folder.appendingPathComponent("vault.json")))
        }
        if let form { model.pairing.draft = form }
        return model
    }
}
