package org.fractonica.clock.standby

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.instruments.SoundSession
import org.fractonica.instruments.SoundUse
import org.fractonica.instruments.ThisDevice
import org.fractonica.kit.Catalogue
import org.fractonica.kit.Instant
import org.fractonica.kit.attempt
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The clicks of a countdown, one where each Blink begins (D4): the sound of the whole of it, made in memory with every click at
 * its own sample, so that they are as even as the Blinks are and nothing has to wake for them.
 */
object ClickTrack {
    const val RATE = 22_050

    /** How loud a click is, of 1: softer than a key's. */
    const val LEVEL = 0.16

    /** How high it sounds, and how soon it has died away, in seconds. */
    private const val PITCH = 1_900.0
    private const val FADES = 0.004
    private const val LENGTH = 0.03

    /** One click: a short dying tone, begun softly enough not to crack. */
    val click: DoubleArray = DoubleArray((LENGTH * RATE).toInt()) { index ->
        val at = index.toDouble() / RATE
        LEVEL * min(at / 0.0006, 1.0) * exp(-at / FADES) * sin(2 * PI * PITCH * at)
    }

    /**
     * Sixteen bits a sample, one channel.
     *
     * @param ticks where each click begins, in seconds.
     * @param lasts how long the sound is, in seconds.
     */
    fun samples(ticks: List<Double>, lasts: Double): ShortArray {
        val samples = ShortArray((lasts * RATE).toInt().coerceAtLeast(1))
        for (tick in ticks) {
            val first = (tick * RATE).roundToInt()
            click.forEachIndexed { index, value ->
                if (first + index in samples.indices) samples[first + index] = (value * Short.MAX_VALUE).roundToInt().toShort()
            }
        }
        return samples
    }

    /** The track of a capture's countdown. */
    fun samples(clock: Catalogue, of: StandbyShot): ShortArray =
        samples(ticks = StandbyShots.ticks(clock, of).map { seconds(of.counts, it) }, lasts = seconds(of.counts, of.films))

    fun seconds(from: Instant, to: Instant): Double = to.microseconds(since = from) / 1_000_000.0
}

/**
 * Plays them. The app's sound has one owner ([SoundSession]); when the cameras change it under the clicks, they are taken up again
 * where they are. On the main thread.
 */
class BlinkClicks(private val clock: Catalogue, private val scope: CoroutineScope) {
    private var player: AudioTrack? = null
    private var shot: StandbyShot? = null

    /** The session's changes, one after the other. */
    private var changing: Job? = null

    /** Clicks on from where the countdown is at `from`. */
    fun click(shot: StandbyShot, from: Instant) {
        if (from >= shot.films) return stop()
        val asked = SystemClock.elapsedRealtime()
        if (this.shot != shot) silence()
        this.shot = shot
        change {
            withContext(Dispatchers.IO) { SoundSession.shared.begin(SoundUse.Ringing) }
            // An emulator never sounds: it would be heard in the room of the computer it runs on (AGENTS.md, rule 3).
            if (this.shot != shot || ThisDevice.isEmulator) return@change
            val made = player ?: withContext(Dispatchers.Default) { track(ClickTrack.samples(clock, shot)) } ?: return@change
            if (this.shot != shot) return@change made.release()
            player = made
            // Making the sound took a moment, which has passed for the Blinks too.
            val at = ClickTrack.seconds(shot.counts, from) + (SystemClock.elapsedRealtime() - asked) / 1000.0
            attempt {
                // A head can be moved only while it rests.
                made.pause()
                made.setPlaybackHeadPosition((at * ClickTrack.RATE).toInt().coerceIn(0, made.bufferSizeInFrames - 1))
                made.play()
            }
        }
    }

    fun stop() {
        if (shot == null) return
        shot = null
        silence()
        change { if (shot == null) withContext(Dispatchers.IO) { SoundSession.shared.end(SoundUse.Ringing) } }
    }

    private fun silence() {
        player?.release()
        player = null
    }

    /** The whole sound in the player's own memory: it needs nobody while it plays. */
    private fun track(samples: ShortArray): AudioTrack? = attempt {
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(ClickTrack.RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build()
            .apply { write(samples, 0, samples.size) }
    }

    private fun change(what: suspend () -> Unit) {
        val before = changing
        changing = scope.launch {
            before?.join()
            what()
        }
    }
}
