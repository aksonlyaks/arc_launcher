package com.arc.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BorderOuter
import androidx.compose.material.icons.outlined.Brightness6
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.LineWeight
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.EdgeColors
import com.arc.launcher.data.EdgeEffect
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.EdgeMode
import com.arc.launcher.system.EdgeGlowView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Settings for the glow around the screen edge in the colour of the app that's open. */
@Composable
internal fun EdgeLightSection(state: LauncherState, accessibilityEnabled: Boolean, onEvent: (LauncherEvent) -> Unit, notificationAccess: Boolean = false) {
    val look = state.appearance
    val edge = look.edge
    fun set(e: EdgeLight) = onEvent(LauncherEvent.SetAppearance(look.copy(edge = e)))
    var showApps by remember { mutableStateOf(false) }

    SectionTitle("Edge lighting")
    val needs = overlayNeeds(state, notificationAccess, accessibilityEnabled, frontApp = true)
    ToggleRow(
        "Edge lighting",
        if (needs.isEmpty()) "Screen edge glows in the colour of the app you open"
        else "Needs ${needs.joinToString(" and ") { it.name }} (asked when turned on)",
        Icons.Outlined.BorderOuter, edge.enabled, "edge_on",
    ) { on ->
        set(edge.copy(enabled = on))
        if (on) needs.firstOrNull()?.let { onEvent(it.ask) }
    }
    if (!edge.enabled) return
    NeedsRow(needs, "edge_needs", onEvent)

    EdgePreview(edge)
    ChoiceRow("Effect", Icons.Outlined.Animation, "edge_effect", edge.effect, EdgeEffect.entries, { it.title }) { set(edge.copy(effect = it)) }
    if (edge.effect == EdgeEffect.MOVING) {
        ChoiceRow("Streaks", Icons.Outlined.Timeline, "edge_streaks", edge.streaks, listOf(1, 2), { if (it == 1) "One" else "Two" }) {
            set(edge.copy(streaks = it))
        }
    }
    if (edge.effect.animated) {
        EdgeSlider("Speed", speedLabel(edge.speed), Icons.Outlined.Speed, "edge_speed", edge.speed, EdgeLight.MIN_SPEED..EdgeLight.MAX_SPEED, step = 10) {
            set(edge.copy(speed = it))
        }
    }
    ChoiceRow("Glow", Icons.Outlined.AutoAwesome, "edge_mode", edge.mode, EdgeMode.entries, { it.title }) { set(edge.copy(mode = it)) }
    if (edge.effect.animated && edge.mode == EdgeMode.ALWAYS) {
        Text(
            "Animated effects that stay on use a little more battery.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            modifier = Modifier.padding(start = 72.dp, end = 20.dp, bottom = 4.dp).testTag("edge_battery_note"),
        )
    }
    if (edge.mode == EdgeMode.PULSE) {
        EdgeSlider("Pulse length", "${edge.pulseSeconds} s", Icons.Outlined.Timer, "edge_pulse", edge.pulseSeconds, EdgeLight.MIN_PULSE..EdgeLight.MAX_PULSE) {
            set(edge.copy(pulseSeconds = it))
        }
    }
    EdgeSlider("Thickness", "${edge.width} dp", Icons.Outlined.LineWeight, "edge_width", edge.width, EdgeLight.MIN_WIDTH..EdgeLight.MAX_WIDTH) {
        set(edge.copy(width = it))
    }
    EdgeSlider("Brightness", "${edge.brightness}%", Icons.Outlined.Brightness6, "edge_bright", edge.brightness, 20..100, step = 10) {
        set(edge.copy(brightness = it))
    }
    val custom = edge.colors.size; val off = edge.excluded.size
    Row(
        Modifier.fillMaxWidth().clickable { showApps = true }.padding(horizontal = 20.dp, vertical = 10.dp).testTag("edge_apps"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(Icons.Outlined.ColorLens)
        Column(Modifier.weight(1f)) {
            Text("App colours", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
            Text(
                listOf("Taken from each icon", if (custom > 0) "$custom set by you" else null, if (off > 0) "$off without glow" else null)
                    .filterNotNull().joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
            )
        }
    }
    if (showApps) EdgeAppsDialog(state.apps, edge, ::set) { showApps = false }
}

internal fun speedLabel(speed: Int) = when {
    speed < 40 -> "Slow"
    speed <= 60 -> "Normal"
    else -> "Fast"
}

/** A small phone outline showing the chosen effect live, in the accent colour. */
@Composable
private fun EdgePreview(edge: EdgeLight) {
    val accent = MaterialTheme.colorScheme.primary
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(width = 120.dp, height = 220.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .background(Color(0xFF101010)).border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.RoundedCornerShape(22.dp))
                .testTag("edge_preview"),
        ) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx -> EdgeGlowView(ctx).apply { hideInLandscape = false } },
                update = { v ->
                    v.cornerOverridePx = with(density) { 22.dp.toPx() }
                    v.color = android.graphics.Color.argb(255, (accent.red * 255).toInt(), (accent.green * 255).toInt(), (accent.blue * 255).toInt())
                    v.widthDp = edge.width
                    v.effect = edge.effect
                    v.speed = edge.speed
                    v.streaks = edge.streaks
                    v.strength = edge.brightness / 100f
                },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
internal fun EdgeSlider(
    title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String,
    current: Int, range: IntRange, step: Int = 1, onDone: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingIcon(icon)
        Column(Modifier.weight(1f)) {
            Text("$title · $value", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.testTag("${tag}_label"))
            var draft by remember(current) { mutableFloatStateOf(current.toFloat()) }
            Slider(
                value = draft, onValueChange = { draft = it },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                steps = (range.last - range.first) / step - 1,
                onValueChangeFinished = { onDone(draft.toInt()) },
                modifier = Modifier.testTag(tag),
            )
        }
    }
}

