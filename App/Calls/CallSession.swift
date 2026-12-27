import CoreGraphics
import Foundation
import Observation
import FractonicaKit
import FractonicaRecords

/// What a call films with. The device's are `DeviceCallCameras`; a test has its own.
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
    /// Films until ``stopFilming()``, for as many seconds as `lasts` says at
    /// the longest, told the moment of the first frame.
    func film(lasts: (@Sendable (Instant) -> Double)?, began: @escaping @Sendable (Instant) -> Void) async -> StoryStage.Film?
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
    /// Clicks softly at each Blink of a countdown from now on; `nil` ends it.
    var count: @MainActor (StandbyShot?) -> Void = { _ in }
    /// Makes a story of what was filmed: the video and its still, as an
    /// entry lists them, with a sound at the node; `nil` when it could not
    /// be written.
    var write: @MainActor (StoryStage.Film, HelionNode, @escaping @Sendable (Double) -> Void) async -> [BlobRef]?
    /// The same film kept as it is, when no story could be made of it.
    var keepFilm: @MainActor (StoryStage.Film) async -> [BlobRef]?
    var keepPhotos: @MainActor ([CallPhoto]) async -> [BlobRef]
    /// Drops the files of a story whose call was let go.
    var drop: @MainActor ([BlobRef]) -> Void = { _ in }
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
///   ring, and film from the pick-up until it is hung up, for a Preon at the
///   longest (the owner, 2026-12-26). Then the story is made and the entry
///   written; until it is, the call can be let go (``discard()``).
/// - **Muted**: the same with the screen dark; nobody looks at it, so its
///   film ends by itself a Flavon after the node, as the first app's did.
/// - **Declined**: a photo from each camera.
/// - **Rung out**: an entry that says it was missed.
///
/// In standby (docs/design/standby.md) nothing rings and nobody answers: the
/// Blinks to the film are counted, the front camera films from a Flavon
/// before the event to a Flavon after it, and the entry is written.
@MainActor
@Observable
final class CallSession: Identifiable {
    /// How the call comes to the app: still ringing, or taken on the alarm.
    enum Start: Equatable {
        case ringing, answered, declined
        /// Nobody is asked: it counts down and films by itself.
        case standby(StandbyShot)
    }

    enum Phase: Equatable {
        case ringing
        /// Standby: the Blinks to the film are counted.
        case counting
        case filming, writing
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
    /// The capture this is, in standby.
    private(set) var shot: StandbyShot?
    var isStandby: Bool { shot != nil }
    /// Why nothing came of it, in standby.
    private(set) var trouble: StandbyTrouble?
    private(set) var picture = CallPicture.none
    /// Whether the cameras were asked for and have answered.
    private(set) var isPictureKnown = false
    /// The filming runs.
    private(set) var isFilming = false
    /// When it began, on the app's clock.
    private(set) var began: Instant?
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
    /// What waits to be kept, for another try.
    @ObservationIgnored private var film: StoryStage.Film?
    /// The film a story was made of, until the entry is kept.
    @ObservationIgnored private var footage: URL?
    @ObservationIgnored private var entry: CallEntry?
    /// The entry is being written: it is too late to let the call go.
    @ObservationIgnored private var isKeeping = false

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
        case .standby(let shot): count(down: shot)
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

