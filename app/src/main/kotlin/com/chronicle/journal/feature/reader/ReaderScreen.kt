package com.chronicle.journal.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.editor.ListKind
import com.chronicle.journal.core.editor.MarkdownCodec
import com.chronicle.journal.core.editor.RichBlock
import com.chronicle.journal.core.media.ChronicleAudioPlayer
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.transcription.LocalWhisperTranscriber
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.AttachmentKind
import com.chronicle.journal.domain.model.Category
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.CollectionRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.LessonRepository
import com.chronicle.journal.domain.repository.LocationRepository
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.SpaceRepository
import com.chronicle.journal.feature.lessons.LessonEditorDialog
import com.chronicle.journal.feature.media.AudioAttachmentCard
import com.chronicle.journal.feature.media.DocumentAttachmentsSection
import com.chronicle.journal.feature.media.FullScreenPhotoViewerDialog
import com.chronicle.journal.feature.media.LocationSection
import com.chronicle.journal.feature.media.PhotoGallerySection
import com.chronicle.journal.feature.organization.EntrySpaceChaptersCollectionsDialog
import com.chronicle.journal.feature.organization.TagCategoryDialog
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private sealed interface ReaderState {
    data object Loading : ReaderState
    data object NotFound : ReaderState
    data class Loaded(val entry: JournalEntry) : ReaderState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    entryId: String,
    journalRepository: JournalRepository,
    organizationRepository: OrganizationRepository,
    spaceRepository: SpaceRepository,
    chapterRepository: ChapterRepository,
    collectionRepository: CollectionRepository,
    attachmentRepository: AttachmentRepository,
    locationRepository: LocationRepository,
    preferencesRepository: PreferencesRepository,
    mediaStore: ManagedMediaStore,
    whisperTranscriber: LocalWhisperTranscriber,
    lessonRepository: LessonRepository? = null,
    searchAndAnalyticsRepository: com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository? = null,
    onBack: () -> Unit,
    onEdit: (ChronicleId) -> Unit,
    onOpenRevisions: (ChronicleId) -> Unit,
    onOpenChapter: (ChronicleId) -> Unit,
) {
    val state by produceState<ReaderState>(initialValue = ReaderState.Loading, entryId) {
        val parsedId = ChronicleId.parseOrNull(entryId)
        if (parsedId == null) {
            value = ReaderState.NotFound
            return@produceState
        }
        journalRepository.observeEntry(parsedId).collect { entry ->
            value = if (entry != null) ReaderState.Loaded(entry) else ReaderState.NotFound
        }
    }

    val parsedEntryId = remember(entryId) { ChronicleId.parseOrNull(entryId) }
    val tags by (parsedEntryId?.let { organizationRepository.observeTagsForEntry(it) }
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val chapters by (parsedEntryId?.let { chapterRepository.observeChaptersForEntry(it) }
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val collections by (parsedEntryId?.let { collectionRepository.observeCollectionsForEntry(it) }
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val attachments by (parsedEntryId?.let { attachmentRepository.observeEntryAttachments(it) }
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val entryLocation by (parsedEntryId?.let { locationRepository.observeEntryLocation(it) }
        ?: kotlinx.coroutines.flow.flowOf(null))
        .collectAsStateWithLifecycle(initialValue = null)
    val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())

    val photos = remember(attachments) { attachments.filter { it.kind == AttachmentKind.PHOTOGRAPH } }
    val documents = remember(attachments) { attachments.filter { it.kind == AttachmentKind.DOCUMENT } }
    val audioClips = remember(attachments) { attachments.filter { it.kind == AttachmentKind.AUDIO } }
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    var playerTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val audioPlayer = remember {
        ChronicleAudioPlayer(
            context = context.applicationContext,
            mediaStore = mediaStore,
            onStateChanged = { playerTick++ },
            onError = { },
        )
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { audioPlayer.release() }
    }

    var category by remember { mutableStateOf<Category?>(null) }
    val loadedEntry = (state as? ReaderState.Loaded)?.entry
    LaunchedEffect(loadedEntry?.categoryId) {
        category = loadedEntry?.categoryId?.let { organizationRepository.getCategory(it) }
    }

    val scope = rememberCoroutineScope()
    var showOverflow by remember { mutableStateOf(false) }
    var showTagCategoryDialog by remember { mutableStateOf(false) }
    var showSpaceChaptersDialog by remember { mutableStateOf(false) }
    var showExtractLessonDialog by remember { mutableStateOf(false) }
    var showTrashConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Entry") },
                actions = {
                    if (loadedEntry != null && loadedEntry.status != EntryStatus.TRASHED) {
                        IconButton(onClick = {
                            scope.launch { journalRepository.setFavorite(loadedEntry.id, !loadedEntry.isFavorite) }
                        }) {
                            Icon(
                                imageVector = if (loadedEntry.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (loadedEntry.isFavorite) "Remove from favourites" else "Add to favourites",
                                tint = if (loadedEntry.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = {
                            scope.launch { journalRepository.setBookmark(loadedEntry.id, !loadedEntry.isBookmarked) }
                        }) {
                            Icon(
                                imageVector = if (loadedEntry.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (loadedEntry.isBookmarked) "Remove bookmark" else "Bookmark entry",
                                tint = if (loadedEntry.isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { onEdit(loadedEntry.id) }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit entry")
                        }
                        Box {
                            IconButton(onClick = { showOverflow = true }) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "More actions")
                            }
                            DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                                DropdownMenuItem(
                                    text = { Text("Tags & Category") },
                                    onClick = {
                                        showOverflow = false
                                        showTagCategoryDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Space, Chapters & Collections") },
                                    onClick = {
                                        showOverflow = false
                                        showSpaceChaptersDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Revision History") },
                                    onClick = {
                                        showOverflow = false
                                        onOpenRevisions(loadedEntry.id)
                                    },
                                )
                                if (lessonRepository != null) {
                                    DropdownMenuItem(
                                        text = { Text("Extract Lesson") },
                                        onClick = {
                                            showOverflow = false
                                            showExtractLessonDialog = true
                                        },
                                    )
                                }
                                if (searchAndAnalyticsRepository != null && loadedEntry.status == EntryStatus.PUBLISHED) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (loadedEntry.excludeFromMemories) {
                                                    "Include in Memories"
                                                } else {
                                                    "Exclude from Memories"
                                                },
                                            )
                                        },
                                        onClick = {
                                            showOverflow = false
                                            scope.launch {
                                                searchAndAnalyticsRepository.setExcludeFromMemories(
                                                    loadedEntry.id,
                                                    !loadedEntry.excludeFromMemories,
                                                )
                                            }
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(if (loadedEntry.status == EntryStatus.ARCHIVED) "Unarchive" else "Archive")
                                    },
                                    onClick = {
                                        showOverflow = false
                                        scope.launch {
                                            if (loadedEntry.status == EntryStatus.ARCHIVED) {
                                                journalRepository.unarchiveEntry(loadedEntry.id)
                                            } else {
                                                journalRepository.archiveEntry(loadedEntry.id)
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to Trash") },
                                    onClick = {
                                        showOverflow = false
                                        showTrashConfirm = true
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        when (val current = state) {
            ReaderState.Loading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            ReaderState.NotFound -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text("Journal entry not found.", style = MaterialTheme.typography.bodyLarge)
                }
            }
            is ReaderState.Loaded -> {
                val entry = current.entry
                val doc = remember(entry.markdownBody) { MarkdownCodec.parseToRichDocument(entry.markdownBody) }
                val linkColor = MaterialTheme.colorScheme.primary
                val codeBg = MaterialTheme.colorScheme.surfaceVariant

                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(ChronicleSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AssistChip(onClick = {}, label = { Text(entry.entryType.displayName) })
                            AssistChip(
                                onClick = { showSpaceChaptersDialog = true },
                                label = { Text(if (entry.spaceId == "professional") "Professional" else "Personal") },
                            )
                            if (entry.status == EntryStatus.ARCHIVED) {
                                AssistChip(onClick = {}, label = { Text("Archived") })
                            }
                            category?.let { cat ->
                                AssistChip(onClick = { showTagCategoryDialog = true }, label = { Text(cat.name) })
                            }
                            val dateStr = entry.occurredDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
                            val timeStr = entry.occurredTime?.format(DateTimeFormatter.ofPattern("HH:mm"))
                            Text(
                                text = if (timeStr != null) "$dateStr · $timeStr" else dateStr,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (tags.isNotEmpty() || chapters.isNotEmpty() || collections.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                            ) {
                                chapters.forEach { ch ->
                                    AssistChip(onClick = { onOpenChapter(ch.id) }, label = { Text("Ch: ${ch.title}") })
                                }
                                collections.forEach { col ->
                                    AssistChip(onClick = { showSpaceChaptersDialog = true }, label = { Text(col.title) })
                                }
                                tags.forEach { tag ->
                                    AssistChip(onClick = { showTagCategoryDialog = true }, label = { Text("#${tag.name}") })
                                }
                            }
                        }

                        Text(
                            text = entry.displayTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )

                        HorizontalDivider()

                        doc.blocks.forEach { block ->
                            when (block) {
                                is RichBlock.ParagraphBlock -> Text(
                                    text = MarkdownCodec.toAnnotatedString(block.runs, linkColor, codeBg),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                is RichBlock.HeadingBlock -> {
                                    val style = when (block.level) {
                                        1 -> MaterialTheme.typography.headlineMedium
                                        2 -> MaterialTheme.typography.headlineSmall
                                        else -> MaterialTheme.typography.titleLarge
                                    }
                                    Text(
                                        text = MarkdownCodec.toAnnotatedString(block.runs, linkColor, codeBg),
                                        style = style,
                                    )
                                }
                                is RichBlock.ListItemBlock -> Row(
                                    modifier = Modifier.padding(start = (block.indentLevel * 16).dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    when (block.kind) {
                                        ListKind.BULLET -> Text("• ", style = MaterialTheme.typography.bodyLarge)
                                        ListKind.ORDERED -> Text("${block.orderNumber}. ", style = MaterialTheme.typography.bodyLarge)
                                        ListKind.CHECKLIST -> Checkbox(checked = block.checked, onCheckedChange = null)
                                    }
                                    Text(
                                        text = MarkdownCodec.toAnnotatedString(block.runs, linkColor, codeBg),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                }
                                is RichBlock.BlockQuoteBlock -> Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(Modifier.padding(ChronicleSpacing.sm)) {
                                        Box(
                                            Modifier
                                                .width(3.dp)
                                                .background(MaterialTheme.colorScheme.secondary),
                                        )
                                        Spacer(Modifier.width(ChronicleSpacing.xs))
                                        Text(
                                            text = MarkdownCodec.toAnnotatedString(block.runs, linkColor, codeBg),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                    }
                                }
                                is RichBlock.CodeBlock -> Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = block.code,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                        modifier = Modifier.padding(ChronicleSpacing.sm),
                                    )
                                }
                                is RichBlock.MediaReferenceBlock -> Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Attachment: ${block.caption.ifBlank { block.attachmentId }}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(ChronicleSpacing.sm),
                                    )
                                }
                                is RichBlock.RawMarkdownBlock -> Text(
                                    text = block.rawMarkdown,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                )
                            }
                        }

                        if (photos.isNotEmpty() || documents.isNotEmpty() || audioClips.isNotEmpty() || entryLocation != null) {
                            HorizontalDivider()
                            PhotoGallerySection(
                                photos = photos,
                                attachmentRepository = attachmentRepository,
                                editable = false,
                                onOpenPhoto = { idx -> viewerStartIndex = idx },
                            )
                            DocumentAttachmentsSection(
                                documents = documents,
                                mediaStore = mediaStore,
                                editable = false,
                            )
                            if (audioClips.isNotEmpty()) {
                                Text("Voice Recordings (${audioClips.size})", style = MaterialTheme.typography.titleMedium)
                                audioClips.forEach { clip ->
                                    AudioAttachmentCard(
                                        attachment = clip,
                                        player = audioPlayer,
                                        playerTick = playerTick,
                                        defaultSpeed = prefs.defaultPlaybackSpeed,
                                        attachmentRepository = attachmentRepository,
                                        transcriber = whisperTranscriber,
                                        editable = false,
                                    )
                                }
                            }
                            LocationSection(
                                location = entryLocation,
                                isBackdated = false,
                                editable = false,
                            )
                        }
                    }
                }
            }
        }
    }

    viewerStartIndex?.let { startIdx ->
        FullScreenPhotoViewerDialog(
            photos = photos,
            initialIndex = startIdx,
            attachmentRepository = attachmentRepository,
            onDismiss = { viewerStartIndex = null },
        )
    }

    if (showTagCategoryDialog && loadedEntry != null) {
        TagCategoryDialog(
            entryId = loadedEntry.id,
            selectedCategoryId = loadedEntry.categoryId,
            organizationRepository = organizationRepository,
            onDismiss = { showTagCategoryDialog = false },
        )
    }

    if (showSpaceChaptersDialog && loadedEntry != null) {
        EntrySpaceChaptersCollectionsDialog(
            entryId = loadedEntry.id,
            currentSpaceId = loadedEntry.spaceId,
            spaceRepository = spaceRepository,
            journalRepository = journalRepository,
            chapterRepository = chapterRepository,
            collectionRepository = collectionRepository,
            onDismiss = { showSpaceChaptersDialog = false },
        )
    }

    if (showExtractLessonDialog && loadedEntry != null && lessonRepository != null) {
        LessonEditorDialog(
            existing = null,
            sourceEntryId = loadedEntry.id,
            sourceRevisionId = loadedEntry.currentRevisionId,
            initialExcerpt = loadedEntry.markdownBody.take(300),
            defaultSpaceId = loadedEntry.spaceId,
            lessonRepository = lessonRepository,
            organizationRepository = organizationRepository,
            onDismiss = { showExtractLessonDialog = false },
            onSaved = { showExtractLessonDialog = false },
        )
    }

    if (showTrashConfirm && loadedEntry != null) {
        AlertDialog(
            onDismissRequest = { showTrashConfirm = false },
            title = { Text("Move to Trash?") },
            text = {
                Text("This entry will be moved to Trash and can be recovered before permanent deletion.")
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        journalRepository.moveToTrash(loadedEntry.id)
                        showTrashConfirm = false
                        onBack()
                    }
                }) { Text("Move to Trash") }
            },
            dismissButton = {
                TextButton(onClick = { showTrashConfirm = false }) { Text("Cancel") }
            },
        )
    }
}
