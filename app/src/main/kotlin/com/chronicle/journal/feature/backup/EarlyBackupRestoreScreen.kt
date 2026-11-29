package com.chronicle.journal.feature.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.chronicle.journal.core.backup.BackupOperationResult
import com.chronicle.journal.core.backup.EarlyBackupRestoreManager
import com.chronicle.journal.core.backup.RestorePreview
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EarlyBackupRestoreScreen(
    manager: EarlyBackupRestoreManager,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var backupPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var restorePassword by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<RestorePreview?>(null) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            errorMessage = null
            statusMessage = null
            val res = manager.createVerifiedBackup(
                password = backupPassword.toCharArray(),
                openDestinationStream = { context.contentResolver.openOutputStream(uri) },
            )
            isBusy = false
            when (res) {
                is BackupOperationResult.Success -> {
                    val s = res.value
                    statusMessage = "Verified backup created (${s.entryCount} entries, ${s.revisionCount} revisions, ${s.chapterCount} chapters, ${s.attachmentCount} covers, ${s.archiveByteSize} bytes)."
                    backupPassword = ""
                    confirmPassword = ""
                }
                is BackupOperationResult.Failure -> errorMessage = res.error.userMessage
            }
        }
    }

    val openRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            isBusy = true
            errorMessage = null
            statusMessage = null
            val res = manager.inspectBackup(
                openSourceStream = { context.contentResolver.openInputStream(uri) },
                password = restorePassword.toCharArray(),
            )
            isBusy = false
            when (res) {
                is BackupOperationResult.Success -> pendingRestorePreview = res.value
                is BackupOperationResult.Failure -> errorMessage = res.error.userMessage
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Portable Backup & Recovery") },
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
            if (isBusy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(ChronicleSpacing.sm))
                    Text("Processing encrypted .chronicle archive...")
                }
            }

            errorMessage?.let { msg ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(ChronicleSpacing.sm))
                }
            }
            statusMessage?.let { msg ->
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                    Text(msg, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(ChronicleSpacing.sm))
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm)) {
                    Text("Create Portable Backup (.chronicle)", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Password-protected and recoverable on any Android device without the original Keystore. Remember your password—it cannot be reset.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = backupPassword,
                        onValueChange = { backupPassword = it },
                        label = { Text("Backup password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirm backup password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = !isBusy,
                        onClick = {
                            if (backupPassword.isEmpty() || backupPassword != confirmPassword) {
                                errorMessage = "Passwords must match and cannot be empty."
                            } else {
                                errorMessage = null
                                createBackupLauncher.launch("chronicle-backup.chronicle")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Select Destination & Create Backup") }
                }
            }

            HorizontalDivider()

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm)) {
                    Text("Early Recovery (Empty Journal Only)", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Restores a verified .chronicle archive into an empty installation and re-encrypts it with this device's keys. Merge restoration for non-empty journals arrives in Phase 6B.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = restorePassword,
                        onValueChange = { restorePassword = it },
                        label = { Text("Archive password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        enabled = !isBusy,
                        onClick = {
                            if (restorePassword.isEmpty()) {
                                errorMessage = "Enter the backup archive password."
                            } else {
                                errorMessage = null
                                openRestoreLauncher.launch(arrayOf("*/*"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Select .chronicle Archive") }
                }
            }
        }
    }

    pendingRestorePreview?.let { preview ->
        val counts = preview.manifest.entityCounts
        AlertDialog(
            onDismissRequest = {
                preview.stagedArchiveFile.delete()
                pendingRestorePreview = null
            },
            title = { Text("Verified Archive Preview") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    Text("Entries: ${counts["entries"] ?: 0} · Revisions: ${counts["revisions"] ?: 0}")
                    Text("Chapters: ${counts["chapters"] ?: 0} · Collections: ${counts["collections"] ?: 0}")
                    Text("Templates: ${counts["templates"] ?: 0} · Covers: ${preview.manifest.attachmentCount}")
                    if (!preview.isDestinationEmpty) {
                        Text(
                            text = "This journal already contains records. Early recovery cannot overwrite or merge into a non-empty journal (merge restoration arrives in Phase 6B).",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                if (preview.isDestinationEmpty) {
                    Button(onClick = {
                        scope.launch {
                            isBusy = true
                            val res = manager.restoreIntoEmptyJournal(
                                stagedArchiveFile = preview.stagedArchiveFile,
                                password = restorePassword.toCharArray(),
                            )
                            isBusy = false
                            pendingRestorePreview = null
                            restorePassword = ""
                            when (res) {
                                is BackupOperationResult.Success -> {
                                    statusMessage = "Restored ${res.value.entryCount} entries, ${res.value.chapterCount} chapters, and ${res.value.attachmentCount} covers."
                                }
                                is BackupOperationResult.Failure -> errorMessage = res.error.userMessage
                            }
                        }
                    }) { Text("Restore") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    preview.stagedArchiveFile.delete()
                    pendingRestorePreview = null
                }) { Text("Close") }
            },
        )
    }
}
