package com.chronicle.journal.core.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.StatFs
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ResourceLimits
import java.io.File

enum class RecordingState {
    IDLE,
    RECORDING,
    PAUSED,
    ERROR,
}

data class CompletedRecording(
    val recordingId: ChronicleId,
    val stagedFile: File,
    val durationMs: Long,
    val sampleRateHz: Int,
    val codec: String,
)

/**
 * Voice journal recorder using AAC-LC in an M4A container (`audio/mp4`, 44.1 kHz, 96 kbps).
 * Captures to an internal app-private staging file and relies on ManagedMediaStore to encrypt
 * immediately upon stop/seal. Requests audio focus and pauses cleanly on interruptions.
 */
class ChronicleAudioRecorder(
    private val context: Context,
    private val mediaStore: ManagedMediaStore,
    private val onInterruptionPaused: (() -> Unit)? = null,
    private val onError: ((String) -> Unit)? = null,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var recorder: MediaRecorder? = null
    private var focusRequest: AudioFocusRequest? = null

    private var activeRecordingId: ChronicleId? = null
    private var activeStagedFile: File? = null
    private var accumulatedDurationMs: Long = 0L
    private var segmentStartedElapsedMs: Long = 0L

    var state: RecordingState = RecordingState.IDLE
        private set

    fun start(): Result<Unit> {
        if (state == RecordingState.RECORDING || state == RecordingState.PAUSED) {
            return Result.failure(IllegalStateException("Recording already active."))
        }

        val stagingParent = mediaStore.createStagingRecordingFile(ChronicleId.random()).parentFile
        val avail = stagingParent?.let { StatFs(it.absolutePath).availableBytes } ?: 0L
        if (avail < 32L * ResourceLimits.MIB) {
            state = RecordingState.ERROR
            return Result.failure(IllegalStateException("Insufficient storage space to start recording."))
        }

        val id = ChronicleId.random()
        val stagedFile = mediaStore.createStagingRecordingFile(id)
        stagedFile.parentFile?.mkdirs()

        val granted = requestAudioFocus()
        if (!granted) {
            state = RecordingState.ERROR
            return Result.failure(IllegalStateException("Audio focus could not be acquired."))
        }

        return try {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(SAMPLE_RATE_HZ)
            mr.setAudioEncodingBitRate(BITRATE_BPS)
            mr.setMaxFileSize(ResourceLimits.MAX_AUDIO_BYTES)
            mr.setOutputFile(stagedFile.absolutePath)
            mr.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                    pause()
                    onError?.invoke("Maximum 250 MiB audio recording limit reached.")
                }
            }
            mr.setOnErrorListener { _, _, _ ->
                pauseOrResetOnFailure("Microphone recording was interrupted by the system.")
            }
            mr.prepare()
            mr.start()

            recorder = mr
            activeRecordingId = id
            activeStagedFile = stagedFile
            accumulatedDurationMs = 0L
            segmentStartedElapsedMs = android.os.SystemClock.elapsedRealtime()
            state = RecordingState.RECORDING
            Result.success(Unit)
        } catch (t: Throwable) {
            stagedFile.delete()
            abandonAudioFocus()
            state = RecordingState.ERROR
            Result.failure(t)
        }
    }

    fun pause(): Boolean {
        if (state != RecordingState.RECORDING) return false
        return try {
            recorder?.pause()
            accumulatedDurationMs += (android.os.SystemClock.elapsedRealtime() - segmentStartedElapsedMs).coerceAtLeast(0L)
            state = RecordingState.PAUSED
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun resume(): Boolean {
        if (state != RecordingState.PAUSED) return false
        if (!requestAudioFocus()) return false
        return try {
            recorder?.resume()
            segmentStartedElapsedMs = android.os.SystemClock.elapsedRealtime()
            state = RecordingState.RECORDING
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun currentDurationMs(): Long = when (state) {
        RecordingState.RECORDING ->
            accumulatedDurationMs + (android.os.SystemClock.elapsedRealtime() - segmentStartedElapsedMs).coerceAtLeast(0L)
        RecordingState.PAUSED -> accumulatedDurationMs
        else -> 0L
    }

    fun stopAndFinalize(): CompletedRecording? {
        val mr = recorder ?: return null
        val id = activeRecordingId ?: return null
        val file = activeStagedFile ?: return null
        val totalDuration = currentDurationMs().coerceAtLeast(100L)

        try {
            mr.stop()
        } catch (_: Throwable) {
            // If stop fails on a very short capture, check if any bytes were written
        } finally {
            runCatching { mr.reset() }
            runCatching { mr.release() }
            recorder = null
            abandonAudioFocus()
            state = RecordingState.IDLE
            activeRecordingId = null
            activeStagedFile = null
            accumulatedDurationMs = 0L
        }

        if (!file.exists() || file.length() == 0L) {
            file.delete()
            return null
        }

        return CompletedRecording(
            recordingId = id,
            stagedFile = file,
            durationMs = totalDuration,
            sampleRateHz = SAMPLE_RATE_HZ,
            codec = CODEC_LABEL,
        )
    }

    fun cancel() {
        val mr = recorder
        val file = activeStagedFile
        recorder = null
        activeRecordingId = null
        activeStagedFile = null
        accumulatedDurationMs = 0L
        state = RecordingState.IDLE
        if (mr != null) {
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        abandonAudioFocus()
        file?.delete()
    }

    private fun pauseOrResetOnFailure(message: String) {
        if (state == RecordingState.RECORDING) {
            pause()
        }
        onError?.invoke(message)
    }

    private fun requestAudioFocus(): Boolean {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                    change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                ) {
                    if (pause()) {
                        onInterruptionPaused?.invoke()
                    }
                }
            }
            .build()
        focusRequest = req
        return audioManager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    companion object {
        const val SAMPLE_RATE_HZ = 44_100
        const val BITRATE_BPS = 96_000
        const val CODEC_LABEL = "AAC-LC/M4A"
    }
}
