import Foundation
import Network

/// A hub's page as an app's screen, without a hub (devices spec 13, §13.13): it
/// serves one page that keeps to the contract and does nothing else. The tests of
/// the web view load it, on the Mac and in a simulator. Only this machine reaches it.
final class StandInHub: @unchecked Sendable {
    private let listener: NWListener
    private let queue = DispatchQueue(label: "stand-in-hub")
    /// What was asked for, as `GET /device`. Touched on the queue only.
    private var asked: [String] = []
    /// The status of the page from now on.
    private var status = 200
    let page: String

    init(page: String = StandInHub.page) throws {
        self.page = page
        let parameters = NWParameters.tcp
        parameters.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any)
        listener = try NWListener(using: parameters)
        let started = DispatchSemaphore(value: 0)
        listener.stateUpdateHandler = { if case .ready = $0 { started.signal() } }
        listener.newConnectionHandler = { [weak self] in self?.serve($0) }
        listener.start(queue: queue)
        guard started.wait(timeout: .now() + 10) == .success else { throw URLError(.cannotConnectToHost) }
    }

    var origin: String { "http://127.0.0.1:\(listener.port?.rawValue ?? 0)" }
    var address: URL { URL(string: origin + "/device#screen=fs_test")! }
    var requests: [String] { queue.sync { asked } }
    func answer(with status: Int) { queue.sync { self.status = status } }
    func stop() { listener.cancel() }

    private func serve(_ connection: NWConnection) {
        connection.start(queue: queue)
        connection.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, _, _ in
            guard let self, let line = data.map({ String(decoding: $0, as: UTF8.self) })?.split(separator: "\r\n").first else { return connection.cancel() }
            let words = line.split(separator: " ").prefix(2).joined(separator: " ")
            asked.append(words)
            let isPage = words.hasPrefix("GET /device"), isInner = words == "GET /inner"
            let status = isPage ? self.status : isInner ? 200 : 404, body = isPage ? page : isInner ? StandInHub.inner : ""
            let head = "HTTP/1.1 \(status) X\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: \(body.utf8.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
            connection.send(content: Data((head + body).utf8), completion: .contentProcessed { _ in connection.cancel() })
        }
    }

    deinit { listener.cancel() }

    /// A page of somebody's own, in the frame: it tries the app's door.
    static let inner = """
    <!DOCTYPE html><body style="color:#888">inner<script>
    try { webkit.messageHandlers.fractonica.postMessage({ t: 'showing', what: 'text', words: 'from inside' }); } catch (e) {}
    </script></body>
    """

    /// The page. What it is told it writes down in `said`; `do` presses its buttons.
    static let page = """
    <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
    <style>
      body { margin: 0; background: #000; color: #e8e2d0; font: 20px -apple-system; height: 100vh; overflow: hidden }
      #edges { position: fixed; box-sizing: border-box; inset: env(safe-area-inset-top) 0 env(safe-area-inset-bottom) 0; border: 1px solid #665; text-align: center; padding-top: 120px }
      button { font-size: 20px; min-height: 60px; min-width: 160px; margin: 10px }
    </style></head><body><div id="edges"><div id="what">clock</div>
    <button id="talk">Talk</button><button id="done">Done</button><button id="gone">Text</button><div id="heard"></div></div>
    <script>
    const post = (m) => webkit.messageHandlers.fractonica.postMessage(m);
    const said = [], el = (id) => document.getElementById(id);
    let what = 'clock', under = 'clock', words = '', timer = 0;
    const key = location.hash; history.replaceState(null, '', location.pathname);
    const put = (w, t) => { what = w; words = t; el('what').textContent = w + ' ' + t; post({ t: 'showing', what: w, words: t }); };
    window.fractonicaScreen = {
      show: async (s) => {
        said.push(['show', s]);
        if (s.text === 'never') return new Promise(() => {});
        if (s.text === 'bad') return { how: 'not_found' };
        if (s.text === 'broken') throw new Error('broken');
        if (s.text === 'inside') { const f = document.createElement('iframe'); f.sandbox = 'allow-scripts allow-top-navigation'; f.src = '/inner'; document.body.append(f); }
        clearTimeout(timer);
        if (s.what === 'widget' && !s.show_id) put('clock', ''); else put(s.what, s.text);
        if (s.for_ms) timer = setTimeout(() => put('clock', ''), s.for_ms);
        return { how: 'up' };
      },
      earth: async (on) => { said.push(['earth', on]); },
      bare: async (on) => { said.push(['bare', on]); },
      close: async () => { said.push(['close']); put('clock', ''); },
      recording: async (id, state) => { said.push(['recording', id, state]); },
      voice: async (id, v) => { said.push(['voice', id, v && v.type, v && v.ms, v && v.base64.length]); el('heard').textContent = v ? 'heard ' + (v.ms > 0) : 'nothing'; },
    };
    el('talk').onclick = () => post({ t: 'voice', id: 1, do: 'start' });
    el('done').onclick = () => post({ t: 'voice', id: 1, do: 'stop' });
    el('gone').onclick = () => put('text', 'by itself');
    addEventListener('pointerdown', (e) => { if (e.target.id === 'edges') post({ t: 'press', down: true }); });
    addEventListener('pointerup', (e) => { if (e.target.id === 'edges') post({ t: 'press', down: false }); });
    post({ t: 'ready', v: 1 });
    post({ t: 'showing', what, words });
    </script></body></html>
    """
}
