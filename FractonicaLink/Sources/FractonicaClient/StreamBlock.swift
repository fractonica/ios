import Foundation
import FractonicaRecords

/// The stream of a camera or a microphone, as the hub announces it (spec 08 §8.13).
public struct StreamInfo: Sendable, Hashable {
    public let id: Int64
    /// `jpeg` or `audio`.
    public let kind: String
    /// The least time between two pictures that was asked for, in milliseconds; 0 for as fast as it goes.
    public let interval: Int
    /// The size of the pictures by its name (`svga`); `nil` for sound.
    public let frameSize: String?
    /// The microphone's rate in Hz; `nil` for pictures.
    public let rate: Int?

    public init(id: Int64, kind: String, interval: Int = 0, frameSize: String? = nil, rate: Int? = nil) {
        self.id = id
        self.kind = kind
        self.interval = interval
        self.frameSize = frameSize
        self.rate = rate
    }

    init?(json: JSONValue?) {
        guard let json, let id = json["stream_id"]?.integer, let kind = json["kind"]?.string else { return nil }
        self.init(
            id: id, kind: kind, interval: Int(json["interval_ms"]?.integer ?? 0), frameSize: json["frame_size"]?.string,
            rate: json["sample_hz"]?.integer.map { Int($0) })
    }
}

/// One picture of a camera's stream: a block of `mjpg1` (spec 08 §8.12).
public struct PictureBlock: Sendable, Hashable {
    static let head = 24
    /// Counts the pictures of a stream, also those dropped on the way.
    public let index: UInt32
    public let width: Int
    public let height: Int
    /// The whole JPEG.
    public let jpeg: Data

    public init(index: UInt32, width: Int, height: Int, jpeg: Data) {
        self.index = index
        self.width = width
        self.height = height
        self.jpeg = jpeg
    }

    /// `nil` for bytes that are not a whole block, or hold no JPEG.
    public init?(_ block: Data) {
        guard block.count > PictureBlock.head else { return nil }
        let length = Int(block.little(20, as: UInt32.self))
        guard length > 2, block.count == PictureBlock.head + length else { return nil }
        let jpeg = block.suffix(length)
        guard jpeg.first == 0xFF, jpeg.dropFirst().first == 0xD8 else { return nil }
        self.init(
            index: block.little(4, as: UInt32.self), width: Int(block.little(12, as: UInt16.self)), height: Int(block.little(14, as: UInt16.self)),
            jpeg: Data(jpeg))
    }
}

/// About a tenth of a second of a microphone's stream: a block of `pcm1`, one channel of 16 bits.
public struct SoundBlock: Sendable, Hashable {
    static let head = 16
    /// The first sample's number since the stream began, dropped ones counted. It begins anew at 2³².
    public let first: UInt32
    public let rate: Int
    public let samples: [Int16]

    public init(first: UInt32, rate: Int, samples: [Int16]) {
        self.first = first
        self.rate = rate
        self.samples = samples
    }

    /// `nil` for bytes that are not a block, or name a rate no microphone has.
    public init?(_ block: Data) {
        guard block.count > SoundBlock.head, (block.count - SoundBlock.head).isMultiple(of: 2) else { return nil }
        let rate = Int(block.little(8, as: UInt32.self))
        guard (4_000...192_000).contains(rate) else { return nil }
        let samples = block.dropFirst(SoundBlock.head).withUnsafeBytes { raw in
            (0..<raw.count / 2).map { Int16(littleEndian: raw.loadUnaligned(fromByteOffset: $0 * 2, as: Int16.self)) }
        }
        self.init(first: block.little(4, as: UInt32.self), rate: rate, samples: samples)
    }
}

private extension Data {
    /// A little-endian number at `offset` from the beginning.
    func little<T: FixedWidthInteger>(_ offset: Int, as type: T.Type) -> T {
        withUnsafeBytes { T(littleEndian: $0.loadUnaligned(fromByteOffset: offset, as: T.self)) }
    }
}
