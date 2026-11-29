package com.chronicle.journal.feature.lessons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.Lesson
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.repository.LessonRepository
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.RepoResult
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LessonsLibraryScreen(
    lessonRepository: LessonRepository,
    organizationRepository: OrganizationRepository,
    onBack: () -> Unit,
    onOpenSourceEntry: (ChronicleId) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var spaceFilter by remember { mutableStateOf(SpaceFilter.ALL) }
    val lessons by lessonRepository.observeLessons(spaceId = spaceFilter.spaceId, categoryId = null)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var showEditor by remember { mutableStateOf(false) }
    var editingLesson by remember { mutableStateOf<Lesson?>(null) }
    var deletingLesson by remember { mutableStateOf<Lesson?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Lessons Library") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                editingLesson = null
                showEditor = true
            }) { Icon(Icons.Outlined.Add, contentDescription = "New lesson") }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
        ) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    SpaceFilter.entries.forEach { sf ->
                        FilterChip(
                            selected = spaceFilter == sf,
                            onClick = { spaceFilter = sf },
                            label = { Text(sf.label) },
                        )
                    }
                }
            }

            if (lessons.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = ChronicleSpacing.xl), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No lessons saved yet. Create a lesson or extract one from any journal entry.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(lessons, key = { it.id.value }) { lesson ->
                    LessonCard(
                        lesson = lesson,
                        lessonRepository = lessonRepository,
                        onToggleFavorite = {
                            scope.launch { lessonRepository.setFavorite(lesson.id, !lesson.isFavorite) }
                        },
                        onEdit = {
                            editingLesson = lesson
                            showEditor = true
                        },
                        onDelete = { deletingLesson = lesson },
                        onOpenSource = { srcId -> onOpenSourceEntry(srcId) },
                    )
                }
            }
        }
    }

    if (showEditor) {
        LessonEditorDialog(
            existing = editingLesson,
            sourceEntryId = editingLesson?.sourceEntryId,
            sourceRevisionId = editingLesson?.sourceRevisionId,
            initialExcerpt = editingLesson?.sourceExcerpt,
            defaultSpaceId = editingLesson?.spaceId ?: "personal",
            lessonRepository = lessonRepository,
            organizationRepository = organizationRepository,
            onDismiss = { showEditor = false },
            onSaved = { showEditor = false },
        )
    }

    deletingLesson?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingLesson = null },
            title = { Text("Delete lesson '${target.title}'?") },
            text = { Text("Deleting this lesson will not delete its originating journal entry.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        lessonRepository.deleteLesson(target.id)
                        deletingLesson = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deletingLesson = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LessonCard(
    lesson: Lesson,
    lessonRepository: LessonRepository,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenSource: (ChronicleId) -> Unit,
) {
    val tags by lessonRepository.observeTagsForLesson(lesson.id).collectAsStateWithLifecycle(initialValue = emptyList())

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit),
    ) {
        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(lesson.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (lesson.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favourite lesson",
                    )
                }
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Edit lesson") }
                IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete lesson") }
            }
            Text(lesson.description, style = MaterialTheme.typography.bodyMedium)
            lesson.practicalTakeaway?.let {
                Text("Takeaway: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (tags.isNotEmpty()) {
                Text(
                    text = tags.joinToString("  ") { "#${it.name}" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (lesson.sourceEntryId != null) {
                TextButton(onClick = { onOpenSource(lesson.sourceEntryId) }) {
                    Text("Open Source Entry")
                }
            } else if (lesson.sourceExcerpt != null || lesson.sourceRevisionId != null) {
                Text(
                    text = "Source journal entry is unavailable.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LessonEditorDialog(
    existing: Lesson? = null,
    sourceEntryId: ChronicleId?,
    sourceRevisionId: ChronicleId?,
    initialExcerpt: String?,
    defaultSpaceId: String,
    lessonRepository: LessonRepository,
    organizationRepository: OrganizationRepository,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val allTags by organizationRepository.observeTagsWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val allCategories by organizationRepository.observeCategoriesWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val existingTags by (existing?.id?.let { lessonRepository.observeTagsForLesson(it) }
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var title by remember(existing) { mutableStateOf(existing?.title.orEmpty()) }
    var description by remember(existing) { mutableStateOf(existing?.description.orEmpty()) }
    var contextText by remember(existing) { mutableStateOf(existing?.contextText.orEmpty()) }
    var takeaway by remember(existing) { mutableStateOf(existing?.practicalTakeaway.orEmpty()) }
    var excerpt by remember(existing, initialExcerpt) { mutableStateOf(existing?.sourceExcerpt ?: initialExcerpt.orEmpty()) }
    var spaceId by remember(existing) { mutableStateOf(existing?.spaceId ?: defaultSpaceId) }
    var selectedCategoryId by remember(existing) { mutableStateOf(existing?.categoryId) }
    var selectedTagIds by remember(existing, existingTags) {
        mutableStateOf(existingTags.map { it.id }.toSet())
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing != null) "Edit Lesson" else if (sourceEntryId != null) "Extract Lesson" else "New Lesson") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                item {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        listOf("personal" to "Personal", "professional" to "Professional").forEach { (id, label) ->
                            FilterChip(selected = spaceId == id, onClick = { spaceId = id }, label = { Text(label) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Lesson title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Lesson insight") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = takeaway, onValueChange = { takeaway = it }, label = { Text("Practical takeaway (optional)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = contextText, onValueChange = { contextText = it }, label = { Text("Context (optional)") }, modifier = Modifier.fillMaxWidth())
                    if (sourceEntryId != null || excerpt.isNotBlank()) {
                        OutlinedTextField(value = excerpt, onValueChange = { excerpt = it }, label = { Text("Source excerpt (optional)") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    }
                    if (allCategories.isNotEmpty()) {
                        Text("Category", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                            allCategories.forEach { c ->
                                FilterChip(
                                    selected = selectedCategoryId == c.category.id,
                                    onClick = { selectedCategoryId = if (selectedCategoryId == c.category.id) null else c.category.id },
                                    label = { Text(c.category.name) },
                                )
                            }
                        }
                    }
                    if (allTags.isNotEmpty()) {
                        Text("Tags", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                            allTags.forEach { t ->
                                val selected = t.tag.id in selectedTagIds
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedTagIds = if (selected) selectedTagIds - t.tag.id else selectedTagIds + t.tag.id
                                    },
                                    label = { Text("#${t.tag.name}") },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                scope.launch {
                    val res = lessonRepository.saveLesson(
                        existingId = existing?.id,
                        title = title,
                        description = description,
                        contextText = contextText,
                        practicalTakeaway = takeaway,
                        sourceEntryId = sourceEntryId,
                        sourceRevisionId = sourceRevisionId,
                        sourceExcerpt = excerpt,
                        categoryId = selectedCategoryId,
                        spaceId = spaceId,
                        isFavorite = existing?.isFavorite ?: false,
                        tagIds = selectedTagIds.toList(),
                    )
                    when (res) {
                        is RepoResult.Success -> onSaved()
                        is RepoResult.Failure -> errorMsg = res.error.userMessage
                    }
                }
            }) { Text("Save Lesson") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
