import FractonicaClient
import FractonicaEarlier
import Foundation

/// The pairing of an app that keeps no records: the link to its hub in a file
/// of its own, the token in its vault, and the form a link is made with. (The
/// big app's pairing is its journal's, `SyncEngine`.)
@MainActor
public final class HubPairing: Telling {
    /// The hub the app is paired with.
    @Told public private(set) var link: HubLink?
    /// What the form holds.
    @Told public var draft = PairingDraft()
    /// The hubs in sight, while someone looks for them.
    @Told public private(set) var nearby: [NearbyHub] = []
    /// Why there is no pairing any more, where the person has to know.
    @Told public private(set) var ending: String?

    /// The app was paired, or is paired no more.
    var onChange: (() -> Void)?

    private let file: URL?
    private let vault: any TokenVault
    /// Whether it may look around on the network: not in a test, and not in a demo.
    private let looks: Bool
    private var looking: Task<Void, Never>?

    /// `folder` is where the link is kept.
    public init(folder: URL, vault: any TokenVault, looks: Bool) {
        file = folder.appendingPathComponent("link.json")
        self.vault = vault
        self.looks = looks
        // Without its token a link says nothing: a phone set up from another one's backup has the file alone.
        link = file.flatMap { try? Data(contentsOf: $0) }.flatMap { try? JSONDecoder().decode(HubLink.self, from: $0) }
            .flatMap { $0.api(vault: vault) == nil ? nil : $0 }
    }

    /// One that only looks paired, or not.
    init(shownAs link: HubLink?) {
        file = nil
        vault = MemoryVault()
        looks = false
        self.link = link
    }

    /// The hub's API with the app's token.
    func api() -> HubAPI? { link?.api(vault: vault) }

    // MARK: The form

    /// Fills the form from a code that was read. It pairs nothing.
    public func take(scanned link: PairingLink) { draft = PairingDraft(link) }

    /// Fills the form if a pasted text holds a pairing link.
    public func takeIfPasted(_ text: String) {
        if PairingDraft.holdsLink(text) { draft.take(pasted: text) }
    }

    public func pair() async {
        guard !draft.isBusy, let (address, code) = draft.read() else { return }
        draft.isBusy = true
        draft.problem = nil
        do {
            let (link, _) = try await HubLink.pair(
                address: address, code: code, name: ThisDevice.name, platform: ThisDevice.platform, vault: vault)
            draft = PairingDraft()
            ending = nil
            stopLooking()
            keep(link)
        } catch {
            draft.failed(error)
        }
    }

    /// Looks for hubs on the local network. The first look has the system ask the person.
    public func lookNearby() {
        guard looks, looking == nil else { return }
        looking = Task { [weak self] in
            for await hubs in HubBrowser().hubs() { self?.nearby = hubs }
        }
    }

    public func stopLooking() {
        looking?.cancel()
        looking = nil
        nearby = []
    }

    /// Puts a hub in sight into the form.
    public func choose(_ hub: NearbyHub) async {
        if let address = await HubBrowser().address(of: hub) {
            draft.address = address.description
            draft.problem = nil
        } else {
            draft.problem = "That hub did not answer"
        }
    }

    // MARK: The end of it

    /// The person ends it: the device forgets the hub, and the hub is told.
    public func forget() async {
        guard let link else { return }
        // The token, while it is still held: the hub is told with this copy of it.
        let api = api()
        link.forget(in: vault)
        ending = nil
        keep(nil)
        guard let api, await !api.leave(), self.link == nil else { return }
        ending = "\(link.name) could not be told. It goes on listing this device until you remove it there."
    }

    /// The hub does not know the token any more: it was revoked there.
    func refused() {
        guard let link else { return }
        link.forget(in: vault)
        ending = "\(link.name) removed this device. To use it there again, pair it again."
        keep(nil)
    }

    private func keep(_ link: HubLink?) {
        self.link = link
        if let file {
            if let link, let data = try? JSONEncoder().encode(link) {
                try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
                try? data.write(to: file, options: .atomic)
            } else {
                try? FileManager.default.removeItem(at: file)
            }
        }
        onChange?()
    }
}
