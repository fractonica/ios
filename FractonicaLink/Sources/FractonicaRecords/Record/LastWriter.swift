/// The last-writer rule (spec 12 §12.4): what happens when a version of a record meets the
/// one a store already holds. Every hub and client decides it the same way, so two stores
/// that exchange their records in any order end with the same ones.
public enum LastWriter {
    public enum Decision: Sendable, Equatable {
        /// No record has this id: the incoming one is stored.
        case create
        /// The incoming one is newer, or wins the tie: it replaces the stored one.
        case replace
        /// Same `updated`, same content: nothing changes. A retry is safe.
        case same
        /// The stored one is newer, or wins the tie: the incoming one is refused (a hub
        /// answers `409 conflict` with the stored record).
        case keep
    }

    /// Decides between a stored version and an incoming one by their `updated` and, on a
    /// tie, their content hashes: the greater hash wins, compared as lowercase hex text.
    public static func decide(
        stored: (updated: Double, hash: String)?, incoming: (updated: Double, hash: String)
    ) -> Decision {
        guard let stored else { return .create }
        if stored.updated > incoming.updated { return .keep }
        if stored.updated < incoming.updated { return .replace }
        if stored.hash == incoming.hash { return .same }
        return incoming.hash < stored.hash ? .keep : .replace
    }

    /// The same for two normalised records.
    public static func decide(stored: Record?, incoming: Record) -> Decision {
        decide(
            stored: stored.map { ($0.updated, $0.contentHash) },
            incoming: (incoming.updated, incoming.contentHash)
        )
    }
}
