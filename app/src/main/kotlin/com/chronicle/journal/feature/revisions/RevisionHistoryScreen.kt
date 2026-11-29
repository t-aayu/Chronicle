package com.chronicle.journal.feature.revisions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.EntryRevision
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisionHistoryScreen(
    entryIdRaw: String,
    journalRepository: JournalRepository,
    onBack: () -> Unit,
    onRestored: () -> Unit,
) {
    val entryId = ChronicleId.parseOrNull(entryIdRaw)
    if (entryId == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Invalid entry ID.")
        }
        return
    }

    val revisions by journalRepository.observeRevisions(entryId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val entry by journalRepository.observeEntry(entryId)
        .collectAsStateWithLifecycle(initialValue = null)

    val scope = rememberCoroutineScope()
    var previewingRevision by remember { mutableStateOf<EntryRevision?>(null) }
    var confirmingRestore by remember { mutableStateOf<EntryRevision?>(null) }
    var hasPendingDraft by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(confirmingRestore) {
        if (confirmingRestore != null) {
            hasPendingDraft = journalRepository.getDraftForEntry(entryId) != null
        }
    }

    val formatter = remember {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Revision History") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
        ) {
            errorMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(ChronicleSpacing.sm),
                    )
                }
            }

            if (revisions.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No revisions recorded yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm)) {
                    items(revisions, key = { it.id.value }) { rev ->
                        val isCurrent = entry?.currentRevisionId == rev.id
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ),
                            modifier = Modifier.fillMaxWidth().clickable { previewingRevision = rev },
                        ) {
                            Column(
                                modifier = Modifier.padding(ChronicleSpacing.md),
                                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Revision #${rev.revisionNumber} · ${formatter.format(rev.createdAtUtc)}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    IconButton(onClick = {
                                        scope.launch {
                                            journalRepository.setRevisionPinned(rev.id, !rev.isPinned)
                                        }
                                    }) {
                                        Icon(
                                            imageVector = if (rev.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                            contentDescription = if (rev.isPinned) "Unpin revision" else "Pin revision",
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                                    if (isCurrent) {
                                        AssistChip(onClick = {}, label = { Text("Current") })
                                    }
                                    if (rev.isOriginalPublished) {
                                        AssistChip(onClick = {}, label = { Text("Original") })
                                    }
                                    if (rev.isMigratedBaseline) {
                                        AssistChip(onClick = {}, label = { Text("Baseline") })
                                    }
                                    if (rev.isPinned) {
                                        AssistChip(onClick = {}, label = { Text("Pinned") })
                                    }
                                }

                                Text(rev.displayTitle, style = MaterialTheme.typography.titleMedium)
                                val preview = rev.markdownSnapshot.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
                                if (!preview.isNullOrBlank()) {
                                    Text(
                                        text = preview,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewingRevision?.let { rev ->
        val isCurrent = entry?.currentRevisionId == rev.id
        AlertDialog(
            onDismissRequest = { previewingRevision = null },
            title = { Text("Revision #${rev.revisionNumber}: ${rev.displayTitle}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    Text(
                        text = "${rev.occurredDateSnapshot} · ${rev.entryTypeSnapshot.displayName}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(rev.markdownSnapshot, style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {
                if (!isCurrent) {
                    Button(onClick = {
                        previewingRevision = null
                        confirmingRestore = rev
                    }) {
                        Icon(Icons.Outlined.Restore, contentDescription = null)
                        Spacer(Modifier.width(ChronicleSpacing.xxs))
                        Text("Restore")
                    }
                } else {
                    TextButton(onClick = { previewingRevision = null }) { Text("Close") }
                }
            },
            dismissButton = {
                if (!isCurrent) {
                    TextButton(onClick = { previewingRevision = null }) { Text("Close") }
                }
            },
        )
    }

    confirmingRestore?.let { rev ->
        AlertDialog(
            onDismissRequest = { confirmingRestore = null },
            title = { Text("Restore Revision #${rev.revisionNumber}?") },
            text = {
                val baseMsg = "This will create a new published revision with the content of Revision #${rev.revisionNumber}. All existing revision history will be preserved."
                val draftMsg = if (hasPendingDraft) {
                    "\n\nWarning: You have an unpublished edit draft for this entry. Restoring will discard that draft."
                } else ""
                Text(baseMsg + draftMsg)
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        when (val res = journalRepository.restoreRevision(entryId, rev.id, discardPendingDraft = hasPendingDraft)) {
                            is RepoResult.Success -> {
                                confirmingRestore = null
                                onRestored()
                            }
                            is RepoResult.Failure -> {
                                confirmingRestore = null
                                errorMessage = res.error.userMessage
                            }
                        }
                    }
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRestore = null }) { Text("Cancel") }
            },
        )
    }
}
