@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sleepnt.ServiceLocator
import app.sleepnt.data.WakeLogEntity
import app.sleepnt.domain.Outcome
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun HistoryScreen() {
    val log by ServiceLocator.repo.observeLog().collectAsState(initial = emptyList())
    val use24h by ServiceLocator.settings.use24h.collectAsState()
    val scope = rememberCoroutineScope()
    val fmt = timeFormatter(use24h)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Wake-up history") },
                actions = { if (log.isNotEmpty()) TextButton(onClick = { scope.launch { ServiceLocator.repo.clearLog() } }) { Text("Clear") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (log.isEmpty()) {
                item { Text("Nothing yet. Every alarm that rings is recorded here.", style = MaterialTheme.typography.bodyLarge) }
            } else {
                item { Stats(log) }
                items(log, key = { it.id }) { Entry(it, fmt) }
            }
        }
    }
}

private fun timeFormatter(use24h: Boolean): DateTimeFormatter =
    if (use24h) DateTimeFormatter.ofPattern("EEE d MMM, HH:mm") else DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")

@Composable
private fun Stats(log: List<WakeLogEntity>) {
    val done = log.filter { it.outcome == Outcome.COMPLETED.name }
    val avgSnoozes = if (log.isEmpty()) 0.0 else log.sumOf { it.snoozes }.toDouble() / log.size
    val avgMinutes = done.map { (it.finishedAt - it.firedAt) / 60_000.0 }.average().takeIf { !it.isNaN() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Last ${log.size} alarms", style = MaterialTheme.typography.titleMedium)
            Text("Woke up on the first try: ${log.count { it.snoozes == 0 && it.missedWakeChecks == 0 && it.outcome == Outcome.COMPLETED.name }} of ${log.size}")
            Text("Average snoozes: %.1f".format(avgSnoozes))
            if (avgMinutes != null) Text("Average time from ring to awake: %.0f min".format(avgMinutes))
            val missed = log.count { it.outcome == Outcome.MISSED.name }
            if (missed > 0) Text("Gave up / missed entirely: $missed", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Entry(e: WakeLogEntity, fmt: DateTimeFormatter) {
    val whenStr = fmt.format(Instant.ofEpochMilli(e.firedAt).atZone(ZoneId.systemDefault()))
    val mins = (e.finishedAt - e.firedAt) / 60_000
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(listOf(whenStr, e.label).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
            Text(
                (if (e.outcome == Outcome.COMPLETED.name) "Up after ${mins} min" else "Missed") +
                    (if (e.snoozes > 0) " · ${e.snoozes} snooze${if (e.snoozes > 1) "s" else ""}" else "") +
                    (if (e.missedWakeChecks > 0) " · missed ${e.missedWakeChecks} wake check${if (e.missedWakeChecks > 1) "s" else ""}" else ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
