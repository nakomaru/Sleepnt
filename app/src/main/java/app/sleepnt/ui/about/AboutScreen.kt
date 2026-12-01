@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.sleepnt.ui.common.Section

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "unknown"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Sleepn't $version") {
                Text(
                    "Free software under the GNU General Public License, version 3 or later. No ads, no accounts, no tracking.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Section("Privacy") {
                Text(
                    "Everything stays on your phone. The app has no internet permission, so it cannot send anything anywhere.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Section("Limits") {
                Text(
                    "Android won't let any app block the power button, stop itself from being uninstalled, or ring from a switched-off phone. " +
                        "Sleepn't makes going back to sleep harder, not impossible.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
