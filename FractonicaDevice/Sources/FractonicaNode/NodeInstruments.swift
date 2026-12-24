import Foundation
import FractonicaEarlier
import FractonicaNodeCore

/// Something the app lends the fleet: a camera, a microphone, a sensor, a button, a lamp, its
/// vibration or its screen.
///
/// The hub starts and stops it as a board's; the app is asked to run it (``FleetNode/onCamera``,
/// ``FleetNode/onMicrophone``, ``FleetNode/onSensor``, ``FleetNode/onLamp``,
/// ``FleetNode/onVibration``, ``FleetNode/onShow``) and hands over what it sees, hears or
/// measures (``FleetNode/feed``). Its place in ``FleetNode``'s table is its number in all of these, and
/// stands for its port: keep the order from one version of the app to the next, and add new ones
/// at the end.
public struct NodeInstrument: Sendable, Equatable {
    public enum Kind: Sendable, Equatable {
        /// Pictures: the size a stream gets that asks for none, and the largest one.
        case camera(size: NodePictureSize = .hd, largest: NodePictureSize = .fullHD)
        /// 16-bit sound, one channel: the rate a stream gets that asks for none, and the highest one.
        case microphone(rate: UInt32 = 48_000, highest: UInt32 = 48_000)
        /// A few numbers measured together, `most` times a second at the most; `usual` is what a
        /// stream gets that asks for no rate (`nil`: 50, or `most` when that is less). One that
        /// `isQuiet` tells nothing by itself: it is asked to measure only when somebody reads or
        /// streams it, and the hub keeps none of its values. For what is nobody's business until
        /// it is asked: where the person is.
        case sensor([NodeChannel], most: UInt16 = 1, usual: UInt16? = nil, isQuiet: Bool = false)
        /// Something the person presses (``NodeFeed/press(_:of:)``). It has no access: what is
        /// switched off is not pressed.
        case button
        /// A light of one colour, brighter or weaker.
        case lamp
        /// The device shakes, stronger or weaker.
        case vibration
        /// A screen that can show anything, because the hub's own page draws it; so large, in
        /// points, with the device held upright. One a node.
        case screen(width: Int, height: Int)
    }

    /// Its name in the hub and on its pages: 1 to 15 of `a-z 0-9 _`, a letter first.
    public let name: String
    public let kind: Kind

    public init(name: String, kind: Kind) {
        self.name = name
        self.kind = kind
    }
}

/// One number of a sensor's sample: its name, as an instrument's, and what it measures.
public struct NodeChannel: Sendable, Equatable {
    /// What is measured, and so the unit of its numbers. They are whole ones: a smaller unit,
    /// never a fraction.
    public enum Quantity: Sendable {
        /// No unit.
        case number
        /// mm/s², gravity included: a phone lying on its back reads -9807 along z.
        case acceleration
        /// Thousandths of a degree a second.
        case turnRate
        /// Thousandths of a degree.
        case angle
        /// nT.
        case magneticField
        /// mPa: 1013 hPa is 101 300 000.
        case pressure
        /// mm.
        case length
        /// Latitude or longitude, in ten-millionths of a degree.
        case position
        /// mm/s.
        case speed
        /// mlx: a lit room is some 200 000.
        case illuminance
        /// 1: something is close, 0: nothing is.
        case near
        /// Thousandths of a degree Celsius.
        case temperature
        /// Thousandths of a per cent, relative.
        case humidity

        var raw: fr_node_quantity {
            switch self {
            case .number: return FR_NODE_NUMBER
            case .acceleration: return FR_NODE_ACCELERATION
            case .turnRate: return FR_NODE_TURN_RATE
            case .angle: return FR_NODE_ANGLE
            case .magneticField: return FR_NODE_MAGNETIC_FIELD
            case .pressure: return FR_NODE_PRESSURE
            case .length: return FR_NODE_LENGTH
            case .position: return FR_NODE_POSITION
            case .speed: return FR_NODE_SPEED
            case .illuminance: return FR_NODE_ILLUMINANCE
            case .near: return FR_NODE_NEAR
            case .temperature: return FR_NODE_TEMPERATURE
            case .humidity: return FR_NODE_HUMIDITY
            }
        }
    }

