package com.arc.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arc.launcher.data.EqBus
import com.arc.launcher.data.EqMath
import com.arc.launcher.data.EqOutput
import com.arc.launcher.data.EqPresets
import com.arc.launcher.data.EqSettings
import kotlin.math.ln
import kotlin.math.roundToInt

/** Full-screen equaliser, live from [EqBus]. */
@Composable
fun EqualizerDialog(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val s by EqBus.settings.collectAsState()
        val out by EqBus.output.collectAsState()
        val active by EqBus.active.collectAsState()
        EqualizerScreen(s, out, active, { f -> EqBus.update(f) }, onClose)
    }
}

/**
 * The equaliser for one output at a time. [output] is the one playing now; the user can pick another seen
 * output to set it up. Every change goes through [onChange].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(s: EqSettings, output: String, active: List<String>, onChange: ((EqSettings) -> EqSettings) -> Unit, onClose: () -> Unit) {
    var editing by remember { mutableStateOf(output) }
    var saving by remember { mutableStateOf(false) }
    val p = s.profileFor(editing)
    Surface(Modifier.fillMaxSize().testTag("eq_screen"), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("eq_close")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Text("Equaliser", fontSize = 20.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Switch(s.on, { v -> onChange { it.copy(on = v) } }, Modifier.testTag("eq_on"))
            }
            Text(
                when {
                    !s.on -> "Off"
                    active.isEmpty() -> "Waiting for a music app · in Spotify turn on Settings → Equalizer"
                    else -> "Working in: ${active.joinToString(", ")}"
                },
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp).testTag("eq_active"),
            )

            Label("Output")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.outputs.forEach { o ->
                    FilterChip(editing == o, { editing = o }, { Text(EqOutput.label(o) + if (o == output) " · now" else "", maxLines = 1) }, Modifier.testTag("eq_output_$o"))
                }
            }

            Label("Sound")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                s.presets.forEach { pr ->
                    FilterChip(p.name == pr.name, { onChange { it.pick(editing, pr) } }, { Text(pr.name) }, Modifier.testTag("eq_preset_${pr.name}"))
                }
                if (p.name == "Custom") FilterChip(true, {}, { Text("Custom") }, Modifier.testTag("eq_preset_Custom"))
            }
            Row(Modifier.padding(horizontal = 12.dp)) {
                TextButton(onClick = { saving = true }, modifier = Modifier.testTag("eq_save")) { Text("Save as preset") }
                if (s.user.any { it.name == p.name }) TextButton(onClick = { onChange { it.deletePreset(p.name) } }, modifier = Modifier.testTag("eq_delete")) { Text("Delete preset") }
            }

            Curve(p.gains, Modifier.fillMaxWidth().height(90.dp).padding(horizontal = 20.dp).testTag("eq_curve"))

            Label("Bands")
            EqMath.BANDS.forEachIndexed { i, hz ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(EqMath.bandLabel(hz), Modifier.width(36.dp), fontSize = 12.sp)
                    Slider(
                        p.gains[i], { v -> onChange { st -> st.edit(editing) { it.copy(gains = it.gains.toMutableList().also { g -> g[i] = (v * 2).roundToInt() / 2f }) } } },
                        Modifier.weight(1f).testTag("eq_band_$i"), valueRange = -EqMath.MAX_DB..EqMath.MAX_DB,
                    )
                    Text(db(p.gains[i]), Modifier.width(48.dp).testTag("eq_band_val_$i"), fontSize = 12.sp)
                }
            }

            Label("Effects")
            Strength("Bass", p.bass, 1000, "eq_bass") { v -> onChange { st -> st.edit(editing) { it.copy(bass = v) } } }
            Strength("Spatial width", p.spatial, 1000, "eq_spatial") { v -> onChange { st -> st.edit(editing) { it.copy(spatial = v) } } }
            Strength("Loudness", p.loudness, 1000, "eq_loud") { v -> onChange { st -> st.edit(editing) { it.copy(loudness = v) } } }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Even out loud and quiet", fontSize = 15.sp)
                    Text("Like Apple's Late Night: easier to hear voices at low volume", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(p.compress, { v -> onChange { st -> st.edit(editing) { it.copy(compress = v) } } }, Modifier.testTag("eq_compress"))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Balance", Modifier.width(96.dp), fontSize = 14.sp)
                Slider(p.balance.toFloat(), { v -> onChange { st -> st.set(editing, st.profileFor(editing).copy(balance = (v / 5).roundToInt() * 5)) } }, Modifier.weight(1f).testTag("eq_balance"), valueRange = -100f..100f)
                Text(when { p.balance < 0 -> "L ${-p.balance}"; p.balance > 0 -> "R ${p.balance}"; else -> "Centre" }, Modifier.width(56.dp).testTag("eq_balance_val"), fontSize = 12.sp)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Phone-wide mode", fontSize = 15.sp)
                    Text("Try this for apps that don't connect. Some phones (including Realme) may ignore it.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.global, { v -> onChange { it.copy(global = v) } }, Modifier.testTag("eq_global"))
            }
            IgnoredApps(s, onChange)
            Text(
                "Turn off Realme's own Dolby Atmos / Realme Sound effects so the two don't stack.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
    if (saving) SaveDialog(onDismiss = { saving = false }) { name -> onChange { it.savePreset(editing, name) }; saving = false }
}

@Composable
private fun Label(t: String) = Text(t, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 4.dp))

private fun db(v: Float) = (if (v > 0) "+" else "") + "%.1f dB".format(java.util.Locale.US, v)

@Composable
private fun Strength(label: String, value: Int, max: Int, tag: String, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(96.dp), fontSize = 14.sp)
        Slider(value.toFloat(), { onChange((it / 50).roundToInt() * 50) }, Modifier.weight(1f).testTag(tag), valueRange = 0f..max.toFloat())
        Text("${value * 100 / max}%", Modifier.width(56.dp).testTag("${tag}_val"), fontSize = 12.sp)
    }
}

@Composable
private fun SaveDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, modifier = Modifier.testTag("eq_save_dialog"),
        title = { Text("Save preset") },
        text = { OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.testTag("eq_save_name")) },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("eq_save_ok")) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The response curve over 20 Hz–20 kHz. */
