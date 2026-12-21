package com.ytmultiuploader.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@Composable
fun ScheduleDateTimeDialog(
    initialIsoUtc: String?,
    onConfirmIsoUtc: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val defaultZdt = remember(initialIsoUtc) {
        val parsed = runCatching {
            if (!initialIsoUtc.isNullOrBlank()) Instant.parse(initialIsoUtc).atZone(ZoneId.systemDefault())
            else null
        }.getOrNull()
        parsed ?: ZonedDateTime.now().plusHours(2).withMinute(0).withSecond(0).withNano(0)
    }

    var dateText by remember { mutableStateOf(defaultZdt.toLocalDate().toString()) }
    var timeText by remember {
        mutableStateOf(defaultZdt.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")))
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = {
            Text(
                "Schedule Publish Time",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Video uploads as Private and goes live automatically at this UTC-converted time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = dateText,
                        onValueChange = { dateText = it; errorText = null },
                        label = { Text("YYYY-MM-DD") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = StudioTextFieldColors(),
                        modifier = Modifier.weight(1.2f)
                    )
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = timeText,
                        onValueChange = { timeText = it; errorText = null },
                        label = { Text("HH:mm") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = StudioTextFieldColors(),
                        modifier = Modifier.weight(0.8f)
                    )
                }
                Text(
                    text = "Local zone: ${ZoneId.systemDefault().id}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (errorText != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        dismissButton = {
            Row {
                if (!initialIsoUtc.isNullOrBlank()) {
                    TextButton(onClick = { onClear(); onDismiss() }) { Text("Clear") }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val result = runCatching {
                        val date = LocalDate.parse(dateText.trim())
                        val time = LocalTime.parse(timeText.trim(), DateTimeFormatter.ofPattern("HH:mm"))
                        val zoned = ZonedDateTime.of(date, time, ZoneId.systemDefault())
                        val instant = zoned.toInstant()
                        require(instant.isAfter(Instant.now().plusSeconds(60))) {
                            "Choose a time at least 1 minute in the future."
                        }
                        instant.toString()
                    }
                    result.onSuccess { iso ->
                        onConfirmIsoUtc(iso)
                        onDismiss()
                    }.onFailure { err ->
                        errorText = err.message ?: "Use YYYY-MM-DD and HH:mm (24h)."
                    }
                }
            ) {
                Text("Set Schedule", fontWeight = FontWeight.Bold)
            }
        }
    )
}
