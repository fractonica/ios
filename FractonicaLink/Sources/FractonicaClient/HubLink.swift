import Foundation

/// One app's link to one hub: which hub, where it answers, and who the app is there. The token
/// that goes with it is in the app's ``TokenVault`` and never here.
///
/// ``SyncEngine`` makes its link with it and keeps that in the record store. An app that keeps no
/// records keeps the link itself.
public struct HubLink: Codable, Hashable, Sendable {
    /// The hub's record store id (`hub.id` of `GET /v1`).
    public let hub: String
    /// The hub's name, as it said it.
    public let name: String
    /// The base address it was reached at.
    public let address: String
    /// This app's client id at that hub.
    public let client: String

    public init(hub: String, name: String, address: String, client: String) {
        (self.hub, self.name, self.address, self.client) = (hub, name, address, client)
    }

    /// Redeems a pairing code at a hub (spec 13 §13.3) and puts the token into `vault`. `name` is
    /// what the hub will call this app; `platform` says what it runs on (`iOS 26.1`).
    public static func pair(
        address: HubAddress, code: String, name: String, platform: String, vault: any TokenVault, session: URLSession = HubAPI.session
    ) async throws -> (link: HubLink, hub: HubInfo) {
        guard let code = PairingCode.normalized(code) else {
            throw HubError(status: 400, code: "bad_request", message: "a pairing code is 8 letters and digits")
        }
        let api = HubAPI(address: address, session: session)
        let info = try await api.info()
        guard info.api == 1 else {
            throw HubError(status: 0, code: "bad_answer", message: "the hub speaks API version \(info.api); this app speaks version 1")
        }
        let pairing = try await api.pair(code: code, name: name, platform: platform, device: vault.deviceID())
        try vault.setToken(pairing.token, for: pairing.hub.id)
        return (HubLink(hub: pairing.hub.id, name: pairing.hub.name, address: address.description, client: pairing.client.id), pairing.hub)
    }

    /// The hub's API with this app's token; `nil` when the token is gone.
    public func api(vault: any TokenVault, session: URLSession = HubAPI.session) -> HubAPI? {
        guard let token = vault.token(for: hub), let address = HubAddress(address) else { return nil }
        return HubAPI(address: address, token: token, session: session)
    }

    /// This device forgets the token. The hub is told apart, with a copy taken before
    /// (``HubAPI/leave(timeout:)``).
    public func forget(in vault: any TokenVault) { try? vault.setToken(nil, for: hub) }
}

extension HubAPI {
    /// Tells the hub that the app is paired no more (`DELETE /v1/me`), so that its list shows the
    /// client as revoked.
    ///
    /// Answers whether the hub knows: `true` when it revoked the client now or had already,
    /// `false` when it could not be reached. Then the hub goes on listing the client until someone
    /// revokes it there (`fr records clients`).
    public func leave(timeout: TimeInterval = SyncEngine.unpairTimeout) async -> Bool {
        do {
            try await revokeSelf(timeout: timeout)
            return true
        } catch let error as HubError where error.isUnauthorized {
            return true                                           // revoked there before
        } catch {
            return false
        }
    }
}
