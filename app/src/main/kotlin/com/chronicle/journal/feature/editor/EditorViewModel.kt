package com.chronicle.journal.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.editor.InlineFormat
import com.chronicle.journal.core.editor.ListKind
import com.chronicle.journal.core.editor.MarkdownCodec
import com.chronicle.journal.core.editor.RichBlock
import com.chronicle.journal.core.editor.RichTextDocument
import com.chronicle.journal.core.editor.RichTextRun
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.LocationRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
import com.chronicle.journal.domain.repository.SaveEntryRequest
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import com.chronicle.journal.domain.repository.TemplateRepository
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AutosaveStatus {
    IDLE,
    SAVING,
    SAVED,
    FAILED,
}

data class EditorUiState(
    val isLoading: Boolean = true,
    val draftId: ChronicleId = ChronicleId.random(),
    val existingEntryId: ChronicleId? = null,
    val expectedVersion: Long? = null,
    val title: String = "",
    val markdownBody: String = "",
    val richDocument: RichTextDocument = MarkdownCodec.parseToRichDocument(""),
    val editorMode: EditorMode = EditorMode.RICH_TEXT,
    val entryType: EntryType = EntryType.DAILY_JOURNAL,
    val spaceId: String = "personal",
    val occurredDate: LocalDate = LocalDate.now(),
    val occurredTime: LocalTime? = null,
    val occurredZoneId: ZoneId = ZoneId.systemDefault(),
    val templateId: ChronicleId? = null,
    val templateVersion: Int? = null,
    val autosaveStatus: AutosaveStatus = AutosaveStatus.IDLE,
    val lastSavedAt: Instant? = null,
    val isSavingEntry: Boolean = false,
    val isDiscarded: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val focusedBlockId: String? = null,
)

