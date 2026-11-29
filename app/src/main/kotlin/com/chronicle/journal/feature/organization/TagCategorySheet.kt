package com.chronicle.journal.feature.organization

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.RepoResult
import kotlinx.coroutines.launch

@Composable
fun TagCategoryDialog(
    entryId: ChronicleId,
    selectedCategoryId: ChronicleId?,
    organizationRepository: OrganizationRepository,
    onDismiss: () -> Unit,
) {
    val allTags by organizationRepository.observeTagsWithCounts()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val assignedTags by organizationRepository.observeTagsForEntry(entryId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val allCategories by organizationRepository.observeCategoriesWithCounts()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val scope = rememberCoroutineScope()
    var tagSearch by remember { mutableStateOf("") }
    var newTagName by remember { mutableStateOf("") }
    var newCategoryName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val assignedIds = remember(assignedTags) { assignedTags.mapTo(hashSetOf()) { it.id } }
    val filteredTags = remember(allTags, tagSearch) {
        val q = tagSearch.trim()
        if (q.isEmpty()) allTags else allTags.filter { it.tag.name.contains(q, ignoreCase = true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tags & Category") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }

                Text("Tags", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = tagSearch,
                    onValueChange = { tagSearch = it },
                    label = { Text("Search tags") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (filteredTags.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                    ) {
                        filteredTags.forEach { item ->
                            val isSelected = item.tag.id in assignedIds
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    scope.launch {
                                        organizationRepository.setEntryTag(entryId, item.tag.id, !isSelected)
                                    }
                                },
                                label = { Text(item.tag.name) },
                            )
                        }
                    }
                } else {
                    Text(
                        text = "No matching tags.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        label = { Text("New tag") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(ChronicleSpacing.xs))
                    Button(
                        onClick = {
                            scope.launch {
                                when (val res = organizationRepository.createTag(newTagName)) {
                                    is RepoResult.Success -> {
                                        organizationRepository.setEntryTag(entryId, res.value.id, true)
                                        newTagName = ""
                                        errorMessage = null
                                    }
                                    is RepoResult.Failure -> errorMessage = res.error.userMessage
                                }
                            }
                        },
                    ) { Text("Add") }
                }

                HorizontalDivider()

                Text("Category (optional)", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = {
                            scope.launch { organizationRepository.setEntryCategory(entryId, null) }
                        },
                        label = { Text("None") },
                    )
                    allCategories.forEach { item ->
                        FilterChip(
                            selected = selectedCategoryId == item.category.id,
                            onClick = {
                                scope.launch { organizationRepository.setEntryCategory(entryId, item.category.id) }
                            },
                            label = { Text(item.category.name) },
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        label = { Text("New category") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(ChronicleSpacing.xs))
                    Button(
                        onClick = {
                            scope.launch {
                                when (val res = organizationRepository.createCategory(newCategoryName)) {
                                    is RepoResult.Success -> {
                                        organizationRepository.setEntryCategory(entryId, res.value.id)
                                        newCategoryName = ""
                                        errorMessage = null
                                    }
                                    is RepoResult.Failure -> errorMessage = res.error.userMessage
                                }
                            }
                        },
                    ) { Text("Add") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}
