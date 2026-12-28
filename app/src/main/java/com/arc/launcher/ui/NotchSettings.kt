package com.arc.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Crop169
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.OpenWith
import androidx.compose.material.icons.outlined.PhotoSizeSelectSmall
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.AlertItem
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.CallItem
import com.arc.launcher.data.ChargingItem
import com.arc.launcher.data.MusicItem
import com.arc.launcher.data.NotchItem
import com.arc.launcher.data.NotchSettings
import androidx.compose.material.icons.outlined.Speed
import com.arc.launcher.data.TimerItem

/** Sample content for the preview in Settings. */
internal enum class NotchDemo(val title: String) { CALL("Call"), ONGOING("On a call"), MUSIC("Music"), CHARGING("Charging"), ALERT("Notification"), TIMER("Timer"), SPEED("Speed") }

internal fun demoItem(d: NotchDemo, now: Long): NotchItem = when (d) {
    NotchDemo.CALL -> CallItem("demo", "demo", "Daisy Williams", incoming = true, answer = {}, decline = {})
    NotchDemo.ONGOING -> CallItem("demo", "demo", "Daisy Williams", incoming = false, startedAt = now - 4_000, hangUp = {}, speaker = {})
    NotchDemo.MUSIC -> MusicItem("demo", "demo", "Midnight drive", "Arc sessions", playing = true, playPause = {}, next = {}, previous = {})
    NotchDemo.CHARGING -> ChargingItem(82)
    NotchDemo.ALERT -> AlertItem("demo", "demo", "Alex: are we still on for lunch?")
    NotchDemo.TIMER -> TimerItem("demo", "demo", "Pasta", now + 4 * 60_000, countDown = true)
    NotchDemo.SPEED -> com.arc.launcher.data.SpeedItem(2_400_000, 180_000)
}

