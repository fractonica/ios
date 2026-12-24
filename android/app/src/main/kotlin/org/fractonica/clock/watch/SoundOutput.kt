package org.fractonica.clock.watch

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.instruments.SoundSession
import org.fractonica.instruments.SoundUse
import org.fractonica.link.attempt
import kotlin.math.max

/** Where watched sound is played. */
fun interface WatchedSound {
    /** Plays from the reserve at this rate, or (`null`) is quiet. */
    fun play(reserve: SoundReserve?, rate: Int)
}

/** On a launch that plays nothing. */
object NoSound : WatchedSound {
    override fun play(reserve: SoundReserve?, rate: Int) = Unit
}

/**
 * The device's speaker, or its headphones. It shares the app's one audio focus ([SoundSession]), and is up again by itself after
 * another app or a call had the sound. It lives as long as the app.
 */
class SoundOutput(private val session: SoundSession = SoundSession.shared) : WatchedSound {
    /** Equal to nothing but itself: a reserve is another when its page is. */
    private data class Wanted(val reserve: SoundReserve, val rate: Int)

    private val wanted = MutableStateFlow<Wanted?>(null)

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            wanted.map { it != null }.distinctUntilChanged().collectLatest { if (it) sound() }
        }
    }

    override fun play(reserve: SoundReserve?, rate: Int) {
        wanted.value = if (reserve != null && rate > 0) Wanted(reserve, rate) else null
    }

    /** Has the sound until it is cancelled. */
    private suspend fun sound() {
        try {
            // Refused: somebody is on the phone. The system does not tell when that ends.
            if (!session.begin(SoundUse.Listening)) while (!session.again()) delay(2000)
            combine(wanted, session.isInterrupted) { wanted, isTaken -> wanted.takeUnless { isTaken } }.collectLatest { it?.let { write(it) } }
        } finally {
            session.end(SoundUse.Listening)
        }
    }

    private suspend fun write(from: Wanted): Unit = withContext(Dispatchers.IO) {
        // Again when the system's sound was restarted under it.
        while (isActive) {
            val track = attempt { track(from.rate) }
            if (track == null) {
                delay(500)
                continue
            }
            try {
                from.reserve.empty()
                val room = FloatArray(from.rate / 50)
                track.play()
                // It waits for the room it needs, a fiftieth of a second at a time: this is the clock the sound is played by.
                do from.reserve.take(into = room) while (isActive && track.write(room, 0, room.size, AudioTrack.WRITE_BLOCKING) > 0)
                if (isActive) delay(500)
            } finally {
                track.release()
            }
        }
    }

    private fun track(rate: Int): AudioTrack {
        val format = AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
        val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(format).setTransferMode(AudioTrack.MODE_STREAM)
            // A tenth of a second at least: what a phone needs to go on while it does something else.
            .setBufferSizeInBytes(max(least, rate / 10 * Float.SIZE_BYTES)).build()
    }
}
