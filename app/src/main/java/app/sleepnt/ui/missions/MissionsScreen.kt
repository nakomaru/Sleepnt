package app.sleepnt.ui.missions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sleepnt.ServiceLocator
import app.sleepnt.model.GameId
import app.sleepnt.model.MissionType
import app.sleepnt.ui.common.SettingSwitch

/** Turn whole mission types on or off, and individual quick games. Switched-off items are hidden from new alarms. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionsScreen() {
    val settings = ServiceLocator.settings
    val enabledMissions by settings.enabledMissions.collectAsState()
    val enabledGames by settings.enabledGames.collectAsState()

    Scaffold(topBar = { TopAppBar(title = { Text("Missions") }) }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Turn off the missions you don't want. They stop appearing when you build an alarm. " +
                        "Alarms that already use one keep it until you remove it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            items(MissionType.values().filter { it != MissionType.GAME }) { type ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        SettingSwitch(
                            label = type.title,
                            checked = type in enabledMissions,
                            onChange = { settings.setMissionEnabled(type, it) },
                            hint = type.blurb,
                        )
                    }
                }
            }
            item {
                Text(
                    "Quick games",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            items(GameId.values().toList()) { game ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        SettingSwitch(
                            label = "${game.emoji}  ${game.title}",
                            checked = game in enabledGames,
                            onChange = { settings.setGameEnabled(game, it) },
                            hint = game.howTo,
                        )
                    }
                }
            }
        }
    }
}