@Composable
internal fun NotchSection(state: LauncherState, accessibilityEnabled: Boolean, notificationAccess: Boolean, onEvent: (LauncherEvent) -> Unit) {
    val look = state.appearance
    val notch = look.notch
    fun set(n: NotchSettings) = onEvent(LauncherEvent.SetAppearance(look.copy(notch = n)))
    var showApps by remember { mutableStateOf(false) }

    SectionTitle("Dynamic notch")
    val needs = overlayNeeds(state, notificationAccess, accessibilityEnabled, frontApp = false)
    ToggleRow(
        "Dynamic notch",
        if (needs.isEmpty()) "Calls, music, timers and notifications grow out of the camera"
        else "Needs ${needs.joinToString(" and ") { it.name }} (asked when turned on)",
        Icons.Outlined.Crop169, notch.enabled, "notch_on",
    ) { on ->
        set(notch.copy(enabled = on))
        if (on) needs.firstOrNull()?.let { onEvent(it.ask) }
    }
    if (!notch.enabled) return
    NeedsRow(needs, "notch_needs", onEvent)

    NotchPreview(notch)
    Text(
        "Shown on your screen only. Nothing is saved or sent.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
    )
    ToggleRow("Calls", "Answer, decline and hang up from the notch", Icons.Outlined.Call, notch.calls, "notch_calls") { set(notch.copy(calls = it)) }
    ToggleRow("Music", "What's playing, with play, pause and skip", Icons.Outlined.MusicNote, notch.music, "notch_music") { set(notch.copy(music = it)) }
    ToggleRow("Timers", "Timers and stopwatches counting", Icons.Outlined.Timer, notch.timers, "notch_timers") { set(notch.copy(timers = it)) }
    ToggleRow("Charging", "Battery level when you plug in", Icons.Outlined.BatteryChargingFull, notch.charging, "notch_charging") { set(notch.copy(charging = it)) }
    ToggleRow("Notifications", "App and sender pop out for a moment", Icons.Outlined.Notifications, notch.alerts, "notch_alerts") { set(notch.copy(alerts = it)) }
    ToggleRow("Internet speed", "Download and upload speed while data is moving", Icons.Outlined.Speed, notch.speed, "notch_speed_toggle") { set(notch.copy(speed = it)) }
    if (notch.speed) SpeedModeChips {
        com.arc.launcher.data.SpeedPillMode.entries.forEach { m ->
            FilterChip(
                selected = notch.speedMode == m, onClick = { set(notch.copy(speedMode = m)) },
                label = { Text(m.title) }, modifier = Modifier.testTag("notch_speed_mode_${m.name}"),
            )
        }
    }
    NotchPositionRow(notch.position) { set(notch.copy(position = it)) }
    EdgeSlider("Size", "${notch.size}%", Icons.Outlined.PhotoSizeSelectSmall, "notch_size", notch.size, NotchSettings.MIN_SIZE..NotchSettings.MAX_SIZE, step = 10) {
        set(notch.copy(size = it))
    }
    EdgeSlider("Left / right", "${notch.offsetX} dp", Icons.Outlined.OpenWith, "notch_x", notch.offsetX, NotchSettings.MIN_X..NotchSettings.MAX_X, step = 4) {
        set(notch.copy(offsetX = it))
    }
    EdgeSlider("Up / down", "${notch.offsetY} dp", Icons.Outlined.SwapVert, "notch_y", notch.offsetY, NotchSettings.MIN_Y..NotchSettings.MAX_Y, step = 2) {
        set(notch.copy(offsetY = it))
    }
    if (notch.alerts) {
        Row(
            Modifier.fillMaxWidth().clickable { showApps = true }.padding(horizontal = 20.dp, vertical = 10.dp).testTag("notch_apps"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(Icons.Outlined.Apps)
            Column(Modifier.weight(1f)) {
                Text("Apps that pop out", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
                Text(
                    if (notch.excluded.isEmpty()) "All apps" else "${notch.excluded.size} turned off",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                )
            }
        }
    }
    if (showApps) NotchAppsDialog(state.apps, notch, ::set) { showApps = false }
}

/** The notch on a dark strip, with chips to try each kind of content. */
@Composable
private fun NotchPreview(notch: NotchSettings) {
    var demo by rememberSaveable { mutableStateOf(NotchDemo.CALL) }
    val now = remember(demo) { System.currentTimeMillis() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Box(
            Modifier.fillMaxWidth().heightIn(min = 150.dp).background(Color(0xFF1C1C1E), RoundedCornerShape(20.dp))
                .padding(10.dp).testTag("notch_preview"),
            contentAlignment = notchAlignment(notch.position),
        ) {
            DynamicNotch(demoItem(demo, now), idle = true, height = (34f * notch.size / 100f).dp, position = notch.position)
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NotchDemo.entries.forEach { d ->
                FilterChip(selected = d == demo, onClick = { demo = d }, label = { Text(d.title) }, modifier = Modifier.testTag("notch_demo_${d.name}"))
            }
        }
    }
}

@Composable
private fun NotchAppsDialog(apps: List<AppInfo>, notch: NotchSettings, onChange: (NotchSettings) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apps that pop out") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).testTag("notch_app_list")) {
                items(apps, key = { it.key }) { app ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(app.label, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = app.packageName !in notch.excluded,
                            onCheckedChange = { on -> onChange(notch.copy(excluded = if (on) notch.excluded - app.packageName else notch.excluded + app.packageName)) },
                            modifier = Modifier.testTag("notch_skip_${app.label}"),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("notch_apps_done")) { Text("Done") } },
    )
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun NotchPositionRow(current: com.arc.launcher.data.NotchPosition, onPick: (com.arc.launcher.data.NotchPosition) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).testTag("notch_position"),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        com.arc.launcher.data.NotchPosition.entries.forEach { p ->
            androidx.compose.material3.FilterChip(
                selected = p == current, onClick = { onPick(p) }, label = { Text(p.title) },
                modifier = Modifier.testTag("notch_pos_${p.name}"),
            )
        }
    }
}


/** The speed pill choices, wrapping onto a second line on narrow screens. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SpeedModeChips(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(start = 72.dp, end = 16.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) { content() }
}
