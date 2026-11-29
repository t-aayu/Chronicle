package com.chronicle.journal.feature.organization

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.CollectionRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SpaceRepository
import kotlinx.coroutines.launch

@Composable
fun EntrySpaceChaptersCollectionsDialog(
    entryId: ChronicleId,
    currentSpaceId: String,
    spaceRepository: SpaceRepository,
    journalRepository: JournalRepository,
    chapterRepository: ChapterRepository,
    collectionRepository: CollectionRepository,
    onDismiss: () -> Unit,
) {
    val spaces by spaceRepository.observeSpaces().collectAsStateWithLifecycle(initialValue = emptyList())
    val allChapters by chapterRepository.observeChaptersWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val assignedChapters by chapterRepository.observeChaptersForEntry(entryId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allCollections by collectionRepository.observeCollectionsWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val assignedCollections by collectionRepository.observeCollectionsForEntry(entryId).collectAsStateWithLifecycle(initialValue = emptyList())

    val scope = rememberCoroutineScope()
    var newCollectionTitle by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val assignedChapterIds = remember(assignedChapters) { assignedChapters.mapTo(hashSetOf()) { it.id } }
    val assignedCollectionIds = remember(assignedCollections) { assignedCollections.mapTo(hashSetOf()) { it.id } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Space, Chapters & Collections") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                Text("Journal Space", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    spaces.forEach { space ->
                        FilterChip(
                            selected = currentSpaceId == space.id,
                            onClick = { scope.launch { journalRepository.moveEntryToSpace(entryId, space.id) } },
                            label = { Text(space.name) },
                        )
                    }
                }
                if (currentSpaceId == "professional") {
                    Text(
                        text = "Reminder: Professional space is for personal learning reflections only. Never store confidential government records.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider()

                Text("Chapters (overlapping allowed)", style = MaterialTheme.typography.titleMedium)
                if (allChapters.isEmpty()) {
                    Text("No chapters created yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                    ) {
                        allChapters.forEach { item ->
                            val selected = item.chapter.id in assignedChapterIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    scope.launch { chapterRepository.setEntryChapter(entryId, item.chapter.id, !selected) }
                                },
                                label = { Text(item.chapter.title) },
                            )
                        }
                    }
                }

                HorizontalDivider()

                Text("Collections", style = MaterialTheme.typography.titleMedium)
                if (allCollections.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                    ) {
                        allCollections.forEach { item ->
                            val selected = item.collection.id in assignedCollectionIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    scope.launch { collectionRepository.setEntryCollection(entryId, item.collection.id, !selected) }
                                },
                                label = { Text(item.collection.title) },
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newCollectionTitle,
                        onValueChange = { newCollectionTitle = it },
                        label = { Text("New collection") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(ChronicleSpacing.xs))
                    Button(onClick = {
                        scope.launch {
                            when (val res = collectionRepository.createCollection(newCollectionTitle, "")) {
                                is RepoResult.Success -> {
                                    collectionRepository.setEntryCollection(entryId, res.value.id, true)
                                    newCollectionTitle = ""
                                    errorMsg = null
                                }
                                is RepoResult.Failure -> errorMsg = res.error.userMessage
                            }
                        }
                    }) { Text("Add") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}
