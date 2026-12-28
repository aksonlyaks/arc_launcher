package com.arc.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import com.arc.launcher.LauncherEvent
import com.arc.launcher.data.NetSpeed
import com.arc.launcher.data.NetDetails
import com.arc.launcher.data.LinkQuality
import com.arc.launcher.data.Bands
import com.arc.launcher.data.BandEvent
import com.arc.launcher.data.BandEventKind
import com.arc.launcher.data.BandHistory
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.outlined.Info
import com.arc.launcher.data.NetType
import com.arc.launcher.data.Rate
import com.arc.launcher.data.SpeedTestResult
import com.arc.launcher.data.SpeedTestStage
import com.arc.launcher.data.SpeedUnit
import com.arc.launcher.data.Traffic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where slow phone reads run; tests run them in place. */
val LocalIoDispatcher = staticCompositionLocalOf<kotlinx.coroutines.CoroutineDispatcher> { Dispatchers.IO }

private val DownColor = Color(0xFF8AB4F8)
private val UpColor = Color(0xFF81C995)

private sealed interface TestState {
    data object Idle : TestState
    data class Running(val stage: SpeedTestStage) : TestState
    data class Done(val r: SpeedTestResult) : TestState
    data object Failed : TestState
}

/**
 * Live download and upload speed from the phone's data counters (no data used), plus a speed test on tap.
 * The unit is kept per widget in its note: "mbs" or "mbps".
 */
@Composable
internal fun SpeedWidget(id: Int, unitRaw: String?, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val info = LocalDeviceInfo.current
    val ticks = LocalSecondTicks.current
    val io = LocalIoDispatcher.current
    val unit = SpeedUnit.of(unitRaw)
    var rate by remember { mutableStateOf(Rate(0, 0)) }
    var history by remember { mutableStateOf(emptyList<Rate>()) }
    var type by remember { mutableStateOf(NetType.OFFLINE) }
    var supported by remember { mutableStateOf(true) }
    LaunchedEffect(info, ticks) {
        var last: Traffic? = null
        ticks.collect { now ->
            val (t, n) = withContext(io) { info.traffic()?.copy(at = now) to info.netType() }
            type = n
            supported = t != null
            if (t != null) {
                last?.let { rate = NetSpeed.rate(it, t); history = NetSpeed.push(history, rate) }
                last = t
            }
        }
    }
    var details by remember { mutableStateOf<NetDetails?>(null) }
    var switches by remember { mutableStateOf(emptyList<BandEvent>()) }
    val clearSwitches = { info.bandRecorder()?.clear(); switches = emptyList() }
    var link by remember { mutableStateOf<LinkQuality?>(null) }
    var sheet by remember { mutableStateOf(false) }
    var fullView by remember { mutableStateOf(false) }
    LaunchedEffect(info) {
        while (true) {
            details = runCatching { withContext(io) { info.netDetails() } }.getOrNull()
            switches = info.bandRecorder()?.history().orEmpty()
            kotlinx.coroutines.delay(5_000)
        }
    }
    val showDetails = sheet || fullView
    LaunchedEffect(info, showDetails) {
        if (!showDetails) return@LaunchedEffect
        while (true) {
            link = runCatching { info.linkProbe() }.getOrNull()
            kotlinx.coroutines.delay(10_000)
        }
    }
    val scope = rememberCoroutineScope()
    var test by remember { mutableStateOf<TestState>(TestState.Idle) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun startTest() {
        if (test is TestState.Running) return
        test = TestState.Running(SpeedTestStage.Ping)
        job = scope.launch {
            val r = info.speedTest { s -> scope.launch { if (test is TestState.Running) test = TestState.Running(s) } }
            test = r?.let { TestState.Done(it) } ?: TestState.Failed
        }
    }
    fun toggleUnit() = onEvent(LauncherEvent.SetNote(id, if (unit == SpeedUnit.MB_S) SpeedUnit.MBPS.code else SpeedUnit.MB_S.code))

    if (sheet) DetailsDialog(details, link, switches, clearSwitches, onEvent) { sheet = false }
    WidgetCard(modifier, onClick = ::startTest) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tall = maxHeight > 100.dp
            val full = maxHeight > 220.dp && maxWidth > 250.dp
            LaunchedEffect(full) { fullView = full }
            Column(Modifier.fillMaxSize(), verticalArrangement = if (tall) Arrangement.SpaceBetween else Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when (type) { NetType.WIFI -> Icons.Outlined.Wifi; NetType.MOBILE -> Icons.Outlined.SignalCellularAlt; NetType.OFFLINE -> Icons.Outlined.WifiOff; else -> Icons.Outlined.NetworkCheck },
                        null, tint = Soft, modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(type.label, color = Soft, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f).testTag("speed_net"))
                    Text(
                        if (unit == SpeedUnit.MB_S) "MB/s" else "Mbps", color = Color.White, fontSize = 11.sp,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.16f))
                            .clickable(onClick = ::toggleUnit).padding(horizontal = 6.dp, vertical = 2.dp).testTag("speed_unit"),
                    )
                }
                if (!supported) {
                    Text("This phone doesn't share data counters", color = Soft, fontSize = 12.sp, modifier = Modifier.testTag("speed_unsupported"))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Reading("↓", NetSpeed.format(rate.down, unit), DownColor, if (tall) 20 else 16, "speed_down")
                        Reading("↑", NetSpeed.format(rate.up, unit), UpColor, if (tall) 14 else 13, "speed_up")
                    }
                }
                details?.let { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Bars(d.signalQuality().bars)
                        Spacer(Modifier.width(6.dp))
                        Text(d.summary(), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("net_summary"))
                        if (!full) Icon(
                            Icons.Outlined.Info, "Network details", tint = Soft,
                            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).clickable { sheet = true }.padding(2.dp).testTag("net_info"),
                        )
                    }
                }
                if (full) {
                    Column(Modifier.weight(1f).keepsOwnScroll().verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
                        details?.let { DetailsPanel(it, link, onEvent); SwitchHistory(switches, clearSwitches) }
                    }
                } else if (tall && supported) Spark(history, Modifier.fillMaxWidth().weight(1f, fill = false).padding(vertical = 4.dp))
                when (val t = test) {
                    TestState.Idle -> if (tall) Text("Tap to test speed", color = Soft, fontSize = 11.sp, modifier = Modifier.testTag("speed_hint"))
                    is TestState.Running -> Text(
                        when (val s = t.stage) {
                            SpeedTestStage.Ping -> "Testing… ping"
                            is SpeedTestStage.Download -> "Testing ↓ ${NetSpeed.mbpsText(s.mbps)} Mbps"
                            is SpeedTestStage.Upload -> "Testing ↑ ${NetSpeed.mbpsText(s.mbps)} Mbps"
                        },
                        color = Color.White, fontSize = 11.sp, maxLines = 1, modifier = Modifier.testTag("speed_stage"),
                    )
                    is TestState.Done -> Text(
                        "Test ↓ ${NetSpeed.mbpsText(t.r.downMbps)}" + (t.r.upMbps?.let { " ↑ ${NetSpeed.mbpsText(it)}" } ?: "") +
                            " Mbps" + (t.r.pingMs?.let { " · $it ms" } ?: ""),
                        color = Color.White, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("speed_result"),
                    )
                    TestState.Failed -> Text("Test failed — offline?", color = Color(0xFFF28B82), fontSize = 11.sp, modifier = Modifier.testTag("speed_failed"))
                }
            }
        }
    }
}

