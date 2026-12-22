import CoreGraphics
import Foundation
import Observation
import FractonicaKit
import FractonicaRecords

/// What a call films with. The phone's is `PhoneCallCameras`; a test has its own.
@MainActor
protocol CallCameras: AnyObject {
    /// Where the pictures come together, for the live picture.
    var stage: StoryStage { get }
    /// Starts the cameras and the microphone, or answers that they run.
    /// - Parameter asks: whether the person may be asked for them now.
    func start(asks: Bool) async -> CallPicture
    /// What this device can show, once it runs.
    var offers: [StoryCameras] { get }
    func turn(to cameras: StoryCameras)
    /// Films until ``stopFilming()``, `seconds` at the longest; `lasts` says
    /// how long, told the moment of the first frame.
    func film(
        longest seconds: Double, lasts: @escaping @Sendable (Instant) -> Double, began: @escaping @Sendable (Instant) -> Void
    ) async -> StoryStage.Film?
    func stopFilming()
    /// What a camera sees now.
    func still(_ side: StorySide) async -> CGImage?
    /// The cameras rest, and are free for others when this returns.
    func stop() async
}

/// How the cameras stand for a call.
enum CallPicture: Equatable, Sendable {
    case none, ready
    /// The system does not let the app use them.
    case refused
    /// The person was not asked for them yet.
    case notAsked
}

/// A photo of a call, before it is kept: `front` or `back`.
struct CallPhoto: Sendable {
    let side: StorySide
    let photo: PhotoEncoder.Photo
}

/// What a call leaves behind: the entry to be.
struct CallEntry: Sendable {
    let node: HelionNode
    let outcome: CallOutcome
    let emoji: String
    var blobs: [BlobRef] = []
}

/// What a call asks of the app round it.
struct CallHands {
    /// The moment it is, on the app's clock.
    var now: @MainActor () -> Instant
    /// Rings with a sound; `nil` ends the ringing.
    var ring: @MainActor (RingTone?) -> Void = { _ in }
    /// Makes a story of what was filmed: the video and its still, as an
    /// entry lists them, with a sound at the node; `nil` when it could not
    /// be written.
    var write: @MainActor (StoryStage.Film, HelionNode, @escaping @Sendable (Double) -> Void) async -> [BlobRef]?
    /// The same film kept as it is, when no story could be made of it.
    var keepFilm: @MainActor (StoryStage.Film) async -> [BlobRef]?
    var keepPhotos: @MainActor ([CallPhoto]) async -> [BlobRef]
    /// Writes the entry; whether it was kept.
    var keep: @MainActor (CallEntry) async -> Bool
    /// Keeps the call on disk until its entry is written; answers where its film is then.
    var shelve: @MainActor (UnwrittenCall) -> StoryStage.Film? = { $0.film }
    var unshelve: @MainActor (HelionNode) -> Void = { _ in }
    /// Returns when the app is in front: the system writes no picture for another.
    var untilActive: @MainActor () async -> Void = {}
}

/// One call: a node that rings, and what comes of it, as the first
/// Fractonica app did it (docs/design/calls.md).
///
/// - **Answered**: nothing more is asked. The cameras run from the first
///   ring. The filming begins half a story before the node (at once, when
///   picked up later than that, or when the person begins it) and ends by
///   itself as long after the node as it began before it: the node is in
///   the story's very middle (the owner, 2026-12-22). It may be hung up
///   before. Then the story is made and the entry written.
/// - **Muted**: the same with the screen dark.
/// - **Declined**: a photo from each camera.
/// - **Rung out**: an entry that says it was missed.
@MainActor
@Observable
final class CallSession: Identifiable {
    /// How the call comes to the app: still ringing, or taken on the alarm.
    enum Start: Equatable {
        case ringing, answered, declined
    }

    enum Phase: Equatable {
        case ringing, filming, writing
        /// The entry is being kept, or is.
        case ended(CallOutcome)
        /// It could not be kept: said on the screen, and tried again there.
        case failed
    }

    let id = UUID()
    let node: HelionNode
    /// The caller's picture, and then the entry's.
    let emoji: String
    let cameras: any CallCameras
    private(set) var phase = Phase.ringing
    /// Picked up by Mute: the screen stays dark.
    private(set) var isMuted = false
    private(set) var picture = CallPicture.none
    /// Whether the cameras were asked for and have answered.
    private(set) var isPictureKnown = false
    /// The cameras run, and the filming waits for its time.
    private(set) var isWaiting = false
    /// The filming runs.
    private(set) var isFilming = false
    /// How far the story's writing is, 0 ... 1.
    private(set) var written = 0.0
    /// Photos taken while it films.
    private(set) var photos: [CallPhoto] = []

