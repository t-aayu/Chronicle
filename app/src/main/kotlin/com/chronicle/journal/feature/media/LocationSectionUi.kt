package com.chronicle.journal.feature.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.EntryLocation

@Composable
fun LocationSection(
    location: EntryLocation?,
    isBackdated: Boolean,
    editable: Boolean,
    onCaptureCurrentLocation: (() -> Unit)? = null,
    onUpdatePlaceName: ((String?) -> Unit)? = null,
    onRemoveLocation: (() -> Unit)? = null,
    statusMessage: String? = null,
) {
    if (location == null && !editable) return

    var showEditPlace by remember { mutableStateOf(false) }
    var placeInput by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    Icon(Icons.Outlined.LocationOn, contentDescription = "Location", tint = MaterialTheme.colorScheme.primary)
                    Text("Location", style = MaterialTheme.typography.titleMedium)
                }
                if (editable && location != null) {
                    Row {
                        IconButton(onClick = {
                            placeInput = location.placeName.orEmpty()
                            showEditPlace = true
                        }) { Icon(Icons.Outlined.Edit, contentDescription = "Edit place name") }
                        if (onRemoveLocation != null) {
                            IconButton(onClick = onRemoveLocation) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove location")
                            }
                        }
                    }
                }
            }

            if (location != null) {
                if (!location.placeName.isNullOrBlank()) {
                    Text(location.placeName, style = MaterialTheme.typography.titleSmall)
                }
                val accText = location.accuracyMeters?.let { " · ±${it.toInt()}m" }.orEmpty()
                Text(
                    text = "%.5f, %.5f%s · %s".format(location.latitude, location.longitude, accText, location.source.label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = if (isBackdated) {
                        "Backdated entry: current device location is not attached automatically."
                    } else {
                        "No location attached."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            statusMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            if (editable && onCaptureCurrentLocation != null) {
                OutlinedButton(onClick = onCaptureCurrentLocation) {
                    Icon(Icons.Outlined.LocationOn, contentDescription = null)
                    Spacer(Modifier.width(ChronicleSpacing.xxs))
                    Text(
                        if (isBackdated) "Attach Current Device Location"
                        else if (location != null) "Replace with Current Location"
                        else "Capture Current Location",
                    )
                }
            }
        }
    }

    if (showEditPlace && location != null) {
        AlertDialog(
            onDismissRequest = { showEditPlace = false },
            title = { Text("Place Name") },
            text = {
                OutlinedTextField(
                    value = placeInput,
                    onValueChange = { placeInput = it },
                    label = { Text("Optional place label (e.g., Dehradun Academy)") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdatePlaceName?.invoke(placeInput.trim().takeIf { it.isNotEmpty() })
                    showEditPlace = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showEditPlace = false }) { Text("Cancel") } },
        )
    }
}