    private func run(muted: Bool) async {
        // The second after the pick-up passes while the cameras are asked for.
        let pause = Task { [settle] in _ = try? await Task.sleep(for: .seconds(settle)) }
        self.pause = pause
        picture = await cameras.start(asks: true)
        isPictureKnown = true
        if picture == .ready {
            if isHungUp { pause.cancel() }
            await pause.value
            if !isHungUp {
                // The first frame's moment is the device's; the call's own clock may be pinned.
                let shift = hands.now().microseconds - Instant.now.microseconds, length = muted ? mutedLength : longestLength
                let onClock: @Sendable (Instant) -> Instant = { Instant(microseconds: $0.microseconds + shift) }
                let ends: @Sendable (Instant) -> Double = { length(onClock($0)) }
                film = await cameras.film(
                    lasts: ends,
                    began: { [weak self] start in Task { @MainActor in self?.filmingBegan(at: onClock(start)) } })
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

    private func filmingBegan(at start: Instant) {
        guard phase == .filming else { return }
        (isFilming, began) = (true, start)
        // Hung up before the first frame came.
        if isHungUp { cameras.stopFilming() }
    }

    /// How many seconds a muted call's film lasts that begins at a moment:
    /// until a Flavon after the node, or after its own beginning.
    var mutedLength: @Sendable (Instant) -> Double {
        { [clock, node] start in
            let from = max(start, node.instant)
            return Double(from.microseconds - start.microseconds) / 1_000_000 + StoryFilming.flavon(clock, from: from)
        }
    }

    /// How many seconds any other call's film may last that begins at a moment.
    private var longestLength: @Sendable (Instant) -> Double {
        { [clock] start in StoryFilming.longest(clock, from: start) }
    }

    /// How far the film is towards having its node in the very middle: 1
    /// once as much is filmed after the node as before it. The film runs on
    /// until it is hung up. `nil` where no node is in it.
    func balance(at now: Instant) -> Double? {
        guard let began, began < node.instant else { return nil }
        let half = Double(node.instant.microseconds - began.microseconds)
        return min(max(Double(now.microseconds - began.microseconds) / (2 * half), 0), 1)
    }

    @ObservationIgnored private var hangsUp: CheckedContinuation<Void, Never>?

    private func untilHungUp() async {
        guard !isHungUp else { return }
        await withCheckedContinuation { hangsUp = $0 }
    }

    /// The button that ends the call; leaving the screen is the same.
    func hangUp() {
        guard phase == .filming, !isHungUp else { return }
        isHungUp = true
        pause?.cancel()
        hangsUp?.resume()
        hangsUp = nil
        cameras.stopFilming()
    }

    // MARK: Standby

    /// Counts the Blinks to the film and films by itself (D3 to D5). Come too
    /// late for the whole of it, it begins where it stands (D13).
    private func count(down shot: StandbyShot) {
        self.shot = shot
        phase = .counting
        hands.count(shot)
        work = Task { await stand(shot) }
    }

    private func stand(_ shot: StandbyShot) async {
        // Nobody is there to be asked: that was done when it was switched on.
        let picture = await cameras.start(asks: false)
        (self.picture, isPictureKnown) = (picture, true)
        guard picture == .ready else {
            trouble = picture == .none ? .noCamera : .refused
            return await pass()
        }
        // The cameras changed the app's sound: it clicks on in the new one.
        if !isHungUp { hands.count(shot) }
        while !isHungUp {
            let left = seconds(to: shot.films)
            guard left > 0 else { break }
            try? await Task.sleep(for: .seconds(left), tolerance: .milliseconds(5))
        }
        guard !isHungUp, seconds(to: shot.ends) > 1 else { return await pass() }
        hands.count(nil)
        phase = .filming
        onTaken?(.standby)
        let shift = hands.now().microseconds - Instant.now.microseconds
        let onClock: @Sendable (Instant) -> Instant = { Instant(microseconds: $0.microseconds + shift) }
        film = await cameras.film(
            lasts: { max(Double(shot.ends.microseconds - onClock($0).microseconds) / 1_000_000, 1) },
            began: { [weak self] start in Task { @MainActor in self?.filmingBegan(at: onClock(start)) } })
        isFilming = false
        await cameras.stop()
        guard film != nil else {
            trouble = .noCamera
            onOver?(nil)
            return
        }
        entry = CallEntry(node: node, outcome: .standby, emoji: emoji)
        await finish()
    }

    private func seconds(to instant: Instant) -> Double { Double(instant.microseconds - hands.now().microseconds) / 1_000_000 }

    /// This one is not filmed: pressed in the countdown, or the app was left in it.
    func letPass() {
        guard phase == .counting, !isHungUp else { return }
        isHungUp = true
        hands.count(nil)
        // What waits for the film's time wakes, and passes.
        work?.cancel()
    }

    private func pass() async {
        hands.count(nil)
        await cameras.stop()
        onOver?(nil)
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
            if made == nil, !Task.isCancelled {
                // The app may have left the front in the middle of it: once more, whole.
                await hands.untilActive()
                written = 0
                made = await hands.write(film, entry.node, tell)
            }
            if made == nil, !Task.isCancelled { made = await hands.keepFilm(film) }
            guard !Task.isCancelled else { return hands.drop(made ?? []) }
            guard let made else { return fail() }
            entry.blobs = made
            (self.film, footage) = (nil, film.url)
        }
        if !photos.isEmpty {
            entry.blobs += await hands.keepPhotos(photos)
            guard !Task.isCancelled else { return hands.drop(entry.blobs) }
            photos = []
        }
        self.entry = entry
        isKeeping = true
        defer { isKeeping = false }
        guard await hands.keep(entry) else { return fail() }
        self.entry = nil
        forget()
        phase = .ended(entry.outcome)
        onOver?(entry.outcome)
    }

    /// It could not be kept. The page says so and waits for the person; in
    /// standby nobody is there: it stays on the shelf, and is written at the
    /// next launch.
    private func fail() {
        phase = .failed
        guard isStandby else { return }
        trouble = .notKept
        onOver?(nil)
    }

    /// Lets go of the call while its story is written: the film, the photos
    /// and the entry to be. It does not wait for the writing to end.
    func discard() {
        guard phase == .writing, !isKeeping, let outcome = entry?.outcome else { return }
        work?.cancel()
        forget()
        (film, entry, photos) = (nil, nil, [])
        phase = .ended(outcome)
        onOver?(nil)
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