class EditorViewModel(
    private val journalRepository: JournalRepository,
    private val templateRepository: TemplateRepository,
    private val preferencesRepository: PreferencesRepository,
    private val clockProvider: ClockProvider,
    initialEntryId: String?,
    initialDraftId: String?,
    initialTemplateId: String?,
    initialEntryTypeId: String?,
    private val chapterRepository: ChapterRepository? = null,
    private val initialChapterId: String? = null,
    private val attachmentRepository: AttachmentRepository? = null,
    private val locationRepository: LocationRepository? = null,
    private val initialPreselectedDate: String? = null,
    private val searchAndAnalyticsRepository: SearchAndAnalyticsRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        EditorUiState(
            occurredDate = clockProvider.todayLocalDate(),
            occurredZoneId = clockProvider.zoneId,
        ),
    )
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val writeMutex = Mutex()
    private var autosaveJob: Job? = null
    private var hasUnsavedChanges = false

    init {
        loadInitialState(initialEntryId, initialDraftId, initialTemplateId, initialEntryTypeId)
    }

    private fun loadInitialState(
        entryIdRaw: String?,
        draftIdRaw: String?,
        templateIdRaw: String?,
        entryTypeRaw: String?,
    ) {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val defaultMode = prefs.defaultEditorMode
            val defaultSpaceId = when (prefs.selectedSpaceFilter) {
                SpaceFilter.PROFESSIONAL -> "professional"
                else -> "personal"
            }
            val entryId = ChronicleId.parseOrNull(entryIdRaw)
            val draftId = ChronicleId.parseOrNull(draftIdRaw)
            val templateId = ChronicleId.parseOrNull(templateIdRaw)

            val loadedDraft = draftId?.let { journalRepository.getDraft(it) }
                ?: entryId?.let { journalRepository.getDraftForEntry(it) }

            if (loadedDraft != null) {
                val existingEntry = loadedDraft.entryId?.let { journalRepository.getEntry(it) }
                val richDoc = MarkdownCodec.parseToRichDocument(loadedDraft.markdownBody)
                _uiState.value = EditorUiState(
                    isLoading = false,
                    draftId = loadedDraft.id,
                    existingEntryId = loadedDraft.entryId,
                    expectedVersion = existingEntry?.version,
                    title = loadedDraft.title.orEmpty(),
                    markdownBody = loadedDraft.markdownBody,
                    richDocument = richDoc,
                    editorMode = defaultMode,
                    entryType = loadedDraft.entryType,
                    spaceId = loadedDraft.spaceId,
                    occurredDate = loadedDraft.occurredDate,
                    occurredTime = loadedDraft.occurredTime,
                    occurredZoneId = loadedDraft.occurredZoneId,
                    templateId = loadedDraft.templateId,
                    templateVersion = loadedDraft.templateVersion,
                    autosaveStatus = AutosaveStatus.SAVED,
                    lastSavedAt = loadedDraft.updatedAtUtc,
                    focusedBlockId = richDoc.blocks.firstOrNull()?.id,
                )
                return@launch
            }

            if (entryId != null) {
                val entry = journalRepository.getEntry(entryId)
                if (entry != null) {
                    val newDraftId = ChronicleId.random()
                    val richDoc = MarkdownCodec.parseToRichDocument(entry.markdownBody)
                    _uiState.value = EditorUiState(
                        isLoading = false,
                        draftId = newDraftId,
                        existingEntryId = entry.id,
                        expectedVersion = entry.version,
                        title = entry.title.orEmpty(),
                        markdownBody = entry.markdownBody,
                        richDocument = richDoc,
                        editorMode = defaultMode,
                        entryType = entry.entryType,
                        spaceId = entry.spaceId,
                        occurredDate = entry.occurredDate,
                        occurredTime = entry.occurredTime,
                        occurredZoneId = entry.occurredZoneId,
                        templateId = entry.templateId,
                        templateVersion = entry.templateVersion,
                        focusedBlockId = richDoc.blocks.firstOrNull()?.id,
                    )
                    // Ensure draft row exists and copy entry's attachments/location into draft scope
                    persistDraftNow(forceCreate = true)
                    attachmentRepository?.ensureDraftAttachmentsInitialized(newDraftId, entry.id)
                    return@launch
                } else {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = "Requested journal entry was not found.")
                    }
                    return@launch
                }
            }

            if (templateId != null) {
                val template = templateRepository.getTemplate(templateId)
                if (template != null) {
                    val initialBody = buildString {
                        if (template.markdownContent.isNotBlank()) {
                            append(template.markdownContent.trimEnd())
                        }
                        if (template.prompts.isNotEmpty()) {
                            if (isNotEmpty()) append("\n\n")
                            template.prompts.forEachIndexed { index, prompt ->
                                if (index > 0) append("\n\n")
                                append("## ").append(prompt).append("\n\n")
                            }
                        }
                    }
                    val richDoc = MarkdownCodec.parseToRichDocument(initialBody)
                    _uiState.value = EditorUiState(
                        isLoading = false,
                        title = "",
                        markdownBody = initialBody,
                        richDocument = richDoc,
                        editorMode = defaultMode,
                        entryType = template.defaultEntryType,
                        spaceId = defaultSpaceId,
                        occurredDate = clockProvider.todayLocalDate(),
                        occurredZoneId = clockProvider.zoneId,
                        templateId = template.id,
                        templateVersion = template.latestVersion,
                        focusedBlockId = richDoc.blocks.firstOrNull()?.id,
                    )
                    return@launch
                }
            }

            val initialDate = initialPreselectedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: clockProvider.todayLocalDate()

            val blankDoc = MarkdownCodec.parseToRichDocument("")
            _uiState.value = EditorUiState(
                isLoading = false,
                editorMode = defaultMode,
                entryType = EntryType.fromStableId(entryTypeRaw),
                spaceId = defaultSpaceId,
                occurredDate = initialDate,
                occurredZoneId = clockProvider.zoneId,
                richDocument = blankDoc,
                focusedBlockId = blankDoc.blocks.firstOrNull()?.id,
            )
        }
    }

    fun onTitleChanged(newTitle: String) {
        _uiState.update { it.copy(title = newTitle, errorMessage = null) }
        scheduleAutosave()
    }

    fun onMarkdownBodyChanged(newBody: String) {
        _uiState.update { it.copy(markdownBody = newBody, errorMessage = null) }
        scheduleAutosave()
    }

    fun switchEditorMode(targetMode: EditorMode) {
        val current = _uiState.value
        if (current.editorMode == targetMode) return

        if (targetMode == EditorMode.RICH_TEXT) {
            val parsed = MarkdownCodec.parseToRichDocument(current.markdownBody)
            _uiState.update {
                it.copy(
                    editorMode = EditorMode.RICH_TEXT,
                    richDocument = parsed,
                    focusedBlockId = parsed.blocks.firstOrNull()?.id,
                    infoMessage = if (parsed.hasUnsupportedSyntax) {
                        "Some advanced Markdown blocks are preserved as source blocks."
                    } else null,
                )
            }
        } else {
            val serialized = MarkdownCodec.serializeToMarkdown(current.richDocument)
            _uiState.update {
                it.copy(
                    editorMode = EditorMode.MARKDOWN,
                    markdownBody = serialized,
                    infoMessage = null,
                )
            }
        }
    }

    fun onRichBlockFocus(blockId: String) {
        _uiState.update { it.copy(focusedBlockId = blockId) }
    }

    fun onRichBlockTextChanged(blockId: String, newPlainText: String) {
        updateRichDocument { doc ->
            val updatedBlocks = doc.blocks.map { block ->
                if (block.id != blockId) return@map block
                when (block) {
                    is RichBlock.ParagraphBlock -> block.copy(
                        runs = MarkdownCodec.updateRunsTextPreservingFormats(block.runs, newPlainText),
                    )
                    is RichBlock.HeadingBlock -> block.copy(
                        runs = MarkdownCodec.updateRunsTextPreservingFormats(block.runs, newPlainText),
                    )
                    is RichBlock.ListItemBlock -> block.copy(
                        runs = MarkdownCodec.updateRunsTextPreservingFormats(block.runs, newPlainText),
                    )
                    is RichBlock.BlockQuoteBlock -> block.copy(
                        runs = MarkdownCodec.updateRunsTextPreservingFormats(block.runs, newPlainText),
                    )
                    is RichBlock.CodeBlock -> block.copy(code = newPlainText)
                    is RichBlock.MediaReferenceBlock, is RichBlock.RawMarkdownBlock -> block
                }
            }
            doc.copy(blocks = updatedBlocks)
        }
    }

    fun toggleChecklistItem(blockId: String) {
        updateRichDocument { doc ->
            doc.copy(
                blocks = doc.blocks.map { block ->
                    if (block is RichBlock.ListItemBlock && block.id == blockId && block.kind == ListKind.CHECKLIST) {
                        block.copy(checked = !block.checked)
                    } else block
                },
            )
        }
    }

    fun toggleInlineFormatOnFocusedBlock(
        blockId: String,
        selectionStart: Int,
        selectionEnd: Int,
        format: InlineFormat,
    ) {
        updateRichDocument { doc ->
            doc.copy(
                blocks = doc.blocks.map { block ->
                    if (block.id != blockId) return@map block
                    when (block) {
                        is RichBlock.ParagraphBlock -> block.copy(
                            runs = MarkdownCodec.toggleFormatOnRuns(block.runs, selectionStart, selectionEnd, format),
                        )
                        is RichBlock.HeadingBlock -> block.copy(
                            runs = MarkdownCodec.toggleFormatOnRuns(block.runs, selectionStart, selectionEnd, format),
                        )
                        is RichBlock.ListItemBlock -> block.copy(
                            runs = MarkdownCodec.toggleFormatOnRuns(block.runs, selectionStart, selectionEnd, format),
                        )
                        is RichBlock.BlockQuoteBlock -> block.copy(
                            runs = MarkdownCodec.toggleFormatOnRuns(block.runs, selectionStart, selectionEnd, format),
                        )
                        else -> block
                    }
                },
            )
        }
    }

    fun setFocusedBlockHeading(level: Int?) {
        val targetId = _uiState.value.focusedBlockId ?: return
        updateRichDocument { doc ->
            doc.copy(
                blocks = doc.blocks.map { block ->
                    if (block.id != targetId) return@map block
                    val runs = extractBlockRuns(block) ?: return@map block
                    if (level == null) {
                        RichBlock.ParagraphBlock(id = block.id, runs = runs)
                    } else {
                        RichBlock.HeadingBlock(id = block.id, level = level.coerceIn(1, 6), runs = runs)
                    }
                },
            )
        }
    }

    fun setFocusedBlockList(kind: ListKind) {
        val targetId = _uiState.value.focusedBlockId ?: return
        updateRichDocument { doc ->
            doc.copy(
                blocks = doc.blocks.map { block ->
                    if (block.id != targetId) return@map block
                    val runs = extractBlockRuns(block) ?: return@map block
                    if (block is RichBlock.ListItemBlock && block.kind == kind) {
                        RichBlock.ParagraphBlock(id = block.id, runs = runs)
                    } else {
                        RichBlock.ListItemBlock(id = block.id, kind = kind, indentLevel = 0, runs = runs)
                    }
                },
            )
        }
    }

    fun toggleFocusedBlockQuote() {
        val targetId = _uiState.value.focusedBlockId ?: return
        updateRichDocument { doc ->
            doc.copy(
                blocks = doc.blocks.map { block ->
                    if (block.id != targetId) return@map block
                    val runs = extractBlockRuns(block) ?: return@map block
                    if (block is RichBlock.BlockQuoteBlock) {
                        RichBlock.ParagraphBlock(id = block.id, runs = runs)
                    } else {
                        RichBlock.BlockQuoteBlock(id = block.id, runs = runs)
                    }
                },
            )
        }
    }

    fun addParagraphBlockAfter(afterBlockId: String) {
        val newBlock = RichBlock.ParagraphBlock(runs = listOf(RichTextRun("")))
        updateRichDocument { doc ->
            val mutable = doc.blocks.toMutableList()
            val idx = mutable.indexOfFirst { it.id == afterBlockId }
            if (idx >= 0) mutable.add(idx + 1, newBlock) else mutable.add(newBlock)
            doc.copy(blocks = mutable)
        }
        _uiState.update { it.copy(focusedBlockId = newBlock.id) }
    }

    fun onEntryTypeChanged(type: EntryType) {
        _uiState.update { it.copy(entryType = type) }
        scheduleAutosave()
    }

    fun onSpaceChanged(spaceId: String) {
        _uiState.update { it.copy(spaceId = spaceId) }
        scheduleAutosave()
    }

    fun onOccurredDateChanged(date: LocalDate) {
        _uiState.update { it.copy(occurredDate = date) }
        scheduleAutosave()
    }

    fun onOccurredTimeChanged(time: LocalTime?) {
        _uiState.update { it.copy(occurredTime = time) }
        scheduleAutosave()
    }

    fun flushDraftOnLifecycleStop() {
        if (!hasUnsavedChanges || _uiState.value.isDiscarded) return
        viewModelScope.launch {
            autosaveJob?.cancel()
            persistDraftNow()
        }
    }

    fun saveAndPublish(onPublished: (ChronicleId) -> Unit) {
        val snapshot = _uiState.value
        if (snapshot.isSavingEntry) return
        autosaveJob?.cancel()
        hasUnsavedChanges = false

        val canonicalMarkdown = canonicalMarkdownFor(snapshot)
        viewModelScope.launch {
            _uiState.update { it.copy(isSavingEntry = true, errorMessage = null) }
            val result = writeMutex.withLock {
                journalRepository.saveAndPublishEntry(
                    SaveEntryRequest(
                        existingEntryId = snapshot.existingEntryId,
                        activeDraftId = snapshot.draftId,
                        title = snapshot.title,
                        markdownBody = canonicalMarkdown,
                        entryType = snapshot.entryType,
                        spaceId = snapshot.spaceId,
                        occurredDate = snapshot.occurredDate,
                        occurredTime = snapshot.occurredTime,
                        occurredZoneId = snapshot.occurredZoneId,
                        templateId = snapshot.templateId,
                        templateVersion = snapshot.templateVersion,
                        expectedVersion = snapshot.expectedVersion,
                    ),
                )
            }
            when (result) {
                is RepoResult.Success -> {
                    val chapterId = ChronicleId.parseOrNull(initialChapterId)
                    if (chapterId != null && chapterRepository != null) {
                        chapterRepository.setEntryChapter(result.value.id, chapterId, true)
                    }
                    searchAndAnalyticsRepository?.rebuildSearchIndex()
                    _uiState.update {
                        it.copy(
                            isSavingEntry = false,
                            existingEntryId = result.value.id,
                            expectedVersion = result.value.version,
                        )
                    }
                    onPublished(result.value.id)
                }
                is RepoResult.Failure -> {
                    _uiState.update {
                        it.copy(isSavingEntry = false, errorMessage = result.error.userMessage)
                    }
                }
            }
        }
    }

    fun discardDraft(onDiscarded: () -> Unit) {
        autosaveJob?.cancel()
        hasUnsavedChanges = false
        val draftId = _uiState.value.draftId
        _uiState.update { it.copy(isDiscarded = true) }
        viewModelScope.launch {
            writeMutex.withLock {
                journalRepository.discardDraft(draftId)
            }
            onDiscarded()
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    suspend fun ensureDraftPersistedForAttachment() {
        persistDraftNow(forceCreate = true)
    }

    fun appendTranscriptToBody(transcript: String) {
        val clean = transcript.trim()
        if (clean.isEmpty()) return
        val current = canonicalMarkdownFor(_uiState.value)
        val updated = if (current.isBlank()) clean else "$current\n\n$clean"
        onMarkdownBodyChanged(updated)
        if (_uiState.value.editorMode == EditorMode.RICH_TEXT) {
            val richDoc = MarkdownCodec.parseToRichDocument(updated)
            _uiState.update { it.copy(richDocument = richDoc, markdownBody = updated) }
        }
    }

    private fun updateRichDocument(transform: (RichTextDocument) -> RichTextDocument) {
        _uiState.update { state ->
            val updatedDoc = transform(state.richDocument)
            val serialized = MarkdownCodec.serializeToMarkdown(updatedDoc)
            state.copy(
                richDocument = updatedDoc,
                markdownBody = serialized,
                errorMessage = null,
            )
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        if (_uiState.value.isDiscarded) return
        hasUnsavedChanges = true
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            persistDraftNow()
        }
    }

    private suspend fun persistDraftNow(forceCreate: Boolean = false) {
        val snapshot = _uiState.value
        if (snapshot.isDiscarded || snapshot.isSavingEntry) return
        val canonicalMarkdown = canonicalMarkdownFor(snapshot)
        if (!forceCreate && snapshot.title.isBlank() && canonicalMarkdown.isBlank()) {
            _uiState.update { it.copy(autosaveStatus = AutosaveStatus.IDLE) }
            return
        }

        _uiState.update { it.copy(autosaveStatus = AutosaveStatus.SAVING) }
        val result = writeMutex.withLock {
            if (_uiState.value.isDiscarded) return
            journalRepository.saveDraft(
                SaveDraftRequest(
                    draftId = snapshot.draftId,
                    entryId = snapshot.existingEntryId,
                    title = snapshot.title,
                    markdownBody = canonicalMarkdown,
                    entryType = snapshot.entryType,
                    spaceId = snapshot.spaceId,
                    occurredDate = snapshot.occurredDate,
                    occurredTime = snapshot.occurredTime,
                    occurredZoneId = snapshot.occurredZoneId,
                    templateId = snapshot.templateId,
                    templateVersion = snapshot.templateVersion,
                ),
            )
        }
        when (result) {
            is RepoResult.Success -> {
                hasUnsavedChanges = false
                _uiState.update {
                    it.copy(
                        autosaveStatus = AutosaveStatus.SAVED,
                        lastSavedAt = result.value.updatedAtUtc,
                    )
                }
            }
            is RepoResult.Failure -> {
                _uiState.update {
                    it.copy(
                        autosaveStatus = AutosaveStatus.FAILED,
                        errorMessage = result.error.userMessage,
                    )
                }
            }
        }
    }

    private fun canonicalMarkdownFor(state: EditorUiState): String =
        if (state.editorMode == EditorMode.RICH_TEXT) {
            MarkdownCodec.serializeToMarkdown(state.richDocument)
        } else {
            state.markdownBody
        }

    private fun extractBlockRuns(block: RichBlock): List<RichTextRun>? = when (block) {
        is RichBlock.ParagraphBlock -> block.runs
        is RichBlock.HeadingBlock -> block.runs
        is RichBlock.ListItemBlock -> block.runs
        is RichBlock.BlockQuoteBlock -> block.runs
        is RichBlock.CodeBlock, is RichBlock.MediaReferenceBlock, is RichBlock.RawMarkdownBlock -> null
    }

    companion object {
        const val AUTOSAVE_DEBOUNCE_MS = 750L
    }
}
