#if os(iOS)
import SwiftUI
import FractonicaClient
import FractonicaInstruments

/// The camera, held to the code a hub shows (PAIR on its DEVICES page, or `fr records pair`).
///
/// It reads the pairing link and hands it back, and that is all: nothing is
/// paired here. HUB's form then shows the address the code named, and the
/// person presses PAIR (AGENTS.md, rule 11).
///
/// The reading is done in the app, so neither the system's camera nor any
/// other app that claims the link's scheme has a part in it.
struct PairingScanner: View {
    @Environment(\.theme) private var theme
    @Environment(\.dismiss) private var dismiss
    /// The cameras this one takes from the hub while it is open.
    let live: LiveModel
    /// Which app the system asks about, as its settings name it.
    var app = "Fractonica"
    let found: (PairingLink) -> Void
    @State private var camera = CodeCamera()
    @State private var state = CodeCamera.State.asking

    var body: some View {
        let scribe = Scribe(sheet: theme), palette = theme.palette
        ZStack {
            palette.void.ignoresSafeArea()
            if state == .running {
                CameraPreview(session: camera.session).ignoresSafeArea()
                // Where to hold the code: a hairline square, nothing more.
                RoundedRectangle(cornerRadius: 14)
                    .stroke(palette.lumenMid, lineWidth: 1)
                    .aspectRatio(1, contentMode: .fit)
                    .padding(56)
                    .accessibilityHidden(true)
            }
            VStack(spacing: 14) {
                HStack {
                    EngravedButton(title: "Close", scribe: scribe, identifier: "scan.close") { dismiss() }
                    Spacer()
                    scribe.engraved("Scan the hub's code", 8.5, palette.ash)
                }
                .padding(.horizontal, 8)
                .background(palette.void.opacity(0.72), in: Capsule())
                Spacer()
                VStack(spacing: 12) {
                    scribe.letter(words, 13, palette.bone)
                        .multilineTextAlignment(.center)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("scan.words")
                    if state == .refused {
                        EngravedButton(title: "Open Settings", scribe: scribe, lit: true, identifier: "scan.settings") {
                            if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                        }
                    }
                }
                .padding(16)
                .frame(maxWidth: .infinity)
                .background(palette.void.opacity(0.72), in: RoundedRectangle(cornerRadius: 14))
            }
            .padding(20)
            Color.clear
                .frame(width: 1, height: 1)
                .accessibilityElement()
                .accessibilityLabel("Camera")
                .accessibilityValue(state.spoken)
                .accessibilityIdentifier("scan.state")
        }
        // The system's status bar shows an Earth clock: hidden here as on
        // every screen (AGENTS.md, rule 3).
        .statusBarHidden(true)
        .hidesHomeIndicator()
        .task {
            await live.take(.scanner)
            guard !Task.isCancelled else { return }
            state = await camera.start()
            // Left while the person was being asked: nobody else would stop it.
            if Task.isCancelled { await camera.stop() }
            guard state == .running, !Task.isCancelled else { return live.giveBack(.scanner) }
            for await link in camera.links {
                found(link)
                dismiss()
                break
            }
        }
        .onDisappear {
            Task {
                await camera.stop()
                live.giveBack(.scanner)
            }
        }
    }

    private var words: String {
        switch state {
        case .asking: return "The camera is being asked for."
        case .running: return "Hold the camera to the code the hub shows: press PAIR on its DEVICES page, or run  fr records pair  on its machine."
        case .refused: return "The camera is switched off for \(app). Allow it in Settings, or paste the link on the form."
        case .none: return "This device has no camera to read a code with. Paste the link, or type the address and the code."
        }
    }
}

extension View {
    /// Without the system's bar at the lower edge, where the system can leave it out (iOS 16).
    @ViewBuilder
    func hidesHomeIndicator() -> some View {
        if #available(iOS 16.0, *) { persistentSystemOverlays(.hidden) } else { self }
    }
}
#endif
