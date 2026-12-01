@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.arcade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sleepnt.games.Characters
import app.sleepnt.games.Stages
import app.sleepnt.ui.common.OptionPicker
import app.sleepnt.ui.common.PresetSlider
import app.sleepnt.ui.common.Section

/** How a Nightmare Survivors run is set up: who you play, where, how hard, and how long. */
@Composable
fun SurvivorsOptionsScreen(onBack: () -> Unit, onStart: (goal: Int, speed: Int, stage: Int, character: String) -> Unit) {
    var character by rememberSaveable { mutableStateOf("nora") }
    var stage by rememberSaveable { mutableIntStateOf(0) }
    var speed by rememberSaveable { mutableIntStateOf(3) }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    val ch = Characters.byId(character)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nightmare Survivors") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Run") {
                OptionPicker("Character", Characters.all, ch, { "${it.emoji}  ${it.name}" }, forceMenu = true) { character = it.id }
                Text(ch.blurb, style = MaterialTheme.typography.bodySmall)
                OptionPicker("Stage", Stages.all, Stages.byId(stage), { "${it.emoji}  ${it.name}" }, forceMenu = true) { stage = it.id }
                Text(Stages.byId(stage).blurb, style = MaterialTheme.typography.bodySmall)
            }
            Section("Difficulty") {
                OptionPicker(
                    "Pace", listOf(2, 3, 5, 7), speed,
                    { when (it) { 2 -> "Easy"; 3 -> "Normal"; 5 -> "Hard"; else -> "Nightmare" } },
                ) { speed = it }
                PresetSlider("Survive for", seconds, listOf(30, 60, 120, 180), { if (it < 60) "$it s" else "${it / 60} min" }) { seconds = it }
            }
            Button(onClick = { onStart(seconds, speed, stage, character) }, modifier = Modifier.fillMaxWidth()) { Text("Start run") }
        }
    }
}
