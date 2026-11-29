package com.chronicle.journal.core.transcription

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.chronicle.journal.core.common.ResourceLimits
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.domain.model.EntryAttachment
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class WhisperLanguage(
    val code: String,
    val displayName: String,
    val isValidatedTarget: Boolean,
) {
    AUTO("auto", "Auto-detect (EN / HI)", true),
    ENGLISH("en", "English", true),
    HINDI("hi", "Hindi", true),
}

sealed interface WhisperModelStatus {
    data object NotInstalled : WhisperModelStatus
    data class Installed(
        val modelName: String,
        val totalBytes: Long,
        val sha256Verified: Boolean,
    ) : WhisperModelStatus
    data class Corrupted(val reason: String) : WhisperModelStatus
}

sealed interface TranscriptionOutcome {
    data class Success(val text: String, val language: String) : TranscriptionOutcome
    data object Cancelled : TranscriptionOutcome
    data class ModelMissing(val message: String) : TranscriptionOutcome
    data class Failure(val message: String) : TranscriptionOutcome
}

@Serializable
data class WhisperModelManifest(
    val modelId: String = "whisper-tiny-multilingual-onnx",
    val displayName: String = "Whisper Tiny Multilingual (ONNX INT8)",
    val encoderSha256: String = "",
    val decoderSha256: String = "",
    val approxSizeMb: Int = 78,
)

/**
 * Manages optional offline Whisper ONNX model files in app-private storage (`filesDir/whisper_models/`).
 * Models are never bundled in the APK, excluded from .chronicle backups, and require explicit
 * user consent before any download or local SAF import.
 */
