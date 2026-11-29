package com.chronicle.journal.feature.templates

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalTemplate
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.TemplateRepository
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesScreen(
    templateRepository: TemplateRepository,
    onBack: () -> Unit,
    onUseTemplate: (ChronicleId) -> Unit,
) {
    val templates by templateRepository.observeTemplates().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var editingTemplate by remember { mutableStateOf<JournalTemplate?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var deletingTemplate by remember { mutableStateOf<JournalTemplate?>(null) }
    var previewingTemplate by remember { mutableStateOf<JournalTemplate?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Custom Templates") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                errorMessage = null
                showCreateDialog = true
            }) {
                Icon(Icons.Outlined.Add, contentDescription = "Create template")
            }
        },
    ) { innerPadding ->
        if (templates.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No custom templates yet. Tap + to create a reusable template.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(templates, key = { it.id.value }) { template ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(ChronicleSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                        ) {
                            Text(template.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "${template.defaultEntryType.displayName} · v${template.latestVersion}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (template.markdownContent.isNotBlank()) {
                                Text(
                                    text = template.markdownContent.take(120),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = { previewingTemplate = template }) { Text("Preview") }
                                IconButton(onClick = {
                                    errorMessage = null
                                    editingTemplate = template
                                }) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Edit template")
                                }
                                IconButton(onClick = { deletingTemplate = template }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete template")
                                }
                                Spacer(Modifier.width(ChronicleSpacing.xs))
                                Button(onClick = { onUseTemplate(template.id) }) {
                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                                    Text("Use")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingTemplate != null) {
        val target = editingTemplate
        TemplateEditorDialog(
            initial = target,
            errorMessage = errorMessage,
            onDismiss = {
                showCreateDialog = false
                editingTemplate = null
                errorMessage = null
            },
            onSave = { name, type, body, prompts ->
                scope.launch {
                    val result = if (target == null) {
                        templateRepository.createTemplate(name, type, body, prompts)
                    } else {
                        templateRepository.updateTemplate(target.id, name, type, body, prompts)
                    }
                    when (result) {
                        is RepoResult.Success -> {
                            showCreateDialog = false
                            editingTemplate = null
                            errorMessage = null
                        }
                        is RepoResult.Failure -> errorMessage = result.error.userMessage
                    }
                }
            },
        )
    }

    previewingTemplate?.let { template ->
        AlertDialog(
            onDismissRequest = { previewingTemplate = null },
            title = { Text(template.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    Text(
                        text = "Type: ${template.defaultEntryType.displayName} (v${template.latestVersion})",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    if (template.markdownContent.isNotBlank()) {
                        Text(template.markdownContent, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (template.prompts.isNotEmpty()) {
                        Text("Prompts:", style = MaterialTheme.typography.titleMedium)
                        template.prompts.forEach { p -> Text("• $p", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    previewingTemplate = null
                    onUseTemplate(template.id)
                }) { Text("Use template") }
            },
            dismissButton = {
                TextButton(onClick = { previewingTemplate = null }) { Text("Close") }
            },
        )
    }

    deletingTemplate?.let { template ->
        AlertDialog(
            onDismissRequest = { deletingTemplate = null },
            title = { Text("Delete template?") },
            text = {
                Text("Deleting '${template.name}' will not modify or delete any existing journal entries created from it.")
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        templateRepository.deleteTemplate(template.id)
                        deletingTemplate = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletingTemplate = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun TemplateEditorDialog(
    initial: JournalTemplate?,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (String, EntryType, String, List<String>) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var entryType by remember { mutableStateOf(initial?.defaultEntryType ?: EntryType.DAILY_JOURNAL) }
    var body by remember { mutableStateOf(initial?.markdownContent.orEmpty()) }
    var promptsText by remember { mutableStateOf(initial?.prompts?.joinToString("\n").orEmpty()) }
    var showTypeMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Template" else "Edit Template") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Template name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box {
                    OutlinedButton(onClick = { showTypeMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Default type: ${entryType.displayName}")
                    }
                    DropdownMenu(expanded = showTypeMenu, onDismissRequest = { showTypeMenu = false }) {
                        EntryType.entries.forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.displayName) },
                                onClick = {
                                    entryType = type
                                    showTypeMenu = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Markdown template content") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = promptsText,
                    onValueChange = { promptsText = it },
                    label = { Text("Section prompts (one per line)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val prompts = promptsText.lines().map { it.trim() }.filter { it.isNotEmpty() }
                onSave(name, entryType, body, prompts)
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