    @ObservationIgnored private let clock: Catalogue
    @ObservationIgnored private let hands: CallHands
    /// Seconds from the pick-up to the filming.
    @ObservationIgnored private let settle: Double
    /// Told how it went as soon as it was taken, and when it is over (`nil`:
    /// it could not be kept, and was let go).
    @ObservationIgnored var onTaken: (@MainActor (CallOutcome) -> Void)?
    @ObservationIgnored var onOver: (@MainActor (CallOutcome?) -> Void)?
    @ObservationIgnored private var ringsOut: Task<Void, Never>?
    @ObservationIgnored private var pause: Task<Void, Never>?
    @ObservationIgnored private var work: Task<Void, Never>?
    @ObservationIgnored private var isHungUp = false
    @ObservationIgnored private var beginsNow = false
    /// What waits to be kept, for another try.
    @ObservationIgnored private var film: StoryStage.Film?
    /// The film a story was made of, until the entry is kept.
    @ObservationIgnored private var footage: URL?
    @ObservationIgnored private var entry: CallEntry?

    init(node: HelionNode, emoji: String, cameras: any CallCameras, clock: Catalogue, hands: CallHands, settle: Double = 1) {
        (self.node, self.emoji, self.cameras, self.clock, self.hands, self.settle) = (node, emoji, cameras, clock, hands, settle)
    }

    // MARK: Ringing

    func open(_ start: Start) {
        // An alarm the system rang late is still answered.
        guard hands.now() < node.ends || (start == .answered && hands.now() < node.closes) else { return ringOut() }
        switch start {
        case .ringing:
            hands.ring(node.tone)
            ringsOut = Task { [weak self] in
                while let self, !Task.isCancelled {
                    let left = Double(node.ends.microseconds - hands.now().microseconds) / 1_000_000
                    guard left > 0 else { return ringOut() }
                    try? await Task.sleep(for: .seconds(left), tolerance: .milliseconds(100))
                }
            }
            work = Task {
                // The person is asked for the cameras when they pick up, not while it rings.
                let picture = await cameras.start(asks: false)
                if picture != .notAsked { (self.picture, isPictureKnown) = (picture, true) }
                // The cameras changed the app's sound: it rings on in the new one.
                if phase == .ringing { hands.ring(node.tone) }
            }
        case .answered: answer()
        case .declined: decline()
        }
    }

    func answer() { pickUp(muted: false) }

    /// Films as an answered call does, with the screen dark.
    func mute() { pickUp(muted: true) }

    private func endRinging() {
        ringsOut?.cancel()
        hands.ring(nil)
    }

    private func pickUp(muted: Bool) {
        guard phase == .ringing else { return }
        endRinging()
        isMuted = muted
        phase = .filming
        onTaken?(muted ? .muted : .answered)
        let started = work
        work = Task {
            await started?.value
            await run(muted: muted)
        }
    }

    /// Begins the filming now, before its time.
    func filmNow() {
        guard isWaiting else { return }
        beginsNow = true
        pause?.cancel()
    }

    /// Returns when the filming is to begin.
    private func untilItsTime() async {
        while !isHungUp, !beginsNow {
            let left = Double(node.films.microseconds - hands.now().microseconds) / 1_000_000
            guard left > 0 else { break }
            isWaiting = true
            let pause = Task { _ = try? await Task.sleep(for: .seconds(left), tolerance: .milliseconds(5)) }
            self.pause = pause
            await pause.value
        }
        isWaiting = false
    }

    private func run(muted: Bool) async {
        // The second after the pick-up passes while the cameras are asked for.
        let pause = Task { [settle] in _ = try? await Task.sleep(for: .seconds(settle)) }
        self.pause = pause
        picture = await cameras.start(asks: true)
        isPictureKnown = true
        if picture == .ready {
            if isHungUp { pause.cancel() }
            await pause.value
            await untilItsTime()
            if !isHungUp {
                // The first frame's moment is the device's; the call's own clock may be pinned.
                let shift = hands.now().microseconds - Instant.now.microseconds, length = length
                film = await cameras.film(
                    longest: length(hands.now()), lasts: { length(Instant(microseconds: $0.microseconds + shift)) },
                    began: { [weak self] _ in Task { @MainActor in self?.filmingBegan() } })
            }
        } else {
            // Nothing to film with: the call goes on until it is hung up.
            await untilHungUp()
        }
        isFilming = false
        entry = CallEntry(node: node, outcome: muted ? .muted : .answered, emoji: emoji)
        await cameras.stop()
        await finish()
    }