@Composable
private fun Curve(gains: List<Float>, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val lo = ln(20f); val hi = ln(20_000f)
        drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        val path = Path()
        for (x in 0..100) {
            val hz = kotlin.math.exp(lo + (hi - lo) * x / 100f)
            val y = size.height / 2 - EqMath.gainAt(gains, hz) / EqMath.MAX_DB * (size.height / 2)
            val px = size.width * x / 100f
            if (x == 0) path.moveTo(px, y) else path.lineTo(px, y)
        }
        drawPath(path, line, style = Stroke(width = 3f))
    }
}

/** Home widget: on/off, the current sound and the next preset; tap opens the equaliser. */
@Composable
internal fun EqualizerWidget(modifier: Modifier) {
    val s by EqBus.settings.collectAsState()
    val out by EqBus.output.collectAsState()
    var open by remember { mutableStateOf(false) }
    val p = s.profileFor(out)
    WidgetCard(modifier, onClick = { open = true }) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (s.on) p.name else "Equaliser off", color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("eqw_name"))
                Text(EqOutput.label(out), color = Soft, fontSize = 11.sp, maxLines = 1)
            }
            if (s.on) Text(
                "Next", color = Color.White, fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.18f))
                    .clickable { EqBus.update { it.cycle(out) } }.padding(horizontal = 10.dp, vertical = 5.dp).testTag("eqw_next"),
            )
            Spacer(Modifier.width(6.dp))
            Switch(s.on, { v -> EqBus.update { it.copy(on = v) } }, Modifier.testTag("eqw_on"))
        }
    }
    if (open) EqualizerDialog { open = false }
}

/** Music apps the equaliser has met, each with a switch to leave it alone. */
@Composable
private fun IgnoredApps(s: EqSettings, onChange: ((EqSettings) -> EqSettings) -> Unit) {
    val seen by EqBus.seen.collectAsState()
    val pkgs = (seen + s.ignored.sorted()).distinct()
    val pm = androidx.compose.ui.platform.LocalContext.current.packageManager
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Label("Leave these apps alone")
    if (pkgs.isEmpty()) Text(
        "Music apps show here after they play. Switch one on if its sound stops while the equaliser is on.",
        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
    )
    pkgs.forEach { pkg ->
        val name = remember(pkg) { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), fontSize = 15.sp)
            Switch(pkg in s.ignored, { onChange { it.toggleIgnore(pkg) } }, Modifier.testTag("eq_ignore_$pkg"))
        }
    }
    if (s.global && s.ignored.isNotEmpty()) Text(
        "Phone-wide mode still reaches every app.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
    )
}
