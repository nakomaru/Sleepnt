package app.sleepnt.ui.arcade

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sleepnt.model.GameId

/** Every quick game, always playable for practice. Whether one is used in alarms is set on the Missions tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(onPlay: (GameId) -> Unit, onSurvivorsOptions: () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("Games") }) }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(GameId.values().toList()) { game ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(game.emoji, style = MaterialTheme.typography.headlineMedium)
                        Column(Modifier.weight(1f)) {
                            Text(game.title, style = MaterialTheme.typography.titleSmall)
                            Text(game.howTo, style = MaterialTheme.typography.bodySmall)
                        }
                        if (game == GameId.SURVIVORS) {
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(onClick = { onPlay(game) }, modifier = Modifier.width(104.dp)) { Text("Play") }
                                OutlinedButton(onClick = onSurvivorsOptions, modifier = Modifier.width(104.dp)) { Text("Options") }
                            }
                        } else {
                            Button(onClick = { onPlay(game) }, modifier = Modifier.width(104.dp)) { Text("Play") }
                        }
                    }
                }
            }
        }
    }
}
