package org.fractonica.instruments

import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fractonica.link.Tick

/**
 * Records a spoken answer for the page, which has no microphone of its own over `http` (docs/design/screen-s1.md, S9 and
 * S10). One at a time. [longest]: how long one may be, in seconds.
 */
internal class VoiceAnswer(val recorder: VoiceRecorder, private val scope: CoroutineScope, private val longest: Double) {
    /** The page's name for the one that is recorded. */
    private var id: String? = null

    /**
     * One that ended by itself: ten minutes were over, or a call took the microphone. What was said is kept until the page
     * stops it, as if it still ran.
     */
    private var ended: Pair<String, Deferred<VoiceRecording?>>? = null

    /** One ended by itself. */
    var onEnd: ((String) -> Unit)? = null
    private var limit: Job? = null

    /** What was dropped gives the microphone back. */
    private var dropping: Job? = null

    init {
        recorder.onTaken = ::end
    }

    /**
     * Begins one, in the place of the one before. The system asks the person the first time. Answers whether it runs.
     */
    suspend fun begin(id: String): Boolean {
        drop()
        this.id = id
        if (!recorder.mayRecord() || this.id != id) {
            // Another began, or this one was dropped, while the person was asked.
            if (this.id == id) this.id = null
            return false
        }
        dropping?.join()
        val runs = recorder.begin()
        if (this.id != id) {
            // Dropped while it began: the one after it runs now, if there is one.
            if (this.id == null) recorder.end()
            return false
        }
        if (!runs) {
            this.id = null
            return false
        }
        limit = scope.launch {
            delay(longest.seconds)
            end()
        }
        return true
    }

    /** What was said, or `null` when there is no such one. */
    suspend fun stop(id: String): VoiceRecording? {
        val ended = ended
        if (ended?.first == id) {
            this.ended = null
            return ended.second.await()
        }
        if (this.id != id) return null
        letGo()
        return recorder.end()
    }

    /** Throws away one of the page's. */
    fun drop(id: String) {
        if (this.id == id || ended?.first == id) drop()
    }

    /** Throws away what there is. */
    fun drop() {
        ended = null
        if (id == null) return
        letGo()
        dropping = scope.launch { recorder.end() }
    }

    private fun letGo() {
        id = null
        limit?.cancel()
        limit = null
    }

    private fun end() {
        val id = id ?: return
        letGo()
        ended = id to scope.async { recorder.end() }
        onEnd?.invoke(id)
    }

    companion object {
        // What speech needs, and small enough for a page: ten minutes are under 5 MB.
        const val SAMPLE_RATE = 44_100
        const val BIT_RATE = 64_000
    }
}

/** The microphone behind [VoiceAnswer], or something in its place. */
internal interface VoiceRecorder {
    /** Another took the microphone while it ran (a call). */
    var onTaken: (() -> Unit)?
    suspend fun mayRecord(): Boolean
    suspend fun begin(): Boolean

    /** Ends it and answers what there is; `null`: nothing. */
    suspend fun end(): VoiceRecording?
}

/** A made tone in the place of a voice, for an emulator, whose microphone is this computer's. */
internal class MadeVoice(private val tone: (seconds: Double) -> VoiceRecording? = { MadeVoice.tone(it) }) : VoiceRecorder {
    override var onTaken: (() -> Unit)? = null

    /** For the tests: the person is still asked, and what they say. */
    var isAsking = false
    var allows = true
    private var began: Tick? = null

    override suspend fun mayRecord(): Boolean {
        while (isAsking) delay(20)
        return allows
    }

    override suspend fun begin(): Boolean {
        began = Tick.now
        return true
    }

    override suspend fun end(): VoiceRecording? {
        val seconds = began?.age ?: return null
        began = null
        return withContext(Dispatchers.Default) { tone(seconds.coerceIn(0.1, 5.0)) }
    }

