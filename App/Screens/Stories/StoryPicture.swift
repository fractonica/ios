import AVFoundation
import SwiftUI

/// The picture as it is filmed: what the stage puts together, shown as it
/// comes. The story camera and a node's call show it.
struct StoryPicture {
    let stage: StoryStage

    @MainActor
    private func make() -> StoryPictureView {
        let view = StoryPictureView()
        view.pictures.videoGravity = .resizeAspectFill
        let screen = Screen(renderer: view.pictures.sampleBufferRenderer)
        stage.onPicture { screen.show($0) }
        return view
    }

    /// Hands the pictures to the layer, on the stage's queue.
    private final class Screen: @unchecked Sendable {
        private let renderer: AVSampleBufferVideoRenderer

        init(renderer: AVSampleBufferVideoRenderer) { self.renderer = renderer }

        func show(_ picture: CVPixelBuffer) {
            // After the app was away the layer takes nothing until it is emptied.
            if renderer.status == .failed || renderer.requiresFlushToResumeDecoding { renderer.flush() }
            guard renderer.isReadyForMoreMediaData, let format = try? CMVideoFormatDescription(imageBuffer: picture),
                  let sample = try? CMSampleBuffer(
                      imageBuffer: picture, formatDescription: format,
                      sampleTiming: CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: .zero, decodeTimeStamp: .invalid))
            else { return }
            // Shown as it comes, by no timeline.
            if let all = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true), CFArrayGetCount(all) > 0 {
                let first = unsafeBitCast(CFArrayGetValueAtIndex(all, 0), to: CFMutableDictionary.self)
                CFDictionarySetValue(
                    first, Unmanaged.passUnretained(kCMSampleAttachmentKey_DisplayImmediately).toOpaque(),
                    Unmanaged.passUnretained(kCFBooleanTrue).toOpaque())
            }
            renderer.enqueue(sample)
        }
    }
}

#if os(iOS)
extension StoryPicture: UIViewRepresentable {
    func makeUIView(context: Context) -> StoryPictureView { make() }
    func updateUIView(_ view: StoryPictureView, context: Context) {}
}

final class StoryPictureView: UIView {
    override class var layerClass: AnyClass { AVSampleBufferDisplayLayer.self }

    var pictures: AVSampleBufferDisplayLayer {
        // The layer is of `layerClass`, so the cast holds.
        layer as? AVSampleBufferDisplayLayer ?? AVSampleBufferDisplayLayer()
    }
}
#else
extension StoryPicture: NSViewRepresentable {
    func makeNSView(context: Context) -> StoryPictureView { make() }
    func updateNSView(_ view: StoryPictureView, context: Context) {}
}

final class StoryPictureView: NSView {
    let pictures = AVSampleBufferDisplayLayer()

    init() {
        super.init(frame: .zero)
        layer = pictures
        wantsLayer = true
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("not from a nib") }
}
#endif
