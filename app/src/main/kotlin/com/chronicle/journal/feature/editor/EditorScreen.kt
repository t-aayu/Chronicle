package com.chronicle.journal.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleDimensions
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.editor.InlineFormat
import com.chronicle.journal.core.editor.ListKind
import com.chronicle.journal.core.editor.MarkdownCodec
import com.chronicle.journal.core.editor.RichBlock
import com.chronicle.journal.core.editor.RichTextRun
import com.chronicle.journal.core.location.ForegroundLocationCapturer
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.transcription.LocalWhisperTranscriber
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.LocationRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.feature.media.EditorMediaPanel
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    attachmentRepository: AttachmentRepository? = null,
    locationRepository: LocationRepository? = null,
    preferencesRepository: PreferencesRepository? = null,
    mediaStore: ManagedMediaStore? = null,
    locationCapturer: ForegroundLocationCapturer? = null,
    whisperTranscriber: LocalWhisperTranscriber? = null,
    onBack: () -> Unit,
    onSaved: (ChronicleId) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.flushDraftOnLifecycleStop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showDiscardDialog by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTypeMenu by remember { mutableStateOf(false) }
    var markdownFieldValue by remember(state.markdownBody) {
        mutableStateOf(TextFieldValue(state.markdownBody, TextRange(state.markdownBody.length)))
    }
    val blockSelections = remember { mutableStateMapOf<String, TextRange>() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.flushDraftOnLifecycleStop()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (state.existingEntryId != null) "Edit Entry" else "New Entry",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val statusText = when (state.autosaveStatus) {
                            AutosaveStatus.IDLE -> "Ready"
                            AutosaveStatus.SAVING -> "Saving..."
                            AutosaveStatus.SAVED -> "Draft saved"
                            AutosaveStatus.FAILED -> "Unable to save"
                        }
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.autosaveStatus == AutosaveStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showDiscardDialog = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Discard draft")
                    }
                    Button(
                        onClick = { viewModel.saveAndPublish(onSaved) },
                        enabled = !state.isSavingEntry && !state.isLoading,
                        modifier = Modifier.padding(end = ChronicleSpacing.xs),
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.sizeIn(maxWidth = 18.dp))
                        Spacer(Modifier.width(ChronicleSpacing.xxs))
                        Text("Save")
                    }
                },
            )
        },
        bottomBar = {
            EditorFormattingToolbar(
                mode = state.editorMode,
                onHeading = { level ->
                    if (state.editorMode == EditorMode.RICH_TEXT) {
                        viewModel.setFocusedBlockHeading(level)
                    } else {
                        val prefix = if (level == null) "" else "#".repeat(level) + " "
                        val updated = insertLinePrefix(markdownFieldValue, prefix)
                        markdownFieldValue = updated
                        viewModel.onMarkdownBodyChanged(updated.text)
                    }
                },
                onInlineFormat = { format ->
                    if (state.editorMode == EditorMode.RICH_TEXT) {
                        val blockId = state.focusedBlockId
                        if (blockId != null) {
                            val sel = blockSelections[blockId] ?: TextRange.Zero
                            viewModel.toggleInlineFormatOnFocusedBlock(blockId, sel.min, sel.max, format)
                        }
                    } else {
                        val marker = when (format) {
                            InlineFormat.BOLD -> "**"
                            InlineFormat.ITALIC -> "*"
                            InlineFormat.STRIKETHROUGH -> "~~"
                            InlineFormat.CODE -> "`"
                        }
                        val updated = wrapSelection(markdownFieldValue, marker)
                        markdownFieldValue = updated
                        viewModel.onMarkdownBodyChanged(updated.text)
                    }
                },
                onList = { kind ->
                    if (state.editorMode == EditorMode.RICH_TEXT) {
                        viewModel.setFocusedBlockList(kind)
                    } else {
                        val prefix = when (kind) {
                            ListKind.BULLET -> "- "
                            ListKind.ORDERED -> "1. "
                            ListKind.CHECKLIST -> "- [ ] "
                        }
                        val updated = insertLinePrefix(markdownFieldValue, prefix)
                        markdownFieldValue = updated
                        viewModel.onMarkdownBodyChanged(updated.text)
                    }
                },
                onQuote = {
                    if (state.editorMode == EditorMode.RICH_TEXT) {
                        viewModel.toggleFocusedBlockQuote()
                    } else {
                        val updated = insertLinePrefix(markdownFieldValue, "> ")
                        markdownFieldValue = updated
                        viewModel.onMarkdownBodyChanged(updated.text)
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ChronicleSpacing.md, vertical = ChronicleSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
        ) {
            state.errorMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(ChronicleSpacing.sm),
                    )
                }
            }

            state.infoMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(ChronicleSpacing.sm),
                    )
                }
            }

            // Mode toggle + Metadata chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SingleChoiceSegmentedButtonRow {
                    SegmentedButton(
                        selected = state.editorMode == EditorMode.RICH_TEXT,
                        onClick = { viewModel.switchEditorMode(EditorMode.RICH_TEXT) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) { Text("Rich") }
                    SegmentedButton(
                        selected = state.editorMode == EditorMode.MARKDOWN,
                        onClick = { viewModel.switchEditorMode(EditorMode.MARKDOWN) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) { Text("Markdown") }
                }

                Box {
                    AssistChip(
                        onClick = { showTypeMenu = true },
                        label = { Text(state.entryType.displayName) },
                    )
                    DropdownMenu(expanded = showTypeMenu, onDismissRequest = { showTypeMenu = false }) {
                        EntryType.entries.forEach { type ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(type.displayName)
                                        type.phase1ANote?.let { note ->
                                            Text(
                                                text = note,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    viewModel.onEntryTypeChanged(type)
                                    showTypeMenu = false
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
            ) {
                FilterChip(
                    selected = state.spaceId == "personal",
                    onClick = { viewModel.onSpaceChanged("personal") },
                    label = { Text("Personal") },
                )
                FilterChip(
                    selected = state.spaceId == "professional",
                    onClick = { viewModel.onSpaceChanged("professional") },
                    label = { Text("Professional") },
                )
                FilterChip(
                    selected = false,
                    onClick = { showDatePicker = true },
                    leadingIcon = { Icon(Icons.Outlined.CalendarToday, contentDescription = null) },
                    label = {
                        Text(state.occurredDate.format(DateTimeFormatter.ISO_LOCAL_DATE))
                    },
                )
                FilterChip(
                    selected = state.occurredTime != null,
                    onClick = {
                        if (state.occurredTime == null) {
                            viewModel.onOccurredTimeChanged(LocalTime.now().withSecond(0).withNano(0))
                        } else {
                            viewModel.onOccurredTimeChanged(null)
                        }
                    },
                    leadingIcon = { Icon(Icons.Outlined.Schedule, contentDescription = null) },
                    label = {
                        Text(
                            state.occurredTime?.format(DateTimeFormatter.ofPattern("HH:mm"))
                                ?: "Date only",
                        )
                    },
                )
            }

            if (state.spaceId == "professional") {
                Text(
                    text = "Professional Space: For personal career & learning reflections only. Never store confidential government records.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Optional Title
            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChanged,
                placeholder = { Text("Untitled entry", style = MaterialTheme.typography.headlineSmall) },
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    color = MaterialTheme.colorScheme.onBackground,
                ),
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            if (state.editorMode == EditorMode.MARKDOWN) {
                OutlinedTextField(
                    value = markdownFieldValue,
                    onValueChange = { updated ->
                        markdownFieldValue = updated
                        viewModel.onMarkdownBodyChanged(updated.text)
                    },
                    placeholder = { Text("Write in canonical Markdown...") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onBackground,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .sizeIn(minHeight = 280.dp),
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    state.richDocument.blocks.forEach { block ->
                        RichBlockItem(
                            block = block,
                            onFocus = { viewModel.onRichBlockFocus(block.id) },
                            onTextChanged = { text -> viewModel.onRichBlockTextChanged(block.id, text) },
                            onSelectionChanged = { range -> blockSelections[block.id] = range },
                            onToggleChecklist = { viewModel.toggleChecklistItem(block.id) },
                        )
                    }
                    TextButton(
                        onClick = {
                            val lastId = state.richDocument.blocks.lastOrNull()?.id ?: ""
                            viewModel.addParagraphBlockAfter(lastId)
                        },
                    ) {
                        Text("+ Add paragraph")
                    }
                }
            }

            if (attachmentRepository != null &&
                locationRepository != null &&
                preferencesRepository != null &&
                mediaStore != null &&
                locationCapturer != null &&
                whisperTranscriber != null
            ) {
                HorizontalDivider()
                EditorMediaPanel(
                    draftId = state.draftId,
                    occurredDate = state.occurredDate,
                    isNewEntry = state.existingEntryId == null,
                    ensureDraftPersisted = { viewModel.ensureDraftPersistedForAttachment() },
                    onInsertTranscriptIntoBody = { transcript -> viewModel.appendTranscriptToBody(transcript) },
                    attachmentRepository = attachmentRepository,
                    locationRepository = locationRepository,
                    preferencesRepository = preferencesRepository,
                    mediaStore = mediaStore,
                    locationCapturer = locationCapturer,
                    whisperTranscriber = whisperTranscriber,
                )
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = state.occurredDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val selectedDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        viewModel.onOccurredDateChanged(selectedDate)
                    }
                    showDatePicker = false
                }) { Text("Set date") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard draft?") },
            text = {
                Text(
                    if (state.existingEntryId != null) {
                        "Your unpublished edits will be discarded. The previously published entry will remain intact."
                    } else {
                        "This unsaved draft will be permanently removed."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    viewModel.discardDraft(onBack)
                }) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text("Keep editing") }
            },
        )
    }
}

@Composable
private fun RichBlockItem(
    block: RichBlock,
    onFocus: () -> Unit,
    onTextChanged: (String) -> Unit,
    onSelectionChanged: (TextRange) -> Unit,
    onToggleChecklist: () -> Unit,
) {
    when (block) {
        is RichBlock.ParagraphBlock -> {
            RichRunsField(
                runs = block.runs,
                textStyle = MaterialTheme.typography.bodyLarge,
                placeholder = "Write your reflection...",
                onFocus = onFocus,
                onTextChanged = onTextChanged,
                onSelectionChanged = onSelectionChanged,
            )
        }
        is RichBlock.HeadingBlock -> {
            val style = when (block.level) {
                1 -> MaterialTheme.typography.headlineMedium
                2 -> MaterialTheme.typography.headlineSmall
                else -> MaterialTheme.typography.titleLarge
            }
            RichRunsField(
                runs = block.runs,
                textStyle = style,
                placeholder = "Heading ${block.level}",
                onFocus = onFocus,
                onTextChanged = onTextChanged,
                onSelectionChanged = onSelectionChanged,
            )
        }
        is RichBlock.ListItemBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (block.indentLevel * 16).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (block.kind) {
                    ListKind.BULLET -> Text("• ", style = MaterialTheme.typography.bodyLarge)
                    ListKind.ORDERED -> Text("${block.orderNumber}. ", style = MaterialTheme.typography.bodyLarge)
                    ListKind.CHECKLIST -> Checkbox(
                        checked = block.checked,
                        onCheckedChange = { onToggleChecklist() },
                    )
                }
                Box(Modifier.weight(1f)) {
                    RichRunsField(
                        runs = block.runs,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        placeholder = "List item",
                        onFocus = onFocus,
                        onTextChanged = onTextChanged,
                        onSelectionChanged = onSelectionChanged,
                    )
                }
            }
        }
        is RichBlock.BlockQuoteBlock -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .border(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    .padding(ChronicleSpacing.sm),
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(24.dp)
                        .background(MaterialTheme.colorScheme.secondary),
                )
                Spacer(Modifier.width(ChronicleSpacing.xs))
                Box(Modifier.weight(1f)) {
                    RichRunsField(
                        runs = block.runs,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        placeholder = "Quotation",
                        onFocus = onFocus,
                        onTextChanged = onTextChanged,
                        onSelectionChanged = onSelectionChanged,
                    )
                }
            }
        }
        is RichBlock.CodeBlock -> {
            OutlinedTextField(
                value = block.code,
                onValueChange = onTextChanged,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) onFocus() },
            )
        }
        is RichBlock.MediaReferenceBlock -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Media reference preserved: ${block.caption.ifBlank { block.attachmentId }} (media viewer arrives in Phase 2A)",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(ChronicleSpacing.sm),
                )
            }
        }
        is RichBlock.RawMarkdownBlock -> {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(ChronicleSpacing.sm)) {
                    Text(
                        text = "Unsupported Markdown preserved (edit in Markdown mode)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = block.rawMarkdown,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
    }
}