    /// Stands for a value the device cannot say now.
    public static let noValue = Int32.min

    public let name: String
    public let quantity: Quantity

    public init(_ name: String, _ quantity: Quantity) {
        self.name = name
        self.quantity = quantity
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

/// How often the fleet wants a sensor to measure from now on.
public struct SensorWish: Sendable, Equatable {
    /// Somebody watches or records it. Without that a sensor is asked for one sample a second, so
    /// that what the hub shows is never old.
    public let isStreaming: Bool
    /// Samples a second. A little faster or slower is taken as it comes.
    public let rate: Int

    public init(isStreaming: Bool, rate: Int) {
        self.isStreaming = isStreaming
        self.rate = rate
    }
}

/// One step of what the fleet has the device's vibration do: a pulse, one tap of a train, one part
/// of a pattern. The node keeps the time of them all.
public struct VibrationStep: Sendable, Equatable {
    /// How strong, above 0 and up to 1.
    public let level: Double
    /// What is left of it now, up to ten seconds. The node says when it is over, too.
    public let seconds: Double

    public init(level: Double, seconds: Double) {
        self.level = level
        self.seconds = seconds
    }
}

/// Something the fleet puts on the app's screen. The hub's own page draws it
/// (docs/spec/13-clients.md, §13.13): hand it over as it is, and say how that went
/// (``FleetNode/showed(_:_:of:)``) within ten seconds.
public struct NodeShow: Sendable, Equatable {
    public enum What: UInt32, Sendable, CaseIterable {
        /// The clock, which is there when nothing else is.
        case clock = 0
        case text = 1, image = 2, video = 3, sound = 4
        /// Another board, live.
        case view = 5
        case page = 6
        /// Something that takes answers. It lies over the rest, and one whose ``NodeShow/id`` is 0
        /// takes it away.
        case widget = 8

        /// As the page and the hub call it.
        public var word: String {
            switch self {
            case .clock: return "clock"
            case .text: return "text"
            case .image: return "image"
            case .video: return "video"
            case .sound: return "sound"
            case .view: return "view"
            case .page: return "page"
            case .widget: return "widget"
            }
        }

        public init?(word: String) {
            guard let what = What.allCases.first(where: { $0.word == word }) else { return nil }
            self = what
        }
    }

    public let what: What
    /// The words of a text, an address, the clock's face, or the name of the thing.
    public let text: String
    /// `0xRRGGBB`, for a text.
    public let color: UInt32
    public let emoji: String
    /// How long, in milliseconds, then the clock; 0: until the next. The page counts it.
    public let milliseconds: UInt32
    /// The hub's number for it; 0: none.
    public let id: UInt32
    /// What the node knows it by; 0: nobody asks how it went.
    let ref: UInt32
    /// The run of the node it came in: another one counts from the start again.
    let run: Int

    public init(_ what: What, text: String = "", color: UInt32 = 0xFFFFFF, emoji: String = "", milliseconds: UInt32 = 0, id: UInt32 = 0) {
        self.init(what: what, text: text, color: color, emoji: emoji, milliseconds: milliseconds, id: id, ref: 0, run: 0)
    }

    init(what: What, text: String, color: UInt32, emoji: String, milliseconds: UInt32, id: UInt32, ref: UInt32, run: Int) {
        (self.what, self.text, self.color, self.emoji) = (what, text, color, emoji)
        (self.milliseconds, self.id, self.ref, self.run) = (milliseconds, id, ref, run)
    }
}

/// How a ``NodeShow`` went. Anything but ``up``: what was there before is still there.
public enum NodeShowed: String, Sendable, Equatable {
    /// It is on the screen.
    case up
    /// It cannot be drawn here.
    case unsupported
    /// Not now.
    case busy
    case failed
    /// The hub does not have it any more.
    case notFound = "not_found"
    case invalid = "invalid_args"

    var raw: fr_node_showed_how {
        switch self {
        case .up: return FR_NODE_SHOWED_UP
        case .unsupported: return FR_NODE_SHOWED_UNSUPPORTED
        case .busy: return FR_NODE_SHOWED_BUSY
        case .failed: return FR_NODE_SHOWED_FAILED
        case .notFound: return FR_NODE_SHOWED_NOT_FOUND
        case .invalid: return FR_NODE_SHOWED_INVALID
        }
    }
}

/// Where the app hands over pictures, sound, samples and presses, from any thread.
///
/// It belongs to the ``FleetNode`` and outlives each of its runs: what comes while no node runs,
/// or while no stream wants it, is not taken, and nothing breaks. One picture is copied and the
/// newest is the one that is sent, so hand each over as it comes and queue none.
public final class NodeFeed: Sendable {
    /// The node that runs, and nothing once it is about to end: a call holds the lock, so the
    /// node is not freed under it.
    private let node = Locked<OpaquePointer?>(nil)

    /// The largest picture a stream carries.
    public static let largestPicture = 512 * 1024

    init() {}

    /// A whole JPEG, upright, of that instrument, taken `age` seconds ago. `false` when no stream
    /// wants it, or when it is larger than ``largestPicture``.
    @discardableResult
    public func give(picture: Data, of instrument: Int, age: Double = 0) -> Bool {
        let late = NodeFeed.microseconds(age)
        return picture.withUnsafeBytes { bytes in
            guard let start = bytes.bindMemory(to: UInt8.self).baseAddress, bytes.count <= NodeFeed.largestPicture else { return false }
            return node.withLock { node in
                node.map { fr_node_give_picture($0, instrument, start, bytes.count, late) } ?? false
            }
        }
    }

    /// Sound of that instrument at the rate it was asked for, in order and from one thread at a
    /// time. `false` when nothing listens. About half a second of it waits; more is lost.
    @discardableResult
    public func give(sound: UnsafeBufferPointer<Int16>, of instrument: Int) -> Bool {
        guard let start = sound.baseAddress else { return false }
        return node.withLock { node in
            node.map { fr_node_give_sound($0, instrument, start, sound.count) } ?? false
        }
    }

    /// A sensor's sample: a number for each of its channels, in their order and units
    /// (``NodeChannel``), taken `age` seconds ago; from one thread at a time. `false` when none is
    /// wanted now. The first ones after a stream was asked for may come before the hub listens:
    /// keep giving them at the rate asked for, also where nothing changes.
    @discardableResult
    public func give(sample: [Int32], of instrument: Int, age: Double = 0) -> Bool {
        let late = NodeFeed.microseconds(age)
        return node.withLock { node in
            node.map { fr_node_give_sample($0, instrument, sample, sample.count, late) } ?? false
        }
    }

    /// A button goes down, or up. The node makes clicks and long presses of it.
    public func press(_ isDown: Bool, of instrument: Int) {
        with { fr_node_set_pressed($0, instrument, isDown) }
    }

    /// An age in seconds as the node takes it: a minute at the most.
    private static func microseconds(_ age: Double) -> UInt32 { UInt32(min(max(age.isFinite ? age : 0, 0), 60) * 1_000_000) }

    // MARK: The node's side

    /// The node began, or (`nil`) is about to end: nothing reaches it once this returns.
    func turn(to node: sending OpaquePointer?) {
        self.node.withLock { $0 = node }
    }

    /// Calls the node if it runs. For its calls that return at once.
    func with(_ body: (OpaquePointer) -> Void) {
        node.withLock { if let node = $0 { body(node) } }
    }
}
