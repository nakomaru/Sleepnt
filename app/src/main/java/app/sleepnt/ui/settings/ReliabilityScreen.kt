@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.sleepnt.ServiceLocator
import app.sleepnt.ui.Reliability
import app.sleepnt.ui.ReliabilityItem
import kotlinx.coroutines.launch

/** Everything that must be right for alarms to ring on time, with a test alarm to prove it. */
@Composable
fun ReliabilityScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(Reliability.check(ctx)) }
    var refresh by remember { mutableIntStateOf(0) }
    var testScheduled by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LifecycleResumeEffect(refresh) { items = Reliability.check(ctx); onPauseOrDispose { } }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reliability") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "An alarm that doesn't ring is worse than no alarm. Each item below can make Android delay or block one.",
                style = MaterialTheme.typography.bodyMedium,
            )
            items.forEach { item ->
                ReliabilityCard(item) {
                    if (item.needsRuntimePermission && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else item.fix?.let {
                        try { ctx.startActivity(it) } catch (_: ActivityNotFoundException) { /* some phones lack this screen */ }
                    }
                }
            }
            Text(
                "Some phone makers (Xiaomi, Huawei, OnePlus, Samsung and others) also close background apps aggressively. " +
                    "If an alarm ever fails, allow Sleepn't to run in the background and turn off battery optimization for it.",
                style = MaterialTheme.typography.bodySmall,
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Test it", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Rings a real alarm with your default settings in about 10 seconds. Lock the phone first to test the lock screen too.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { scope.launch { ServiceLocator.controller.scheduleTest(ServiceLocator.settings.defaultConfig); testScheduled = true } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Ring a test alarm") }
                    if (testScheduled) Text("Test alarm set for about 10 seconds from now.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ReliabilityCard(item: ReliabilityItem, onFix: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                if (item.ok) Icons.Default.CheckCircle else Icons.Default.Warning, contentDescription = null,
                tint = if (item.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text(item.why, style = MaterialTheme.typography.bodySmall)
            }
            if (!item.ok) OutlinedButton(onClick = onFix) { Text("Fix") }
        }
    }
}
