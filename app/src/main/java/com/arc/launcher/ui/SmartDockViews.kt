package com.arc.launcher.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherState
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.DockContext
import com.arc.launcher.data.DockRule
import com.arc.launcher.data.DockSignals
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.SmartDock
import com.arc.launcher.data.SmartDockConfig
import kotlinx.coroutines.delay

/** The smart dock right now: [rule] in charge (null = usual dock) and its [apps]. */
class SmartDockState(val rule: DockRule?, val apps: List<AppInfo>?, val dismiss: () -> Unit)

@Composable
fun rememberSmartDock(state: LauncherState, editing: Boolean): SmartDockState {
    val config = state.appearance.smartDock
    val info = LocalDeviceInfo.current
    var signals by remember { mutableStateOf<DockSignals?>(null) }
    var dismissed by remember { mutableStateOf<DockContext?>(null) }
    if (config.anyOn) LaunchedEffect(config, info) {
        while (true) {
            signals = runCatching { info.dockSignals() }.getOrNull()
            // A dismissed situation comes back next time it starts again.
            val d = dismissed
            if (d != null && signals != null && !SmartDock.matches(config.rule(d), signals!!)) dismissed = null
            delay(15_000)
        }
    }
    val rule = if (editing || !config.anyOn) null else SmartDock.active(config, signals, dismissed)
    val apps = rule?.apps?.mapNotNull { k -> state.apps.firstOrNull { it.key == k } }?.takeIf { it.isNotEmpty() }
    return SmartDockState(if (apps == null) null else rule, apps) { dismissed = rule?.context }
}

/** Settings for the smart dock: each situation on or off, its apps, and the priority order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartDockDialog(state: LauncherState, onSave: (SmartDockConfig) -> Unit, onDismiss: () -> Unit) {
    var config by remember { mutableStateOf(state.appearance.smartDock) }
    var open by remember { mutableStateOf<DockContext?>(null) }
    val info = LocalDeviceInfo.current
    val connected = remember { runCatching { info.dockSignals()?.audio }.getOrNull().orEmpty() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("smart_dock_dialog"),
        title = { Text("Smart dock") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text("The dock changes by itself. If several apply, the higher one wins.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                config.rules.forEachIndexed { i, r ->
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { open = if (open == r.context) null else r.context }.testTag("sd_open_${r.context.name}")) {
                            Text("${r.context.emoji} ${r.context.title}", fontSize = 15.sp)
                            Text(summary(r, state), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { config = config.move(r.context, -1) }, enabled = i > 0, modifier = Modifier.testTag("sd_up_${r.context.name}")) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Higher")
                        }
                        IconButton(onClick = { config = config.move(r.context, 1) }, enabled = i < config.rules.lastIndex, modifier = Modifier.testTag("sd_down_${r.context.name}")) {
                            Icon(Icons.Filled.KeyboardArrowDown, "Lower")
                        }
                        Switch(r.on, { config = config.update(r.copy(on = it)); if (it && r.apps.isEmpty()) open = r.context }, Modifier.testTag("sd_on_${r.context.name}"))
                    }
                    if (open == r.context) RuleEditor(r, state.apps, connected) { config = config.update(it) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(config) }, modifier = Modifier.testTag("sd_save")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun summary(r: DockRule, state: LauncherState): String {
    val names = r.apps.mapNotNull { k -> state.apps.firstOrNull { it.key == k }?.label }
    val apps = if (names.isEmpty()) "No apps picked" else names.joinToString(", ")
    val whenText = when (r.context) {
        DockContext.WORK -> "${dayText(r.days)} ${SmartDock.hm(r.start)}–${SmartDock.hm(r.end)}"
        DockContext.CAR -> r.device.ifBlank { "No device picked" }
        else -> r.context.hint
    }
    return "$whenText · $apps"
}

private val DAY = listOf("M", "T", "W", "T", "F", "S", "S")
private fun dayText(days: Set<Int>) = when (days) {
    setOf(1, 2, 3, 4, 5) -> "Mon–Fri"
    (1..7).toSet() -> "Every day"
    else -> days.sorted().joinToString("") { DAY[it - 1] }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleEditor(r: DockRule, apps: List<AppInfo>, connected: Set<String>, onChange: (DockRule) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 4.dp)) {
        when (r.context) {
            DockContext.WORK -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(d in r.days, { onChange(r.copy(days = if (d in r.days) r.days - d else r.days + d)) }, { Text(DAY[d - 1]) }, Modifier.testTag("sd_day_$d"))
                    }
                }
                Stepper("Starts", r.start, "sd_start") { onChange(r.copy(start = it)) }
                Stepper("Ends", r.end, "sd_end") { onChange(r.copy(end = it)) }
            }
            DockContext.CAR -> {
                if (connected.isNotEmpty()) {
                    Text("Connected now:", fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        connected.forEach { n -> FilterChip(r.device == n, { onChange(r.copy(device = n)) }, { Text(n) }, Modifier.testTag("sd_device_$n")) }
                    }
                }
                OutlinedTextField(r.device, { onChange(r.copy(device = it)) }, label = { Text("Car Bluetooth name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("sd_device"))
            }
            else -> Text(r.context.hint, fontSize = 12.sp)
        }
        Text("Apps (up to ${HomeLayout.DOCK_CAPACITY}) · ${r.apps.size} picked", fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val picked = r.apps.mapNotNull { k -> apps.firstOrNull { it.key == k } }
            (picked + apps.filterNot { it.key in r.apps }).forEach { a ->
                val on = a.key in r.apps
                FilterChip(
                    on,
                    { onChange(r.copy(apps = if (on) r.apps - a.key else if (r.apps.size < HomeLayout.DOCK_CAPACITY) r.apps + a.key else r.apps)) },
                    { Text(a.label, maxLines = 1) },
                    Modifier.testTag("sd_app_${r.context.name}_${a.label}"),
                )
            }
        }
    }
}

@Composable
private fun Stepper(label: String, minute: Int, tag: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(56.dp), fontSize = 13.sp)
        TextButton(onClick = { onChange((minute - 30 + 1440) % 1440) }, modifier = Modifier.testTag("${tag}_minus")) { Text("−") }
        Text(SmartDock.hm(minute), fontSize = 15.sp, modifier = Modifier.testTag(tag))
        TextButton(onClick = { onChange((minute + 30) % 1440) }, modifier = Modifier.testTag("${tag}_plus")) { Text("+") }
        Spacer(Modifier.weight(1f))
    }
}
