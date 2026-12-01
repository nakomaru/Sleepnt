@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sleepnt.ServiceLocator
import app.sleepnt.ui.AppIcon
import app.sleepnt.ui.IconSwitcher
import app.sleepnt.ui.common.Section
import app.sleepnt.ui.common.SettingSwitch

@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val use24h by ServiceLocator.settings.use24h.collectAsState()
    var chosen by remember { mutableStateOf(IconSwitcher.current(ctx)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Appearance") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section("Clock") {
                SettingSwitch("24-hour clock", use24h, { ServiceLocator.settings.setUse24h(it) })
            }
            Section("App icon") {
                Text(
                    "Your launcher may blink for a moment when you change it.",
                    style = MaterialTheme.typography.bodySmall,
                )
                // Five tiles of identical size, spread evenly across the row.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    AppIcon.values().forEach { icon ->
                        IconTile(icon, selected = icon == chosen) {
                            IconSwitcher.set(ctx, icon)
                            chosen = icon
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconTile(icon: AppIcon, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onClick)
                .padding(if (selected) 0.dp else 0.dp),
        ) {
            Image(painterResource(icon.background), null, Modifier.fillMaxSize())
            Image(painterResource(icon.foreground), null, Modifier.fillMaxSize())
        }
        Text(
            icon.title,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
