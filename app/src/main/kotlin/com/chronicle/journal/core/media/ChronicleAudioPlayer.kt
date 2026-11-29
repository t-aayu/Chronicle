package com.chronicle.journal.core.media

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.chronicle.journal.domain.model.EntryAttachment
import java.io.IOException

/**
 * Media3 ExoPlayer wrapper with random-access chunked AES-256-GCM decryption.
 * Streams decrypted 64 KiB audio chunks in memory without writing plaintext audio to disk.
 */
@OptIn(UnstableApi::class)
class ChronicleAudioPlayer(
    context: Context,
    private val mediaStore: ManagedMediaStore,
    private val onStateChanged: () -> Unit,
    private val onError: (String) -> Unit,
) {
    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build().apply {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        setAudioAttributes(attrs, true)
        setHandleAudioBecomingNoisy(true)
        addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = onStateChanged()
            override fun onPlaybackStateChanged(playbackState: Int) = onStateChanged()
            override fun onPlayerError(error: PlaybackException) {
                onError("Unable to play encrypted audio recording.")
                onStateChanged()
            }
        })
    }

    var loadedAttachmentId: String? = null
        private set

    fun loadAndPlay(attachment: EntryAttachment, speed: Float = 1.0f) {
        if (loadedAttachmentId != attachment.id.value) {
            val factory = DataSource.Factory {
                ChunkedEncryptedAudioDataSource(mediaStore, attachment)
            }
            val source = ProgressiveMediaSource.Factory(factory)
                .createMediaSource(MediaItem.fromUri(Uri.parse("chronicle-media://${attachment.id.value}")))
            player.setMediaSource(source)
            player.prepare()
            loadedAttachmentId = attachment.id.value
        }
        player.playbackParameters = PlaybackParameters(speed)
        player.play()
        onStateChanged()
    }

    fun togglePlayPause(attachment: EntryAttachment, speed: Float = 1.0f) {
        if (loadedAttachmentId != attachment.id.value) {
            loadAndPlay(attachment, speed)
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.playbackParameters = PlaybackParameters(speed)
            player.play()
        }
        onStateChanged()
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0L))
        onStateChanged()
    }

    fun restart() {
        player.seekTo(0L)
        player.play()
        onStateChanged()
    }

    fun setSpeed(speed: Float) {
        player.playbackParameters = PlaybackParameters(speed)
        onStateChanged()
    }

    fun pause() {
        if (player.isPlaying) {
            player.pause()
            onStateChanged()
        }
    }

    fun stopIfLoaded(attachmentId: String) {
        if (loadedAttachmentId == attachmentId) {
            player.stop()
            player.clearMediaItems()
            loadedAttachmentId = null
            onStateChanged()
        }
    }

    fun isPlaying(attachmentId: String): Boolean =
        loadedAttachmentId == attachmentId && player.isPlaying

    fun currentPositionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    fun durationMs(fallbackMs: Long?): Long {
        val d = player.duration
        return if (d != C.TIME_UNSET && d > 0L) d else (fallbackMs ?: 0L)
    }

    fun release() {
        loadedAttachmentId = null
        player.release()
    }

    companion object {
        val SUPPORTED_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    }
}

@OptIn(UnstableApi::class)
private class ChunkedEncryptedAudioDataSource(
    private val mediaStore: ManagedMediaStore,
    private val attachment: EntryAttachment,
) : BaseDataSource(/* isNetwork = */ false) {

    private var reader: ChunkedMediaReader? = null
    private var currentUri: Uri? = null
    private var position: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        currentUri = dataSpec.uri
        transferInitializing(dataSpec)
        val openedReader = mediaStore.openChunkedReader(
            attachmentId = attachment.id.value,
            encryptedFileName = attachment.encryptedFileName,
            totalPlaintextBytes = attachment.byteSize,
        ) ?: throw IOException("Encrypted audio blob missing or corrupted.")

        reader = openedReader
        position = dataSpec.position
        if (position > openedReader.totalPlaintextBytes) {
            throw IOException("Seek position out of bounds.")
        }
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, openedReader.totalPlaintextBytes - position)
        } else {
            openedReader.totalPlaintextBytes - position
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val activeReader = reader ?: return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val read = activeReader.readAt(position, buffer, offset, toRead)
        if (read <= 0) return C.RESULT_END_OF_INPUT
        position += read
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        reader?.close()
        reader = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
