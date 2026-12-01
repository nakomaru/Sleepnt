@file:OptIn(ExperimentalMaterial3Api::class)

package app.sleepnt.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.roundToInt

/** A titled group of settings. */
@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** One on/off setting with an optional one-line explanation. */
@Composable
fun SettingSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/**
 * A slider that only stops on a short list of sensible values ("5 min, 10 min, 15 min"), never on
 * every integer. [presets] must be sorted; the value snaps to the nearest one.
 */
@Composable
fun PresetSlider(
    label: String,
    value: Int,
    presets: List<Int>,
    format: (Int) -> String = { it.toString() },
    enabled: Boolean = true,
    onChange: (Int) -> Unit,
) {
    val index = presets.indices.minByOrNull { abs(presets[it] - value) } ?: 0
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(format(presets[index]), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = index.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(presets.indices)
                if (next != index) onChange(presets[next])
            },
            valueRange = 0f..presets.lastIndex.toFloat(),
            steps = (presets.size - 2).coerceAtLeast(0),
            enabled = enabled,
        )
    }
}

/**
 * Pick one of a few options. Up to four options use a segmented control (every segment is the same
 * width); more use a menu, so nothing ever wraps onto a second line.
 */
@Composable
fun <T> OptionPicker(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    forceMenu: Boolean = false,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (options.size <= 4 && !forceMenu) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, option ->
                    SegmentedButton(
                        selected = option == selected,
                        onClick = { onSelect(option) },
                        shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                        label = { Text(labelOf(option), maxLines = 1) },
                    )
                }
            }
        } else {
            Menu(options, selected, labelOf, onSelect)
        }
    }
}

@Composable
private fun <T> Menu(options: List<T>, selected: T, labelOf: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(labelOf(selected), Modifier.weight(1f), textAlign = TextAlign.Start)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.fillMaxWidth()) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(labelOf(option)) },
                    onClick = { expanded = false; onSelect(option) },
                )
            }
        }
    }
}

/** Seven equal-width day buttons, Monday first. Replaces a wrapping row of chips. */
@Composable
fun DayPicker(selected: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DayOfWeek.values().forEach { day ->
            val label = day.getDisplayName(TextStyle.NARROW, locale).uppercase()
            val on = day in selected
            val modifier = Modifier.weight(1f).height(44.dp)
            if (on) {
                FilledTonalButton(onClick = { onToggle(day) }, modifier = modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            } else {
                OutlinedButton(onClick = { onToggle(day) }, modifier = modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
