package org.fractonica.clock.watch

import org.fractonica.link.client.HubAPI
import org.fractonica.link.client.HubError
import org.fractonica.link.client.HubJob
import org.fractonica.link.client.NamedCapture
import org.fractonica.link.client.StreamEvent
import org.fractonica.link.client.StreamLink

/** The way to one stream ([StreamLink]). */
interface WatchLine {
    suspend fun start()
    suspend fun stop()
}

/** What watching asks of the hub, and what stands in its place on a pinned launch. */
interface WatchHub {
    /** [events] is called in order, on no thread of the app's choosing. */
    fun line(to: WatchTarget, events: (StreamEvent) -> Unit): WatchLine

    /** The board's named captures. */
    suspend fun captures(of: String): List<NamedCapture>
    suspend fun take(medium: String, of: String, from: String): HubJob
    suspend fun run(capture: String, of: String): HubJob

    /** Ends a film or a recording and keeps it. */
    suspend fun finish(job: String): HubJob
    suspend fun wait(job: String, seconds: Int): HubJob
}

/** The paired hub. */
class PairedWatchHub(private val api: suspend () -> HubAPI?) : WatchHub {
    override fun line(to: WatchTarget, events: (StreamEvent) -> Unit): WatchLine {
        val link = StreamLink(device = to.board, instrument = to.instrument, api = api, events = events)
        return object : WatchLine {
            override suspend fun start() = link.start()
            override suspend fun stop() = link.stop()
        }
    }

    override suspend fun captures(of: String): List<NamedCapture> = paired().captures(of)
    override suspend fun take(medium: String, of: String, from: String): HubJob = paired().take(medium, of, from)
    override suspend fun run(capture: String, of: String): HubJob = paired().run(capture, of)
    override suspend fun finish(job: String): HubJob = paired().finish(job)
    override suspend fun wait(job: String, seconds: Int): HubJob = paired().wait(job, seconds)

    private suspend fun paired(): HubAPI = api() ?: throw HubError(status = 0, code = "unreachable", message = "no hub is paired")
}
