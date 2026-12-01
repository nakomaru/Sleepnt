@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.sleepnt.ui.Reliability

/** The Settings tab: a short menu. Each entry opens its own page. */
@Composable
fun SettingsScreen(onReliability: () -> Unit, onAppearance: () -> Unit, onDefaults: () -> Unit, onAbout: () -> Unit) {
    val ctx = LocalContext.current
    val attention = remember { Reliability.problems(ctx) }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            MenuRow("Reliability", if (attention == 0) "Everything is set up" else "$attention to check, so alarms ring on time", onReliability)
            HorizontalDivider()
            MenuRow("Appearance", "Clock format and app icon", onAppearance)
            HorizontalDivider()
            MenuRow("Default alarm", "The settings new alarms start with", onDefaults)
            HorizontalDivider()
            MenuRow("About", "Privacy, license and limits", onAbout)
        }
    }
}

@Composable
private fun MenuRow(title: String, supporting: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(supporting) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
