package com.chronicle.journal.feature.chapters

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.ChapterWithCount
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private enum class ChapterTimeFilter(val label: String) {
    ALL("All"),
    ONGOING("Ongoing"),
    PAST("Past"),
    UPCOMING("Upcoming"),
}

@Composable
fun ChaptersTab(
    chapterRepository: ChapterRepository,
    clockProvider: ClockProvider,
    onOpenChapter: (ChronicleId) -> Unit,
) {
    val chapters by chapterRepository.observeChaptersWithCounts()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val today = clockProvider.todayLocalDate()
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf(ChapterTimeFilter.ALL) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val filtered = remember(chapters, filter, today) {
        when (filter) {
            ChapterTimeFilter.ALL -> chapters
            ChapterTimeFilter.ONGOING -> chapters.filter {
                val c = it.chapter
                !c.startDate.isAfter(today) && (c.endDate == null || !c.endDate.isBefore(today))
            }
            ChapterTimeFilter.PAST -> chapters.filter {
                it.chapter.endDate != null && it.chapter.endDate.isBefore(today)
            }
            ChapterTimeFilter.UPCOMING -> chapters.filter {
                it.chapter.startDate.isAfter(today)
            }
        }
    }

    val titleById = remember(chapters) { chapters.associate { it.chapter.id to it.chapter.title } }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(ChronicleSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Chapters", style = MaterialTheme.typography.headlineMedium)
                Button(onClick = { errorMsg = null; showCreateDialog = true }) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                    Text("New")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
            ) {
                ChapterTimeFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md)) {
                        Text("No life chapters yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Create overlapping chapters or subchapters to organise your journey.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.chapter.id.value }) { item ->
                ChapterSummaryCard(
                    item = item,
                    parentTitle = item.chapter.parentChapterId?.let { titleById[it] },
                    chapterRepository = chapterRepository,
                    onClick = { onOpenChapter(item.chapter.id) },
                )
            }
        }
    }

    if (showCreateDialog) {
        ChapterEditorDialog(
            initial = null,
            allChapters = chapters.map { it.chapter },
            defaultStartDate = today,
            errorMessage = errorMsg,
            onDismiss = { showCreateDialog = false },
            onSave = { title, desc, start, end, parentId ->
                scope.launch {
                    when (val res = chapterRepository.createChapter(title, desc, start, end, parentId)) {
                        is RepoResult.Success -> showCreateDialog = false
                        is RepoResult.Failure -> errorMsg = res.error.userMessage
                    }
                }
            },
        )
    }
}

