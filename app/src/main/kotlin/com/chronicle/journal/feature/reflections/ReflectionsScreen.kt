package com.chronicle.journal.feature.reflections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.ReflectionKind
import com.chronicle.journal.domain.reflection.BuiltInReflectionTemplates
import com.chronicle.journal.domain.reflection.ReflectionPeriodCalculator
import com.chronicle.journal.domain.reflection.SystemReflectionTemplate
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.ReflectionRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
import com.chronicle.journal.domain.repository.TemplateRepository
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReflectionsHubScreen(
    reflectionRepository: ReflectionRepository,
    journalRepository: JournalRepository,
    templateRepository: TemplateRepository,
    clockProvider: ClockProvider,
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
    onOpenDraft: (ChronicleId) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val today = clockProvider.todayLocalDate()

    var selectedKind by remember { mutableStateOf<ReflectionKind?>(null) }
    var activePeriodKind by remember { mutableStateOf(ReflectionKind.WEEKLY) }
    var period by remember(activePeriodKind) {
        mutableStateOf(ReflectionPeriodCalculator.periodFor(activePeriodKind, today))
    }
    var periodEntries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(period) {
        periodEntries = reflectionRepository.getEntriesInPeriod(period.startDate, period.endDate, limit = 25)
    }

    val reflections by reflectionRepository.observeReflections(kind = selectedKind, spaceId = null)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    suspend fun startFromSystemTemplate(
        template: SystemReflectionTemplate,
        targetPeriodStart: java.time.LocalDate,
        targetPeriodEnd: java.time.LocalDate,
        referencedEntries: List<ChronicleId>,
    ) {
        val draftId = ChronicleId.random()
        val periodLabel = when (template.kind) {
            ReflectionKind.DAILY, ReflectionKind.PROFESSIONAL -> targetPeriodStart.toString()
            ReflectionKind.WEEKLY -> "Week of $targetPeriodStart"
            ReflectionKind.MONTHLY -> "${targetPeriodStart.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${targetPeriodStart.year}"
            ReflectionKind.ANNUAL -> "${targetPeriodStart.year} Annual Reflection"
        }
        val refSection = if (referencedEntries.isNotEmpty()) {
            "\n\n### Referenced Entries\n" + referencedEntries.joinToString("\n") { "- chronicle://entry/${it.value}" }
        } else ""

        val res = journalRepository.saveDraft(
            SaveDraftRequest(
                draftId = draftId,
                entryId = null,
                title = "${template.title} · $periodLabel",
                markdownBody = template.toStarterMarkdown() + refSection,
                entryType = template.defaultEntryType,
                spaceId = template.defaultSpaceId,
                occurredDate = targetPeriodStart,
                occurredTime = null,
                occurredZoneId = clockProvider.zoneId,
                templateId = null,
                templateVersion = null,
            ),
        )
        if (res is RepoResult.Success) {
            onOpenDraft(draftId)
        } else if (res is RepoResult.Failure) {
            statusMessage = res.error.userMessage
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
                title = { Text("Reflections") },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.md),
        ) {
            statusMessage?.let { msg ->
                item { Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            }

            // Periodic Reflection Launcher (Daily / Weekly / Monthly / Annual)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                        Text("Start Periodic Reflection", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                            listOf(
                                ReflectionKind.DAILY,
                                ReflectionKind.WEEKLY,
                                ReflectionKind.MONTHLY,
                                ReflectionKind.ANNUAL,
                            ).forEach { kind ->
                                FilterChip(
                                    selected = activePeriodKind == kind,
                                    onClick = { activePeriodKind = kind },
                                    label = { Text(kind.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { period = ReflectionPeriodCalculator.shiftPeriod(period, -1) }) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous period")
                            }
                            Text(period.formatLabel(), style = MaterialTheme.typography.titleSmall)
                            IconButton(onClick = { period = ReflectionPeriodCalculator.shiftPeriod(period, 1) }) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next period")
                            }
                        }

                        Text(
                            text = "${periodEntries.size} journal entry/entries recorded in this period.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Button(
                            onClick = {
                                val tmpl = BuiltInReflectionTemplates.defaultForKind(activePeriodKind)
                                scope.launch {
                                    startFromSystemTemplate(
                                        template = tmpl,
                                        targetPeriodStart = period.startDate,
                                        targetPeriodEnd = period.endDate,
                                        referencedEntries = periodEntries.take(5).map { it.id },
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(Modifier.width(ChronicleSpacing.xxs))
                            Text("Start ${activePeriodKind.displayName}")
                        }
                    }
                }
            }

            // Built-in Professional Reflection Templates (F28)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                    Text("Professional Reflection Templates", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "For personal career and learning reflections only. Never store confidential government or official records.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(BuiltInReflectionTemplates.PROFESSIONAL_TEMPLATES, key = { it.id }) { tmpl ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        Text(tmpl.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(tmpl.title, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                            Button(onClick = {
                                scope.launch { startFromSystemTemplate(tmpl, today, today, emptyList()) }
                            }) { Text("Use Template") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    val copyRes = templateRepository.createTemplate(
                                        name = "${tmpl.title} (Custom)",
                                        defaultEntryType = tmpl.defaultEntryType,
                                        markdownContent = tmpl.toStarterMarkdown(),
                                        prompts = tmpl.prompts,
                                    )
                                    statusMessage = when (copyRes) {
                                        is RepoResult.Success -> "Duplicated '${tmpl.title}' into Custom Templates."
                                        is RepoResult.Failure -> copyRes.error.userMessage
                                    }
                                }
                            }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                                Spacer(Modifier.width(ChronicleSpacing.xxs))
                                Text("Duplicate")
                            }
                        }
                    }
                }
            }

            // Completed Reflections Browser
            item {
                Text("Saved Reflections", style = MaterialTheme.typography.titleLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                ) {
                    FilterChip(
                        selected = selectedKind == null,
                        onClick = { selectedKind = null },
                        label = { Text("All") },
                    )
                    ReflectionKind.entries.forEach { k ->
                        FilterChip(
                            selected = selectedKind == k,
                            onClick = { selectedKind = k },
                            label = { Text(k.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
            }

            if (reflections.isEmpty()) {
                item {
                    Text(
                        text = "No tagged periodic reflections yet. Start one above or save any reflection entry.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(reflections, key = { it.entryId.value }) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(item.entryId) },
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.md)) {
                            Text(
                                text = "${item.kind.displayName} · ${item.periodStartDate} – ${item.periodEndDate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(item.title ?: "Untitled Reflection", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
}
