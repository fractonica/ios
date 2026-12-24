import CoreGraphics
import Foundation
import Observation
import FractonicaClient
import FractonicaInstruments
import FractonicaKit
import FractonicaRecords

/// What comes of a stream, apart from everything else: only the picture and
/// the trace are drawn anew for every block.
@MainActor
@Observable
final class WatchFrame {
    /// The last picture. It stays when no other comes.
    fileprivate(set) var image: CGImage?
    /// Goes up with every block of sound: the trace has grown.
    fileprivate(set) var heard = 0
    /// How loud it was.
    @ObservationIgnored fileprivate(set) var trace = SoundTrace(seconds: 20)
}

/// A board's camera or microphone, live, and what is taken of it (WATCH-1,
/// docs/design/watch-w1.md).
///
/// It follows the instrument's page: a camera's picture begins when the page
/// opens, a microphone's sound when LISTEN is pressed, and both end when the
/// page or the app is left. What is taken is taken by the hub, so a film
/// goes on without the page, and is remembered here until it is over.
@MainActor
@Observable
final class WatchModel {
    /// The instrument whose page is shown; `nil` on every other page, and on this app's own.
    private(set) var target: WatchTarget?
    private(set) var state = WatchState()
    /// LISTEN was pressed.
    private(set) var isListening = false
    /// The picture fills the screen.
    var isFull = false
    let frame = WatchFrame()
    /// The named captures of the board shown.
    private(set) var captures: [NamedCapture] = []
    /// What the hub takes now, the last asked for at the end.
    private(set) var takings: [Taking] = []
    /// Those that wait for another to end.
    private(set) var queued: Set<String> = []
    /// Those that were told to end.
    private(set) var ending: Set<String> = []
    private(set) var outcomes: [WatchTarget: TakingOutcome] = [:]
    /// What was asked for and not answered yet.
    private var asked: Set<Asked> = []

    private struct Asked: Hashable {
        let target: WatchTarget
        /// `photo`, `video`, `audio`; or a capture's name behind a slash.
        let what: String
    }

    @ObservationIgnored private let hub: (any WatchHub)?
    @ObservationIgnored private let sound: any WatchedSound
    @ObservationIgnored private let file: URL?
    @ObservationIgnored private let clock: Catalogue
    /// The hub's id and this app's at it.
    @ObservationIgnored private let owner: @MainActor () -> (hub: String, client: String)?
    /// How it stands, told on only when that changes.
    @ObservationIgnored private var inner = WatchState()
    @ObservationIgnored private var line: (any WatchLine)?
    /// Its start. A stop waits for it: come first, it would stop nothing.
    @ObservationIgnored private var opening: Task<Void, Never>?
    @ObservationIgnored private var reserve = SoundReserve()
    @ObservationIgnored private var looking: Task<Void, Never>?
    @ObservationIgnored private var followers: [String: Task<Void, Never>] = [:]
    /// What a line of before still tells is not heard.
    @ObservationIgnored private var turn = 0
    @ObservationIgnored private var isFront = false

    /// - Parameters:
    ///   - hub: `nil` where there are no boards.
    ///   - folder: where what is being taken is remembered.
    init(
        hub: (any WatchHub)?, sound: any WatchedSound = NoSound(), folder: URL? = nil, clock: Catalogue,
        owner: @escaping @MainActor () -> (hub: String, client: String)?
    ) {
        self.hub = hub
        self.sound = sound
        self.clock = clock
        self.owner = owner
        file = folder?.appendingPathComponent("recordings.json")
        if let file, let data = try? Data(contentsOf: file) { takings = (try? JSONDecoder().decode([Taking].self, from: data)) ?? [] }
    }

    // MARK: What is shown

    /// Another page is shown, or none that has anything to watch.
    func show(_ target: WatchTarget?) {
        let target = hub == nil ? nil : target
        guard target != self.target else { return }
        close()
        // What came of something was read on its page.
        if let old = self.target { outcomes[old] = nil }
        isListening = false
        isFull = false
        frame.image = nil
        if target?.board != self.target?.board { captures = [] }
        self.target = target
        openIfWanted()
        askForCaptures()
    }

    /// The app is in front.
    func activate() {
        guard hub != nil, !isFront else { return }
        isFront = true
        belongs()
        openIfWanted()
        askForCaptures()
        for taking in takings { follow(taking) }
    }

    /// The app left the screen: nothing is watched, and the hub goes on with what it takes.
    func rest() {
        guard isFront else { return }
        isFront = false
        close()
        isListening = false
        followers.values.forEach { $0.cancel() }
        followers = [:]
    }

    /// LISTEN, and again to end it.
    func listen(_ on: Bool) {
        guard target?.medium == .sound, on != isListening else { return }
        isListening = on
        if on { openIfWanted() } else { close() }
    }