/** Every app: its glow colour (tap to choose another, or back to the icon's) and whether it glows at all. */
@Composable
private fun EdgeAppsDialog(apps: List<AppInfo>, edge: EdgeLight, onChange: (EdgeLight) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App colours") },
        text = {
            Column {
                Text("Tap a colour to change it. Turn off apps that shouldn't glow.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.heightIn(max = 420.dp).testTag("edge_app_list")) {
                    items(apps, key = { it.key }) { app ->
                        val auto = autoColor(app.packageName)
                        val chosen = edge.colors[app.packageName]
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("edge_app_${app.label}"), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(Color(chosen ?: auto ?: EdgeColors.NEUTRAL))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { onChange(edge.copy(colors = nextColor(edge.colors, app.packageName))) }
                                    .testTag("edge_color_${app.label}"),
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app.label, fontSize = 15.sp)
                                Text(if (chosen != null) "Your colour" else "From icon", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(
                                checked = app.packageName !in edge.excluded,
                                onCheckedChange = { on ->
                                    onChange(edge.copy(excluded = if (on) edge.excluded - app.packageName else edge.excluded + app.packageName))
                                },
                                modifier = Modifier.testTag("edge_skip_${app.label}"),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("edge_apps_done")) { Text("Done") } },
    )
}

/** Next choice for an app's colour: the icon's own, then each palette colour in turn, then back. */
internal fun nextColor(colors: Map<String, Int>, pkg: String): Map<String, Int> {
    val i = colors[pkg]?.let { EdgeLight.PALETTE.indexOf(it) } ?: -1
    return if (i + 1 >= EdgeLight.PALETTE.size) colors - pkg else colors + (pkg to EdgeLight.PALETTE[i + 1])
}

@Composable
private fun autoColor(pkg: String): Int? {
    val ctx = LocalContext.current
    val c by produceState<Int?>(null, pkg) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val bmp = ctx.packageManager.getApplicationIcon(pkg).toBitmap(48, 48)
                EdgeColors.pick(IntArray(48 * 48).also { bmp.getPixels(it, 0, 48, 0, 0, 48, 48) })
            }.getOrNull()
        }
    }
    return c
}
