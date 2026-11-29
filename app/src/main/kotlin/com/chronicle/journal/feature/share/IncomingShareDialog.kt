package com.chronicle.journal.feature.share

import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.share.IncomingSharePayload
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncomingShareDialog(
    payload: IncomingSharePayload,
    journalRepository: JournalRepository,
    attachmentRepository: AttachmentRepository,
    clockProvider: ClockProvider,
    onDismiss: () -> Unit,
    onOpenDraft: (ChronicleId) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val entries by journalRepository.observeAllPublished(spaceId = null)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var attachToExisting by remember { mutableStateOf(false) }
    var selectedExisting by remember { mutableStateOf<JournalEntry?>(null) }
    var selectedType by remember { mutableStateOf(EntryType.DAILY_JOURNAL) }
    var selectedSpace by remember { mutableStateOf("personal") }
    var editableText by remember(payload) {
        mutableStateOf(
            listOfNotNull(payload.sharedSubject, payload.sharedText)
                .joinToString("\n\n"),
        )
    }
    var isImporting by remember { mutableStateOf(false) }
    var statusErrors by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = { if (!isImporting) onDismiss() },
        title = { Text("Import Shared Content") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                payload.rejectedReason?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    FilterChip(
                        selected = !attachToExisting,
                        onClick = { attachToExisting = false },
                        label = { Text("New Entry") },
                    )
                    FilterChip(
                        selected = attachToExisting,
                        onClick = { attachToExisting = true },
                        label = { Text("Existing Entry") },
                    )
                }

                if (!attachToExisting) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        listOf("personal" to "Personal", "professional" to "Professional").forEach { (id, label) ->
                            FilterChip(
                                selected = selectedSpace == id,
                                onClick = { selectedSpace = id },
                                label = { Text(label) },
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        listOf(
                            EntryType.DAILY_JOURNAL,
                            EntryType.PROFESSIONAL_REFLECTION,
                            EntryType.PHOTO_JOURNAL,
                            EntryType.VOICE_JOURNAL,
                        ).forEach { t ->
                            FilterChip(
                                selected = selectedType == t,
                                onClick = { selectedType = t },
                                label = { Text(t.displayName) },
                            )
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp)) {
                        items(entries.take(20), key = { it.id.value }) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedExisting = entry }
                                    .padding(vertical = ChronicleSpacing.xxs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = selectedExisting?.id == entry.id, onClick = { selectedExisting = entry })
                                Text("${entry.occurredDate} · ${entry.displayTitle}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (editableText.isNotBlank() || payload.mediaUris.isEmpty()) {
                    OutlinedTextField(
                        value = editableText,
                        onValueChange = { editableText = it },
                        label = { Text("Shared text (opens as draft)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                    )
                }

                if (payload.mediaUris.isNotEmpty()) {
                    Text(
                        text = "${payload.mediaUris.size} media item(s) ready to encrypt & import.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (isImporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                statusErrors.forEach { err ->
                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isImporting && (!attachToExisting || selectedExisting != null),
                onClick = {
                    isImporting = true
                    statusErrors = emptyList()
                    scope.launch {
                        val existing = if (attachToExisting) selectedExisting else null
                        val existingDraft = existing?.let { journalRepository.getDraftForEntry(it.id) }
                        val targetDraftId = existingDraft?.id ?: ChronicleId.random()

                        val mergedBody = when {
                            existing != null -> {
                                val base = existingDraft?.markdownBody ?: existing.markdownBody
                                if (editableText.isNotBlank()) "$base\n\n$editableText" else base
                            }
                            else -> editableText
                        }

                        val draftRes = journalRepository.saveDraft(
                            SaveDraftRequest(
                                draftId = targetDraftId,
                                entryId = existing?.id,
                                title = existingDraft?.title ?: existing?.title ?: payload.sharedSubject,
                                markdownBody = mergedBody,
                                entryType = existing?.entryType ?: selectedType,
                                spaceId = existing?.spaceId ?: selectedSpace,
                                occurredDate = existing?.occurredDate ?: clockProvider.todayLocalDate(),
                                occurredTime = existing?.occurredTime,
                                occurredZoneId = existing?.occurredZoneId ?: clockProvider.zoneId,
                                templateId = existing?.templateId,
                                templateVersion = existing?.templateVersion,
                            ),
                        )

                        if (draftRes is RepoResult.Failure) {
                            isImporting = false
                            statusErrors = listOf(draftRes.error.userMessage)
                            return@launch
                        }

                        if (existing != null) {
                            attachmentRepository.ensureDraftAttachmentsInitialized(targetDraftId, existing.id)
                        }

                        val failures = mutableListOf<String>()
                        payload.mediaUris.forEach { item ->
                            val mime = (context.contentResolver.getType(item.uri) ?: item.declaredMimeType)?.lowercase()
                            val fileName = queryDisplayName(context.contentResolver, item.uri)
                            val res = when {
                                mime?.startsWith("image/") == true ->
                                    attachmentRepository.importPhotoToDraft(
                                        targetDraftId,
                                        { context.contentResolver.openInputStream(item.uri) },
                                        mime,
                                        fileName,
                                    )
                                mime?.startsWith("audio/") == true ->
                                    attachmentRepository.importAudioToDraft(
                                        targetDraftId,
                                        { context.contentResolver.openInputStream(item.uri) },
                                        mime,
                                        fileName,
                                        null,
                                        null,
                                        null,
                                    )
                                else ->
                                    attachmentRepository.importDocumentToDraft(
                                        targetDraftId,
                                        { context.contentResolver.openInputStream(item.uri) },
                                        mime,
                                        fileName,
                                    )
                            }
                            if (res is RepoResult.Failure) {
                                failures.add("${fileName ?: "Item"}: ${res.error.userMessage}")
                            }
                        }

                        isImporting = false
                        if (failures.isNotEmpty() && editableText.isBlank() && failures.size == payload.mediaUris.size) {
                            statusErrors = failures
                        } else {
                            onOpenDraft(targetDraftId)
                        }
                    }
                },
            ) { Text("Import to Draft") }
        },
        dismissButton = {
            TextButton(enabled = !isImporting, onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun queryDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? =
    runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
