@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.sleepnt.ui.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.sleepnt.ServiceLocator
import app.sleepnt.domain.Guard
import app.sleepnt.domain.Phase
import app.sleepnt.model.Alarm
import app.sleepnt.model.displayName
import app.sleepnt.ui.OathDialog
import app.sleepnt.ui.Reliability
import app.sleepnt.ui.daysSummary
import app.sleepnt.ui.formatDuration
import app.sleepnt.ui.formatEpoch
import app.sleepnt.ui.formatTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.ZonedDateTime

class ListViewModel : ViewModel() {
    private val repo = ServiceLocator.repo
    private val controller = ServiceLocator.controller

    val alarms = repo.observeAlarms().map { list -> list.filterNot { it.isTest } }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sessions = repo.observeSessions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setEnabled(id: Long, enabled: Boolean) = viewModelScope.launch { controller.setEnabled(id, enabled) }
    fun delete(id: Long) = viewModelScope.launch { controller.delete(id) }
    fun skipNext(id: Long) = viewModelScope.launch { controller.skipNext(id) }
    fun clearSkip(id: Long) = viewModelScope.launch { controller.clearSkip(id) }
    fun duplicate(a: Alarm) = viewModelScope.launch { controller.save(a.copy(id = 0)) }
    fun skipWakeCheck(id: Long) = ServiceLocator.appScope.launch { ServiceLocator.coordinator.wakeCheckBypassed(id) }
}

@Composable
fun AlarmListScreen(onEdit: (id: Long, unlocked: Boolean) -> Unit, onOpenReliability: () -> Unit, vm: ListViewModel = viewModel()) {
    val alarms by vm.alarms.collectAsState()
    val sessions by vm.sessions.collectAsState()
    val use24h by ServiceLocator.settings.use24h.collectAsState()
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = ZonedDateTime.now(); delay(15_000) } }

    var problems by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { problems = Reliability.problems(ctx); onPauseOrDispose { } }

    /** A guarded alarm asks for an oath (if it allows one) before letting you change it. */
    var oathFor by remember { mutableStateOf<Pair<Alarm, () -> Unit>?>(null) }
    fun guarded(alarm: Alarm, action: () -> Unit) {
        if (!Guard.isGuarded(alarm, now)) { action(); return }
        if (alarm.config.guard.oathBypass) oathFor = alarm to action
        else scope.launch { snackbar.showSnackbar("Guarded until this alarm has rung. No tampering!") }
    }

    val next = alarms.mapNotNull { a -> ServiceLocator.controller.nextTrigger(a)?.let { a to it } }.minByOrNull { it.second }
    val pendingChecks = sessions.filter { it.phase == Phase.WAKE_WAIT || it.phase == Phase.WAKE_PROMPT }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Alarms") }) },
        floatingActionButton = { FloatingActionButton(onClick = { onEdit(0, false) }) { Icon(Icons.Default.Add, "Add alarm") } },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    next?.let { "Next alarm in ${formatDuration(Duration.between(now, it.second))}" } ?: "No upcoming alarms",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (problems > 0) item {
                Card(onClick = onOpenReliability, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Warning, null)
                        Text("$problems setting${if (problems > 1) "s" else ""} may stop alarms from ringing reliably. Tap to fix.")
                    }
                }
            }
            items(pendingChecks, key = { "wake-${it.alarmId}" }) { s ->
                val alarm = alarms.firstOrNull { it.id == s.alarmId }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Wake check pending${alarm?.label?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            if (s.phase == Phase.WAKE_PROMPT) "It's checking right now." else "Next check at ${s.timer?.at?.let { formatEpoch(it, use24h) }}. Stay up.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (alarm?.config?.wakeCheck?.oathBypass == true) {
                            var oath by remember { mutableStateOf(false) }
                            TextButton(onClick = { oath = true }) { Text("Skip with an oath") }
                            if (oath) OathDialog("Skip the wake check", alarm.config.oath, onSworn = { oath = false; vm.skipWakeCheck(s.alarmId) }, onDismiss = { oath = false })
                        }
                    }
                }
            }
            items(alarms, key = { it.id }) { alarm ->
                val locked = Guard.isGuarded(alarm, now)
                AlarmCard(
                    alarm, use24h, locked,
                    onClick = { guarded(alarm) { onEdit(alarm.id, locked) } },
                    onToggle = { on -> guarded(alarm) { vm.setEnabled(alarm.id, on) } },
                    onDelete = { guarded(alarm) { vm.delete(alarm.id) } },
                    onDuplicate = { vm.duplicate(alarm) },
                    onSkip = { guarded(alarm) { vm.skipNext(alarm.id) } },
                    onClearSkip = { vm.clearSkip(alarm.id) },
                )
            }
            if (alarms.isEmpty()) item {
                Text("Tap + to add your first alarm.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 32.dp))
            }
        }
    }

    oathFor?.let { (alarm, action) ->
        OathDialog("This alarm is guarded", alarm.config.oath, onSworn = { oathFor = null; action() }, onDismiss = { oathFor = null })
    }
}

@Composable
private fun AlarmCard(
    alarm: Alarm, use24h: Boolean, locked: Boolean,
    onClick: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit,
    onDuplicate: () -> Unit, onSkip: () -> Unit, onClearSkip: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(formatTime(alarm.hour, alarm.minute, use24h), style = MaterialTheme.typography.displaySmall)
                    Text(
                        listOf(daysSummary(alarm), alarm.label).filter { it.isNotBlank() }.joinToString(" · ") +
                            if (alarm.skipDate != null) " · skipping ${alarm.skipDate}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (locked) Icon(Icons.Default.Lock, "Guarded")
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (alarm.repeats && alarm.enabled) {
                            DropdownMenuItem(
                                text = { Text(if (alarm.skipDate == null) "Skip next" else "Don't skip") },
                                onClick = { menu = false; if (alarm.skipDate == null) onSkip() else onClearSkip() },
                            )
                        }
                        DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; onDuplicate() })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                    }
                }
            }
            val c = alarm.config
            val chips = buildList {
                c.missions.steps.forEach { st -> add(st.mission.displayName + if (st.repeats > 1) " ×${st.repeats}" else "") }
                if (c.wakeCheck.enabled) add("Wake check ${c.wakeCheck.delayMinutes} min")
                if (c.guard.minutes > 0) add("Guard ${c.guard.minutes} min")
                add(if (!c.snooze.enabled) "No snooze" else if (c.snooze.unlimited) "Snooze, unlimited" else "Snooze ×${c.snooze.maxCount}")
            }
            if (chips.isNotEmpty()) Text(chips.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
