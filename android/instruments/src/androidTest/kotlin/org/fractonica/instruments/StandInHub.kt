package org.fractonica.instruments

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import org.fractonica.link.attempt

/**
 * A hub's page as an app's screen, without a hub (devices spec 13, §13.13): it serves one page that keeps to the contract and
 * does nothing else. Only this phone reaches it.
 */
class StandInHub(private val page: String = PAGE) : AutoCloseable {
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val connections: MutableSet<Socket> = Collections.synchronizedSet(HashSet())

    /** What was asked for, as `GET /device`. */
    val requests: MutableList<String> = Collections.synchronizedList(ArrayList())

    /** The status of the page from now on. */
    @Volatile
    var status = 200
    val address = "http://127.0.0.1:${socket.localPort}/device#screen=fs_test"

    init {
        thread(isDaemon = true) { attempt { while (true) serve(socket.accept()) } }
    }

    private fun serve(connection: Socket) = thread(isDaemon = true) {
        attempt {
            connections += connection
            if (socket.isClosed) connection.close()
            connection.use {
                val lines = it.getInputStream().bufferedReader()
                val words = (lines.readLine() ?: return@use).split(" ").take(2).joinToString(" ")
                while (!lines.readLine().isNullOrEmpty()) Unit
                requests += words
                val isPage = words.startsWith("GET /device")
                val isInner = words == "GET /inner"
                val body = (if (isPage) page else if (isInner) INNER else "").encodeToByteArray()
                val head = "HTTP/1.1 ${if (isPage) status else if (isInner) 200 else 404} X\r\nContent-Type: text/html; charset=utf-8\r\n" +
                    "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
                it.getOutputStream().run {
                    write(head.encodeToByteArray() + body)
                    flush()
                }
            }
        }
    }

    /** A web view opens connections before it needs them: those end too, or a page would still come through one. */
    override fun close() {
        socket.close()
        synchronized(connections) { connections.forEach(Socket::close) }
    }

    private companion object {
        /** A page of somebody's own, in the frame: it tries the app's door. */
        const val INNER = """
            <!DOCTYPE html><body style="color:#888">inner<script>
            try { webkit.messageHandlers.fractonica.postMessage({ t: 'showing', what: 'text', words: 'from inside' }); } catch (e) {}
            </script></body>
        """

        /** The page. What it is told it writes down in `said`. */
        const val PAGE = """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
            <style>
              body { margin: 0; background: #000; color: #e8e2d0; font: 20px sans-serif; height: 100vh; overflow: hidden }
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
}
