import Foundation
import Security

/// Where an app keeps the few secrets of its link to a hub: the token, and the install's own
/// identifier. Small texts under short names.
public protocol TokenVault: Sendable {
    func read(_ name: String) -> String?
    /// Keeps `value` under `name`; `nil` removes it.
    func write(_ value: String?, for name: String) throws
    /// Where the secrets are in fact kept.
    var place: VaultPlace { get }
}

public enum VaultPlace: Sendable, Equatable {
    /// The system's Keychain.
    case keychain
    /// A file in the app's own folder: where a build without a signature keeps them, because
    /// the Keychain refuses it.
    case file
    /// Nowhere: gone with the process (tests, demos).
    case memory
}

/// The Keychain, under one service name.
public struct KeychainVault: TokenVault {
    public let service: String
    public var place: VaultPlace { .keychain }

    public init(service: String = "org.fractonica.link") {
        self.service = service
    }

    private func query(_ name: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: name]
    }

    public func read(_ name: String) -> String? {
        var query = query(name)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    public func write(_ value: String?, for name: String) throws {
        let query = query(name)
        guard let value else {
            let status = SecItemDelete(query as CFDictionary)
            guard status == errSecSuccess || status == errSecItemNotFound else { throw KeychainError(status: status) }
            return
        }
        let data = Data(value.utf8)
        var status = SecItemUpdate(query as CFDictionary, [kSecValueData as String: data] as CFDictionary)
        if status == errSecItemNotFound {
            var item = query
            item[kSecValueData as String] = data
            // Read by the app alone, on this device alone, also while it syncs in the background.
            item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            status = SecItemAdd(item as CFDictionary, nil)
        }
        guard status == errSecSuccess else { throw KeychainError(status: status) }
    }

    /// Whether this build may use the Keychain at all: a build without a signature may not.
    public var works: Bool {
        let probe = "probe"
        do {
            try write("1", for: probe)
            defer { try? write(nil, for: probe) }
            return read(probe) == "1"
        } catch {
            return false
        }
    }
}

public struct KeychainError: Error, Sendable, CustomStringConvertible {
    public let status: OSStatus
    public var description: String { (SecCopyErrorMessageString(status, nil) as String?) ?? "Keychain error \(status)" }
}

/// A file of secrets in the app's own folder, kept out of backups and locked with the device.
public struct FileVault: TokenVault {
    public let url: URL
    public var place: VaultPlace { .file }
    private static let lock = NSLock()

    public init(url: URL) {
        self.url = url
    }

    private func all() -> [String: String] {
        guard let data = try? Data(contentsOf: url), let json = try? JSONSerialization.jsonObject(with: data) as? [String: String] else { return [:] }
        return json
    }

    public func read(_ name: String) -> String? {
        FileVault.lock.withLock { all()[name] }
    }

    public func write(_ value: String?, for name: String) throws {
        try FileVault.lock.withLock {
            var all = all()
            all[name] = value
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            var options: Data.WritingOptions = [.atomic]
            #if os(iOS)
            options.insert(.completeFileProtectionUntilFirstUserAuthentication)
            #endif
            try JSONSerialization.data(withJSONObject: all, options: [.sortedKeys]).write(to: url, options: options)
            try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: url.path)
            var target = url, values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? target.setResourceValues(values)
        }
    }
}

/// Secrets kept nowhere: for tests and demos.
public final class MemoryVault: TokenVault, @unchecked Sendable {
    private var values: [String: String] = [:]
    private let lock = NSLock()
    public var place: VaultPlace { .memory }

    public init() {}

    public func read(_ name: String) -> String? { lock.withLock { values[name] } }
    public func write(_ value: String?, for name: String) throws { lock.withLock { values[name] = value } }
}

public enum Vaults {
    /// The vault an app should use: the Keychain where this build may, else a file beside
    /// the store (`fallback`). Ask ``TokenVault/place`` to tell the person which it is.
    public static func standard(service: String = "org.fractonica.link", fallback: URL) -> any TokenVault {
        let keychain = KeychainVault(service: service)
        return keychain.works ? keychain : FileVault(url: fallback)
    }
}

extension TokenVault {
    /// The install's own identifier, made once: what a hub knows this app by across
    /// pairings (`device` of `POST /v1/pair`), so pairing again does not make a second client.
    public func deviceID() -> String {
        if let id = read("device"), !id.isEmpty { return id }
        let id = UUID().uuidString
        try? write(id, for: "device")
        return id
    }

    func token(for hub: String) -> String? { read("token." + hub) }
    func setToken(_ token: String?, for hub: String) throws { try write(token, for: "token." + hub) }
}