@Composable
private fun DetailsDialog(
    details: NetDetails?, link: LinkQuality?, switches: List<BandEvent>, onClear: () -> Unit,
    onEvent: (LauncherEvent) -> Unit, onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF1E1F24)).padding(20.dp)
                .verticalScroll(rememberScrollState()).testTag("net_sheet"),
        ) {
            Text("Network details", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            if (details == null) Text("Reading…", color = Soft, fontSize = 13.sp) else DetailsPanel(details, link, onEvent)
            SwitchHistory(switches, onClear)
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).testTag("net_sheet_close")) { Text("Close") }
        }
    }
}

/** Wi-Fi first (when on it), then the data SIM, then link quality. */
@Composable
private fun DetailsPanel(d: NetDetails, link: LinkQuality?, onEvent: (LauncherEvent) -> Unit) {
    Column(Modifier.testTag("net_details"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        d.wifi?.let { w ->
            Section("Wi-Fi")
            Line("Network", w.ssid ?: "Hidden (needs location)", "net_wifi_name")
            Line("Band", listOfNotNull(w.band, w.channel?.let { "ch $it" }, w.standard).joinToString(" · ").ifBlank { "—" }, "net_wifi_band")
            Line("Signal", w.rssi?.let { "$it dBm · ${w.quality.label}" } ?: "—", "net_wifi_signal")
            Line("Link speed", Bands.mbps(w.rxMbps, w.txMbps), "net_wifi_link")
        }
        d.cell?.let { c ->
            Section(if (d.wifi != null) "Mobile (data SIM)" else "Mobile")
            Line("Network", listOfNotNull(c.operator, c.tech).joinToString(" · "), "net_cell_tech")
            Line("Band", c.bands.joinToString(", ") { it.text }.ifBlank { "—" }, "net_cell_band")
            Line("Tower", if (c.cellId == null && c.tac == null && c.pci == null) "—" else "Cell ${Bands.num(c.cellId)} · TAC ${Bands.num(c.tac)} · PCI ${Bands.num(c.pci)}", "net_cell_tower")
            Line(if (c.rsrp != null) "RSRP" else "Signal", (c.rsrp ?: c.dbm)?.let { "$it dBm · ${c.quality.label}" } ?: "—", "net_cell_signal")
            if (c.rsrp != null) Line("RSRQ · SINR", "${Bands.dbm(c.rsrq, "dB")} · ${Bands.dbm(c.sinr, "dB")}", "net_cell_quality")
        }
        if (d.cell == null && d.wifi == null) Text("No connection details", color = Soft, fontSize = 12.sp)
        Section("Link")
        Line("Ping · jitter", link?.let { "${it.pingMs} ms · ${it.jitterMs} ms · ${it.label}" } ?: "Checking…", "net_link")
        if (d.locationNeeded || d.locationOff) {
            Spacer(Modifier.height(4.dp))
            Text(
                if (d.locationNeeded) "Band, tower and Wi-Fi name need precise location (Android's rule)." else "Turn on location to see band and tower.",
                color = Soft, fontSize = 11.sp,
            )
            androidx.compose.material3.TextButton(onClick = { onEvent(LauncherEvent.RequestNetDetailsAccess) }, modifier = Modifier.testTag("net_allow")) {
                Text(if (d.locationNeeded) "Allow location" else "Open location settings")
            }
        }
    }
}

/** Band and tower switches seen while Arc's home screen was showing, newest first. */
@Composable
private fun SwitchHistory(events: List<BandEvent>, onClear: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    var showAll by remember { mutableStateOf(false) }
    Column(Modifier.testTag("band_history"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Section("Switch history") }
            if (events.isNotEmpty()) Text(
                "Clear", color = Color(0xFF8AB4F8), fontSize = 12.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClear).padding(6.dp).testTag("band_clear"),
            )
        }
        Text(BandHistory.summary(events, System.currentTimeMillis()), color = Color.White, fontSize = 12.sp, modifier = Modifier.testTag("band_summary"))
        Text("Recorded while Arc's home screen is showing.", color = Soft, fontSize = 10.sp)
        val shown = if (showAll) events else events.take(30)
        shown.forEachIndexed { i, e ->
            Row(Modifier.testTag("band_event_$i")) {
                Text(BandHistory.time(e.at, is24), color = Soft, fontSize = 11.sp, modifier = Modifier.width(78.dp))
                Column {
                    Text(e.kind.title, color = kindColor(e.kind), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    Text("${e.from} → ${e.to}" + (e.signal?.let { " · $it dBm" } ?: ""), color = Color.White, fontSize = 11.sp)
                }
            }
        }
        if (!showAll && events.size > 30) Text(
            "Show all ${events.size}", color = Color(0xFF8AB4F8), fontSize = 12.sp,
            modifier = Modifier.clickable { showAll = true }.padding(vertical = 4.dp).testTag("band_more"),
        )
    }
}

