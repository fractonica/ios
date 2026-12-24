import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers
import FractonicaClient
import FractonicaRecords

/// The hub of a launch with made-up boards: a drawn picture, a tone, and
/// jobs that end as a hub's do. Nothing is sent anywhere and nothing sounds.
final class WatchDemo: WatchHub {
    /// The entries of the made-up journal that stand for what was taken.
    static let entries = ["photo": "demo-photo", "video": "demo-film", "audio": "demo-recording"]

    private actor Jobs {
        private var all: [String: HubJob] = [:]

        func begin(_ medium: String) -> HubJob {
            let job = HubJob(id: "demo-job-\(all.count + 1)", state: .working, stage: medium)
            all[job.id] = job
            return job
        }

        func end(_ id: String, as medium: String) -> HubJob {
            let result: JSONValue = ["entry": .string(WatchDemo.entries[medium] ?? ""), "medium": .string(medium)]
            let job = HubJob(id: id, state: .completed, result: result)
            all[id] = job
            return job
        }

        func job(_ id: String) -> HubJob? { all[id] }
    }

    private let jobs = Jobs()

    func line(to target: WatchTarget, events: @escaping @Sendable (StreamEvent) -> Void) -> any WatchLine {
        Line(isSound: target.medium == .sound, events: events)
    }

    func captures(of board: String) async throws -> [NamedCapture] {
        guard board == FleetDemo.cameraBoardID else { return [] }
        return [NamedCapture(name: "sky", take: "photo", from: "cam"), NamedCapture(name: "charge", take: "value", from: "cell.percent")]
    }

    func take(_ medium: String, of board: String, from instrument: String) async throws -> HubJob {
        let job = await jobs.begin(medium)
        guard medium == "photo" else { return job }
        try await Task.sleep(for: .milliseconds(300))
        return await jobs.end(job.id, as: medium)
    }

    func run(_ capture: String, of board: String) async throws -> HubJob { try await take("photo", of: board, from: "cam") }

    func finish(_ job: String) async throws -> HubJob {
        guard let running = await jobs.job(job), let medium = running.stage else { throw HubError(status: 404, code: "not_found", message: "no job") }
        return await jobs.end(job, as: medium)
    }

    func wait(for job: String, seconds: Int) async throws -> HubJob {
        for _ in 0 ..< seconds * 10 {
            guard let now = await jobs.job(job) else { throw HubError(status: 404, code: "not_found", message: "no job") }
            if now.state.isOver { return now }
            try await Task.sleep(for: .milliseconds(100))
        }
        return await jobs.job(job) ?? HubJob(id: job, state: .failed)
    }

    /// A block every tenth of a second.
    private actor Line: WatchLine {
        private let isSound: Bool
        private let events: @Sendable (StreamEvent) -> Void
        private var runner: Task<Void, Never>?

        init(isSound: Bool, events: @escaping @Sendable (StreamEvent) -> Void) {
            self.isSound = isSound
            self.events = events
        }

        func start() {
            guard runner == nil else { return }
            let isSound = isSound, events = events
            events(.welcome(StreamInfo(id: 1, kind: isSound ? "audio" : "jpeg", rate: isSound ? 16_000 : nil)))
            runner = Task {
                var index: UInt32 = 0
                while !Task.isCancelled {
                    if isSound {
                        events(.sound(WatchDemo.tone(index)))
                    } else if let picture = WatchDemo.picture(index) {
                        events(.picture(picture))
                    }
                    index += 1
                    try? await Task.sleep(for: .milliseconds(100))
                }
            }
        }

        func stop() {
            runner?.cancel()
            runner = nil
        }
    }

    /// A tone that swells and dies away.
    static func tone(_ index: UInt32) -> SoundBlock {
        let count = 1600, first = index &* UInt32(count)
        let samples = (0 ..< count).map { step -> Int16 in
            let at = Double(first) + Double(step)
            let loudness = pow(max(0, sin(at / 16_000 * 1.3)), 2) * 9_000 + 60
            return Int16(loudness * sin(2 * .pi * 330 * at / 16_000))
        }
        return SoundBlock(first: first, rate: 16_000, samples: samples)
    }

    /// Hills, and a sun that crosses the sky in some ten seconds.
    static func picture(_ index: UInt32) -> PictureBlock? {
        let size = CGSize(width: 640, height: 480)
        guard let space = CGColorSpace(name: CGColorSpace.sRGB), let context = CGContext(
            data: nil, width: Int(size.width), height: Int(size.height), bitsPerComponent: 8, bytesPerRow: 0, space: space,
            bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        else { return nil }
        context.setFillColor(CGColor(srgbRed: 0.16, green: 0.2, blue: 0.28, alpha: 1))
        context.fill(CGRect(origin: .zero, size: size))
        let part = Double(index % 100) / 100
        context.setFillColor(CGColor(srgbRed: 0.93, green: 0.78, blue: 0.5, alpha: 1))
        context.fillEllipse(in: CGRect(x: part * 720 - 80, y: 250 + 130 * sin(part * .pi) - 40, width: 80, height: 80))
        for (height, shade) in [(230.0, 0.13), (150.0, 0.08)] {
            context.setFillColor(CGColor(srgbRed: shade, green: shade * 1.35, blue: shade * 1.2, alpha: 1))
            context.move(to: .zero)
            for x in stride(from: 0.0, through: 640, by: 20) { context.addLine(to: CGPoint(x: x, y: height + 34 * sin(x / 90 + height))) }
            context.addLine(to: CGPoint(x: 640, y: 0))
            context.fillPath()
        }
        let data = NSMutableData()
        guard let image = context.makeImage(),
              let file = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil) else { return nil }
        CGImageDestinationAddImage(file, image, [kCGImageDestinationLossyCompressionQuality: 0.7] as CFDictionary)
        guard CGImageDestinationFinalize(file) else { return nil }
        return PictureBlock(index: index, width: Int(size.width), height: Int(size.height), jpeg: data as Data)
    }
}