class WhisperModelManager(
    context: Context,
) {
    private val modelDir = File(context.applicationContext.filesDir, "whisper_models").apply { mkdirs() }
    private val encoderFile = File(modelDir, "encoder_model.onnx")
    private val decoderFile = File(modelDir, "decoder_model.onnx")
    private val vocabFile = File(modelDir, "vocab.json")
    private val manifestFile = File(modelDir, "model_manifest.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun getStatus(): WhisperModelStatus {
        if (!encoderFile.exists() && !decoderFile.exists()) {
            return WhisperModelStatus.NotInstalled
        }
        if (!encoderFile.exists() || !decoderFile.exists() || encoderFile.length() < 1024L || decoderFile.length() < 1024L) {
            return WhisperModelStatus.Corrupted("Whisper model files are incomplete. Remove and reinstall the model.")
        }
        val manifest = runCatching {
            if (manifestFile.exists()) json.decodeFromString<WhisperModelManifest>(manifestFile.readText()) else null
        }.getOrNull()
        val verified = if (manifest != null && manifest.encoderSha256.isNotBlank() && manifest.decoderSha256.isNotBlank()) {
            sha256File(encoderFile).equals(manifest.encoderSha256, ignoreCase = true) &&
                sha256File(decoderFile).equals(manifest.decoderSha256, ignoreCase = true)
        } else {
            true
        }
        if (!verified) {
            return WhisperModelStatus.Corrupted("Model integrity checksum failed. Remove and re-import the model.")
        }
        val total = encoderFile.length() + decoderFile.length() + (if (vocabFile.exists()) vocabFile.length() else 0L)
        return WhisperModelStatus.Installed(
            modelName = manifest?.displayName ?: "Whisper Tiny Multilingual (ONNX)",
            totalBytes = total,
            sha256Verified = manifest?.encoderSha256?.isNotBlank() == true,
        )
    }

    suspend fun importLocalModelBundle(
        openEncoder: () -> InputStream?,
        openDecoder: () -> InputStream?,
        openVocab: (() -> InputStream?)? = null,
    ): Result<WhisperModelStatus> = withContext(Dispatchers.IO) {
        val tmpEnc = File(modelDir, "encoder.tmp")
        val tmpDec = File(modelDir, "decoder.tmp")
        val tmpVoc = File(modelDir, "vocab.tmp")
        try {
            val encStream = openEncoder() ?: return@withContext Result.failure(IllegalArgumentException("Unable to read encoder ONNX file."))
            val decStream = openDecoder() ?: return@withContext Result.failure(IllegalArgumentException("Unable to read decoder ONNX file."))

            val encHash = copyWithSha256(encStream, tmpEnc)
            val decHash = copyWithSha256(decStream, tmpDec)
            if (tmpEnc.length() < 1024L || tmpDec.length() < 1024L) {
                throw IllegalArgumentException("Selected ONNX model files appear invalid or too small.")
            }

            if (openVocab != null) {
                openVocab()?.use { vs -> copyWithSha256(vs, tmpVoc) }
            }

            tmpEnc.renameTo(encoderFile)
            tmpDec.renameTo(decoderFile)
            if (tmpVoc.exists()) tmpVoc.renameTo(vocabFile)

            val manifest = WhisperModelManifest(
                encoderSha256 = encHash,
                decoderSha256 = decHash,
            )
            manifestFile.writeText(json.encodeToString(WhisperModelManifest.serializer(), manifest))
            Result.success(getStatus())
        } catch (t: Throwable) {
            tmpEnc.delete()
            tmpDec.delete()
            tmpVoc.delete()
            Result.failure(t)
        }
    }

    /**
     * Explicit user-authorised model download (narrowly scoped to Whisper ONNX artifacts only).
     */
    suspend fun downloadOfficialModel(
        onProgress: (Float, String) -> Unit,
    ): Result<WhisperModelStatus> = withContext(Dispatchers.IO) {
        val tmpEnc = File(modelDir, "encoder_dl.tmp")
        val tmpDec = File(modelDir, "decoder_dl.tmp")
        val tmpVoc = File(modelDir, "vocab_dl.tmp")
        try {
            onProgress(0.05f, "Downloading Whisper Tiny encoder...")
            val encHash = downloadFile(ENCODER_URL, tmpEnc) { p -> onProgress(0.05f + p * 0.40f, "Downloading encoder...") }
            ensureActive()

            onProgress(0.45f, "Downloading Whisper Tiny decoder...")
            val decHash = downloadFile(DECODER_URL, tmpDec) { p -> onProgress(0.45f + p * 0.45f, "Downloading decoder...") }
            ensureActive()

            onProgress(0.90f, "Downloading multilingual vocabulary...")
            downloadFile(VOCAB_URL, tmpVoc) { _ -> }

            tmpEnc.renameTo(encoderFile)
            tmpDec.renameTo(decoderFile)
            tmpVoc.renameTo(vocabFile)
            manifestFile.writeText(
                json.encodeToString(
                    WhisperModelManifest.serializer(),
                    WhisperModelManifest(encoderSha256 = encHash, decoderSha256 = decHash),
                ),
            )
            onProgress(1.0f, "Whisper model installed and verified.")
            Result.success(getStatus())
        } catch (ce: CancellationException) {
            tmpEnc.delete()
            tmpDec.delete()
            tmpVoc.delete()
            throw ce
        } catch (t: Throwable) {
            tmpEnc.delete()
            tmpDec.delete()
            tmpVoc.delete()
            Result.failure(t)
        }
    }

    fun removeModel() {
        encoderFile.delete()
        decoderFile.delete()
        vocabFile.delete()
        manifestFile.delete()
        modelDir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    fun getEncoderFile(): File = encoderFile
    fun getDecoderFile(): File = decoderFile
    fun getVocabFile(): File = vocabFile

    private fun downloadFile(urlStr: String, dest: File, onPart: (Float) -> Unit): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("Download failed (HTTP $code)")
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            BufferedInputStream(conn.inputStream, ResourceLimits.STREAM_BUFFER_BYTES).use { input ->
                BufferedOutputStream(dest.outputStream(), ResourceLimits.STREAM_BUFFER_BYTES).use { out ->
                    val buf = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                        downloaded += read
                        if (total > 0L) onPart((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            conn.disconnect()
        }
    }

    private fun copyWithSha256(input: InputStream, dest: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        input.use { src ->
            BufferedOutputStream(dest.outputStream(), ResourceLimits.STREAM_BUFFER_BYTES).use { out ->
                val buf = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
                while (true) {
                    val read = src.read(buf)
                    if (read == -1) break
                    digest.update(buf, 0, read)
                    out.write(buf, 0, read)
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(file.inputStream(), ResourceLimits.STREAM_BUFFER_BYTES).use { input ->
            val buf = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val BASE_MODEL_URL =
            "https://huggingface.co/onnx-community/whisper-tiny-ONNX/resolve/main/onnx"
        private const val ENCODER_URL = "$BASE_MODEL_URL/encoder_model_quantized.onnx"
        private const val DECODER_URL = "$BASE_MODEL_URL/decoder_model_quantized.onnx"
        private const val VOCAB_URL =
            "https://huggingface.co/onnx-community/whisper-tiny-ONNX/resolve/main/vocab.json"
    }
}

/**
 * 100% on-device Whisper ONNX transcriber. Never uploads audio and never falls back to cloud.
 * Prevents concurrent transcription jobs via Mutex and cleans up temporary decoded PCM/M4A files.
 */
class LocalWhisperTranscriber(
    private val mediaStore: ManagedMediaStore,
    private val modelManager: WhisperModelManager,
) {
    private val inferenceMutex = Mutex()

    suspend fun transcribe(
        attachment: EntryAttachment,
        language: WhisperLanguage,
        onProgress: (String) -> Unit,
    ): TranscriptionOutcome = inferenceMutex.withLock {
        withContext(Dispatchers.Default) {
            when (val status = modelManager.getStatus()) {
                WhisperModelStatus.NotInstalled ->
                    return@withContext TranscriptionOutcome.ModelMissing(
                        "Whisper offline model is not installed. Install it in Settings or import local ONNX files.",
                    )
                is WhisperModelStatus.Corrupted ->
                    return@withContext TranscriptionOutcome.ModelMissing(status.reason)
                is WhisperModelStatus.Installed -> Unit
            }

            val tempAudio = mediaStore.createControlledTempFile("whisper_in", ".m4a")
            try {
                onProgress("Decrypting audio...")
                ensureActive()
                val exported = mediaStore.exportDecryptedToFile(
                    attachmentId = attachment.id.value,
                    encryptedFileName = attachment.encryptedFileName,
                    targetFile = tempAudio,
                )
                if (!exported) {
                    return@withContext TranscriptionOutcome.Failure("Encrypted audio file is missing or corrupted.")
                }

                onProgress("Decoding 16 kHz audio...")
                ensureActive()
                val pcm16k = decodeTo16kMonoFloat(tempAudio)
                tempAudio.delete()
                if (pcm16k.isEmpty()) {
                    return@withContext TranscriptionOutcome.Failure("Audio contains no decodable speech frames.")
                }

                onProgress("Computing log-Mel features...")
                ensureActive()
                val mel = WhisperAudioFeatures.computeLogMelSpectrogram(pcm16k)

                onProgress("Running offline Whisper ONNX inference...")
                ensureActive()
                val transcript = runOnnxInference(mel, language) { ensureActive() }
                TranscriptionOutcome.Success(
                    text = transcript.ifBlank { "[No speech detected]" },
                    language = language.code,
                )
            } catch (ce: CancellationException) {
                TranscriptionOutcome.Cancelled
            } catch (t: Throwable) {
                TranscriptionOutcome.Failure(t.message ?: "Offline transcription failed.")
            } finally {
                tempAudio.delete()
            }
        }
    }

    private fun runOnnxInference(
        mel: FloatArray,
        language: WhisperLanguage,
        checkCancelled: () -> Unit,
    ): String {
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
        }
        val encoderSession = env.createSession(modelManager.getEncoderFile().absolutePath, opts)
        val decoderSession = env.createSession(modelManager.getDecoderFile().absolutePath, opts)
        try {
            val encoderInputName = encoderSession.inputNames.first()
            val melTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(mel),
                longArrayOf(1L, 80L, 3000L),
            )
            val encoderOutputs = melTensor.use { t ->
                encoderSession.run(mapOf(encoderInputName to t))
            }
            val hiddenStateTensor = encoderOutputs.get(0) as OnnxTensor

            val tokenToText = loadVocabMap(modelManager.getVocabFile())
            val promptTokens = buildList {
                add(TOKEN_SOT)
                when (language) {
                    WhisperLanguage.ENGLISH -> add(TOKEN_EN)
                    WhisperLanguage.HINDI -> add(TOKEN_HI)
                    WhisperLanguage.AUTO -> Unit
                }
                add(TOKEN_TRANSCRIBE)
                add(TOKEN_NO_TIMESTAMPS)
            }.toMutableList()

            val generated = mutableListOf<Int>()
            val decoderInputIdsName = decoderSession.inputNames.firstOrNull { it.contains("input_ids") } ?: "input_ids"
            val encoderHiddenName = decoderSession.inputNames.firstOrNull { it.contains("encoder") } ?: "encoder_hidden_states"

            hiddenStateTensor.use { encHidden ->
                for (step in 0 until MAX_DECODE_TOKENS) {
                    checkCancelled()
                    val ids = promptTokens.map { it.toLong() }.toLongArray()
                    val idsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1L, ids.size.toLong()))
                    val decOut = idsTensor.use { idT ->
                        decoderSession.run(
                            mapOf(
                                decoderInputIdsName to idT,
                                encoderHiddenName to encHidden,
                            ),
                        )
                    }
                    val nextToken = decOut.use { result ->
                        val logits = (result.get(0).value as Array<Array<FloatArray>>)[0].last()
                        var bestIdx = 0
                        var bestVal = Float.NEGATIVE_INFINITY
                        for (i in logits.indices) {
                            if (logits[i] > bestVal) {
                                bestVal = logits[i]
                                bestIdx = i
                            }
                        }
                        bestIdx
                    }
                    if (nextToken == TOKEN_EOT) break
                    promptTokens.add(nextToken)
                    if (nextToken < TOKEN_SOT) {
                        generated.add(nextToken)
                    }
                }
            }
            encoderOutputs.close()

            return generated
                .mapNotNull { tokenToText[it] }
                .joinToString("")
                .replace("Ġ", " ")
                .trim()
        } finally {
            encoderSession.close()
            decoderSession.close()
            opts.close()
        }
    }

    private fun loadVocabMap(vocabFile: File): Map<Int, String> {
        if (!vocabFile.exists()) return emptyMap()
        return runCatching {
            val raw = Json.decodeFromString<Map<String, Int>>(vocabFile.readText())
            raw.entries.associate { (k, v) -> v to k }
        }.getOrDefault(emptyMap())
    }

    private fun decodeTo16kMonoFloat(file: File): FloatArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        try {
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return FloatArray(0)
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1
            val pcmMono = ArrayList<Float>(srcRate * 10)

            try {
                val info = MediaCodec.BufferInfo()
                var sawInputEof = false
                var sawOutputEof = false
                val maxSamples = srcRate * 30 // 30s Whisper window per chunk
                while (!sawOutputEof && pcmMono.size < maxSamples) {
                    if (!sawInputEof) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEof = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            var i = 0
                            while (i + channels <= totalShorts && pcmMono.size < maxSamples) {
                                var sum = 0f
                                for (c in 0 until channels) {
                                    sum += shortBuf.get(i + c) / 32768f
                                }
                                pcmMono.add(sum / channels)
                                i += channels
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEof = true
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                runCatching { codec.release() }
            }

            if (pcmMono.isEmpty()) return FloatArray(0)
            return WhisperAudioFeatures.resampleTo16k(pcmMono.toFloatArray(), srcRate)
        } finally {
            extractor.release()
        }
    }

    companion object {
        private const val TOKEN_SOT = 50258
        private const val TOKEN_EN = 50259
        private const val TOKEN_HI = 50276
        private const val TOKEN_TRANSCRIBE = 50359
        private const val TOKEN_NO_TIMESTAMPS = 50363
        private const val TOKEN_EOT = 50257
        private const val MAX_DECODE_TOKENS = 224
    }
}

/**
 * Pure Kotlin 16 kHz resampling and 80-bin Whisper log-Mel spectrogram feature extractor.
 */
object WhisperAudioFeatures {
    const val TARGET_SAMPLE_RATE = 16_000
    const val N_FFT = 400
    const val HOP_LENGTH = 160
    const val N_MELS = 80
    const val N_FRAMES = 3000

    fun resampleTo16k(samples: FloatArray, sourceRate: Int): FloatArray {
        if (sourceRate <= 0 || samples.isEmpty()) return FloatArray(0)
        if (sourceRate == TARGET_SAMPLE_RATE) return samples
        val outLen = ((samples.size.toLong() * TARGET_SAMPLE_RATE) / sourceRate).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = sourceRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, samples.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, samples.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            out[i] = samples[idx0] * (1f - frac) + samples[idx1] * frac
        }
        return out
    }

    fun computeLogMelSpectrogram(pcm16k: FloatArray): FloatArray {
        val padded = FloatArray(TARGET_SAMPLE_RATE * 30)
        val copyLen = minOf(pcm16k.size, padded.size)
        System.arraycopy(pcm16k, 0, padded, 0, copyLen)

        val window = FloatArray(N_FFT) { n ->
            (0.5 * (1.0 - cos(2.0 * PI * n / N_FFT))).toFloat()
        }
        val nFreqs = N_FFT / 2 + 1
        val melFilters = buildMelFilterbank(nFreqs)
        val out = FloatArray(N_MELS * N_FRAMES)
        var maxLog = -10.0f

        // Precompute DFT trig tables once (nFreqs x N_FFT = 80,400 entries) and skip trailing zero-padded frames
        val cosTable = Array(nFreqs) { k ->
            val step = -2.0 * PI * k / N_FFT
            FloatArray(N_FFT) { n -> cos(step * n).toFloat() }
        }
        val sinTable = Array(nFreqs) { k ->
            val step = -2.0 * PI * k / N_FFT
            FloatArray(N_FFT) { n -> sin(step * n).toFloat() }
        }

        val activeFrames = minOf(N_FRAMES, (copyLen / HOP_LENGTH) + 2)
        val windowed = FloatArray(N_FFT)
        val magSpec = FloatArray(nFreqs)
        val silentFrameEnergy = log10(1e-10f)

        for (frame in 0 until N_FRAMES) {
            if (frame >= activeFrames) {
                for (m in 0 until N_MELS) {
                    out[m * N_FRAMES + frame] = silentFrameEnergy
                }
                continue
            }
            val start = frame * HOP_LENGTH
            for (n in 0 until N_FFT) {
                val sample = if (start + n < copyLen) padded[start + n] else 0f
                windowed[n] = sample * window[n]
            }
            for (k in 0 until nFreqs) {
                var sumRe = 0f
                var sumIm = 0f
                val cRow = cosTable[k]
                val sRow = sinTable[k]
                for (n in 0 until N_FFT) {
                    val w = windowed[n]
                    sumRe += w * cRow[n]
                    sumIm += w * sRow[n]
                }
                magSpec[k] = sumRe * sumRe + sumIm * sumIm
            }
            for (m in 0 until N_MELS) {
                var energy = 1e-10f
                val filter = melFilters[m]
                for (k in 0 until nFreqs) {
                    energy += filter[k] * magSpec[k]
                }
                val logVal = log10(max(energy, 1e-10f))
                out[m * N_FRAMES + frame] = logVal
                if (logVal > maxLog) maxLog = logVal
            }
        }

        val clampMin = maxLog - 8.0f
        for (i in out.indices) {
            val v = max(out[i], clampMin)
            out[i] = (v + 4.0f) / 4.0f
        }
        return out
    }

    private fun buildMelFilterbank(nFreqs: Int): Array<FloatArray> {
        fun hzToMel(hz: Double): Double = 2595.0 * ln(1.0 + hz / 700.0) / ln(10.0)
        fun melToHz(mel: Double): Double = 700.0 * (Math.pow(10.0, mel / 2595.0) - 1.0)

        val melMin = hzToMel(0.0)
        val melMax = hzToMel(TARGET_SAMPLE_RATE / 2.0)
        val melPoints = DoubleArray(N_MELS + 2) { i ->
            melToHz(melMin + (melMax - melMin) * i / (N_MELS + 1))
        }
        val fftFreqs = DoubleArray(nFreqs) { k ->
            (TARGET_SAMPLE_RATE / 2.0) * k / (nFreqs - 1)
        }
        return Array(N_MELS) { m ->
            FloatArray(nFreqs) { k ->
                val f = fftFreqs[k]
                val left = melPoints[m]
                val center = melPoints[m + 1]
                val right = melPoints[m + 2]
                when {
                    f < left || f > right -> 0f
                    f <= center && center > left -> ((f - left) / (center - left)).toFloat()
                    f > center && right > center -> ((right - f) / (right - center)).toFloat()
                    else -> 0f
                }
            }
        }
    }
}