private fun kindColor(k: BandEventKind) = when (k) {
    BandEventKind.TOWER -> Color(0xFFFDD663)
    BandEventKind.BAND -> Color(0xFF8AB4F8)
    BandEventKind.NR_ADD -> Color(0xFF81C995)
    BandEventKind.NR_DROP -> Color(0xFFF28B82)
    BandEventKind.NETWORK -> Color(0xFFC58AF9)
}

@Composable
private fun Section(title: String) {
    Text(title, color = Color(0xFF8AB4F8), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Line(label: String, value: String, tag: String) {
    Row {
        Text(label, color = Soft, fontSize = 12.sp, modifier = Modifier.width(92.dp))
        Text(value, color = Color.White, fontSize = 12.sp, modifier = Modifier.testTag(tag))
    }
}

/** Four signal bars, [n] lit. */
@Composable
private fun Bars(n: Int) {
    Canvas(Modifier.size(16.dp, 12.dp).testTag("net_bars_$n")) {
        val w = size.width / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4
            drawRect(
                if (i < n) Color.White else Color.White.copy(alpha = 0.25f),
                topLeft = Offset(i * w + w * 0.15f, size.height - h), size = androidx.compose.ui.geometry.Size(w * 0.7f, h),
            )
        }
    }
}

@Composable
private fun Reading(arrow: String, value: String, color: Color, size: Int, tag: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(arrow, color = color, fontSize = size.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(2.dp))
        Text(value, color = Color.White, fontSize = size.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.testTag(tag))
    }
}

/** Download (blue) and upload (green) over the last half minute. */
@Composable
private fun Spark(history: List<Rate>, modifier: Modifier) {
    Box(modifier.testTag("speed_graph")) {
        Canvas(Modifier.fillMaxSize()) {
            if (history.size < 2) return@Canvas
            val peak = history.maxOf { maxOf(it.down, it.up) }.coerceAtLeast(50_000L).toFloat()
            val step = size.width / (NetSpeed.HISTORY - 1)
            val x0 = size.width - step * (history.size - 1)
            fun line(pick: (Rate) -> Long, color: Color) {
                val p = Path()
                history.forEachIndexed { i, r ->
                    val o = Offset(x0 + step * i, size.height - size.height * pick(r) / peak)
                    if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y)
                }
                drawPath(p, color, style = Stroke(2.dp.toPx()))
            }
            line({ it.up }, UpColor.copy(alpha = 0.8f))
            line({ it.down }, DownColor)
        }
    }
}
