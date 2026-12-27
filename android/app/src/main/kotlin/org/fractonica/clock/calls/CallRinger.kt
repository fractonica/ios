package org.fractonica.clock.calls

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.clock.alarms.RingTone
import org.fractonica.clock.alarms.raw
import org.fractonica.instruments.SoundSession
import org.fractonica.instruments.SoundUse
import org.fractonica.instruments.ThisDevice
import kotlin.time.Duration.Companion.seconds

/**
 * Rings a node: its sound round and round, and a vibration at a pace of its own, both as an alarm's, so that they come through
 * silence. There is one for the app and its service: what the service began to ring rings on without a seam when the call's
 * page takes it over. The app's sound has one owner ([SoundSession]), so the ringing goes on when the cameras start under it.
 *
 * On the main thread.
 */
class CallRinger private constructor(private val context: Context) {
    /** Who wants it to ring: it stops when nobody does. */
    enum class Who { Service, Call, Preview }

    private val scope = MainScope()
    private val wanted = LinkedHashSet<Who>()
    private var tone = RingTone.Helion
    private var player: MediaPlayer? = null
    private var isVibrating = false
    private var previewing: Job? = null

    /** The session's changes, one after the other. */
    private var changing: Job? = null

    /** Rings, or rings on. */
    fun ring(tone: RingTone, who: Who) {
        if (Who.Preview in wanted) stop(Who.Preview)
        wanted += who
        sound(tone, loops = true)
    }

    fun stop(who: Who) {
        if (!wanted.remove(who) || wanted.isNotEmpty()) return
        previewing?.cancel()
        silence()
        if (isVibrating) vibrator?.cancel()
        isVibrating = false
        change { if (wanted.isEmpty()) withContext(Dispatchers.IO) { SoundSession.shared.end(SoundUse.Ringing) } }
    }

    /** A few seconds of a sound, to hear it; pressed again, it stops. */
    fun preview(tone: RingTone) {
        val again = Who.Preview in wanted && this.tone == tone
        stop(Who.Preview)
        if (again || wanted.isNotEmpty()) return
        wanted += Who.Preview
        sound(tone, loops = false)
        previewing = scope.launch {
            delay(TRIED)
            stop(Who.Preview)
        }
    }

    private fun sound(tone: RingTone, loops: Boolean) {
        if (tone != this.tone) silence()
        this.tone = tone
        change {
            withContext(Dispatchers.IO) { SoundSession.shared.begin(SoundUse.Ringing) }
            if (wanted.isEmpty()) return@change
            play(loops)
            if (loops && !isVibrating) vibrate()
        }
    }

    /** An emulator never rings: it would be heard in the room of the computer it runs on (AGENTS.md, rule 3). */
    private fun play(loops: Boolean) {
        if (ThisDevice.isEmulator || player != null) return
        val sound = context.resources.openRawResourceFd(context.raw(tone.file).takeIf { it != 0 } ?: return) ?: return
        player = MediaPlayer().apply {
            setAudioAttributes(attributes)
            setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            sound.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            isLooping = loops
            prepare()
            start()
        }
    }

    private fun silence() {
        player?.release()
        player = null
    }

    private val vibrator: Vibrator? get() = context.getSystemService(Vibrator::class.java)

    private fun vibrate() {
        isVibrating = true
        val pattern = longArrayOf(0, BUZZ, BEAT - BUZZ)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0, attributes)
            return
        }
        val beats = VibrationEffect.createWaveform(pattern, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator?.vibrate(beats, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(beats, attributes)
        }
    }

    private fun change(what: suspend () -> Unit) {
        val before = changing
        changing = scope.launch {
            before?.join()
            what()
        }
    }

    companion object {
        /** Milliseconds from one vibration to the next (as long as a ring of the app's own sounds), and how long one is. */
        private const val BEAT = 3886L
        private const val BUZZ = 400L

        /** How long a sound is heard that is only tried. */
        private val TRIED = 7.8.seconds

        private val attributes =
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

        // It holds the application, never an activity: nothing leaks.
        @SuppressLint("StaticFieldLeak")
        private var one: CallRinger? = null

        fun shared(context: Context): CallRinger = one ?: CallRinger(context.applicationContext).also { one = it }
    }
}
