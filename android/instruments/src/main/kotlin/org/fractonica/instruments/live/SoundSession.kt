package org.fractonica.instruments

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Who needs the app's sound, and what it must be like for all of them. */
enum class SoundUse {
    /** A story is filmed with its sound. */
    Story,

    /** The microphone streams to the hub. */
    Stream,

    /** A story is played. */
    Playing,

    /** A node's call rings. */
    Ringing,

    /** A board's microphone is listened to. */
    Listening,

    /** A spoken answer is recorded for the screen's page. */
    Voice,
    ;

    /** What the app's sound must be to serve them. */
    internal enum class Kind {
        /** Nobody needs it: other apps have the sound to themselves. */
        None,

        /** Plays, and others are quiet meanwhile. */
        Plays,

        /** Records and plays, and leaves others' music on. */
        RecordsBesideOthers,

        /** Records alone, as the system's camera does. */
        RecordsAlone,

        /** Records a voice, and others are quiet meanwhile. */
        RecordsAVoice,
    }

    internal companion object {
        fun kind(uses: Set<SoundUse>): Kind = when {
            Story in uses -> Kind.RecordsAlone
            // A voice beside it changes nothing: the stream would begin anew.
            Stream in uses -> Kind.RecordsBesideOthers
            Voice in uses -> Kind.RecordsAVoice
            else -> if (uses.isEmpty()) Kind.None else Kind.Plays
        }
    }
}

/**
 * The one owner of the app's audio focus: whether other apps are quiet, and whether they take up again what they played.
 * Whoever films, streams or plays says so and says when it is over. Nobody else asks for the focus, and nobody at all changes
 * the audio mode: in any but the normal one the phone plays at the ear and spoils what is recorded.
 *
 * Its calls ask the system and wait for the answer: not on the main thread.
 */
class SoundSession private constructor() {
    private val uses = LinkedHashSet<SoundUse>()
    private var request: Focus? = null
    private val interrupted = MutableStateFlow(false)

    /**
     * Another app, or a call, has the sound now: what plays pauses. `false` again when the system gives it back; what another
     * app took for good comes back by [again] only.
     */
    val isInterrupted: StateFlow<Boolean> = interrupted.asStateFlow()

    /** Answers whether the sound is now what [use] needs. */
    fun begin(use: SoundUse): Boolean = change { uses.add(use) }

    fun end(use: SoundUse) {
        change { uses.remove(use) }
    }

    /** Another took it from us. Answers whether it is ours again. */
    @Synchronized
    fun again(): Boolean = set(SoundUse.kind(uses))

    @Synchronized
    private fun change(body: () -> Unit): Boolean {
        val before = SoundUse.kind(uses)
        body()
        val kind = SoundUse.kind(uses)
        return kind == before || set(kind)
    }

    private fun set(kind: SoundUse.Kind): Boolean {
        val audio = ThisDevice.context?.getSystemService(AudioManager::class.java) ?: return false
        val before = request
        request = null
        interrupted.value = false
        val gain = when (kind) {
            SoundUse.Kind.None, SoundUse.Kind.RecordsBesideOthers -> {
                // Others take up again what this app interrupted.
                before?.leave(audio)
                return true
            }
            SoundUse.Kind.Plays -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            // Not even a notification sounds meanwhile.
            SoundUse.Kind.RecordsAVoice, SoundUse.Kind.RecordsAlone -> AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
        }
        val now = Focus(gain) { interrupted.value = it < 0 }
        val isOurs = now.ask(audio)
        if (isOurs) request = now
        // Only now: let go first, others would sound between the two.
        before?.leave(audio)
        return isOurs
    }

    companion object {
        val shared = SoundSession()
    }
}

/** The sound, asked for and let go. Android 7 asks for it without a request of its own to hold. */
private class Focus(private val gain: Int, private val changed: AudioManager.OnAudioFocusChangeListener) {
    private val request = if (Build.VERSION.SDK_INT >= 26) request() else null

    @RequiresApi(26)
    private fun request(): AudioFocusRequest {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        return AudioFocusRequest.Builder(gain)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(changed, Handler(Looper.getMainLooper()))
            .build()
    }

    /** Answers whether it was given. */
    @Suppress("DEPRECATION")
    fun ask(audio: AudioManager): Boolean = AudioManager.AUDIOFOCUS_REQUEST_GRANTED ==
        if (Build.VERSION.SDK_INT >= 26 && request != null) audio.requestAudioFocus(request)
        else audio.requestAudioFocus(changed, AudioManager.STREAM_MUSIC, gain)

    @Suppress("DEPRECATION")
    fun leave(audio: AudioManager) {
        if (Build.VERSION.SDK_INT >= 26 && request != null) audio.abandonAudioFocusRequest(request) else audio.abandonAudioFocus(changed)
    }
}
