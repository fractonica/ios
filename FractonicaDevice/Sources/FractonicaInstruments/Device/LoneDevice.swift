import FractonicaClient
import Foundation

/// An app that is a device of its hub and nothing else (the small app
/// Fractonica Device, docs/design/device-app.md): its own pairing, what it
/// lends, and the app among the hub's devices.
@MainActor
public final class LoneDevice {
    public let pairing: HubPairing
    public let live: LiveModel
    public let device: DeviceModel
    private var isFront = false

    /// What is on from the pairing on: the app is a screen first of all.
    private static let firstOn = LiveInstrument.harmless.union([.screen])

    /// Which app it is among the devices.
    public static let profile = "device"

    /// `folder` is where everything about it is kept but the token, which is in
    /// `vault`. `looks`: whether it may look for hubs on the network. `table`:
    /// what it lends; without one, what this device has.
    public init(folder: URL, vault: any TokenVault, source: LiveSource = .device, table: LiveTable? = nil, looks: Bool = true) {
        pairing = HubPairing(folder: folder, vault: vault, looks: looks)
        live = LiveModel(source: source, folder: folder, table: table, firstOn: LoneDevice.firstOn)
        let pairing = pairing
        device = DeviceModel(profile: LoneDevice.profile, folder: folder, vault: vault, live: live, screen: .isTheApp) { await pairing.api() }
        pairing.onChange = { [weak self] in self?.follow() }
        device.onRefused = { [weak self] in self?.pairing.refused() }
    }

    /// One that only looks so, and talks to nobody: `name` is what it is called at a made-up
    /// hub, and `page` what it has for a screen.
    public init(shownAs name: String?, source: LiveSource, table: LiveTable? = nil, page: URL? = nil) {
        pairing = HubPairing(shownAs: name.map { _ in HubLink(hub: "demo", name: "Workshop", address: "http://hub.test:7424", client: "demo") })
        live = LiveModel(source: source, folder: nil, table: table, firstOn: LoneDevice.firstOn)
        device = DeviceModel(
            shownAs: name.map { DeviceModel.Standing(hub: "demo", client: "demo", scopes: ["node"], alias: $0) },
            profile: LoneDevice.profile, live: live, screen: .isTheApp, page: page)
    }

    /// The app came to the front.
    public func activate() {
        guard !isFront else { return }
        isFront = true
        live.activate()
        device.activate()
        follow()
    }

    /// The app left the screen.
    public func rest() {
        guard isFront else { return }
        isFront = false
        live.rest()
        device.rest()
        stayAwake()
    }

    private func follow() {
        device.took(pairing.link.map { DeviceModel.Pairing(hub: $0.hub, client: $0.client) })
        stayAwake()
    }

    /// The screen stays on while the app is a device: when it goes dark the app
    /// is there no more. Also while the hub is away, which may come back at any time.
    private func stayAwake() { Awake.shared.set(.device, isFront && pairing.link != nil) }
}
