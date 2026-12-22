import SwiftUI
import FractonicaClient
import FractonicaNode

/// MiniBoards: the smallest app that shows a hub's boards and is itself one
/// of the hub's devices.
///
/// It pairs by an address and a code from `fr records pair`. Then the hub
/// lists it with its battery, "identify" turns its title over for a while,
/// and every board is here with a switch for each light it has.
///
///     let api = HubAPI(address: address, token: token)
///     await node.start(with: try await api.enrol(block), battery: SystemBattery.now)   // a device
///     let link = FleetLink { api }                                                     // the boards
///     await link.send("set", to: "status", of: board.id, arguments: ["on": true])
@main
struct MiniBoardsApp: App {
    @State private var boards = MiniBoards()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            MiniBoardsView(boards: boards)
                .task { await boards.run() }
                .onChange(of: phase) { _, phase in
                    if phase == .active { boards.comeBack() } else if phase == .background { boards.leave() }
                }
        }
    }
}

@MainActor
@Observable
final class MiniBoards {
    private(set) var status = FleetLink.Status()
    private(set) var isPaired: Bool
    private(set) var alias = "MiniBoards"
    private(set) var isLookedFor = false
    private(set) var problem: String?

    private let vault: any TokenVault
    private let link: FleetLink
    private let node: FleetNode
    private let block: NodeBlock

    init() {
        let files = FileManager.default
        let home = (files.urls(for: .applicationSupportDirectory, in: .userDomainMask).first ?? files.temporaryDirectory)
            .appendingPathComponent("org.fractonica.example.miniboards", isDirectory: true)
        // The token goes to the Keychain, or to a file only the app reads where a build may not use it.
        let vault = Vaults.standard(service: "org.fractonica.example.miniboards", fallback: home.appendingPathComponent("link.json"))
        self.vault = vault
        isPaired = MiniBoards.api(vault) != nil
        link = FleetLink(catalogFile: home.appendingPathComponent("catalog.json")) { MiniBoards.api(vault) }
        // What the hub lists: an id made once, what it runs on, and which program it is.
        block = NodeBlock(deviceID: vault.nodeID(), board: "apple-example", profile: "miniboards")
        node = FleetNode(folder: home.appendingPathComponent("node", isDirectory: true), board: block.board, profile: block.profile, version: "0.1.0")
        node.onIdentify = { [weak self] in self?.lookedFor() }
    }

    nonisolated private static func api(_ vault: any TokenVault) -> HubAPI? {
        guard let address = vault.read("address").flatMap({ HubAddress($0) }), let token = vault.read("token") else { return nil }
        return HubAPI(address: address, token: token)
    }

    func run() async {
        for await status in await link.updates() { self.status = status }
    }

    func pair(address: String, code: String) async {
        guard let address = HubAddress(address), let code = PairingCode.normalized(code) else {
            problem = "An address and a code of 8 letters and digits are needed"
            return
        }
        do {
            let pairing = try await HubAPI(address: address).pair(code: code, name: "MiniBoards", platform: "example", device: vault.deviceID())
            try vault.write(address.description, for: "address")
            try vault.write(pairing.token, for: "token")
            isPaired = true
            problem = nil
            comeBack()
        } catch {
            problem = "\(error)"
        }
    }

    /// The app is on screen: it is a device again, and sees the others.
    func comeBack() {
        guard isPaired, let api = MiniBoards.api(vault) else { return }
        Task {
            await link.start()
            do {
                let enrolment = try await api.enrol(block)
                alias = enrolment.alias
                await node.start(with: enrolment, battery: SystemBattery.now)
            } catch {
                problem = "\(error)"
            }
        }
    }

    /// The app left the screen: the hub shows it asleep. (An app that is in a
    /// hurry asks the system for a moment to say so: `beginBackgroundTask`.)
    func leave() {
        Task {
            await node.stop(.sleep)
            await link.stop()
        }
    }

    func turn(_ light: Instrument, of board: Board, on: Bool) async {
        let answer = await link.send("set", to: light.name, of: board.id, arguments: ["on": .bool(on)])
        problem = answer.ok ? nil : answer.message ?? answer.status
    }

    private func lookedFor() {
        isLookedFor = true
        Task {
            try? await Task.sleep(for: .seconds(5))
            isLookedFor = false
        }
    }
}

struct MiniBoardsView: View {
    let boards: MiniBoards
    @State private var address = ""
    @State private var code = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(boards.isLookedFor ? "This is \(boards.alias)" : "MiniBoards").font(.headline).accessibilityIdentifier("title")
                Spacer()
                Text(boards.isPaired ? boards.status.state.rawValue : "not paired").font(.footnote).foregroundStyle(.secondary).accessibilityIdentifier("state")
            }
            if !boards.isPaired || boards.status.state == .unpaired {
                HStack {
                    TextField("Hub address", text: $address).accessibilityIdentifier("address")
                    TextField("Code", text: $code).frame(maxWidth: 120).accessibilityIdentifier("code")
                    Button("Pair") { Task { await boards.pair(address: address, code: code) } }
                }
                .autocorrectionDisabled()
                .textFieldStyle(.roundedBorder)
            }
            if let problem = boards.problem ?? boards.status.problem { Text(problem).font(.footnote).foregroundStyle(.red) }
            List(boards.status.fleet.list) { board in
                Section(board.alias + (board.isHere ? "" : " (away)")) {
                    ForEach(board.instruments) { instrument in
                        let isOn = board.values[instrument.name]?["on"]?.bool
                        if instrument.capability == "fr.led", let isOn {
                            Toggle(instrument.name, isOn: Binding(get: { isOn }, set: { on in Task { await boards.turn(instrument, of: board, on: on) } }))
                                .disabled(!board.isHere)
                        } else {
                            LabeledContent(instrument.name, value: instrument.capability)
                        }
                    }
                }
            }
            .listStyle(.plain)
        }
        .padding()
    }
}
