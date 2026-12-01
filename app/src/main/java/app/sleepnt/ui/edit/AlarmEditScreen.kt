@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.sleepnt.ui.edit

import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.sleepnt.ServiceLocator
import app.sleepnt.domain.Guard
import app.sleepnt.domain.MissionQueue
import app.sleepnt.missions.LocalMissionEnv
import app.sleepnt.missions.MissionAvailability
import app.sleepnt.missions.MissionEnv
import app.sleepnt.missions.MissionFlow
import app.sleepnt.model.Alarm
import app.sleepnt.model.AlarmConfig
import app.sleepnt.model.GameId
import app.sleepnt.model.GameMission
import app.sleepnt.model.MathMission
import app.sleepnt.model.MissionConfig
import app.sleepnt.model.MissionPlan
import app.sleepnt.model.MissionStep
import app.sleepnt.model.MissionType
import app.sleepnt.model.PlanMode
import app.sleepnt.model.SoundConfig
import app.sleepnt.model.SoundMode
import app.sleepnt.model.TimeoutAction
import app.sleepnt.model.Track
import app.sleepnt.model.VibrationPattern
import app.sleepnt.model.VolumeConfig
import app.sleepnt.model.WakeCheckConfig
import app.sleepnt.model.defaultMission
import app.sleepnt.model.displayName
import app.sleepnt.ring.AlarmPlayer
import app.sleepnt.ui.common.DayPicker
import app.sleepnt.ui.common.OptionPicker
import app.sleepnt.ui.common.PresetSlider
import app.sleepnt.ui.common.Section
import app.sleepnt.ui.common.SettingSwitch
import app.sleepnt.ui.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.random.Random

class EditViewModel(handle: SavedStateHandle) : ViewModel() {
    val id: Long = handle.get<Long>("id") ?: 0L
    val isTemplate = id == -1L

    /** True when the guard was already passed with an oath on the way in. */
    private val unlocked: Boolean = handle.get<Boolean>("unlocked") ?: false

    var alarm by mutableStateOf<Alarm?>(null); private set
    var locked by mutableStateOf(false); private set

    init {
        viewModelScope.launch {
            alarm = if (id > 0) ServiceLocator.repo.getAlarm(id)
            else Alarm(hour = 7, minute = 0, config = ServiceLocator.settings.defaultConfig)
            locked = alarm?.let { id > 0 && !unlocked && Guard.isGuarded(it, ZonedDateTime.now()) } == true
        }
    }

    fun update(f: (Alarm) -> Alarm) { alarm = alarm?.let(f) }
    fun config(f: (AlarmConfig) -> AlarmConfig) = update { it.copy(config = f(it.config)) }

    fun save(onDone: () -> Unit) {
        val a = alarm ?: return
        ServiceLocator.appScope.launch {
            if (isTemplate) ServiceLocator.settings.defaultConfig = a.config
            else ServiceLocator.controller.save(a.copy(enabled = true, skipDate = null))
            withContext(Dispatchers.Main) { onDone() }
        }
    }
}

@Composable
fun AlarmEditScreen(onClose: () -> Unit, vm: EditViewModel = viewModel()) {
    val alarm = vm.alarm
    val use24h by ServiceLocator.settings.use24h.collectAsState()
    val title = when { vm.isTemplate -> "Default alarm"; vm.id == 0L -> "New alarm"; else -> "Edit alarm" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (alarm != null && !vm.locked) TextButton(onClick = { vm.save(onClose) }) { Text("Save") } },
            )
        },
    ) { pad ->
        if (alarm == null) return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.locked) {
                Text("This alarm is guarded. It can't be changed until it rings.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
            }
            if (!vm.isTemplate) WhenSection(alarm, use24h, vm)
            if (!vm.isTemplate) GuardSection(alarm, vm)
            MissionsSection(alarm, vm)
            SoundSection(alarm, vm)
            VolumeSection(alarm, vm)
            VibrationSection(alarm, vm)
            SnoozeSection(alarm, vm)
            WakeCheckSection(alarm, vm)
            RingSection(alarm, vm)
            Spacer(Modifier.height(48.dp))
        }
    }
}

// ───────────────────────────── When ─────────────────────────────

