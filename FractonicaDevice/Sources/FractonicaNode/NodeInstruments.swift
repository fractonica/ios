import Foundation
import os
import FractonicaNodeCore

/// A camera or a microphone the app lends the fleet.
///
/// The hub starts and stops it as a board's; the app is asked to run it
/// (``FleetNode/onCamera``, ``FleetNode/onMicrophone``) and hands over what it sees or hears
/// (``FleetNode/feed``). Its place in ``FleetNode``'s table is its number in all of these, and
/// stands for its port: keep the order from one version of the app to the next, and add new ones
/// at the end.
public struct NodeInstrument: Sendable, Equatable {
    public enum Kind: Sendable, Equatable {
        /// Pictures: the size a stream gets that asks for none, and the largest one.
        case camera(size: NodePictureSize = .hd, largest: NodePictureSize = .fullHD)
        /// 16-bit sound, one channel: the rate a stream gets that asks for none, and the highest one.
        case microphone(rate: UInt32 = 48_000, highest: UInt32 = 48_000)
    }

    /// Its name in the hub and on its pages: 1 to 15 of `a-z 0-9 _`, a letter first.
    public let name: String
    public let kind: Kind

    public init(name: String, kind: Kind) {
        self.name = name
        self.kind = kind
    }
}

/// A picture's size: how many pixels, not which way up.
public enum NodePictureSize: Sendable {
    case vga, hd, fullHD

    var raw: fr_node_size {
        switch self {
        case .vga: return FR_NODE_SIZE_VGA
        case .hd: return FR_NODE_SIZE_HD
        case .fullHD: return FR_NODE_SIZE_FHD
        }
    }
}

/// Whether the fleet may use an instrument now.
public enum NodeAccess: Sendable, Equatable {
    /// It may.
    case open
    /// The person switched it off. What streams is ended, and waits for the switch.
    case off
    /// The app needs it itself for a while. What streams is interrupted, and comes back.
    case taken

    var raw: fr_node_access {
        switch self {
        case .open: return FR_NODE_OPEN
        case .off: return FR_NODE_OFF
        case .taken: return FR_NODE_TAKEN
        }
    }
}

/// What the fleet wants of a camera from now on. It changes while a stream runs, when the network
/// is slow or the device is hot: follow it without stopping the camera.
public struct CameraWish: Sendable, Equatable {
    /// The picture's sides. Which one is its width is the app's to say: give it upright, as the
    /// device is held.
    public let longSide: Int
    public let shortSide: Int
    /// The JPEG encoder's quality, 1 to 100.
    public let quality: Int
    /// Pictures a second at the most; 0: as many as the camera makes, 30 is plenty.
    public let mostPerSecond: Int

    public init(longSide: Int, shortSide: Int, quality: Int, mostPerSecond: Int = 0) {
        self.longSide = longSide
        self.shortSide = shortSide
        self.quality = quality
        self.mostPerSecond = mostPerSecond
    }
}

/// Where the app hands over pictures and sound, from any thread.
///
/// It belongs to the ``FleetNode`` and outlives each of its runs: what comes while no node runs,
/// or while no stream wants it, is not taken, and nothing breaks. One picture is copied and the
/// newest is the one that is sent, so hand each over as it comes and queue none.
public final class NodeFeed: Sendable {
    /// The node that runs, and nothing once it is about to end: a call holds the lock, so the
    /// node is not freed under it.
    private let node = OSAllocatedUnfairLock<OpaquePointer?>(uncheckedState: nil)

    /// The largest picture a stream carries.
    public static let largestPicture = 512 * 1024

    init() {}

    /// A whole JPEG, upright, of that instrument, taken `age` seconds ago. `false` when no stream
    /// wants it, or when it is larger than ``largestPicture``.
    @discardableResult
    public func give(picture: Data, of instrument: Int, age: Double = 0) -> Bool {
        let late = UInt32(min(max(age.isFinite ? age : 0, 0), 60) * 1_000_000)
        return picture.withUnsafeBytes { bytes in
            guard let start = bytes.bindMemory(to: UInt8.self).baseAddress, bytes.count <= NodeFeed.largestPicture else { return false }
            return node.withLockUnchecked { node in
                node.map { fr_node_give_picture($0, instrument, start, bytes.count, late) } ?? false
            }
        }
    }

    /// Sound of that instrument at the rate it was asked for, in order and from one thread at a
    /// time. `false` when nothing listens. About half a second of it waits; more is lost.
    @discardableResult
    public func give(sound: UnsafeBufferPointer<Int16>, of instrument: Int) -> Bool {
        guard let start = sound.baseAddress else { return false }
        return node.withLockUnchecked { node in
            node.map { fr_node_give_sound($0, instrument, start, sound.count) } ?? false
        }
    }

    // MARK: The node's side

    /// The node began, or (`nil`) is about to end: nothing reaches it once this returns.
    func turn(to node: sending OpaquePointer?) {
        self.node.withLockUnchecked { $0 = node }
    }

    /// Calls the node if it runs. For its calls that return at once.
    func with(_ body: (OpaquePointer) -> Void) {
        node.withLockUnchecked { if let node = $0 { body(node) } }
    }
}
