package app.sleepnt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.sleepnt.domain.Oath
import app.sleepnt.domain.TextSimilarity
import app.sleepnt.model.OathConfig
import kotlin.random.Random

/** A modal oath prompt. All behavior lives in [OathPanel]; this only puts it in a window. */
@Composable
fun OathDialog(title: String, config: OathConfig, onSworn: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) { OathPanel(title, config, onSworn, onDismiss) }
    }
}

/**
 * Swear a fresh, silly oath to get past a guard or skip a wake check.
 * The text field is a normal one, so your keyboard's microphone key works for dictating it.
 */
@Composable
fun OathPanel(title: String, config: OathConfig, onSworn: () -> Unit, onDismiss: () -> Unit) {
    val oath = rememberSaveable { Oath.generate(Random.Default, config.words) }
    var typed by rememberSaveable { mutableStateOf("") }
    val ok = Oath.accepts(typed, oath, config.minSimilarityPercent)
    val similarity = (TextSimilarity.similarity(typed, oath) * 100).toInt()

    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text("Type this oath (or dictate it with your keyboard's mic). Small typos are forgiven.", style = MaterialTheme.typography.bodyMedium)
        Card(Modifier.fillMaxWidth()) { Text("“$oath”", Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium) }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Your oath") },
            supportingText = { Text(if (ok) "Close enough. You may swear." else "$similarity% there") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, autoCorrectEnabled = true),
            minLines = 3,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) { Text("Never mind") }
            TextButton(onClick = onSworn, enabled = ok) { Text("I swear") }
        }
    }
}