@Composable
private fun ChapterSummaryCard(
    item: ChapterWithCount,
    parentTitle: String?,
    chapterRepository: ChapterRepository,
    onClick: () -> Unit,
) {
    val c = item.chapter
    var thumbBytes by remember(c.coverAttachmentId) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(c.coverAttachmentId) {
        thumbBytes = c.coverAttachmentId?.let { attId ->
            chapterRepository.getCoverAttachment(attId)?.let { chapterRepository.readCoverThumbnailBytes(it) }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(ChronicleSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            thumbBytes?.let { bytes ->
                val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Chapter cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.small),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                val range = "${c.startDate} – ${c.endDate?.toString() ?: "Ongoing"}"
                Text(
                    text = if (parentTitle != null) "$parentTitle › $range" else range,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(c.title, style = MaterialTheme.typography.titleLarge)
                if (c.description.isNotBlank()) {
                    Text(
                        text = c.description.take(100),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "${item.entryCount} entry/entries",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterDetailScreen(
    chapterIdRaw: String,
    chapterRepository: ChapterRepository,
    journalRepository: JournalRepository,
    searchAndAnalyticsRepository: com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository? = null,
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
    onNewEntryInChapter: (ChronicleId) -> Unit,
    onOpenSubchapter: (ChronicleId) -> Unit,
) {
    val chapterId = ChronicleId.parseOrNull(chapterIdRaw) ?: return
    val chapter by chapterRepository.observeChapter(chapterId).collectAsStateWithLifecycle(initialValue = null)
    val allChapters by chapterRepository.observeChaptersWithCounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val subchapters by chapterRepository.observeSubchapters(chapterId).collectAsStateWithLifecycle(initialValue = emptyList())
    val entries by journalRepository.observeByChapter(chapterId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allPublished by journalRepository.observeAllPublished().collectAsStateWithLifecycle(initialValue = emptyList())

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var coverBytes by remember { mutableStateOf<ByteArray?>(null) }
    var coverError by remember { mutableStateOf<String?>(null) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showManageEntriesDialog by remember { mutableStateOf(false) }
    var showAddSubchapterDialog by remember { mutableStateOf(false) }
    var editError by remember { mutableStateOf<String?>(null) }
    var chapterStats by remember { mutableStateOf<com.chronicle.journal.domain.model.ChapterStatistics?>(null) }

    LaunchedEffect(chapterId, entries.size, subchapters.size) {
        chapterStats = searchAndAnalyticsRepository?.getChapterStatistics(chapterId, includeDescendants = true)
    }

    LaunchedEffect(chapter?.coverAttachmentId) {
        val attId = chapter?.coverAttachmentId
        coverBytes = if (attId != null) {
            chapterRepository.getCoverAttachment(attId)?.let { chapterRepository.readCoverThumbnailBytes(it) }
        } else null
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = chapterRepository.setChapterCover(
                    chapterId = chapterId,
                    openInputStream = { context.contentResolver.openInputStream(uri) },
                    declaredMimeType = context.contentResolver.getType(uri),
                )
                coverError = (res as? RepoResult.Failure)?.error?.userMessage
            }
        }
    }

    val safFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = chapterRepository.setChapterCover(
                    chapterId = chapterId,
                    openInputStream = { context.contentResolver.openInputStream(uri) },
                    declaredMimeType = context.contentResolver.getType(uri),
                )
                coverError = (res as? RepoResult.Failure)?.error?.userMessage
            }
        }
    }

    val currentChapter = chapter
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(currentChapter?.title ?: "Chapter") },
                actions = {
                    if (currentChapter != null) {
                        IconButton(onClick = { editError = null; showEditDialog = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit chapter")
                        }
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete chapter")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (currentChapter == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("Chapter not found.")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
        ) {
            coverError?.let { msg ->
                item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Text(msg, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(ChronicleSpacing.sm))
                    }
                }
            }

            item {
                coverBytes?.let { bytes ->
                    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Chapter cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().height(180.dp).clip(MaterialTheme.shapes.medium),
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    OutlinedButton(onClick = {
                        if (ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)) {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        } else {
                            safFallbackLauncher.launch(arrayOf("image/*"))
                        }
                    }) {
                        Icon(Icons.Outlined.Image, contentDescription = null)
                        Spacer(Modifier.width(ChronicleSpacing.xxs))
                        Text(if (currentChapter.coverAttachmentId == null) "Add cover" else "Replace cover")
                    }
                    if (currentChapter.coverAttachmentId != null) {
                        TextButton(onClick = {
                            scope.launch { chapterRepository.removeChapterCover(chapterId) }
                        }) { Text("Remove cover") }
                    }
                }
            }

            item {
                Text(
                    text = "${currentChapter.startDate} – ${currentChapter.endDate?.toString() ?: "Ongoing"} · ${entries.size} entries",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (currentChapter.description.isNotBlank()) {
                    Text(currentChapter.description, style = MaterialTheme.typography.bodyLarge)
                }
                chapterStats?.let { cs ->
                    Spacer(Modifier.height(ChronicleSpacing.xs))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(ChronicleSpacing.sm)) {
                            Text("Chapter Statistics", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Direct: ${cs.directEntryCount} · With subchapters: ${cs.totalWithDescendantsCount} · Words: ${cs.totalWords}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "Photos: ${cs.photoCount} · Audio: ${cs.audioCount} · Docs: ${cs.documentCount} · Lessons: ${cs.associatedLessonCount}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    Button(onClick = { onNewEntryInChapter(chapterId) }, modifier = Modifier.weight(1f)) {
                        Text("New Entry")
                    }
                    OutlinedButton(onClick = { showManageEntriesDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("Manage Members")
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Subchapters (${subchapters.size})", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { editError = null; showAddSubchapterDialog = true }) {
                        Text("+ Add Subchapter")
                    }
                }
            }

            if (subchapters.isNotEmpty()) {
                items(subchapters, key = { "sub_${it.id.value}" }) { sub ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSubchapter(sub.id) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.sm)) {
                            Text(sub.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${sub.startDate} – ${sub.endDate?.toString() ?: "Ongoing"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            item {
                HorizontalDivider()
                Text("Chapter Timeline", style = MaterialTheme.typography.titleMedium)
            }

            if (entries.isEmpty()) {
                item {
                    Text(
                        text = "No entries assigned to this chapter yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(entries, key = { it.id.value }) { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(entry.id) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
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
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && currentChapter != null) {
        ChapterEditorDialog(
            initial = currentChapter,
            allChapters = allChapters.map { it.chapter }.filter { it.id != currentChapter.id },
            defaultStartDate = currentChapter.startDate,
            errorMessage = editError,
            onDismiss = { showEditDialog = false },
            onSave = { title, desc, start, end, parentId ->
                scope.launch {
                    when (val res = chapterRepository.updateChapter(chapterId, title, desc, start, end, parentId)) {
                        is RepoResult.Success -> showEditDialog = false
                        is RepoResult.Failure -> editError = res.error.userMessage
                    }
                }
            },
        )
    }

    if (showAddSubchapterDialog && currentChapter != null) {
        ChapterEditorDialog(
            initial = null,
            allChapters = allChapters.map { it.chapter },
            defaultStartDate = currentChapter.startDate,
            fixedParentId = currentChapter.id,
            errorMessage = editError,
            onDismiss = { showAddSubchapterDialog = false },
            onSave = { title, desc, start, end, parentId ->
                scope.launch {
                    when (val res = chapterRepository.createChapter(title, desc, start, end, parentId)) {
                        is RepoResult.Success -> showAddSubchapterDialog = false
                        is RepoResult.Failure -> editError = res.error.userMessage
                    }
                }
            },
        )
    }

    if (showDeleteDialog && currentChapter != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete '${currentChapter.title}'?") },
            text = {
                Text("Deleting this chapter will not delete any journal entries or subchapters. Subchapters will become top-level chapters.")
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        chapterRepository.deleteChapter(chapterId, reparentToGrandparent = false)
                        showDeleteDialog = false
                        onBack()
                    }
                }) { Text("Delete chapter") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showManageEntriesDialog) {
        val memberIds = remember(entries) { entries.mapTo(hashSetOf()) { it.id } }
        AlertDialog(
            onDismissRequest = { showManageEntriesDialog = false },
            title = { Text("Chapter Entries") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    if (allPublished.isEmpty()) {
                        Text("No published entries available.")
                    } else {
                        allPublished.forEach { entry ->
                            val checked = entry.id in memberIds
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    scope.launch { chapterRepository.setEntryChapter(entry.id, chapterId, !checked) }
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        scope.launch { chapterRepository.setEntryChapter(entry.id, chapterId, !checked) }
                                    },
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(entry.displayTitle, style = MaterialTheme.typography.bodyLarge)
                                    Text(entry.occurredDate.toString(), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageEntriesDialog = false }) { Text("Done") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChapterEditorDialog(
    initial: Chapter?,
    allChapters: List<Chapter>,
    defaultStartDate: LocalDate,
    fixedParentId: ChronicleId? = null,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, LocalDate, LocalDate?, ChronicleId?) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var description by remember { mutableStateOf(initial?.description.orEmpty()) }
    var startDate by remember { mutableStateOf(initial?.startDate ?: defaultStartDate) }
    var endDate by remember { mutableStateOf(initial?.endDate) }
    var parentId by remember { mutableStateOf(fixedParentId ?: initial?.parentChapterId) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    var showParentMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Chapter" else "Edit Chapter") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
            ) {
                errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Chapter name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    OutlinedButton(onClick = { showStartPicker = true }, modifier = Modifier.weight(1f)) {
                        Text("Start: ${startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)}")
                    }
                    OutlinedButton(onClick = { showEndPicker = true }, modifier = Modifier.weight(1f)) {
                        Text(endDate?.let { "End: $it" } ?: "Ongoing")
                    }
                }
                if (endDate != null) {
                    TextButton(onClick = { endDate = null }) { Text("Clear end date (mark ongoing)") }
                }
                if (fixedParentId == null && allChapters.isNotEmpty()) {
                    val parentLabel = parentId?.let { id -> allChapters.firstOrNull { it.id == id }?.title } ?: "None (top-level)"
                    Box {
                        OutlinedButton(onClick = { showParentMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Parent: $parentLabel")
                        }
                        DropdownMenu(expanded = showParentMenu, onDismissRequest = { showParentMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("None (top-level)") },
                                onClick = { parentId = null; showParentMenu = false },
                            )
                            allChapters.forEach { candidate ->
                                DropdownMenuItem(
                                    text = { Text(candidate.title) },
                                    onClick = { parentId = candidate.id; showParentMenu = false },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(title, description, startDate, endDate, parentId) }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )

    if (showStartPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showStartPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        startDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showStartPicker = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { showStartPicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }

    if (showEndPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (endDate ?: startDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showEndPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        endDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    showEndPicker = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { showEndPicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }
}
