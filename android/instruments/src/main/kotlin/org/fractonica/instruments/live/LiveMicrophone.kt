package org.fractonica.instruments

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred

/** The microphone that streams. */
@SuppressLint("MissingPermission") // The person's switch asked for it; without it there is no sound, and the hub asks again.
internal class LiveMicrophone(context: Context, private val feed: LiveFeed, private val tell: (LiveEvent) -> Unit) {
    private val audio: AudioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(HandlerThread("fr-microphone").apply { start() }.looper)

    // The rest is touched on `handler` only.
    private var rate = 0
    private var ear: Ear? = null
    private var isTaken = false

    fun hear(rate: Int) {
        handler.post {
            if (rate == this.rate) return@post
            this.rate = rate
            isTaken = false
            handler.removeCallbacks(look)
            quit()
            if (rate > 0) {
                SoundSession.shared.begin(SoundUse.Stream)
                begin()
            } else {
                SoundSession.shared.end(SoundUse.Stream)
            }
        }
    }

    suspend fun settled() {
        val done = CompletableDeferred<Unit>()
        handler.post { done.complete(Unit) }
        done.await()
    }

    private fun begin() {
        if (rate == 0) return
        // The phone turns the sound to nearly any rate itself. Where it does not, it has one of these.
        for (own in listOf(rate, 48_000, 44_100)) {
            val record = record(own) ?: continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) record.registerAudioRecordingCallback(handler::post, watch)
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                record.release()
                // Before Android 10 only one app hears.
                if (isElsewhere) take()
                // Without a sound there is nothing to hand over, and the hub asks again.
                return
            }
            ear = Ear(record, own, rate).also { it.start() }
            return
        }
    }

    /**
     * `MIC`, as the phone tunes it for whoever just records. `UNPROCESSED` is so quiet on many phones that a voice across the
     * room is lost, and an iPhone's sound is worked on just so.
     */
    private fun record(rate: Int): AudioRecord? {
        val least = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (least <= 0) return null
        val record = try {
            // Two bytes a sample: room for a fifth of a second.
            AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(least, rate * 2 / 5))
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (record.state == AudioRecord.STATE_INITIALIZED) return record
        record.release()
        return null
    }

    private fun quit() {
        ear?.quit()
        ear = null
    }

    /** Reads what one recorder hears, on a thread of its own. */
    private inner class Ear(val record: AudioRecord, private val own: Int, private val rate: Int) : Thread("fr-ear") {
        @Volatile
        private var isWanted = true

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val turner = if (own == rate) null else SoundTurner(from = own, to = rate)
            // A fiftieth of a second at a time.
            val block = ShortArray(own / 50)
            while (isWanted) {
                val count = record.read(block, 0, block.size)
                if (count < 0) {
                    // The system's own service began anew, and this recorder is dead.
                    if (isWanted) handler.postDelayed({ if (ear === this) again() }, 500)
                    return
                }
                if (count == 0) continue
                if (turner == null) {
                    feed.give(sound = block, count = count)
                } else {
                    turner.turn(block, count) { sound, some -> feed.give(sound = sound, count = some) }
                }
            }
        }

        fun quit() {
            isWanted = false
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) attemptToStop()
            join(1000)
            record.release()
        }

        private fun attemptToStop() = try {
            record.stop()
        } catch (_: IllegalStateException) {
            // It died: there is nothing to stop.
        }
    }

    private fun again() {
        quit()
        begin()
    }

    // Another app, or a call

    /** From Android 10 on two apps may record, and one of them hears silence. */
    private val watch = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
            val mine = ear?.record?.audioSessionId ?: return
            // Silence that nobody else is the reason of is the person's: the system's own switch for all microphones. It says so itself.
            if (configs.any { it.clientAudioSessionId == mine && it.isClientSilenced } && isElsewhere) take()
        }
    }

    /** Whether something besides this app has the microphone now. */
    private val isElsewhere: Boolean
        get() = audio.mode != AudioManager.MODE_NORMAL ||
            audio.activeRecordingConfigurations.any { it.clientAudioSessionId != ear?.record?.audioSessionId }

    private fun take() {
        if (isTaken) return
        isTaken = true
        tell(LiveEvent.MicrophoneTaken(true))
        handler.postDelayed(look, 1000)
    }

    /** Nothing tells that a call is over which holds on all versions, so it is looked at while it lasts. */
    private val look = object : Runnable {
        override fun run() {
            if (!isTaken) return
            if (isElsewhere) {
                handler.postDelayed(this, 1000)
            } else {
                isTaken = false
                tell(LiveEvent.MicrophoneTaken(false))
            }
        }
    }
}
