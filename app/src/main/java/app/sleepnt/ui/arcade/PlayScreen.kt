@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.arcade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sleepnt.games.GameParams
import app.sleepnt.games.GameStatus
import app.sleepnt.games.Games
import app.sleepnt.games.SurvivorsGame
import app.sleepnt.missions.GameHost
import app.sleepnt.model.GameId

/** Practice a game outside an alarm. Nothing is recorded except what you see on screen. */
@Composable
fun PlayScreen(game: GameId, goal: Int, speed: Int, variant: Int, character: String, onBack: () -> Unit) {
    var round by rememberSaveable { mutableIntStateOf(0) }
    var result by remember(round) { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("${game.emoji} ${game.title}") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            val message = result
            if (message != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("You made it!", style = MaterialTheme.typography.headlineMedium)
                        Text(message, style = MaterialTheme.typography.bodyLarge)
                        Button(onClick = { round++ }, modifier = Modifier.fillMaxWidth()) { Text("Play again") }
                        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Back to games") }
                    }
                }
            } else key(round) {
                GameHost(
                    create = { Games.create(game, GameParams(goal, speed, variant), character) },
                    title = "${game.emoji}  ${game.title}",
                    howTo = game.howTo,
                ) { g ->
                    if (g.status == GameStatus.WON) {
                        result = if (g is SurvivorsGame) "Survived ${g.summary.seconds} s and defeated ${g.summary.kills} monsters." else "Well played."
                    }
                }
            }
        }
    }
}
