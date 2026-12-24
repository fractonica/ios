import FractonicaClient
import Foundation

/// What a pairing form holds while a link is made, and what it says when that
/// does not work.
public struct PairingDraft: Equatable, Sendable {
    public var address: String
    public var code: String
    public var isBusy = false
    /// Why the last try did not work, in plain words.
    public var problem: String?

    public init(address: String = "", code: String = "") {
        self.address = address
        self.code = code
    }

    /// From a link that was read: a QR code held to the camera, a link the
    /// system opened. Like every link, it fills the form and pairs nothing.
    public init(_ link: PairingLink) {
        self.init(address: link.address.description, code: PairingCode.shown(link.code))
    }

    /// Fills the form from pasted text: a link, the lines `fr records pair`
    /// printed, a code, or an address.
    public mutating func take(pasted text: String) {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if let link = PairingLink(text: text) {
            self = PairingDraft(link)
        } else if let code = PairingCode.normalized(text) {
            self.code = PairingCode.shown(code)
            problem = nil
        } else if let address = HubAddress(text) {
            self.address = address.description
            problem = nil
        } else {
            problem = "That is not a pairing link, a code or an address"
        }
    }

    /// Whether a text that was put into a field holds a pairing link.
    public static func holdsLink(_ text: String) -> Bool { text.contains("\(PairingLink.scheme)://") }

    /// What was typed, or `nil`, and ``problem`` says what is wrong with it.
    public mutating func read() -> (address: HubAddress, code: String)? {
        guard let address = HubAddress(address) else {
            problem = "That is not an address"
            return nil
        }
        guard let code = PairingCode.normalized(code) else {
            problem = "A code is 8 letters and digits"
            return nil
        }
        return (address, code)
    }

    /// The hub did not pair the app.
    public mutating func failed(_ error: any Error) {
        isBusy = false
        guard let error = error as? HubError else {
            problem = "\(error)"
            return
        }
        switch error.status {
        case 0: problem = "No hub answered at this address"
        case 404: problem = "The hub does not know this code: wrong, used or too old"
        default: problem = error.description
        }
    }
}
