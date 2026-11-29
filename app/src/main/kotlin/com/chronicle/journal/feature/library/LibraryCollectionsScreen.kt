package com.chronicle.journal.feature.library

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.CategoryWithCount
import com.chronicle.journal.domain.model.CollectionWithCount
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.TagWithCount
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.CollectionRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryCollectionScreen(
    title: String,
    emptyMessage: String,
    entriesFlow: Flow<List<JournalEntry>>,
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    val entries by entriesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(title) },
            )
        },
    ) { innerPadding ->
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg), contentAlignment = Alignment.Center) {
                Text(emptyMessage, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(entries, key = { it.id.value }) { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(entry.id) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${entry.occurredDate} · ${entry.entryType.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (entry.status == EntryStatus.ARCHIVED) {
                                    AssistChip(onClick = {}, label = { Text("Archived") })
                                }
                            }
                            Text(entry.displayTitle, style = MaterialTheme.typography.titleLarge)
                            val preview = entry.markdownBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
                            if (!preview.isNullOrBlank()) {
                                Text(preview, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsLibraryScreen(
    organizationRepository: OrganizationRepository,
    onBack: () -> Unit,
    onOpenTag: (ChronicleId, String) -> Unit,
) {
    val tags by organizationRepository.observeTagsWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<TagWithCount?>(null) }
    var deleting by remember { mutableStateOf<TagWithCount?>(null) }
    var inputText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Tags") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                inputText = ""
                errorMsg = null
                showCreate = true
            }) { Icon(Icons.Outlined.Add, contentDescription = "New tag") }
        },
    ) { innerPadding ->
        if (tags.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg), contentAlignment = Alignment.Center) {
                Text("No tags yet.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(tags, key = { it.tag.id.value }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenTag(item.tag.id, item.tag.name) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(ChronicleSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.tag.name, style = MaterialTheme.typography.titleMedium)
                                Text("${item.entryCount} entries", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = {
                                inputText = item.tag.name
                                errorMsg = null
                                renaming = item
                            }) { Icon(Icons.Outlined.Edit, contentDescription = "Rename tag") }
                            IconButton(onClick = { deleting = item }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete tag")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || renaming != null) {
        val target = renaming
        AlertDialog(
            onDismissRequest = { showCreate = false; renaming = null },
            title = { Text(if (target == null) "New Tag" else "Rename Tag") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(value = inputText, onValueChange = { inputText = it }, label = { Text("Tag name") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val res = if (target == null) {
                            organizationRepository.createTag(inputText)
                        } else {
                            organizationRepository.renameTag(target.tag.id, inputText)
                        }
                        when (res) {
                            is RepoResult.Success -> { showCreate = false; renaming = null; errorMsg = null }
                            is RepoResult.Failure -> errorMsg = res.error.userMessage
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false; renaming = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete tag '${item.tag.name}'?") },
            text = { Text("This removes the tag from ${item.entryCount} journal entries without deleting the entries themselves.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        organizationRepository.deleteTag(item.tag.id)
                        deleting = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesLibraryScreen(
    organizationRepository: OrganizationRepository,
    onBack: () -> Unit,
    onOpenCategory: (ChronicleId, String) -> Unit,
) {
    val categories by organizationRepository.observeCategoriesWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<CategoryWithCount?>(null) }
    var deleting by remember { mutableStateOf<CategoryWithCount?>(null) }
    var inputText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Categories") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                inputText = ""
                errorMsg = null
                showCreate = true
            }) { Icon(Icons.Outlined.Add, contentDescription = "New category") }
        },
    ) { innerPadding ->
        if (categories.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg), contentAlignment = Alignment.Center) {
                Text("No categories yet.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(categories, key = { it.category.id.value }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenCategory(item.category.id, item.category.name) },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(ChronicleSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.category.name, style = MaterialTheme.typography.titleMedium)
                                Text("${item.entryCount} entries", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = {
                                inputText = item.category.name
                                errorMsg = null
                                renaming = item
                            }) { Icon(Icons.Outlined.Edit, contentDescription = "Rename category") }
                            IconButton(onClick = { deleting = item }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete category")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || renaming != null) {
        val target = renaming
        AlertDialog(
            onDismissRequest = { showCreate = false; renaming = null },
            title = { Text(if (target == null) "New Category" else "Rename Category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(value = inputText, onValueChange = { inputText = it }, label = { Text("Category name") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val res = if (target == null) {
                            organizationRepository.createCategory(inputText)
                        } else {
                            organizationRepository.renameCategory(target.category.id, inputText)
                        }
                        when (res) {
                            is RepoResult.Success -> { showCreate = false; renaming = null; errorMsg = null }
                            is RepoResult.Failure -> errorMsg = res.error.userMessage
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false; renaming = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete category '${item.category.name}'?") },
            text = { Text("This clears the category from ${item.entryCount} journal entries without deleting the entries themselves.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        organizationRepository.deleteCategory(item.category.id)
                        deleting = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(
    journalRepository: JournalRepository,
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    val archived by journalRepository.observeArchived().collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Archive") },
            )
        },
    ) { innerPadding ->
        if (archived.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg), contentAlignment = Alignment.Center) {
                Text("No archived entries. Archived entries are kept indefinitely.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(archived, key = { it.id.value }) { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(entry.id) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                            Text("${entry.occurredDate} · ${entry.entryType.displayName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(entry.displayTitle, style = MaterialTheme.typography.titleLarge)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { scope.launch { journalRepository.unarchiveEntry(entry.id) } }) {
                                    Icon(Icons.Outlined.Unarchive, contentDescription = null)
                                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                                    Text("Unarchive")
                                }
                                TextButton(onClick = { scope.launch { journalRepository.moveToTrash(entry.id) } }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                                    Text("Trash")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    journalRepository: JournalRepository,
    preferencesRepository: PreferencesRepository,
    clockProvider: ClockProvider,
    onBack: () -> Unit,
) {
    val trashed by journalRepository.observeTrashed().collectAsStateWithLifecycle(initialValue = emptyList())
    val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
    val scope = rememberCoroutineScope()

    var previewEntry by remember { mutableStateOf<JournalEntry?>(null) }
    var confirmingDelete by remember { mutableStateOf<JournalEntry?>(null) }
    var confirmingEmptyTrash by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Trash") },
                actions = {
                    if (trashed.isNotEmpty()) {
                        TextButton(onClick = { confirmingEmptyTrash = true }) { Text("Empty") }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (trashed.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg), contentAlignment = Alignment.Center) {
                Text("Trash is empty.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(trashed, key = { it.id.value }) { entry ->
                    val retentionDays = prefs.trashRetentionDays
                    val remainingLabel = if (retentionDays == null || entry.deletedAtUtc == null) {
                        "Manual deletion only"
                    } else {
                        val elapsedDays = ChronoUnit.DAYS.between(entry.deletedAtUtc, clockProvider.nowInstant()).coerceAtLeast(0)
                        val remaining = (retentionDays - elapsedDays).coerceAtLeast(0)
                        "Eligible for auto-delete in $remaining day(s)"
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { previewEntry = entry },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                            Text(entry.displayTitle, style = MaterialTheme.typography.titleLarge)
                            Text(remainingLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { scope.launch { journalRepository.restoreFromTrash(entry.id) } }) {
                                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = null)
                                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                                    Text("Restore")
                                }
                                TextButton(onClick = { confirmingDelete = entry }) {
                                    Icon(Icons.Outlined.DeleteForever, contentDescription = null)
                                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                                    Text("Delete permanently")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { previewEntry = null },
            title = { Text("${entry.displayTitle} (Read-only)") },
            text = { Text(entry.markdownBody) },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        journalRepository.restoreFromTrash(entry.id)
                        previewEntry = null
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { previewEntry = null }) { Text("Close") } },
        )
    }

    confirmingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmingDelete = null },
            title = { Text("Permanently delete entry?") },
            text = {
                Text("'${entry.displayTitle}' and its revision history will be permanently deleted from this journal. Older exported backups are unaffected.")
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        journalRepository.permanentlyDeleteEntry(entry.id)
                        confirmingDelete = null
                    }
                }) { Text("Delete permanently") }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = null }) { Text("Cancel") } },
        )
    }

    if (confirmingEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmingEmptyTrash = false },
            title = { Text("Empty Trash?") },
            text = {
                Text("This will permanently delete ${trashed.size} entry/entries and their revision histories. This action cannot be undone.")
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        journalRepository.emptyTrash()
                        confirmingEmptyTrash = false
                    }
                }) { Text("Empty Trash") }
            },
            dismissButton = { TextButton(onClick = { confirmingEmptyTrash = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionsLibraryScreen(
    collectionRepository: CollectionRepository,
    onBack: () -> Unit,
    onOpenCollection: (ChronicleId, String) -> Unit,
) {
    val collections by collectionRepository.observeCollectionsWithCounts()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    var showCreate by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CollectionWithCount?>(null) }
    var deleting by remember { mutableStateOf<CollectionWithCount?>(null) }
    var titleInput by remember { mutableStateOf("") }
    var descInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Collections") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                titleInput = ""
                descInput = ""
                errorMsg = null
                showCreate = true
            }) { Icon(Icons.Outlined.Add, contentDescription = "New collection") }
        },
    ) { innerPadding ->
        if (collections.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No collections yet. Group entries into flat thematic collections.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(collections, key = { it.collection.id.value }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable {
                            onOpenCollection(item.collection.id, item.collection.title)
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(ChronicleSpacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.collection.title, style = MaterialTheme.typography.titleMedium)
                                if (item.collection.description.isNotBlank()) {
                                    Text(
                                        text = item.collection.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = "${item.entryCount} entries",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                titleInput = item.collection.title
                                descInput = item.collection.description
                                errorMsg = null
                                editing = item
                            }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit collection") }
                            IconButton(onClick = { deleting = item }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete collection")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editing != null) {
        val target = editing
        AlertDialog(
            onDismissRequest = { showCreate = false; editing = null },
            title = { Text(if (target == null) "New Collection" else "Edit Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Collection title") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = descInput,
                        onValueChange = { descInput = it },
                        label = { Text("Description (optional)") },
                        maxLines = 3,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val res = if (target == null) {
                            collectionRepository.createCollection(titleInput, descInput)
                        } else {
                            collectionRepository.updateCollection(target.collection.id, titleInput, descInput)
                        }
                        when (res) {
                            is RepoResult.Success -> { showCreate = false; editing = null; errorMsg = null }
                            is RepoResult.Failure -> errorMsg = res.error.userMessage
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false; editing = null }) { Text("Cancel") } },
        )
    }

    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete collection '${item.collection.title}'?") },
            text = { Text("This removes the collection without deleting any of its ${item.entryCount} journal entries.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        collectionRepository.deleteCollection(item.collection.id)
                        deleting = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