    /// START: somebody stopped it, or the hub said no.
    func startAgain() {
        close()
        openIfWanted()
    }

    /// Something else has the sound: a node's call. The sound goes on coming, unheard.
    var isHushed = false {
        didSet { if isHushed != oldValue { play() } }
    }

    // MARK: The stream

    private func openIfWanted() {
        guard let hub, let target, let medium = target.medium, isFront, line == nil, medium == .picture || isListening else { return }
        turn += 1
        let turn = turn, reserve = SoundReserve(), trace = SoundTrace(seconds: StoryFilming.flavon(clock, from: .now))
        self.reserve = reserve
        if medium == .sound { frame.trace = trace }
        let pictures = PictureDecoder { [weak self] image in
            if self?.turn == turn { self?.frame.image = image }
        }
        inner.open()
        tell()
        let line = hub.line(to: target) { [weak self] event in
            switch event {
            case .picture(let picture): pictures.take(picture)
            case .sound(let sound):
                reserve.put(sound)
                trace.put(sound)
            case .started, .welcome: trace.break()
            default: break
            }
            DispatchQueue.main.async { MainActor.assumeIsolated { self?.took(event, turn) } }
        }
        self.line = line
        opening = Task { await line.start() }
        looking = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(500))
                guard !Task.isCancelled, let self else { return }
                self.inner.look(at: .now)
                self.tell()
            }
        }
    }

    private func close() {
        turn += 1
        looking?.cancel()
        looking = nil
        if let line {
            let opening = opening
            Task {
                await opening?.value
                await line.stop()
            }
        }
        line = nil
        opening = nil
        inner.close()
        tell()
        play()
    }

    private func took(_ event: StreamEvent, _ turn: Int) {
        guard turn == self.turn else { return }
        inner.took(event, at: .now)
        if case .sound = event {
            frame.heard &+= 1
            play()
        }
        tell()
    }

    /// Tells how it stands when that is another than was told. The moment of
    /// the last block goes with it, and is read only when no more come.
    private func tell() {
        if inner.phase != state.phase || inner.message != state.message || inner.stream != state.stream { state = inner }
        Awake.shared.set(.watch, state.phase == .live)
    }

    private func play() {
        let plays = line != nil && isListening && !isHushed && reserve.rate > 0
        sound.play(plays ? reserve : nil, rate: plays ? reserve.rate : 0)
    }

    // MARK: Taking

    /// The named captures of an instrument, as its page's buttons.
    func captures(of target: WatchTarget) -> [NamedCapture] {
        guard target.board == self.target?.board else { return [] }
        return captures.filter { capture in
            // A reading is `instance.property`; the board's only camera or microphone goes without a name.
            if let from = capture.from { return from.split(separator: ".").first.map(String.init) == target.instrument }
            switch capture.take {
            case "photo", "timelapse", "video": return target.medium == .picture
            case "audio": return target.medium == .sound
            default: return false
            }
        }
    }

    /// What is taken from an instrument now.
    func takings(of target: WatchTarget) -> [Taking] { takings.filter { $0.target == target } }

    /// The film or the recording RECORD began there, or a capture that runs as one.
    func recording(of target: WatchTarget) -> Taking? { takings.first { $0.target == target && $0.runs } }

    /// PHOTO's picture was asked for and is not here yet.
    func isTaking(_ medium: String, of target: WatchTarget) -> Bool {
        asked.contains(Asked(target: target, what: medium)) || takings.contains { $0.target == target && $0.medium == medium && $0.capture == nil }
    }

    func isRunning(_ capture: NamedCapture, of target: WatchTarget) -> Bool {
        asked.contains(Asked(target: target, what: "/\(capture.name)")) || takings.contains { $0.target == target && $0.capture == capture.name }
    }

    /// PHOTO and RECORD: takes a photo, a film or a recording.
    func take(_ medium: String) {
        guard let hub, let target else { return }
        ask(target, medium, capture: nil) { try await hub.take(medium, of: target.board, from: target.instrument) }
    }

    /// Runs a named capture of the board.
    func run(_ capture: NamedCapture) {
        guard let hub, let target else { return }
        ask(target, capture.take, capture: capture.name) { try await hub.run(capture.name, of: target.board) }
    }

    private func ask(_ target: WatchTarget, _ medium: String, capture: String?, _ request: @escaping @Sendable () async throws -> HubJob) {
        let asked = Asked(target: target, what: capture.map { "/\($0)" } ?? medium)
        guard !self.asked.contains(asked), let owner = owner() else { return }
        self.asked.insert(asked)
        outcomes[target] = nil
        let began = RecordTime.seconds(.now)
        Task {
            do {
                let job = try await request()
                let taking = Taking(job: job.id, target: target, medium: medium, capture: capture, began: began, hub: owner.hub, client: owner.client)
                if job.state.isOver {
                    outcomes[target] = .read(job, of: medium)
                } else {
                    takings.append(taking)
                    if job.state == .queued { queued.insert(job.id) }
                    keep()
                    if isFront { follow(taking) }
                }
            } catch {
                outcomes[target] = TakingOutcome(word: Taking.word(medium), problem: WatchModel.words(error))
            }
            self.asked.remove(asked)
        }
    }

    /// STOP: the film or the recording ends now, and is kept.
    func finish(_ taking: Taking) {
        guard let hub, !ending.contains(taking.id) else { return }
        ending.insert(taking.id)
        outcomes[taking.target] = nil
        Task {
            do {
                _ = try await hub.finish(taking.job)
            } catch {
                guard takings.contains(taking) else { return }
                if WatchModel.isUnknown(error) { return over(taking, TakingOutcome(word: Taking.word(taking.medium), problem: TakingOutcome.lost)) }
                // Not heard: it goes on, and STOP is offered again.
                ending.remove(taking.id)
                outcomes[taking.target] = TakingOutcome(word: Taking.word(taking.medium), problem: "It goes on. \(WatchModel.words(error))")
            }
        }
    }

    /// Waits for the end of what is taken, while the app is in front.
    private func follow(_ taking: Taking) {
        guard let hub, followers[taking.id] == nil else { return }
        followers[taking.id] = Task { [weak self] in
            var wait = 1.0
            while !Task.isCancelled {
                do {
                    // What waits for another is asked again soon: its beginning is told by nobody.
                    let job = try await hub.wait(for: taking.job, seconds: self?.queued.contains(taking.id) == true ? 2 : 25)
                    guard !Task.isCancelled, let self else { return }
                    if job.state.isOver { return self.over(taking, .read(job, of: taking.medium)) }
                    if job.state == .queued { self.queued.insert(taking.id) } else { self.queued.remove(taking.id) }
                    wait = 1
                } catch {
                    guard !Task.isCancelled, let self else { return }
                    if WatchModel.isUnknown(error) {
                        return self.over(taking, TakingOutcome(word: Taking.word(taking.medium), problem: TakingOutcome.lost))
                    }
                    try? await Task.sleep(for: .seconds(wait))
                    wait = min(10, wait * 2)
                }
            }
        }
    }

    private func over(_ taking: Taking, _ outcome: TakingOutcome) {
        guard takings.contains(taking) else { return }
        forget(taking)
        keep()
        outcomes[taking.target] = outcome
    }

    private func forget(_ taking: Taking) {
        followers.removeValue(forKey: taking.id)?.cancel()
        takings.removeAll { $0.id == taking.id }
        queued.remove(taking.id)
        ending.remove(taking.id)
    }

    /// The hub does not know the job, or says it is none of this app's: it
    /// was restarted meanwhile, and what it took is gone.
    private static func isUnknown(_ error: any Error) -> Bool {
        guard let error = error as? HubError else { return false }
        return error.status == 403 || error.status == 404 || error.code.lowercased() == "not_found"
    }

    private static func words(_ error: any Error) -> String {
        guard let error = error as? HubError, !error.isUnreachable else { return "The hub does not answer." }
        return error.description
    }

    private func askForCaptures() {
        guard let hub, let board = target?.board, isFront else { return }
        Task {
            // A hub that does not let apps see them has none for this app.
            guard let found = try? await hub.captures(of: board), target?.board == board, found != captures else { return }
            captures = found
        }
    }

    // MARK: Kept between starts

    /// Another hub, or this one paired anew, knows nothing of what was taken before.
    func belongs() {
        let owner = owner()
        let foreign = takings.filter { $0.hub != owner?.hub || $0.client != owner?.client }
        guard !foreign.isEmpty else { return }
        foreign.forEach(forget)
        keep()
    }

    private func keep() {
        guard let file else { return }
        guard !takings.isEmpty, let data = try? JSONEncoder().encode(takings) else {
            try? FileManager.default.removeItem(at: file)
            return
        }
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
    }
}

extension WatchModel {
    /// The one of the app: it stands on the boards the app shows.
    convenience init(fleet: FleetModel, journal: JournalModel, clock: Catalogue) {
        let engine = journal.engine
        let owner: @MainActor () -> (hub: String, client: String)? = { [weak fleet] in fleet?.standing.map { ($0.hub, $0.client) } }
        switch fleet.source {
        case .live:
            self.init(
                hub: PairedWatchHub { await engine.api() }, sound: SoundOutput(), folder: FleetModel.folder(of: journal), clock: clock, owner: owner)
        case .demo: self.init(hub: WatchDemo(), clock: clock, owner: owner)
        case .off: self.init(hub: nil, clock: clock, owner: owner)
        }
    }
}