    private func filmingBegan() {
        guard phase == .filming else { return }
        isFilming = true
        // Hung up before the first frame came.
        if isHungUp { cameras.stopFilming() }
    }

    /// How many seconds a film lasts that begins at a moment: as long after
    /// the node as before it, a Flavon at the least. One that begins after
    /// the node has none in it: it runs until it is hung up, a story's
    /// length at the most.
    var length: @Sendable (Instant) -> Double {
        { [clock, node] start in
            guard start < node.instant else { return StoryFilming.longest(clock, from: start) }
            let both = Double(node.instant.microseconds - start.microseconds) * 2 / 1_000_000
            return max(both, StoryFilming.longest(clock, from: start, flavons: 1))
        }
    }

    @ObservationIgnored private var hangsUp: CheckedContinuation<Void, Never>?

    private func untilHungUp() async {
        guard !isHungUp else { return }
        await withCheckedContinuation { hangsUp = $0 }
    }

    /// The button that ends the call; leaving the screen is the same.
    func hangUp() {
        guard phase == .filming, !isHungUp else { return }
        (isHungUp, isWaiting) = (true, false)
        pause?.cancel()
        hangsUp?.resume()
        hangsUp = nil
        cameras.stopFilming()
    }

    // MARK: While it films

    func turn(to choice: StoryCameras) { cameras.turn(to: choice) }

    /// A photo of what one camera sees, kept beside the story.
    func takePhoto(_ side: StorySide) async {
        guard phase == .filming, isFilming, let photo = await photo(side) else { return }
        photos.append(photo)
    }

    private func photo(_ side: StorySide) async -> CallPhoto? {
        guard let image = await cameras.still(side) else { return nil }
        return await Task.detached(priority: .userInitiated) { PhotoEncoder.encode(image).map { CallPhoto(side: side, photo: $0) } }.value
    }

    // MARK: Declined, missed

    func decline() {
        guard phase == .ringing else { return }
        endRinging()
        phase = .ended(.declined)
        onTaken?(.declined)
        let started = work
        work = Task {
            await started?.value
            if await cameras.start(asks: false) == .ready {
                for side in [StorySide.front, .back] {
                    if let photo = await photo(side) { photos.append(photo) }
                }
            }
            await cameras.stop()
            entry = CallEntry(node: node, outcome: .declined, emoji: emoji)
            await finish()
        }
    }

    private func ringOut() {
        guard phase == .ringing else { return }
        endRinging()
        phase = .ended(.missed)
        let started = work
        work = Task {
            await started?.value
            await cameras.stop()
            onOver?(.missed)
        }
    }

    // MARK: Keeping it

    /// Writes a call an earlier launch did not come to write.
    func write(_ call: UnwrittenCall) {
        guard phase == .ringing else { return }
        phase = .writing
        (entry, film, photos, isMuted) = (call.entry, call.film, call.photos, false)
        work = Task { await finish() }
    }

    private func finish() async {
        guard var entry else { return }
        // On another try the story may be made already: what lies there then still tells the whole call.
        if entry.blobs.isEmpty { film = hands.shelve(UnwrittenCall(entry: entry, film: film, photos: photos)) }
        if let film {
            phase = .writing
            await hands.untilActive()
            let tell: @Sendable (Double) -> Void = { [weak self] part in Task { @MainActor in self?.written = part } }
            var made = await hands.write(film, entry.node, tell)
            if made == nil {
                // The app may have left the front in the middle of it: once more, whole.
                await hands.untilActive()
                written = 0
                made = await hands.write(film, entry.node, tell)
            }
            if made == nil { made = await hands.keepFilm(film) }
            guard let made else { return phase = .failed }
            entry.blobs = made
            (self.film, footage) = (nil, film.url)
        }
        if !photos.isEmpty {
            entry.blobs += await hands.keepPhotos(photos)
            photos = []
        }
        self.entry = entry
        guard await hands.keep(entry) else { return phase = .failed }
        self.entry = nil
        forget()
        phase = .ended(entry.outcome)
        onOver?(entry.outcome)
    }

    /// Keeps it after all, from its failed page.
    func again() {
        guard phase == .failed else { return }
        phase = .writing
        work = Task { await finish() }
    }

    /// Leaves its failed page without an entry.
    func giveUp() {
        guard phase == .failed else { return }
        forget()
        (film, entry) = (nil, nil)
        onOver?(nil)
    }

    /// The clean footage is not kept, nor what lay on disk of the call.
    private func forget() {
        for url in [film?.url, footage].compactMap({ $0 }) { try? FileManager.default.removeItem(at: url) }
        footage = nil
        hands.unshelve(node)
    }
}
