import AVFoundation
import CoreImage

/// A movie in the cameras' place, for a simulator, which has none, and for
/// a Mac's pinned launch (`--story-film`): it runs round and round as the
/// back camera, and its negative, mirrored, as the front one. The rest of the
/// way is the device's: the same stage, the same film. It has no sound.
final class StoryStandIn: @unchecked Sendable {
    private let stage: StoryStage
    private let movie: URL
    private let queue = DispatchQueue(label: "org.fractonica.story.standin", qos: .userInitiated)
    private let clock = CMClockGetHostTimeClock()
    // The rest is touched on `queue` only.
    private var timer: (any DispatchSourceTimer)?
    private var playing: Playing?
    private var reader: AVAssetReader?
    private var frames: AVAssetReaderTrackOutput?
    private var mixer: StoryMixer?

    init(stage: StoryStage, movie: URL) {
        (self.stage, self.movie) = (stage, movie)
    }

    /// Runs the movie. `false` when it has no picture.
    func start() async -> Bool {
        let asset = AVURLAsset(url: movie)
        guard let track = try? await asset.loadTracks(withMediaType: .video).first else { return false }
        let playing = Playing(asset: asset, track: track)
        return await withCheckedContinuation { continuation in
            queue.async {
                self.playing = playing
                self.stage.queue.async { self.stage.set(hears: false, clock: self.clock) }
                self.run()
                continuation.resume(returning: true)
            }
        }
    }

    private func run() {
        timer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: 1.0 / 30, leeway: .milliseconds(2))
        timer.setEventHandler { [weak self] in self?.next() }
        timer.resume()
        self.timer = timer
    }

    func stop() async {
        stage.stop()
        await withCheckedContinuation { done in
            queue.async {
                self.timer?.cancel()
                self.timer = nil
                self.reader?.cancelReading()
                (self.reader, self.frames) = (nil, nil)
                self.stage.forget()
                done.resume()
            }
        }
    }

    private func next() {
        guard let playing else { return }
        autoreleasepool {
            var sample = frames?.copyNextSampleBuffer()
            if sample == nil {
                // The movie's beginning, again.
                guard let again = try? AVAssetReader(asset: playing.asset) else { return }
                let output = AVAssetReaderTrackOutput(track: playing.track, outputSettings: [
                    kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                ])
                again.add(output)
                guard again.startReading() else { return }
                (reader, frames) = (again, output)
                sample = output.copyNextSampleBuffer()
            }
            guard let sample, let back = CMSampleBufferGetImageBuffer(sample) else { return }
            let width = CVPixelBufferGetWidth(back), height = CVPixelBufferGetHeight(back)
            let mixer = mixer ?? StoryMixer(width: width, height: height)
            self.mixer = mixer
            let negative = CIImage(cvPixelBuffer: back)
                .applyingFilter("CIColorInvert")
                .transformed(by: CGAffineTransform(translationX: CGFloat(width), y: 0).scaledBy(x: -1, y: 1))
            guard let front = mixer.draw(negative) else { return }
            let time = clock.time
            let pair = Pair(back: back, front: front)
            // Handed over whole, and waited for: a simulator behind its time drops frames here.
            stage.queue.sync {
                stage.frame(pair.front, from: .front, at: time)
                stage.frame(pair.back, from: .back, at: time)
            }
        }
    }

    /// The movie and its picture: a track does not keep its movie alive.
    private struct Playing: @unchecked Sendable {
        let asset: AVAsset
        let track: AVAssetTrack
    }

    private struct Pair: @unchecked Sendable {
        let back: CVPixelBuffer
        let front: CVPixelBuffer
    }
}