@Composable
private fun WhenSection(alarm: Alarm, use24h: Boolean, vm: EditViewModel) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    var pickTime by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    Section("When") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { pickTime = true }) {
                Text(formatTime(alarm.hour, alarm.minute, use24h), style = MaterialTheme.typography.displayMedium)
            }
        }
        DayPicker(alarm.days) { d -> vm.update { it.copy(days = if (d in it.days) it.days - d else it.days + d, date = null) } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.weight(1f)) {
                Text(alarm.date?.toString() ?: "Pick one date instead")
            }
            if (alarm.date != null) TextButton(onClick = { vm.update { it.copy(date = null) } }) { Text("Clear") }
        }
        OutlinedTextField(
            value = alarm.label,
            onValueChange = { l -> vm.update { it.copy(label = l) } },
            label = { Text("Label") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SettingSwitch(
            "Heads-up notification before it rings", alarm.config.preAlarm.enabled,
            { on -> vm.config { it.copy(preAlarm = it.preAlarm.copy(enabled = on)) } },
            hint = "Includes a Skip button for this one occurrence",
        )
        if (alarm.config.preAlarm.enabled) {
            PresetSlider("Notify before", alarm.config.preAlarm.minutesBefore, listOf(5, 10, 15, 30, 60), { "$it min" }) { m ->
                vm.config { it.copy(preAlarm = it.preAlarm.copy(minutesBefore = m)) }
            }
        }
    }
    if (pickTime) {
        val state = rememberTimePickerState(alarm.hour, alarm.minute, use24h)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            confirmButton = { TextButton(onClick = { vm.update { it.copy(hour = state.hour, minute = state.minute) }; pickTime = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } },
            text = { TimePicker(state = state) },
        )
    }
    if (pickDate) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        vm.update { it.copy(date = d, days = emptySet()) }
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

// ───────────────────────────── Guard ─────────────────────────────

private val forgivenessChoices = listOf("Strict" to 95, "Normal" to 90, "Forgiving" to 80)

@Composable
private fun GuardSection(alarm: Alarm, vm: EditViewModel) {
    val g = alarm.config.guard
    val oath = alarm.config.oath
    Section("Guard") {
        PresetSlider(
            "Guard before it rings", g.minutes, listOf(0, 5, 10, 15, 30, 45, 60, 90, 120, 180),
            { if (it == 0) "Off" else "$it min" },
        ) { m -> vm.config { it.copy(guard = it.guard.copy(minutes = m)) } }
        Text(
            "While guarded, this alarm can't be edited, turned off or deleted. It protects you from your sleepy self.",
            style = MaterialTheme.typography.bodySmall,
        )
        if (g.minutes > 0) {
            SettingSwitch(
                "Allow an oath to get past the guard", g.oathBypass,
                { on -> vm.config { it.copy(guard = it.guard.copy(oathBypass = on)) } },
                hint = "You type a long, random oath. Small typos are forgiven.",
            )
        }
        if ((g.minutes > 0 && g.oathBypass) || (alarm.config.wakeCheck.enabled && alarm.config.wakeCheck.oathBypass)) {
            OathSettings(oath) { o -> vm.config { it.copy(oath = o) } }
        }
    }
}

/** Oath length and typo tolerance, shared by the guard and the wake check. */
@Composable
internal fun OathSettings(oath: app.sleepnt.model.OathConfig, onChange: (app.sleepnt.model.OathConfig) -> Unit) {
    PresetSlider("Oath length", oath.words, listOf(8, 12, 16, 20, 24, 30), { "$it words" }) { onChange(oath.copy(words = it)) }
    val current = forgivenessChoices.minByOrNull { kotlin.math.abs(it.second - oath.minSimilarityPercent) }!!
    OptionPicker("Typo tolerance", forgivenessChoices, current, { it.first }) { onChange(oath.copy(minSimilarityPercent = it.second)) }
}

// ───────────────────────────── Missions ─────────────────────────────

@Composable
private fun MissionsSection(alarm: Alarm, vm: EditViewModel) {
    val ctx = LocalContext.current
    val plan = alarm.config.missions
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var testing by remember { mutableStateOf<MissionStep?>(null) }
    var pendingTest by remember { mutableStateOf<MissionStep?>(null) }

    val askPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pendingTest?.let { testing = it; pendingTest = null }
    }

    fun setSteps(list: List<MissionStep>) = vm.config { it.copy(missions = it.missions.copy(steps = list)) }
    fun addStep(m: MissionConfig) {
        setSteps(plan.steps + MissionStep(m))
        editing = plan.steps.size
        val missing = MissionAvailability.missingPermissions(ctx, m)
        if (missing.isNotEmpty()) askPermissions.launch(missing.toTypedArray())
    }
    fun update(i: Int, f: (MissionStep) -> MissionStep) = setSteps(plan.steps.toMutableList().also { it[i] = f(it[i]) })

    Section("Wake-up missions") {
        Text(
            if (plan.steps.isEmpty()) "No missions. The alarm only needs a tap to turn off."
            else "Each step can repeat and get harder as it goes.",
            style = MaterialTheme.typography.bodyMedium,
        )
        plan.steps.forEachIndexed { i, step ->
            val m = step.mission
            val perms = MissionAvailability.missingPermissions(ctx, m)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${i + 1}. ${if (m is GameMission) m.game.emoji + " " else ""}${m.displayName}", style = MaterialTheme.typography.titleSmall)
                    Text(m.summary(), style = MaterialTheme.typography.bodySmall)
                    m.needsSetup()?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (perms.isNotEmpty()) TextButton(onClick = { askPermissions.launch(perms.toTypedArray()) }) { Text("Allow ${m.displayName}") }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        IconButton(onClick = {
                            val missing = MissionAvailability.missingPermissions(ctx, m)
                            if (missing.isEmpty()) testing = step else { pendingTest = step; askPermissions.launch(missing.toTypedArray()) }
                        }) { Icon(Icons.Default.PlayArrow, "Try it") }
                        IconButton(onClick = { editing = i }) { Icon(Icons.Default.Edit, "Edit") }
                        IconButton(enabled = i > 0, onClick = { setSteps(plan.steps.toMutableList().apply { add(i - 1, removeAt(i)) }) }) { Icon(Icons.Default.ArrowUpward, "Move up") }
                        IconButton(enabled = i < plan.steps.lastIndex, onClick = { setSteps(plan.steps.toMutableList().apply { add(i + 1, removeAt(i)) }) }) { Icon(Icons.Default.ArrowDownward, "Move down") }
                        IconButton(onClick = { setSteps(plan.steps.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Default.Close, "Remove") }
                    }

                    PresetSlider("Repeats", step.repeats, listOf(1, 2, 3, 4, 5, 6, 8, 10), { "×$it" }) { r -> update(i) { it.copy(repeats = r) } }
                    PresetSlider("Difficulty", step.difficulty, listOf(1, 2, 3, 4, 5), { difficultyNames[it] }) { d ->
                        update(i) { it.copy(difficulty = d, maxDifficulty = if (it.maxDifficulty > d) it.maxDifficulty else 0) }
                    }
                    if (step.repeats > 1) {
                        PresetSlider(
                            "Ramp up to", step.maxDifficulty.coerceAtLeast(step.difficulty), listOf(1, 2, 3, 4, 5),
                            { if (it <= step.difficulty) "No ramp" else difficultyNames[it] },
                        ) { d -> update(i) { it.copy(maxDifficulty = if (d > it.difficulty) d else 0) } }
                    }
                }
            }
        }
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Add a mission")
        }

        if (plan.steps.size > 1 || plan.steps.any { it.repeats > 1 }) {
            OptionPicker(
                "Order", PlanMode.values().toList(), plan.mode,
                { when (it) { PlanMode.IN_ORDER -> "As listed"; PlanMode.EASY_TO_HARD -> "Easy first"; PlanMode.SHUFFLE -> "Shuffled"; PlanMode.RANDOM_ONE -> "One at random" } },
            ) { m -> vm.config { it.copy(missions = it.missions.copy(mode = m)) } }
            Text(
                when (plan.mode) {
                    PlanMode.IN_ORDER -> "Runs the steps exactly as listed."
                    PlanMode.EASY_TO_HARD -> "Gentlest first, hardest last. Equally hard ones come in random order."
                    PlanMode.SHUFFLE -> "Everything, in a different random order each time."
                    PlanMode.RANDOM_ONE -> "Only one step per alarm, picked at random."
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (plan.steps.isNotEmpty()) {
            SettingSwitch(
                "Harder after each snooze", plan.escalate,
                { on -> vm.config { it.copy(missions = it.missions.copy(escalate = on)) } },
                hint = "Each snooze or missed wake check raises every step by one level",
            )
            PresetSlider(
                "“Can't do this” button after", plan.fallbackAfterMinutes, listOf(0, 1, 2, 5, 10, 15, 30),
                { if (it == 0) "Never" else "$it min" },
            ) { m -> vm.config { it.copy(missions = it.missions.copy(fallbackAfterMinutes = m)) } }
            Text(
                "Missions that this phone can't run are swapped out automatically, so a broken sensor can't keep you in bed.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (adding) AddMissionDialog(
        onPick = { adding = false; addStep(it) },
        onDismiss = { adding = false },
    )
    editing?.let { idx ->
        plan.steps.getOrNull(idx)?.let { current ->
            MissionEditorDialog(
                initial = current.mission,
                onDismiss = { editing = null },
                onSave = { updated -> update(idx) { it.copy(mission = updated) }; editing = null },
            )
        } ?: run { editing = null }
    }
    testing?.let { st -> MissionTestDialog(st) { testing = null } }
}

/** Only the missions and games switched on in the Missions tab are offered here. */
@Composable
private fun AddMissionDialog(onPick: (MissionConfig) -> Unit, onDismiss: () -> Unit) {
    val enabledMissions by ServiceLocator.settings.enabledMissions.collectAsState()
    val enabledGames by ServiceLocator.settings.enabledGames.collectAsState()
    val types = MissionType.values().filter { it != MissionType.GAME && it in enabledMissions }
    val games = GameId.values().filter { it in enabledGames }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a mission") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                if (types.isEmpty() && games.isEmpty()) {
                    Text("Every mission is switched off. Turn some on in the Missions tab.", style = MaterialTheme.typography.bodyMedium)
                }
                types.forEach { t ->
                    TextButton(onClick = { onPick(defaultMission(t)) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Text(t.title, style = MaterialTheme.typography.titleMedium)
                            Text(t.blurb, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (games.isNotEmpty()) {
                    Text("Quick games", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
                    games.forEach { g ->
                        TextButton(onClick = { onPick(GameMission(g)) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text("${g.emoji}  ${g.title}", style = MaterialTheme.typography.titleMedium)
                                Text(g.howTo, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Runs one step exactly as it would at 6 a.m. (every repeat, at its difficulty) with nothing ringing and no rewards. */
@Composable
fun MissionTestDialog(step: MissionStep, onClose: () -> Unit) {
    var passed by remember { mutableStateOf(false) }
    val queue = remember(step) { MissionQueue.build(MissionPlan(listOf(step), PlanMode.IN_ORDER, escalate = false), 0, Random.Default) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("Try it. Nothing will ring.", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(8.dp))
                androidx.compose.runtime.CompositionLocalProvider(LocalMissionEnv provides MissionEnv(duckDuringVoice = false, preview = true)) {
                    Column(Modifier.weight(1f)) {
                        if (passed) {
                            Text("Done!", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        } else {
                            MissionFlow(queue, preview = true, fallbackAfterMs = 0, onAllDone = { passed = true })
                        }
                    }
                }
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(if (passed) "Close" else "Stop") }
            }
        }
    }
}

// ───────────────────────────── Sound ─────────────────────────────

@Composable
private fun SoundSection(alarm: Alarm, vm: EditViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sound = alarm.config.sound
    var testing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun setSound(f: (SoundConfig) -> SoundConfig) = vm.config { it.copy(sound = f(it.sound)) }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        scope.launch {
            val added = mutableListOf<Track>()
            for (u in uris) SoundFiles.import(ctx, u).onSuccess { added += it }.onFailure { error = "Couldn't add a file: ${it.message}" }
            if (added.isNotEmpty()) setSound { it.copy(mode = SoundMode.CUSTOM, tracks = it.tracks + added) }
        }
    }
    val pickRingtone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            if (uri != null) {
                val title = RingtoneManager.getRingtone(ctx, uri)?.getTitle(ctx) ?: "Ringtone"
                setSound { it.copy(mode = SoundMode.CUSTOM, tracks = it.tracks + Track(uri.toString(), title)) }
            }
        }
    }

    DisposableEffect(testing, sound) {
        val p = if (testing) AlarmPlayer(ctx, sound, alarm.config.volume.copy(rampEnabled = false)).also { it.start(scope) } else null
        onDispose { p?.stop() }
    }
    LaunchedEffect(testing) { if (testing) { delay(8_000); testing = false } }

    Section("Sound") {
        OptionPicker(
            "Source", SoundMode.values().toList(),
            sound.mode,
            { when (it) { SoundMode.DEFAULT -> "System"; SoundMode.CUSTOM -> "My music"; SoundMode.SILENT -> "Silent" } },
        ) { m -> setSound { it.copy(mode = m) } }
        if (sound.mode == SoundMode.CUSTOM) {
            sound.tracks.forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.title, Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = { SoundFiles.deleteCopy(ctx, t); setSound { it.copy(tracks = it.tracks.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Default.Close, "Remove") }
                }
            }
            if (sound.tracks.isEmpty()) Text("Nothing picked yet. The system alarm sound plays instead.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickFiles.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f)) { Text("Add files") }
                OutlinedButton(
                    onClick = {
                        pickRingtone.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("System sound") }
            }
            if (sound.tracks.size > 1) SettingSwitch("Shuffle", sound.shuffle, { on -> setSound { it.copy(shuffle = on) } }, hint = "Otherwise the tracks play in order, looping")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (sound.mode != SoundMode.SILENT) {
            OutlinedButton(onClick = { testing = !testing }, modifier = Modifier.fillMaxWidth()) { Text(if (testing) "Stop preview" else "Preview") }
        }
    }
}

// ───────────────────────────── Volume & vibration ─────────────────────────────

@Composable
private fun VolumeSection(alarm: Alarm, vm: EditViewModel) {
    val v = alarm.config.volume
    fun set(f: (VolumeConfig) -> VolumeConfig) = vm.config { it.copy(volume = f(it.volume)) }
    Section("Volume") {
        PresetSlider("Alarm volume", v.targetPercent, listOf(10, 25, 40, 50, 60, 70, 80, 90, 100), { "$it%" }) { p -> set { it.copy(targetPercent = p) } }
        SettingSwitch("Keep the volume up", v.enforce, { on -> set { it.copy(enforce = on) } }, hint = "While it rings, turning the volume down snaps it back")
        SettingSwitch("Fade in gradually", v.rampEnabled, { on -> set { it.copy(rampEnabled = on) } })
        if (v.rampEnabled) {
            PresetSlider("Fade in over", v.rampSeconds, listOf(5, 15, 30, 60, 120, 300), { if (it < 60) "$it s" else "${it / 60} min" }) { s -> set { it.copy(rampSeconds = s) } }
            PresetSlider("Start at", v.startPercent, listOf(0, 5, 10, 20, 30, 50), { "$it%" }) { s -> set { it.copy(startPercent = s) } }
        }
        SettingSwitch("Restore my volume afterwards", v.restoreAfter, { on -> set { it.copy(restoreAfter = on) } })
        SettingSwitch("Always use the phone speaker", v.forceSpeaker, { on -> set { it.copy(forceSpeaker = on) } }, hint = "Ignores headphones and Bluetooth")
        SettingSwitch("Lower it while a voice mission listens", v.duckDuringVoice, { on -> set { it.copy(duckDuringVoice = on) } })
    }
}

@Composable
private fun VibrationSection(alarm: Alarm, vm: EditViewModel) {
    val vib = alarm.config.vibration
    Section("Vibration") {
        OptionPicker(
            "Pattern", VibrationPattern.values().toList(), vib.pattern,
            { it.name.lowercase().replaceFirstChar(Char::uppercase) },
        ) { p -> vm.config { it.copy(vibration = it.vibration.copy(pattern = p)) } }
        if (vib.pattern != VibrationPattern.OFF) {
            SettingSwitch("Start gently and build up", vib.ramp, { on -> vm.config { it.copy(vibration = it.vibration.copy(ramp = on)) } })
        }
    }
}

// ───────────────────────────── Snooze ─────────────────────────────

@Composable
private fun SnoozeSection(alarm: Alarm, vm: EditViewModel) {
    val s = alarm.config.snooze
    var editChallenge by remember { mutableStateOf(false) }
    fun set(f: (app.sleepnt.model.SnoozeConfig) -> app.sleepnt.model.SnoozeConfig) = vm.config { it.copy(snooze = f(it.snooze)) }
    Section("Snooze") {
        SettingSwitch("Allow snoozing", s.enabled, { on -> set { it.copy(enabled = on) } })
        if (s.enabled) {
            PresetSlider("Snooze for", s.minutes, listOf(1, 2, 3, 5, 7, 9, 10, 15, 20, 30), { "$it min" }) { m -> set { it.copy(minutes = m) } }
            SettingSwitch("No limit on snoozes", s.unlimited, { on -> set { it.copy(unlimited = on) } })
            if (!s.unlimited) PresetSlider("Snoozes allowed", s.maxCount, listOf(1, 2, 3, 5, 10)) { c -> set { it.copy(maxCount = c) } }
            PresetSlider("Each snooze is shorter by", s.shrinkMinutes, listOf(0, 1, 2, 3, 5), { if (it == 0) "Not shorter" else "$it min" }) { m -> set { it.copy(shrinkMinutes = m) } }
            SettingSwitch(
                "Require a mission to snooze", s.challenge != null,
                { on -> set { it.copy(challenge = if (on) MissionStep(MathMission(2), difficulty = 2) else null) } },
            )
            s.challenge?.let { ch ->
                OutlinedButton(onClick = { editChallenge = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Snooze mission: ${ch.mission.displayName}, ${ch.mission.summary()}")
                }
            }
        }
    }
    if (editChallenge && s.challenge != null) {
        MissionEditorDialog(
            s.challenge.mission,
            onDismiss = { editChallenge = false },
            onSave = { m -> set { it.copy(challenge = it.challenge?.copy(mission = m)) }; editChallenge = false },
        )
    }
}

// ───────────────────────────── Wake check ─────────────────────────────

@Composable
private fun WakeCheckSection(alarm: Alarm, vm: EditViewModel) {
    val w = alarm.config.wakeCheck
    fun set(f: (WakeCheckConfig) -> WakeCheckConfig) = vm.config { it.copy(wakeCheck = f(it.wakeCheck)) }
    Section("Wake check") {
        SettingSwitch(
            "Check that I'm still awake", w.enabled, { on -> set { it.copy(enabled = on) } },
            hint = "A few minutes after you finish the missions, a light buzz and one button. Miss it and the alarm rings again.",
        )
        if (w.enabled) {
            PresetSlider("Check after", w.delayMinutes, listOf(1, 2, 3, 5, 10, 15, 20, 30, 45, 60), { "$it min" }) { m -> set { it.copy(delayMinutes = m) } }
            PresetSlider("Time to press the button", w.responseSeconds, listOf(15, 30, 45, 60, 90, 120, 180, 300), { "$it s" }) { s -> set { it.copy(responseSeconds = s) } }
            PresetSlider("Number of checks", w.checks, listOf(1, 2, 3, 5)) { c -> set { it.copy(checks = c) } }
            SettingSwitch("Light vibration", w.vibrate, { on -> set { it.copy(vibrate = on) } })
            SettingSwitch("Move the button each time", w.randomizeButton, { on -> set { it.copy(randomizeButton = on) } }, hint = "Harder to hit from muscle memory")
            SettingSwitch("Do the missions again if I miss it", w.missionsOnReRing, { on -> set { it.copy(missionsOnReRing = on) } })
            SettingSwitch("Allow skipping with an oath", w.oathBypass, { on -> set { it.copy(oathBypass = on) } })
            if (w.oathBypass) OathSettings(alarm.config.oath) { o -> vm.config { it.copy(oath = o) } }
        }
    }
}

// ───────────────────────────── Ring behavior ─────────────────────────────

@Composable
private fun RingSection(alarm: Alarm, vm: EditViewModel) {
    val r = alarm.config.ring
    fun set(f: (app.sleepnt.model.RingConfig) -> app.sleepnt.model.RingConfig) = vm.config { it.copy(ring = f(it.ring)) }
    Section("If nobody responds") {
        OptionPicker(
            "After the ring time runs out", TimeoutAction.values().toList(), r.timeoutAction,
            { when (it) { TimeoutAction.KEEP_RINGING -> "Keep ringing"; TimeoutAction.STOP -> "Give up"; TimeoutAction.PAUSE_AND_RETRY -> "Retry" } },
        ) { a -> set { it.copy(timeoutAction = a) } }
        if (r.timeoutAction != TimeoutAction.KEEP_RINGING) {
            PresetSlider("Ring for up to", r.timeoutMinutes, listOf(5, 10, 15, 20, 30, 45, 60), { "$it min" }) { m -> set { it.copy(timeoutMinutes = m) } }
        }
        if (r.timeoutAction == TimeoutAction.PAUSE_AND_RETRY) {
            PresetSlider("Retry after", r.retryMinutes, listOf(1, 2, 5, 10, 15, 30), { "$it min" }) { m -> set { it.copy(retryMinutes = m) } }
            PresetSlider("Retries", r.maxRetries, listOf(1, 2, 3, 5, 10)) { m -> set { it.copy(maxRetries = m) } }
        }
        SettingSwitch("Full brightness while ringing", r.fullBrightness, { on -> set { it.copy(fullBrightness = on) } })
    }
}