@Composable
private fun RichRunsField(
    runs: List<RichTextRun>,
    textStyle: TextStyle,
    placeholder: String,
    onFocus: () -> Unit,
    onTextChanged: (String) -> Unit,
    onSelectionChanged: (TextRange) -> Unit,
) {
    val plain = remember(runs) { MarkdownCodec.runsToPlainText(runs) }
    var selection by remember { mutableStateOf(TextRange(plain.length)) }
    val linkColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant

    val transformation = remember(runs, linkColor, codeBg) {
        VisualTransformation {
            TransformedText(
                MarkdownCodec.toAnnotatedString(runs, linkColor, codeBg),
                OffsetMapping.Identity,
            )
        }
    }

    val fieldValue = TextFieldValue(
        text = plain,
        selection = TextRange(
            selection.start.coerceIn(0, plain.length),
            selection.end.coerceIn(0, plain.length),
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ChronicleSpacing.xxs),
    ) {
        if (plain.isEmpty()) {
            Text(
                text = placeholder,
                style = textStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
        BasicTextField(
            value = fieldValue,
            onValueChange = { next ->
                selection = next.selection
                onSelectionChanged(next.selection)
                if (next.text != plain) {
                    onTextChanged(next.text)
                }
            },
            textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onBackground),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            visualTransformation = transformation,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { if (it.isFocused) onFocus() },
        )
    }
}

@Composable
private fun EditorFormattingToolbar(
    mode: EditorMode,
    onHeading: (Int?) -> Unit,
    onInlineFormat: (InlineFormat) -> Unit,
    onList: (ListKind) -> Unit,
    onQuote: () -> Unit,
) {
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = ChronicleSpacing.xs, vertical = ChronicleSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ToolbarIconButton("Heading", Icons.Outlined.Title) { onHeading(2) }
            ToolbarIconButton("Bold", Icons.Outlined.FormatBold) { onInlineFormat(InlineFormat.BOLD) }
            ToolbarIconButton("Italic", Icons.Outlined.FormatItalic) { onInlineFormat(InlineFormat.ITALIC) }
            ToolbarIconButton("Strikethrough", Icons.Outlined.FormatStrikethrough) {
                onInlineFormat(InlineFormat.STRIKETHROUGH)
            }
            ToolbarIconButton("Inline code", Icons.Outlined.Code) { onInlineFormat(InlineFormat.CODE) }
            ToolbarIconButton("Bullet list", Icons.AutoMirrored.Outlined.FormatListBulleted) {
                onList(ListKind.BULLET)
            }
            ToolbarIconButton("Numbered list", Icons.Outlined.FormatListNumbered) {
                onList(ListKind.ORDERED)
            }
            ToolbarIconButton("Checklist", Icons.Outlined.Checklist) { onList(ListKind.CHECKLIST) }
            ToolbarIconButton("Block quote", Icons.Outlined.FormatQuote) { onQuote() }
            if (mode == EditorMode.MARKDOWN) {
                Text(
                    text = "MD",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = ChronicleSpacing.xs),
                )
            }
        }
    }
}

@Composable
private fun ToolbarIconButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .sizeIn(minWidth = ChronicleDimensions.minTouchTarget, minHeight = ChronicleDimensions.minTouchTarget)
            .semantics { contentDescription = label },
    ) {
        Icon(icon, contentDescription = label)
    }
}

private fun wrapSelection(value: TextFieldValue, marker: String): TextFieldValue {
    val start = value.selection.min
    val end = value.selection.max
    val selected = value.text.substring(start, end)
    val replacement = "$marker$selected$marker"
    val newText = value.text.replaceRange(start, end, replacement)
    val cursor = if (start == end) start + marker.length else end + marker.length * 2
    return TextFieldValue(newText, TextRange(cursor))
}

private fun insertLinePrefix(value: TextFieldValue, prefix: String): TextFieldValue {
    val pos = value.selection.min.coerceIn(0, value.text.length)
    val lineStart = value.text.lastIndexOf('\n', (pos - 1).coerceAtLeast(0)).let {
        if (it < 0) 0 else it + 1
    }
    val newText = value.text.substring(0, lineStart) + prefix + value.text.substring(lineStart)
    return TextFieldValue(newText, TextRange(pos + prefix.length))
}
