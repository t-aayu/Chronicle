package com.chronicle.journal.feature.decisions

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.DecisionRecord
import com.chronicle.journal.domain.model.DecisionReview
import com.chronicle.journal.domain.model.DecisionReviewStatus
import com.chronicle.journal.domain.model.DecisionStatus
import com.chronicle.journal.domain.repository.DecisionRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DecisionJournalScreen(
    decisionRepository: DecisionRepository,
    clockProvider: ClockProvider,
    onBack: () -> Unit,
    onOpenDecision: (ChronicleId) -> Unit,
) {
    val today = clockProvider.todayLocalDate()
    var statusFilter by remember { mutableStateOf<DecisionStatus?>(null) }
    val decisions by decisionRepository.observeDecisions(spaceId = null, status = statusFilter)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val scheduledReviews by decisionRepository.observeScheduledReviews()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val dueOrOverdue = remember(scheduledReviews, today) {
        scheduledReviews.filter { !it.scheduledDate.isAfter(today) }
    }
    val upcoming = remember(scheduledReviews, today) {
        scheduledReviews.filter { it.scheduledDate.isAfter(today) }
    }

    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Decision Journal") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "New decision")
            }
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        Text("Review Overview", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Due / Overdue: ${dueOrOverdue.size}  ·  Upcoming: ${upcoming.size}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            if (dueOrOverdue.isNotEmpty()) {
                item { Text("Due for Review", style = MaterialTheme.typography.titleMedium) }
                items(dueOrOverdue, key = { "due_${it.id.value}" }) { rev ->
                    val parent = decisions.firstOrNull { it.id == rev.decisionId }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenDecision(rev.decisionId) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.sm)) {
                            Text(
                                text = if (rev.scheduledDate.isBefore(today)) "Overdue (${rev.scheduledDate})" else "Due today (${rev.scheduledDate})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = parent?.title ?: "Decision Review",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All") },
                    )
                    DecisionStatus.entries.forEach { st ->
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = st },
                            label = { Text(st.displayName) },
                        )
                    }
                }
            }

            if (decisions.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = ChronicleSpacing.xl), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No decisions recorded yet. Capture reasoning and expected outcomes when making key decisions.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(decisions, key = { it.id.value }) { dec ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenDecision(dec.id) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                            Text(
                                text = "${dec.decisionDate} · ${dec.status.displayName} · ${dec.spaceId.replaceFirstChar { it.uppercase() }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(dec.title, style = MaterialTheme.typography.titleMedium)
                            Text("Chosen: ${dec.chosenOption}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateDecisionDialog(
            decisionRepository = decisionRepository,
            clockProvider = clockProvider,
            onDismiss = { showCreate = false },
            onCreated = { id ->
                showCreate = false
                onOpenDecision(id)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateDecisionDialog(
    decisionRepository: DecisionRepository,
    clockProvider: ClockProvider,
    onDismiss: () -> Unit,
    onCreated: (ChronicleId) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var contextText by remember { mutableStateOf("") }
    var alternativesRaw by remember { mutableStateOf("") }
    var chosenOption by remember { mutableStateOf("") }
    var rationale by remember { mutableStateOf("") }
    var assumptions by remember { mutableStateOf("") }
    var expectedOutcome by remember { mutableStateOf("") }
    var risks by remember { mutableStateOf("") }
    var spaceId by remember { mutableStateOf("personal") }
    var isDraft by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Decision Record") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                item {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        listOf("personal" to "Personal", "professional" to "Professional").forEach { (id, label) ->
                            FilterChip(selected = spaceId == id, onClick = { spaceId = id }, label = { Text(label) })
                        }
                        FilterChip(selected = isDraft, onClick = { isDraft = !isDraft }, label = { Text("Save as Draft") })
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Decision title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = contextText, onValueChange = { contextText = it }, label = { Text("Context / problem statement") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = alternativesRaw, onValueChange = { alternativesRaw = it }, label = { Text("Alternatives considered (one per line)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = chosenOption, onValueChange = { chosenOption = it }, label = { Text("Chosen option") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = rationale, onValueChange = { rationale = it }, label = { Text("Original reasoning (preserved immutably)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = expectedOutcome, onValueChange = { expectedOutcome = it }, label = { Text("Expected outcome (optional)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = assumptions, onValueChange = { assumptions = it }, label = { Text("Key assumptions (optional)") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = risks, onValueChange = { risks = it }, label = { Text("Risks (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                scope.launch {
                    val res = decisionRepository.createDecision(
                        entryId = null,
                        title = title,
                        decisionDate = clockProvider.todayLocalDate(),
                        contextStatement = contextText,
                        alternatives = alternativesRaw.lines(),
                        chosenOption = chosenOption,
                        rationale = rationale,
                        assumptions = assumptions,
                        expectedOutcome = expectedOutcome,
                        risks = risks,
                        confidenceLevel = null,
                        status = if (isDraft) DecisionStatus.DRAFT else DecisionStatus.DECIDED,
                        categoryId = null,
                        spaceId = spaceId,
                        tagIds = emptyList(),
                    )
                    when (res) {
                        is RepoResult.Success -> onCreated(res.value.id)
                        is RepoResult.Failure -> errorMsg = res.error.userMessage
                    }
                }
            }) { Text("Save Decision") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DecisionDetailScreen(
    decisionIdRaw: String,
    decisionRepository: DecisionRepository,
    clockProvider: ClockProvider,
    onBack: () -> Unit,
    onOpenSourceEntry: (ChronicleId) -> Unit,
) {
    val decisionId = ChronicleId.parseOrNull(decisionIdRaw) ?: return
    val decision by decisionRepository.observeDecision(decisionId).collectAsStateWithLifecycle(initialValue = null)
    val reviews by decisionRepository.observeReviewsForDecision(decisionId).collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val today = clockProvider.todayLocalDate()

    var pendingScheduleDate by remember { mutableStateOf<LocalDate?>(null) }
    var reschedulingReview by remember { mutableStateOf<DecisionReview?>(null) }
    var completingReview by remember { mutableStateOf<DecisionReview?>(null) }
    var showCustomDatePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val date = pendingScheduleDate
        pendingScheduleDate = null
        if (date != null) {
            scope.launch { decisionRepository.scheduleReview(decisionId, date) }
        }
    }

    fun requestSchedule(date: LocalDate) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingScheduleDate = date
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            scope.launch { decisionRepository.scheduleReview(decisionId, date) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text(decision?.title ?: "Decision") },
                actions = {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete decision")
                    }
                },
            )
        },
    ) { innerPadding ->
        val dec = decision ?: return@Scaffold
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.md),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        Text(
                            text = "Original Decision (${dec.decisionDate}) · Preserved Immutably",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (dec.contextStatement.isNotBlank()) {
                            Text("Context: ${dec.contextStatement}", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (dec.alternatives.isNotEmpty()) {
                            Text("Alternatives: ${dec.alternatives.joinToString("; ")}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("Chosen Option: ${dec.chosenOption}", style = MaterialTheme.typography.titleSmall)
                        Text("Original Reasoning: ${dec.rationale}", style = MaterialTheme.typography.bodyMedium)
                        dec.expectedOutcome?.let { Text("Expected Outcome: $it", style = MaterialTheme.typography.bodySmall) }
                        dec.assumptions?.let { Text("Assumptions: $it", style = MaterialTheme.typography.bodySmall) }
                        dec.risks?.let { Text("Risks: $it", style = MaterialTheme.typography.bodySmall) }
                        dec.entryId?.let { eId ->
                            TextButton(onClick = { onOpenSourceEntry(eId) }) { Text("Open Associated Entry") }
                        }
                    }
                }
            }

            item {
                Text("Status", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                    DecisionStatus.entries.forEach { st ->
                        FilterChip(
                            selected = dec.status == st,
                            onClick = { scope.launch { decisionRepository.updateDecisionStatus(dec.id, st) } },
                            label = { Text(st.displayName) },
                        )
                    }
                }
            }

            item {
                HorizontalDivider()
                Text("Schedule a Review", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    listOf(
                        "7 days" to today.plusDays(7),
                        "30 days" to today.plusDays(30),
                        "90 days" to today.plusDays(90),
                        "6 months" to today.plusMonths(6),
                        "1 year" to today.plusYears(1),
                    ).forEach { (label, targetDate) ->
                        OutlinedButton(onClick = { requestSchedule(targetDate) }) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text(label)
                        }
                    }
                    OutlinedButton(onClick = {
                        reschedulingReview = null
                        showCustomDatePicker = true
                    }) { Text("Custom Date") }
                }
            }

            item {
                HorizontalDivider()
                Text("Review History (${reviews.size})", style = MaterialTheme.typography.titleMedium)
            }

            items(reviews, key = { it.id.value }) { rev ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        Text(
                            text = "Scheduled: ${rev.scheduledDate} · ${rev.status.displayName}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (rev.status == DecisionReviewStatus.SCHEDULED) {
                            Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                                Button(onClick = { completingReview = rev }) { Text("Complete Review") }
                                OutlinedButton(onClick = {
                                    reschedulingReview = rev
                                    showCustomDatePicker = true
                                }) { Text("Reschedule") }
                                TextButton(onClick = {
                                    scope.launch { decisionRepository.cancelReview(rev.id) }
                                }) { Text("Cancel") }
                            }
                        } else if (rev.status == DecisionReviewStatus.COMPLETED) {
                            Text("Completed: ${rev.completedDate}", style = MaterialTheme.typography.bodySmall)
                            rev.observedOutcome?.let { Text("Observed Outcome: $it", style = MaterialTheme.typography.bodyMedium) }
                            rev.outcomeComparison?.let { Text("Vs Expected: $it", style = MaterialTheme.typography.bodySmall) }
                            rev.assumptionsOutcome?.let { Text("Assumptions: $it", style = MaterialTheme.typography.bodySmall) }
                            rev.lessonsLearned?.let { Text("Lessons Learned: $it", style = MaterialTheme.typography.bodySmall) }
                            rev.followUpAction?.let { Text("Follow-up: $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }

    if (showCustomDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = today.plusDays(7).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showCustomDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        val date = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        val targetRev = reschedulingReview
                        if (targetRev != null) {
                            scope.launch { decisionRepository.rescheduleReview(targetRev.id, date) }
                        } else {
                            requestSchedule(date)
                        }
                    }
                    showCustomDatePicker = false
                }) { Text("Set Review Date") }
            },
            dismissButton = { TextButton(onClick = { showCustomDatePicker = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }

    completingReview?.let { rev ->
        CompleteReviewDialog(
            review = rev,
            decisionRepository = decisionRepository,
            onDismiss = { completingReview = null },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Decision?") },
            text = { Text("This deletes the decision record and cancels any pending reviews.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        decisionRepository.deleteDecision(decisionId)
                        showDeleteConfirm = false
                        onBack()
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CompleteReviewDialog(
    review: DecisionReview,
    decisionRepository: DecisionRepository,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var observed by remember { mutableStateOf("") }
    var comparison by remember { mutableStateOf("") }
    var assumptionsOut by remember { mutableStateOf("") }
    var lessons by remember { mutableStateOf("") }
    var followUp by remember { mutableStateOf("") }
    var remainsAppropriate by remember { mutableStateOf<Boolean?>(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Complete Decision Review") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                item {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    OutlinedTextField(value = observed, onValueChange = { observed = it }, label = { Text("Observed outcome") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = comparison, onValueChange = { comparison = it }, label = { Text("Comparison with expected outcome") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = assumptionsOut, onValueChange = { assumptionsOut = it }, label = { Text("Which assumptions held/failed?") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = lessons, onValueChange = { lessons = it }, label = { Text("Lessons learned") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = followUp, onValueChange = { followUp = it }, label = { Text("Follow-up action (optional)") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        FilterChip(
                            selected = remainsAppropriate == true,
                            onClick = { remainsAppropriate = true },
                            label = { Text("Decision Still Sound") },
                        )
                        FilterChip(
                            selected = remainsAppropriate == false,
                            onClick = { remainsAppropriate = false },
                            label = { Text("Needs Revision") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                scope.launch {
                    val res = decisionRepository.completeReview(
                        reviewId = review.id,
                        observedOutcome = observed,
                        outcomeComparison = comparison,
                        assumptionsOutcome = assumptionsOut,
                        lessonsLearned = lessons,
                        decisionRemainsAppropriate = remainsAppropriate,
                        followUpAction = followUp,
                        sourceEntryIds = emptyList(),
                    )
                    when (res) {
                        is RepoResult.Success -> onDismiss()
                        is RepoResult.Failure -> errorMsg = res.error.userMessage
                    }
                }
            }) { Text("Save Review") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
