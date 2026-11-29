package com.chronicle.journal.feature.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.media.ChronicleAudioPlayer
import com.chronicle.journal.core.media.ChronicleAudioRecorder
import com.chronicle.journal.core.media.RecordingState
import com.chronicle.journal.core.transcription.LocalWhisperTranscriber
import com.chronicle.journal.core.transcription.TranscriptionOutcome
import com.chronicle.journal.core.transcription.WhisperLanguage
import com.chronicle.journal.domain.model.AudioBookmark
import com.chronicle.journal.domain.model.EntryAttachment
import com.chronicle.journal.domain.repository.AttachmentRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun VoiceRecordingPanel(
    recorder: ChronicleAudioRecorder,
    recordingState: RecordingState,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStopAndSave: () -> Unit,
    onCancel: () -> Unit,
    errorMessage: String?,
) {
    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(recordingState) {
        while (recordingState == RecordingState.RECORDING || recordingState == RecordingState.PAUSED) {
            elapsedMs = recorder.currentDurationMs()
            delay(250L)
        }
        elapsedMs = 0L
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                Icon(Icons.Outlined.Mic, contentDescription = "Microphone")
                Text(
                    text = when (recordingState) {
                        RecordingState.IDLE -> "Voice Journal (AAC-LC / M4A)"
                        RecordingState.RECORDING -> "Recording · ${formatDurationMs(elapsedMs)}"
                        RecordingState.PAUSED -> "Paused · ${formatDurationMs(elapsedMs)}"
                        RecordingState.ERROR -> "Recorder Error"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                when (recordingState) {
                    RecordingState.IDLE, RecordingState.ERROR -> {
                        Button(onClick = onStart) {
                            Icon(Icons.Outlined.Mic, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text("Start Recording")
                        }
                    }
                    RecordingState.RECORDING -> {
                        OutlinedButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text("Pause")
                        }
                        Button(onClick = onStopAndSave) {
                            Icon(Icons.Outlined.Stop, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text("Save")
                        }
                        TextButton(onClick = onCancel) { Text("Cancel") }
                    }
                    RecordingState.PAUSED -> {
                        Button(onClick = onResume) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text("Resume")
                        }
                        OutlinedButton(onClick = onStopAndSave) {
                            Icon(Icons.Outlined.Stop, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text("Save")
                        }
                        TextButton(onClick = onCancel) { Text("Cancel") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioAttachmentCard(
    attachment: EntryAttachment,
    player: ChronicleAudioPlayer,
    playerTick: Int,
    defaultSpeed: Float,
    attachmentRepository: AttachmentRepository,
    transcriber: LocalWhisperTranscriber,
    editable: Boolean,
    onInsertTranscriptIntoBody: ((String) -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val bookmarks by attachmentRepository.observeAudioBookmarks(attachment.id)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var speed by remember(attachment.id) { mutableFloatStateOf(defaultSpeed) }
    var sliderPosMs by remember(attachment.id) { mutableLongStateOf(0L) }
    var isDragging by remember { mutableStateOf(false) }

    val isLoaded = player.loadedAttachmentId == attachment.id.value
    val isPlaying = player.isPlaying(attachment.id.value)
    val totalMs = (if (isLoaded) player.durationMs(attachment.durationMs) else (attachment.durationMs ?: 0L)).coerceAtLeast(1L)

    LaunchedEffect(isPlaying, isLoaded, playerTick) {
        while (isLoaded && (isPlaying || !isDragging)) {
            if (!isDragging) {
                sliderPosMs = player.currentPositionMs().coerceIn(0L, totalMs)
            }
            if (!isPlaying) break
            delay(250L)
        }
        if (!isLoaded) sliderPosMs = 0L
    }

    var showAddBookmark by remember { mutableStateOf(false) }
    var bookmarkLabelInput by remember { mutableStateOf("") }
    var editingBookmark by remember { mutableStateOf<AudioBookmark?>(null) }

    var selectedLang by remember { mutableStateOf(WhisperLanguage.AUTO) }
    var transcribingJob by remember { mutableStateOf<Job?>(null) }
    var transcribeProgress by remember { mutableStateOf<String?>(null) }
    var transcribeError by remember { mutableStateOf<String?>(null) }
    var editingTranscript by remember { mutableStateOf(false) }
    var transcriptDraft by remember(attachment.transcriptText) { mutableStateOf(attachment.transcriptText.orEmpty()) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    Icon(Icons.Outlined.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(attachment.effectiveTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${attachment.codec ?: attachment.mimeType} · ${formatByteSize(attachment.byteSize)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (editable && onRemove != null) {
                    IconButton(onClick = {
                        player.stopIfLoaded(attachment.id.value)
                        onRemove()
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove audio")
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                IconButton(onClick = { player.togglePlayPause(attachment, speed) }) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                    )
                }
                Slider(
                    value = sliderPosMs.toFloat(),
                    onValueChange = {
                        isDragging = true
                        sliderPosMs = it.toLong()
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        if (!isLoaded) player.loadAndPlay(attachment, speed)
                        player.seekTo(sliderPosMs)
                    },
                    valueRange = 0f..totalMs.toFloat(),
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = {
                    if (!isLoaded) player.loadAndPlay(attachment, speed) else player.restart()
                }) {
                    Icon(Icons.Outlined.Replay, contentDescription = "Restart")
                }
                IconButton(onClick = {
                    bookmarkLabelInput = ""
                    showAddBookmark = true
                }) {
                    Icon(Icons.Outlined.BookmarkAdd, contentDescription = "Add audio bookmark")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${formatDurationMs(sliderPosMs)} / ${formatDurationMs(totalMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                    ChronicleAudioPlayer.SUPPORTED_SPEEDS.forEach { sp ->
                        FilterChip(
                            selected = speed == sp,
                            onClick = {
                                speed = sp
                                if (isLoaded) player.setSpeed(sp)
                            },
                            label = { Text("${sp}x") },
                        )
                    }
                }
            }

            if (bookmarks.isNotEmpty()) {
                Text("Audio Bookmarks", style = MaterialTheme.typography.labelLarge)
                bookmarks.forEach { bm ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AssistChip(
                            onClick = {
                                if (!isLoaded) player.loadAndPlay(attachment, speed)
                                player.seekTo(bm.positionMs)
                                sliderPosMs = bm.positionMs
                            },
                            label = {
                                Text("${formatDurationMs(bm.positionMs)} · ${bm.label ?: "Bookmark"}")
                            },
                        )
                        Row {
                            IconButton(onClick = {
                                bookmarkLabelInput = bm.label.orEmpty()
                                editingBookmark = bm
                            }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit bookmark label") }
                            IconButton(onClick = {
                                scope.launch { attachmentRepository.deleteAudioBookmark(bm.id) }
                            }) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete audio bookmark") }
                        }
                    }
                }
            }

            // Local Whisper Transcription (F23)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                    WhisperLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = selectedLang == lang,
                            onClick = { selectedLang = lang },
                            label = { Text(lang.code.uppercase()) },
                        )
                    }
                }
                if (transcribingJob != null) {
                    OutlinedButton(onClick = {
                        transcribingJob?.cancel()
                        transcribingJob = null
                        transcribeProgress = null
                    }) { Text("Cancel") }
                } else {
                    OutlinedButton(onClick = {
                        transcribeError = null
                        transcribingJob = scope.launch {
                            when (val res = transcriber.transcribe(attachment, selectedLang) { msg -> transcribeProgress = msg }) {
                                is TranscriptionOutcome.Success -> {
                                    transcriptDraft = res.text
                                    attachmentRepository.saveTranscript(attachment.id, res.text, res.language, "COMPLETED")
                                }
                                is TranscriptionOutcome.ModelMissing -> transcribeError = res.message
                                is TranscriptionOutcome.Failure -> transcribeError = res.message
                                TranscriptionOutcome.Cancelled -> Unit
                            }
                            transcribingJob = null
                            transcribeProgress = null
                        }
                    }) { Text("Transcribe") }
                }
            }

            if (transcribeProgress != null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(transcribeProgress!!, style = MaterialTheme.typography.bodySmall)
            }
            transcribeError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            if (!attachment.transcriptText.isNullOrBlank() || editingTranscript) {
                if (editingTranscript) {
                    OutlinedTextField(
                        value = transcriptDraft,
                        onValueChange = { transcriptDraft = it },
                        label = { Text("Edit Transcript") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        Button(onClick = {
                            scope.launch {
                                attachmentRepository.saveTranscript(
                                    attachment.id,
                                    transcriptDraft.trim(),
                                    attachment.transcriptLanguage ?: selectedLang.code,
                                    "COMPLETED",
                                )
                                editingTranscript = false
                            }
                        }) { Text("Save Transcript") }
                        TextButton(onClick = { editingTranscript = false }) { Text("Cancel") }
                    }
                } else {
                    Text(
                        text = "Transcript (${attachment.transcriptLanguage ?: "auto"}): ${attachment.transcriptText}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        TextButton(onClick = { editingTranscript = true }) { Text("Edit Transcript") }
                        if (onInsertTranscriptIntoBody != null) {
                            TextButton(onClick = { onInsertTranscriptIntoBody(attachment.transcriptText!!) }) {
                                Text("Insert into Body")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddBookmark) {
        AlertDialog(
            onDismissRequest = { showAddBookmark = false },
            title = { Text("Add Audio Bookmark at ${formatDurationMs(sliderPosMs)}") },
            text = {
                OutlinedTextField(
                    value = bookmarkLabelInput,
                    onValueChange = { bookmarkLabelInput = it },
                    label = { Text("Optional label") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    val pos = sliderPosMs.coerceIn(0L, totalMs)
                    scope.launch {
                        attachmentRepository.addAudioBookmark(attachment.id, pos, bookmarkLabelInput)
                        showAddBookmark = false
                    }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddBookmark = false }) { Text("Cancel") } },
        )
    }

    editingBookmark?.let { bm ->
        AlertDialog(
            onDismissRequest = { editingBookmark = null },
            title = { Text("Edit Audio Bookmark") },
            text = {
                OutlinedTextField(
                    value = bookmarkLabelInput,
                    onValueChange = { bookmarkLabelInput = it },
                    label = { Text("Label") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        attachmentRepository.updateAudioBookmarkLabel(bm.id, bookmarkLabelInput)
                        editingBookmark = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingBookmark = null }) { Text("Cancel") } },
        )
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