    companion object {
        /** [level]: how loud, up to 1; 0 is silence. */
        fun tone(seconds: Double, level: Double = 0.2): VoiceRecording? = voiceFile { file ->
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, VoiceAnswer.SAMPLE_RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, VoiceAnswer.BIT_RATE)
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()
                encode(codec, muxer, count = (seconds * VoiceAnswer.SAMPLE_RATE).toInt(), level)
                muxer.stop()
            } finally {
                codec.release()
                muxer.release()
            }
            (seconds * 1000).toInt()
        }

        private fun encode(codec: MediaCodec, muxer: MediaMuxer, count: Int, level: Double) {
            fun time(at: Int) = at * 1_000_000L / VoiceAnswer.SAMPLE_RATE
            val info = MediaCodec.BufferInfo()
            var at = 0
            var track = -1
            var isFed = false
            while (true) {
                val room = if (isFed) -1 else codec.dequeueInputBuffer(WAIT_US)
                if (room >= 0) {
                    val block = codec.getInputBuffer(room)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val size = min(block.remaining(), count - at)
                    for (i in at until at + size) {
                        block.put((Short.MAX_VALUE * level * sin(2 * PI * 440 * i / VoiceAnswer.SAMPLE_RATE)).toInt().toShort())
                    }
                    isFed = at + size == count
                    codec.queueInputBuffer(room, 0, size * 2, time(at), if (isFed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    at += size
                }
                val made = codec.dequeueOutputBuffer(info, WAIT_US)
                if (made == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                if (made < 0) continue
                // The configuration is in the track's format already.
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    muxer.writeSampleData(track, codec.getOutputBuffer(made)!!, info)
                }
                codec.releaseOutputBuffer(made, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }

        private const val WAIT_US = 10_000L
    }
}

/** What [write] put into a file that is there only for it, and how many milliseconds it says that is. */
private fun voiceFile(write: (File) -> Int): VoiceRecording? {
    val file = newVoiceFile()
    return try {
        val milliseconds = write(file)
        file.readBytes().takeIf { it.isNotEmpty() && milliseconds > 0 }?.let { VoiceRecording(it, milliseconds) }
    } catch (_: Exception) {
        // A codec, a muxer or the file failed: there is nothing to hand over.
        null
    } finally {
        file.delete()
    }
}

private fun newVoiceFile() = File.createTempFile("fx-voice-", ".m4a", ThisDevice.context?.cacheDir)

/**
 * The phone's microphone. The recording is made beside a stream that runs, in the session that one has ([SoundSession]).
 */
internal class PhoneVoice : VoiceRecorder {
    override var onTaken: (() -> Unit)? = null
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var began = Tick.now

    override suspend fun mayRecord() = PhoneCamera.allowed(Permission.Microphone)

    override suspend fun begin(): Boolean {
        val file = newVoiceFile()
        // Both block for a moment.
        val recorder = withContext(Dispatchers.IO + NonCancellable) {
            if (SoundSession.shared.begin(SoundUse.Voice)) started(file) else null
        }
        if (recorder == null) {
            file.delete()
            giveBack()
            return false
        }
        this.recorder = recorder
        this.file = file
        began = Tick.now
        return true
    }

    private fun started(file: File): MediaRecorder? {
        val context = ThisDevice.context ?: return null
        @Suppress("DEPRECATION")
        val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        return try {
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1)
                setAudioSamplingRate(VoiceAnswer.SAMPLE_RATE)
                setAudioEncodingBitRate(VoiceAnswer.BIT_RATE)
                setOutputFile(file.path)
                setOnErrorListener { _, _, _ -> taken(this) }
                prepare()
                start()
                // Another app that records goes on alone, and this one hears silence.
                if (Build.VERSION.SDK_INT >= 29) registerAudioRecordingCallback(context.mainExecutor, Silence { taken(this) })
            }
        } catch (_: Exception) {
            recorder.release()
            null
        }
    }

    private class Silence(private val fell: () -> Unit) : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            if (Build.VERSION.SDK_INT >= 29 && configs.any { it.isClientSilenced }) fell()
        }
    }

    private fun taken(by: MediaRecorder) {
        if (recorder === by) onTaken?.invoke()
    }

    override suspend fun end(): VoiceRecording? {
        val recorder = recorder ?: return null
        val file = file ?: return null
        this.recorder = null
        this.file = null
        val milliseconds = (began.age * 1000).toInt()
        val data = withContext(Dispatchers.IO + NonCancellable) {
            try {
                recorder.stop()
                file.readBytes()
            } catch (_: Exception) {
                // It says so itself when it was ended before it heard anything.
                null
            } finally {
                recorder.release()
                file.delete()
            }
        }
        giveBack()
        return data?.takeIf { it.isNotEmpty() && milliseconds > 0 }?.let { VoiceRecording(it, milliseconds) }
    }

    private suspend fun giveBack() = withContext(Dispatchers.IO + NonCancellable) { SoundSession.shared.end(SoundUse.Voice) }
}
