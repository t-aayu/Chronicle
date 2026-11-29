package com.chronicle.journal.feature.media

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.location.ForegroundLocationCapturer
import com.chronicle.journal.core.location.ForegroundLocationResult
import com.chronicle.journal.core.media.ChronicleAudioPlayer
import com.chronicle.journal.core.media.ChronicleAudioRecorder
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.media.RecordingState
import com.chronicle.journal.core.transcription.LocalWhisperTranscriber
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.AttachmentKind
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.LocationRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorMediaPanel(
    draftId: ChronicleId,
    occurredDate: LocalDate,
    isNewEntry: Boolean,
    ensureDraftPersisted: suspend () -> Unit,
    onInsertTranscriptIntoBody: (String) -> Unit,
    attachmentRepository: AttachmentRepository,
    locationRepository: LocationRepository,
    preferencesRepository: PreferencesRepository,
    mediaStore: ManagedMediaStore,
    locationCapturer: ForegroundLocationCapturer,
    whisperTranscriber: LocalWhisperTranscriber,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
    val attachments by attachmentRepository.observeDraftAttachments(draftId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val draftLocation by locationRepository.observeDraftLocation(draftId)
        .collectAsStateWithLifecycle(initialValue = null)

    val photos = remember(attachments) { attachments.filter { it.kind == AttachmentKind.PHOTOGRAPH } }
    val documents = remember(attachments) { attachments.filter { it.kind == AttachmentKind.DOCUMENT } }
    val audioClips = remember(attachments) { attachments.filter { it.kind == AttachmentKind.AUDIO } }
    val isBackdated = !locationCapturer.shouldAutoAttachForDate(occurredDate, true)

    var showAttachSheet by remember { mutableStateOf(false) }
    var showRecorderPanel by remember { mutableStateOf(false) }
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }

    var importJob by remember { mutableStateOf<Job?>(null) }
    var importProgressText by remember { mutableStateOf<String?>(null) }
    var mediaMessages by remember { mutableStateOf<List<String>>(emptyList()) }
    var locationStatus by remember { mutableStateOf<String?>(null) }
    var autoLocationAttempted by remember(draftId) { mutableStateOf(false) }

    // Interrupted recording recovery check
    var interruptedFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(Unit) {
        interruptedFiles = mediaStore.findInterruptedStagingRecordings()
    }

    // Auto-attach location on new today's entry only if explicitly enabled & permitted
    LaunchedEffect(draftId, prefs.locationTaggingEnabled, occurredDate) {
        if (isNewEntry &&
            !autoLocationAttempted &&
            draftLocation == null &&
            locationCapturer.shouldAutoAttachForDate(occurredDate, prefs.locationTaggingEnabled) &&
            locationCapturer.hasAnyLocationPermission()
        ) {
            autoLocationAttempted = true
            when (val res = locationCapturer.captureSingleForegroundFix(prefs.preferPreciseLocation)) {
                is ForegroundLocationResult.Success -> {
                    ensureDraftPersisted()
                    locationRepository.setDraftLocation(draftId, res.location)
                }
                else -> Unit
            }
        }
    }

    var recordingState by remember { mutableStateOf(RecordingState.IDLE) }
    var recorderError by remember { mutableStateOf<String?>(null) }
    val recorder = remember {
        ChronicleAudioRecorder(
            context = context.applicationContext,
            mediaStore = mediaStore,
            onInterruptionPaused = {
                recordingState = RecordingState.PAUSED
                recorderError = "Recording paused due to audio interruption."
            },
            onError = { msg ->
                recordingState = RecordingState.PAUSED
                recorderError = msg
            },
        )
    }

    var playerTick by remember { mutableIntStateOf(0) }
    val player = remember {
        ChronicleAudioPlayer(
            context = context.applicationContext,
            mediaStore = mediaStore,
            onStateChanged = { playerTick++ },
            onError = { msg -> mediaMessages = listOf(msg) },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            if (recorder.state == RecordingState.RECORDING || recorder.state == RecordingState.PAUSED) {
                // Preserve interrupted recording on unexpected dispose if non-empty
                recorder.pause()
            }
            player.release()
        }
    }

    val recordAudioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            player.pause()
            val res = recorder.start()
            if (res.isSuccess) {
                recordingState = RecordingState.RECORDING
                recorderError = null
            } else {
                recordingState = RecordingState.ERROR
                recorderError = res.exceptionOrNull()?.message ?: "Unable to start microphone recording."
            }
        } else {
            recorderError = "Microphone permission denied. Written journaling remains available."
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (!granted) {
            locationStatus = "Location permission denied."
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            locationStatus = null
            when (val res = locationCapturer.captureSingleForegroundFix(prefs.preferPreciseLocation, draftLocation?.placeName)) {
                is ForegroundLocationResult.Success -> {
                    ensureDraftPersisted()
                    locationRepository.setDraftLocation(draftId, res.location)
                }
                ForegroundLocationResult.ProviderDisabled ->
                    locationStatus = "Device location services are turned off."
                ForegroundLocationResult.PermissionDenied ->
                    locationStatus = "Location permission denied."
                ForegroundLocationResult.Unavailable ->
                    locationStatus = "Current location unavailable."
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importJob = scope.launch {
            ensureDraftPersisted()
            val errors = mutableListOf<String>()
            try {
                uris.forEachIndexed { idx, uri ->
                    importProgressText = "Encrypting photograph ${idx + 1} of ${uris.size}..."
                    val mime = context.contentResolver.getType(uri)
                    val name = queryName(context.contentResolver, uri)
                    val res = attachmentRepository.importPhotoToDraft(
                        draftId = draftId,
                        openInputStream = { context.contentResolver.openInputStream(uri) },
                        declaredMimeType = mime,
                        originalFileName = name,
                    )
                    if (res is RepoResult.Failure) {
                        errors.add("${name ?: "Photo ${idx + 1}"}: ${res.error.userMessage}")
                    }
                }
            } catch (_: CancellationException) {
                errors.add("Remaining photo imports cancelled.")
            } finally {
                importProgressText = null
                importJob = null
                mediaMessages = errors
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importJob = scope.launch {
            ensureDraftPersisted()
            val errors = mutableListOf<String>()
            try {
                uris.forEachIndexed { idx, uri ->
                    importProgressText = "Encrypting document ${idx + 1} of ${uris.size}..."
                    val mime = context.contentResolver.getType(uri)
                    val name = queryName(context.contentResolver, uri)
                    val res = attachmentRepository.importDocumentToDraft(
                        draftId = draftId,
                        openInputStream = { context.contentResolver.openInputStream(uri) },
                        declaredMimeType = mime,
                        originalFileName = name,
                    )
                    if (res is RepoResult.Failure) {
                        errors.add("${name ?: "Document ${idx + 1}"}: ${res.error.userMessage}")
                    }
                }
            } catch (_: CancellationException) {
                errors.add("Document import cancelled.")
            } finally {
                importProgressText = null
                importJob = null
                mediaMessages = errors
            }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importJob = scope.launch {
            ensureDraftPersisted()
            importProgressText = "Encrypting audio attachment..."
            val mime = context.contentResolver.getType(uri)
            val name = queryName(context.contentResolver, uri)
            val durationMs = extractAudioDurationMs(context, uri)
            val res = attachmentRepository.importAudioToDraft(
                draftId = draftId,
                openInputStream = { context.contentResolver.openInputStream(uri) },
                declaredMimeType = mime,
                originalFileName = name,
                durationMs = durationMs,
                sampleRateHz = null,
                codec = null,
            )
            importProgressText = null
            importJob = null
            if (res is RepoResult.Failure) {
                mediaMessages = listOf(res.error.userMessage)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
            OutlinedButton(onClick = { showAttachSheet = true }) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null)
                Spacer(Modifier.width(ChronicleSpacing.xxs))
                Text("Attach Media / Location")
            }
            if (importJob != null) {
                TextButton(onClick = { importJob?.cancel() }) { Text("Cancel Import") }
            }
        }

        if (importProgressText != null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(importProgressText!!, style = MaterialTheme.typography.bodySmall)
        }

        mediaMessages.forEach { err ->
            Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        if (interruptedFiles.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(ChronicleSpacing.sm), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    Text("Interrupted voice recording found (${interruptedFiles.size}).", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        Button(onClick = {
                            scope.launch {
                                ensureDraftPersisted()
                                interruptedFiles.forEach { file ->
                                    val recId = ChronicleId.random()
                                    attachmentRepository.attachSealedRecordingToDraft(
                                        draftId = draftId,
                                        recordingId = recId,
                                        stagedFile = file,
                                        originalFileName = "Recovered_Voice_${recId.value.take(6)}.m4a",
                                        durationMs = 0L,
                                        sampleRateHz = ChronicleAudioRecorder.SAMPLE_RATE_HZ,
                                        codec = ChronicleAudioRecorder.CODEC_LABEL,
                                    )
                                }
                                interruptedFiles = emptyList()
                            }
                        }) { Text("Recover to Entry") }
                        TextButton(onClick = {
                            interruptedFiles.forEach { it.delete() }
                            interruptedFiles = emptyList()
                        }) { Text("Discard") }
                    }
                }
            }
        }

        if (showRecorderPanel || recordingState != RecordingState.IDLE) {
            VoiceRecordingPanel(
                recorder = recorder,
                recordingState = recordingState,
                errorMessage = recorderError,
                onStart = {
                    val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (hasMic) {
                        player.pause()
                        val res = recorder.start()
                        if (res.isSuccess) {
                            recordingState = RecordingState.RECORDING
                            recorderError = null
                        } else {
                            recordingState = RecordingState.ERROR
                            recorderError = res.exceptionOrNull()?.message
                        }
                    } else {
                        recordAudioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onPause = {
                    if (recorder.pause()) recordingState = RecordingState.PAUSED
                },
                onResume = {
                    player.pause()
                    if (recorder.resume()) recordingState = RecordingState.RECORDING
                },
                onStopAndSave = {
                    val completed = recorder.stopAndFinalize()
                    recordingState = RecordingState.IDLE
                    if (completed == null) {
                        recorderError = "Recording was empty."
                        return@VoiceRecordingPanel
                    }
                    scope.launch {
                        ensureDraftPersisted()
                        val res = attachmentRepository.attachSealedRecordingToDraft(
                            draftId = draftId,
                            recordingId = completed.recordingId,
                            stagedFile = completed.stagedFile,
                            originalFileName = "Voice_${completed.recordingId.value.take(6)}.m4a",
                            durationMs = completed.durationMs,
                            sampleRateHz = completed.sampleRateHz,
                            codec = completed.codec,
                        )
                        if (res is RepoResult.Failure) {
                            recorderError = res.error.userMessage
                        } else {
                            showRecorderPanel = false
                        }
                    }
                },
                onCancel = {
                    recorder.cancel()
                    recordingState = RecordingState.IDLE
                    recorderError = null
                    showRecorderPanel = false
                },
            )
        }

        PhotoGallerySection(
            photos = photos,
            attachmentRepository = attachmentRepository,
            editable = true,
            onOpenPhoto = { idx -> viewerStartIndex = idx },
            onUpdateCaption = { attId, caption ->
                scope.launch { attachmentRepository.updateDraftCaption(draftId, attId, caption) }
            },
            onMovePhoto = { from, to ->
                val mutable = photos.toMutableList()
                val item = mutable.removeAt(from)
                mutable.add(to, item)
                scope.launch {
                    val reorderedAll = mutable.map { it.id } + attachments.filter { it.kind != AttachmentKind.PHOTOGRAPH }.map { it.id }
                    attachmentRepository.reorderDraftAttachments(draftId, reorderedAll)
                }
            },
            onRemovePhoto = { attId ->
                scope.launch { attachmentRepository.removeDraftAttachment(draftId, attId) }
            },
        )

        DocumentAttachmentsSection(
            documents = documents,
            mediaStore = mediaStore,
            editable = true,
            onUpdateLabel = { attId, label ->
                scope.launch { attachmentRepository.updateDraftLabel(draftId, attId, label) }
            },
            onRemoveDocument = { attId ->
                scope.launch { attachmentRepository.removeDraftAttachment(draftId, attId) }
            },
        )

        if (audioClips.isNotEmpty()) {
            Text("Voice Recordings (${audioClips.size})", style = MaterialTheme.typography.titleMedium)
            audioClips.forEach { clip ->
                AudioAttachmentCard(
                    attachment = clip,
                    player = player,
                    playerTick = playerTick,
                    defaultSpeed = prefs.defaultPlaybackSpeed,
                    attachmentRepository = attachmentRepository,
                    transcriber = whisperTranscriber,
                    editable = true,
                    onInsertTranscriptIntoBody = onInsertTranscriptIntoBody,
                    onRemove = {
                        scope.launch { attachmentRepository.removeDraftAttachment(draftId, clip.id) }
                    },
                )
            }
        }

        LocationSection(
            location = draftLocation,
            isBackdated = isBackdated,
            editable = true,
            statusMessage = locationStatus,
            onCaptureCurrentLocation = {
                val perms = if (prefs.preferPreciseLocation) {
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                } else {
                    arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                locationPermLauncher.launch(perms)
            },
            onUpdatePlaceName = { place ->
                val current = draftLocation ?: return@LocationSection
                scope.launch {
                    ensureDraftPersisted()
                    locationRepository.setDraftLocation(draftId, current.copy(placeName = place))
                }
            },
            onRemoveLocation = {
                scope.launch { locationRepository.setDraftLocation(draftId, null) }
            },
        )
    }

    if (showAttachSheet) {
        ModalBottomSheet(onDismissRequest = { showAttachSheet = false }) {
            Column(Modifier.padding(bottom = ChronicleSpacing.lg)) {
                ListItem(
                    headlineContent = { Text("Add Photographs") },
                    supportingContent = { Text("Select one or more photos (encrypted at rest, up to 50 MiB each)") },
                    leadingContent = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                    modifier = Modifier.clickableCompat {
                        showAttachSheet = false
                        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                )
                ListItem(
                    headlineContent = { Text("Record Voice Journal") },
                    supportingContent = { Text("Capture encrypted AAC/M4A audio up to 250 MiB") },
                    leadingContent = { Icon(Icons.Outlined.Mic, contentDescription = null) },
                    modifier = Modifier.clickableCompat {
                        showAttachSheet = false
                        showRecorderPanel = true
                    },
                )
                ListItem(
                    headlineContent = { Text("Attach Documents") },
                    supportingContent = { Text("PDF, Word, Excel, PowerPoint, TXT, Markdown (up to 100 MiB)") },
                    leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
                    modifier = Modifier.clickableCompat {
                        showAttachSheet = false
                        documentPickerLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "text/plain",
                                "text/markdown",
                                "text/csv",
                                "application/rtf",
                                "application/msword",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.ms-excel",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.ms-powerpoint",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            ),
                        )
                    },
                )
                ListItem(
                    headlineContent = { Text("Attach Audio File") },
                    supportingContent = { Text("Import M4A, MP3, WAV, OGG, FLAC (up to 250 MiB)") },
                    leadingContent = { Icon(Icons.Outlined.AudioFile, contentDescription = null) },
                    modifier = Modifier.clickableCompat {
                        showAttachSheet = false
                        audioPickerLauncher.launch(arrayOf("audio/*"))
                    },
                )
                ListItem(
                    headlineContent = { Text("Capture Foreground Location") },
                    supportingContent = {
                        Text(
                            if (isBackdated) "Backdated entry: only attach if you want today's device location"
                            else "One-time foreground location fix (never tracks continuously)",
                        )
                    },
                    leadingContent = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                    modifier = Modifier.clickableCompat {
                        showAttachSheet = false
                        val perms = if (prefs.preferPreciseLocation) {
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        } else {
                            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        locationPermLauncher.launch(perms)
                    },
                )
            }
        }
    }

    viewerStartIndex?.let { startIdx ->
        FullScreenPhotoViewerDialog(
            photos = photos,
            initialIndex = startIdx,
            attachmentRepository = attachmentRepository,
            onDismiss = { viewerStartIndex = null },
        )
    }
}

@Composable
private fun Modifier.clickableCompat(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)

private fun queryName(resolver: android.content.ContentResolver, uri: Uri): String? =
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

private fun extractAudioDurationMs(context: android.content.Context, uri: Uri): Long? =
    runCatching {
        val mmr = MediaMetadataRetriever()
        mmr.setDataSource(context, uri)
        val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        mmr.release()
        dur
    }.getOrNull()
