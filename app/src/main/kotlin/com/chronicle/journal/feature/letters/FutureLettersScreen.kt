package com.chronicle.journal.feature.letters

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.FutureLetter
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.repository.FutureLetterRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveEntryRequest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FutureLettersScreen(
    futureLetterRepository: FutureLetterRepository,
    journalRepository: JournalRepository,
    clockProvider: ClockProvider,
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val today = clockProvider.todayLocalDate()

    LaunchedEffect(today) {
        futureLetterRepository.reconcileAvailability(today)
    }

    val letters by futureLetterRepository.observeLetters(spaceId = null)
        .collectAsStateWithLifecycle(initialValue = emptyList())

    var showCreate by remember { mutableStateOf(false) }
    var earlyOpenTarget by remember { mutableStateOf<FutureLetter?>(null) }
    var deleteTarget by remember { mutableStateOf<FutureLetter?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Letters to Future Self") },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "Write future letter")
            }
        },
    ) { innerPadding ->
        if (letters.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No future letters yet. Write a sealed letter to open on a future date.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(ChronicleSpacing.md),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                items(letters, key = { it.id.value }) { letter ->
                    val isSealedLocked = letter.status == FutureLetterStatus.SEALED && today.isBefore(letter.revealDate)
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = when (letter.status) {
                                FutureLetterStatus.AVAILABLE -> MaterialTheme.colorScheme.primaryContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                        modifier = Modifier.fillMaxWidth().clickable {
                            when {
                                isSealedLocked -> earlyOpenTarget = letter
                                letter.status == FutureLetterStatus.AVAILABLE || letter.status == FutureLetterStatus.SEALED -> {
                                    scope.launch {
                                        val res = futureLetterRepository.openLetter(letter.id, today, allowEarlyOpen = false)
                                        if (res is RepoResult.Success) onOpenEntry(letter.entryId)
                                    }
                                }
                                else -> onOpenEntry(letter.entryId)
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(ChronicleSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
                        ) {
                            Icon(
                                imageVector = if (isSealedLocked) Icons.Outlined.Lock else Icons.Outlined.MailOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                                Text(
                                    text = "${letter.status.displayName} · Written ${letter.writtenDate}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = letter.titleSnapshot ?: "Letter to Future Self",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = if (isSealedLocked) {
                                        "Sealed until ${letter.revealDate} (contents hidden)"
                                    } else if (letter.openedEarly) {
                                        "Reveal date: ${letter.revealDate} · Opened early"
                                    } else {
                                        "Reveal date: ${letter.revealDate}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { deleteTarget = letter }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete letter")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var title by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var spaceId by remember { mutableStateOf("personal") }
        var revealDate by remember { mutableStateOf(today.plusYears(1)) }
        var showDatePicker by remember { mutableStateOf(false) }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Write Letter to Future Self") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                        listOf("personal" to "Personal", "professional" to "Professional").forEach { (id, label) ->
                            FilterChip(selected = spaceId == id, onClick = { spaceId = id }, label = { Text(label) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Letter title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message to your future self") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { showDatePicker = true }) {
                        Text("Reveal Date: $revealDate")
                    }
                    Text(
                        text = "Note: Sealing is an application-level experience, not cryptographic time-locking.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        if (!revealDate.isAfter(today)) {
                            errorMsg = "Choose a future reveal date."
                            return@launch
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        val saveRes = journalRepository.saveAndPublishEntry(
                            SaveEntryRequest(
                                existingEntryId = null,
                                activeDraftId = null,
                                title = title.ifBlank { "Letter to Future Self" },
                                markdownBody = body,
                                entryType = EntryType.LETTER_TO_FUTURE_SELF,
                                spaceId = spaceId,
                                occurredDate = today,
                                occurredTime = null,
                                occurredZoneId = clockProvider.zoneId,
                                templateId = null,
                                templateVersion = null,
                                expectedVersion = null,
                            ),
                        )
                        when (saveRes) {
                            is RepoResult.Failure -> errorMsg = saveRes.error.userMessage
                            is RepoResult.Success -> {
                                val sealRes = futureLetterRepository.sealOrUpdateLetter(
                                    entryId = saveRes.value.id,
                                    titleSnapshot = saveRes.value.title,
                                    writtenDate = today,
                                    revealDate = revealDate,
                                    spaceId = spaceId,
                                    sealNow = true,
                                )
                                when (sealRes) {
                                    is RepoResult.Success -> showCreate = false
                                    is RepoResult.Failure -> errorMsg = sealRes.error.userMessage
                                }
                            }
                        }
                    }
                }) { Text("Seal Letter") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } },
        )

        if (showDatePicker) {
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = revealDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        pickerState.selectedDateMillis?.let { ms ->
                            revealDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        showDatePicker = false
                    }) { Text("Set Reveal Date") }
                },
                dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
            ) { DatePicker(state = pickerState) }
        }
    }

    earlyOpenTarget?.let { letter ->
        AlertDialog(
            onDismissRequest = { earlyOpenTarget = null },
            title = { Text("Open Sealed Letter Early?") },
            text = {
                Text(
                    "This letter was intended for ${letter.revealDate}. " +
                        "Are you sure you want to open it now? Opening early will be recorded.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        val res = futureLetterRepository.openLetter(letter.id, today, allowEarlyOpen = true)
                        earlyOpenTarget = null
                        if (res is RepoResult.Success) {
                            onOpenEntry(letter.entryId)
                        }
                    }
                }) { Text("Open Now") }
            },
            dismissButton = { TextButton(onClick = { earlyOpenTarget = null }) { Text("Keep Sealed") } },
        )
    }

    deleteTarget?.let { letter ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Future Letter?") },
            text = { Text("This removes the letter and cancels its reveal reminder.") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        futureLetterRepository.deleteLetter(letter.id)
                        journalRepository.permanentlyDeleteEntry(letter.entryId)
                        deleteTarget = null
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}
