import CoreGraphics
import Foundation
import ImageIO
import os
import FractonicaClient

/// Reads a camera's pictures away from the main thread, one at a time. The
/// newest wins: a picture that comes while another is read takes the place of
/// the one that waits, so what is shown never falls behind.
final class PictureDecoder: Sendable {
    private struct State {
        var next: PictureBlock?
        var isBusy = false
    }

    private let state = OSAllocatedUnfairLock(initialState: State())
    private let queue = DispatchQueue(label: "org.fractonica.watch.pictures", qos: .userInitiated)
    private let show: @MainActor @Sendable (CGImage) -> Void

    init(show: @escaping @MainActor @Sendable (CGImage) -> Void) { self.show = show }

    func take(_ picture: PictureBlock) {
        let begins = state.withLock { state in
            state.next = picture
            defer { state.isBusy = true }
            return !state.isBusy
        }
        if begins { queue.async { self.read() } }
    }

    private func read() {
        let next = state.withLock { state -> PictureBlock? in
            defer { state.next = nil }
            if state.next == nil { state.isBusy = false }
            return state.next
        }
        guard let next else { return }
        let image = PictureDecoder.image(next.jpeg)
        // The one after it is read when this one is on screen, and not before.
        DispatchQueue.main.async {
            if let image { MainActor.assumeIsolated { self.show(image) } }
            self.queue.async { self.read() }
        }
    }

    static func image(_ jpeg: Data) -> CGImage? {
        let options: [CFString: Any] = [kCGImageSourceShouldCacheImmediately: true]
        return CGImageSourceCreateWithData(jpeg as CFData, nil).flatMap { CGImageSourceCreateImageAtIndex($0, 0, options as CFDictionary) }
    }
}
