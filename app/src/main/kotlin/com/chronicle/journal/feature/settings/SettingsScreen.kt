package com.chronicle.journal.feature.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.media.ChronicleAudioPlayer
import com.chronicle.journal.core.transcription.WhisperModelManager
import com.chronicle.journal.core.transcription.WhisperModelStatus
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.model.TrashRetentionOption
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.feature.media.formatByteSize
import com.chronicle.journal.worker.TrashExpiryWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferencesRepository: PreferencesRepository,
    journalRepository: JournalRepository,
    whisperModelManager: WhisperModelManager? = null,
    onBack: () -> Unit,
    onOpenBackupRestore: () -> Unit,
) {
    val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val dynamicColorSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var pendingRetentionChange by remember { mutableStateOf<Pair<TrashRetentionOption, Int>?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Settings") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.md),
        ) {
            Text("Appearance", style = MaterialTheme.typography.titleLarge)

            ThemeMode.entries.forEach { mode ->
                val label = when (mode) {
                    ThemeMode.SYSTEM -> "Follow system"
                    ThemeMode.LIGHT -> "Light (Warm Ivory)"
                    ThemeMode.DARK -> "Dark (Forest)"
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = prefs.themeMode == mode,
                        onClick = { scope.launch { preferencesRepository.setThemeMode(mode) } },
                    )
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }

            if (dynamicColorSupported) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Dynamic colour", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Use system wallpaper palette instead of Chronicle forest green.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = prefs.dynamicColorEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch { preferencesRepository.setDynamicColorEnabled(enabled) }
                        },
                    )
                }
            }

            HorizontalDivider()

            Text("Journal Editor", style = MaterialTheme.typography.titleLarge)
            EditorMode.entries.forEach { mode ->
                val label = when (mode) {
                    EditorMode.RICH_TEXT -> "Rich text (default)"
                    EditorMode.MARKDOWN -> "Markdown source"
                }
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = prefs.defaultEditorMode == mode,
                        onClick = { scope.launch { preferencesRepository.setDefaultEditorMode(mode) } },
                    )
                    Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }

            HorizontalDivider()

            Text("Trash Retention", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Trashed entries become eligible for best-effort automatic permanent deletion after the selected period (measured from when they were trashed).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            TrashRetentionOption.entries.forEach { option ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = prefs.trashRetentionDays == option.days,
                        onClick = {
                            scope.launch {
                                val newDays = option.days
                                val currentDays = prefs.trashRetentionDays
                                val isShortening = newDays != null && (currentDays == null || newDays < currentDays)
                                if (isShortening) {
                                    val affected = journalRepository.countEntriesExpiringUnder(newDays)
                                    if (affected > 0) {
                                        pendingRetentionChange = option to affected
                                        return@launch
                                    }
                                }
                                preferencesRepository.setTrashRetentionDays(newDays)
                                TrashExpiryWorker.syncSchedule(context, newDays)
                            }
                        },
                    )
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                }
            }

            HorizontalDivider()

            Text("Location Tagging (Foreground-Only)", style = MaterialTheme.typography.titleLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = ChronicleSpacing.sm)) {
                    Text("Automatic location on new entries", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Disabled by default. Never tracks in the background and never auto-tags backdated entries.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.locationTaggingEnabled,
                    onCheckedChange = { scope.launch { preferencesRepository.setLocationTaggingEnabled(it) } },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = ChronicleSpacing.sm)) {
                    Text("Prefer precise GPS location", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Uses approximate network location when off.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.preferPreciseLocation,
                    onCheckedChange = { scope.launch { preferencesRepository.setPreferPreciseLocation(it) } },
                )
            }

            HorizontalDivider()

            Text("Memories", style = MaterialTheme.typography.titleLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = ChronicleSpacing.sm)) {
                    Text("Enable On This Day & Rediscover Memories", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "When off, memory resurfacing cards are hidden on the Today screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = prefs.memoriesEnabled,
                    onCheckedChange = { scope.launch { preferencesRepository.setMemoriesEnabled(it) } },
                )
            }

            HorizontalDivider()

            Text("Audio Playback Speed", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                ChronicleAudioPlayer.SUPPORTED_SPEEDS.forEach { sp ->
                    FilterChip(
                        selected = prefs.defaultPlaybackSpeed == sp,
                        onClick = { scope.launch { preferencesRepository.setDefaultPlaybackSpeed(sp) } },
                        label = { Text("${sp}x") },
                    )
                }
            }

            if (whisperModelManager != null) {
                HorizontalDivider()
                Text("Offline Voice Transcription (Whisper ONNX)", style = MaterialTheme.typography.titleLarge)
                var modelStatus by remember { mutableStateOf(whisperModelManager.getStatus()) }
                var downloadJob by remember { mutableStateOf<Job?>(null) }
                var downloadProgress by remember { mutableFloatStateOf(0f) }
                var downloadLabel by remember { mutableStateOf<String?>(null) }
                var modelError by remember { mutableStateOf<String?>(null) }
                var pendingEncoderUri by remember { mutableStateOf<android.net.Uri?>(null) }

                val importDecoderLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { decUri ->
                    val encUri = pendingEncoderUri
                    pendingEncoderUri = null
                    if (encUri == null || decUri == null) return@rememberLauncherForActivityResult
                    scope.launch {
                        modelError = null
                        val res = whisperModelManager.importLocalModelBundle(
                            openEncoder = { context.contentResolver.openInputStream(encUri) },
                            openDecoder = { context.contentResolver.openInputStream(decUri) },
                        )
                        if (res.isSuccess) {
                            modelStatus = whisperModelManager.getStatus()
                        } else {
                            modelError = res.exceptionOrNull()?.message ?: "Unable to import local ONNX model."
                        }
                    }
                }
                val importEncoderLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument(),
                ) { encUri ->
                    if (encUri == null) return@rememberLauncherForActivityResult
                    pendingEncoderUri = encUri
                    importDecoderLauncher.launch(arrayOf("*/*"))
                }

                when (val s = modelStatus) {
                    WhisperModelStatus.NotInstalled -> {
                        Text(
                            text = "No offline Whisper model installed (~78 MB download or import local ONNX encoder + decoder). Audio never leaves this device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                            if (downloadJob == null) {
                                Button(onClick = {
                                    modelError = null
                                    downloadJob = scope.launch {
                                        val res = whisperModelManager.downloadOfficialModel { p, msg ->
                                            downloadProgress = p
                                            downloadLabel = msg
                                        }
                                        downloadJob = null
                                        downloadLabel = null
                                        if (res.isSuccess) {
                                            modelStatus = whisperModelManager.getStatus()
                                        } else {
                                            modelError = res.exceptionOrNull()?.message ?: "Model download failed."
                                        }
                                    }
                                }) { Text("Download Model (~78 MB)") }
                                OutlinedButton(onClick = { importEncoderLauncher.launch(arrayOf("*/*")) }) {
                                    Text("Import Local ONNX")
                                }
                            } else {
                                OutlinedButton(onClick = {
                                    downloadJob?.cancel()
                                    downloadJob = null
                                    downloadLabel = null
                                }) { Text("Cancel Download") }
                            }
                        }
                    }
                    is WhisperModelStatus.Installed -> {
                        Text(
                            text = "Installed: ${s.modelName} (${formatByteSize(s.totalBytes)}) · SHA-256 ${if (s.sha256Verified) "Verified" else "Present"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(onClick = {
                            whisperModelManager.removeModel()
                            modelStatus = whisperModelManager.getStatus()
                        }) { Text("Remove Offline Model") }
                    }
                    is WhisperModelStatus.Corrupted -> {
                        Text(s.reason, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = {
                            whisperModelManager.removeModel()
                            modelStatus = whisperModelManager.getStatus()
                        }) { Text("Clean Up Corrupted Model") }
                    }
                }
                if (downloadLabel != null) {
                    LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth())
                    Text(downloadLabel!!, style = MaterialTheme.typography.bodySmall)
                }
                modelError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            HorizontalDivider()

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenBackupRestore,
            ) {
                Column(
                    modifier = Modifier.padding(ChronicleSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    Text(
                        text = "Portable Backup & Recovery",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "Create password-protected .chronicle archives or restore into an empty journal.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Text("About", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Chronicle — Officer's Journal\nPhase 1C (Chapters, Spaces & Early Recovery)\nOffline-first · Zero telemetry · Canonical Markdown",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pendingRetentionChange?.let { (option, affectedCount) ->
        AlertDialog(
            onDismissRequest = { pendingRetentionChange = null },
            title = { Text("Shorten trash retention?") },
            text = {
                Text("$affectedCount trashed entry/entries will immediately become eligible for automatic permanent deletion under the ${option.label} policy.")
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        preferencesRepository.setTrashRetentionDays(option.days)
                        TrashExpiryWorker.syncSchedule(context, option.days)
                        pendingRetentionChange = null
                    }
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRetentionChange = null }) { Text("Cancel") }
            },
        )
    }
}
