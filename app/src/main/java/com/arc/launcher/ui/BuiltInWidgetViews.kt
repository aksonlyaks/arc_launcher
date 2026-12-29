package com.arc.launcher.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.IconProvider
import com.arc.launcher.data.NoDeviceInfo
import com.arc.launcher.data.UsageInfo
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.WidgetText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Phone facts for the built-in widgets (battery, calendar…). The Activity provides the real one. */
val LocalDeviceInfo = staticCompositionLocalOf<DeviceInfo> { NoDeviceInfo }
/** Minute ticks for the built-in widgets (tests swap in a fixed time). */
val LocalWidgetClock = staticCompositionLocalOf<Flow<Long>> { minuteTicks() }

internal val Soft = Color.White.copy(alpha = 0.72f)

/** Glass look for Arc's widgets; [BuiltInWidgetView] provides the user's choice. */
data class Glass(val tint: com.arc.launcher.data.GlassTint = com.arc.launcher.data.GlassTint.SMOKE, val opacity: Int = 35) {
    /** Frost is capped so white text stays readable. */
    val color get() = Color(tint.argb).copy(alpha = (if (tint == com.arc.launcher.data.GlassTint.FROST) opacity.coerceAtMost(40) else opacity) / 100f)
}
val LocalGlass = staticCompositionLocalOf { Glass() }

/** Frosted card: tint, a soft top highlight and a thin bright edge. */
internal fun Modifier.glass(g: Glass, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(20.dp)) = this
    .clip(shape)
    .background(g.color)
    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.02f))))
    .border(1.dp, Color.White.copy(alpha = 0.22f), shape)

@Composable
internal fun BuiltInWidgetView(
    spot: WidgetSpot,
    state: LauncherState,
    icons: IconProvider,
    onEvent: (LauncherEvent) -> Unit,
    modifier: Modifier,
    onEditNote: (Int) -> Unit = {},
) {
    val kind = BuiltInWidget.of(spot.id) ?: return
    val now = rememberMinuteTick()
    val tag = "builtin_${kind.name.lowercase()}"
    val glass = Glass(state.appearance.glassTint, state.appearance.glassOpacity)
    androidx.compose.runtime.CompositionLocalProvider(LocalGlass provides glass) {
    when (kind) {
        BuiltInWidget.CLOCK -> ClockWidget(now, modifier.testTag(tag)) { onEvent(LauncherEvent.WidgetTap(kind)) }
        BuiltInWidget.CALENDAR -> CalendarWidget(now, state.usageTime, onEvent, modifier.testTag(tag))
        BuiltInWidget.BATTERY -> BatteryWidget(now, modifier.testTag(tag)) { onEvent(LauncherEvent.WidgetTap(kind)) }
        BuiltInWidget.SCREEN_TIME -> ScreenTimeWidget(state, icons, onEvent, modifier.testTag(tag))
        BuiltInWidget.DIAL_CLOCK, BuiltInWidget.BIG_CLOCK -> Box(
            modifier.testTag(tag).glass(glass)
                .clickable { onEvent(LauncherEvent.WidgetTap(kind)) },
        ) {
            ClockFaceView(
                if (kind == BuiltInWidget.DIAL_CLOCK) com.arc.launcher.data.ClockFace.DIAL else com.arc.launcher.data.ClockFace.BIG,
                Modifier.fillMaxSize(), seconds = false,
            )
        }
        BuiltInWidget.NOTE -> NoteWidget(state.notes[spot.id].orEmpty(), modifier.testTag(tag)) { onEditNote(spot.id) }
        BuiltInWidget.WEATHER -> WeatherWidget(now, state.appearance, onEvent, modifier.testTag(tag))
        BuiltInWidget.STEPS -> StepsWidget(now, state.usageTime, onEvent, modifier.testTag(tag))
        BuiltInWidget.COMPASS -> CompassWidget(modifier.testTag(tag))
        BuiltInWidget.QUOTE -> QuoteWidget(spot.id, now, modifier.testTag(tag))
        BuiltInWidget.COUNTDOWN -> CountdownWidget(state.notes[spot.id], now, modifier.testTag(tag)) { onEditNote(spot.id) }
        BuiltInWidget.MUSIC -> MusicWidget(now, onEvent, modifier.testTag(tag))
        BuiltInWidget.WORLD_CLOCK -> WorldClockWidget(state.notes[spot.id], now, modifier.testTag(tag)) { onEditNote(spot.id) }
        BuiltInWidget.FLIP_WEATHER, BuiltInWidget.STACKED_TIME, BuiltInWidget.TWO_TONE,
        BuiltInWidget.TIME_CARD, BuiltInWidget.STACKED_DATE -> ClockStyleWidget(kind, now, state.appearance, onEvent, modifier.testTag(tag))
        BuiltInWidget.CITY_WEATHER -> CityWeatherWidget(spot.id, state.notes[spot.id], now, onEvent, modifier.testTag(tag)) { onEditNote(spot.id) }
        BuiltInWidget.SPEED -> SpeedWidget(spot.id, state.notes[spot.id], onEvent, modifier.testTag(tag))
        BuiltInWidget.CLIPBOARD -> ClipboardWidget(now, modifier.testTag(tag))
        BuiltInWidget.CODES -> CodesWidget(onEvent, modifier.testTag(tag))
        BuiltInWidget.EQUALIZER -> EqualizerWidget(modifier.testTag(tag))
        BuiltInWidget.IMD_WEATHER -> ImdWidget(state.notes[spot.id], modifier.testTag(tag)) { onEvent(LauncherEvent.SetNote(spot.id, it)) }
        BuiltInWidget.STANDBY -> StandbyButtonWidget(modifier.testTag(tag)) { onEvent(LauncherEvent.PreviewStandby) }
        BuiltInWidget.SHORTCUTS -> AppShortcutsWidget(state.notes[spot.id], modifier.testTag(tag)) { onEditNote(spot.id) }
    }
    }
}

/** Current time, updated at the start of every minute. */
@Composable
private fun rememberMinuteTick(): Long {
    val ticks = LocalWidgetClock.current
    val start = remember { System.currentTimeMillis() }
    return ticks.collectAsState(start).value
}

/** Emits the time now and then at the start of every minute (on a background thread, so it never holds up the UI). */
fun minuteTicks(clock: () -> Long = System::currentTimeMillis): Flow<Long> = flow {
    while (true) {
        val t = clock()
        emit(t)
        delay((60_000 - t % 60_000).coerceIn(1_000, 60_000))
    }
}.flowOn(Dispatchers.Default)

@Composable
internal fun WidgetCard(modifier: Modifier, color: Color? = null, onClick: (() -> Unit)?, content: @Composable () -> Unit) {
    Box(
        (if (color == null) modifier.glass(LocalGlass.current) else modifier.clip(RoundedCornerShape(20.dp)).background(color))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
private fun ClockWidget(now: Long, modifier: Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val info = LocalDeviceInfo.current
    val alarm by produceState<Long?>(null, now) { value = withContext(Dispatchers.IO) { info.nextAlarm() } }
    val is24 = DateFormat.is24HourFormat(ctx)
    WidgetCard(modifier, onClick = onClick) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val big = (maxHeight.value * 0.42f).coerceIn(28f, 72f).sp
            Column(Modifier.align(Alignment.CenterStart)) {
                Text(
                    SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(now)),
                    color = Color.White, fontSize = big, fontWeight = FontWeight.Light, maxLines = 1,
                )
                Text(
                    SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)),
                    color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                alarm?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Alarm, null, tint = Soft, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            SimpleDateFormat(if (is24) "EEE HH:mm" else "EEE h:mm a", Locale.getDefault()).format(Date(it)),
                            color = Soft, fontSize = 13.sp, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarWidget(now: Long, refresh: Long, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val info = LocalDeviceInfo.current
    val data by produceState<Pair<Boolean, List<com.arc.launcher.data.CalendarEvent>>?>(null, now, refresh) {
        value = withContext(Dispatchers.IO) { info.hasCalendarAccess().let { it to if (it) info.upcomingEvents(now, 6) else emptyList() } }
    }
    val is24 = DateFormat.is24HourFormat(ctx)
    WidgetCard(modifier, onClick = null) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().clickable { onEvent(LauncherEvent.WidgetTap(BuiltInWidget.CALENDAR)) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Event, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Upcoming", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(now)), color = Soft, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            val (access, events) = data ?: return@Column
            when {
                !access -> Column {
                    Text("See your next events here.", color = Soft, fontSize = 13.sp)
                    TextButton(onClick = { onEvent(LauncherEvent.RequestCalendarAccess) }, Modifier.testTag("calendar_allow")) {
                        Text("Allow calendar access")
                    }
                }
                events.isEmpty() -> Text("Nothing coming up in the next 2 weeks", color = Soft, fontSize = 13.sp, modifier = Modifier.testTag("calendar_empty"))
                else -> events.forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable { onEvent(LauncherEvent.WidgetTap(BuiltInWidget.CALENDAR, e.id)) }
                            .padding(vertical = 3.dp).testTag("event_${e.title}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(3.dp).height(30.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF8AB4F8)))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(WidgetText.eventWhen(e, now, is24h = is24), color = Soft, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryWidget(now: Long, modifier: Modifier, onClick: () -> Unit) {
    val info = LocalDeviceInfo.current
    val data by produceState(info.battery() to info.storage(), now) {
        value = withContext(Dispatchers.IO) { info.battery() to info.storage() }
    }
    val (battery, storage) = data
    WidgetCard(modifier, onClick = onClick) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tall = maxHeight > 90.dp
            val ring = if (tall) (minOf(maxWidth, maxHeight) * 0.5f).coerceIn(40.dp, 76.dp) else 34.dp
            val layout: @Composable (@Composable () -> Unit) -> Unit = { c ->
                if (tall) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) { c() }
                else Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { c() }
            }
            layout {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center) {
                        Ring((battery?.percent ?: 0) / 100f, ring, if ((battery?.percent ?: 100) <= 15) Color(0xFFF28B82) else Color(0xFF81C995))
                        Icon(
                            if (battery?.charging == true) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd,
                            null, tint = Color.White, modifier = Modifier.size(ring * 0.4f),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(WidgetText.battery(battery), color = Color.White, fontSize = 14.sp, maxLines = 2, modifier = Modifier.testTag("battery_text"))
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.SdStorage, null, tint = Soft, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(WidgetText.storage(storage), color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(4.dp))
                    Bar(WidgetText.storageUsedFraction(storage))
                }
            }
        }
    }
}

@Composable
internal fun Ring(fraction: Float, size: Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension * 0.12f
        val inset = w / 2
        val arc = Size(this.size.width - w, this.size.height - w)
        drawArc(Color.White.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(w))
        drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable
private fun Bar(fraction: Float) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Color(0xFF8AB4F8)))
    }
}

@Composable
private fun ScreenTimeWidget(state: LauncherState, icons: IconProvider, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    WidgetCard(modifier, onClick = { onEvent(LauncherEvent.WidgetTap(BuiltInWidget.SCREEN_TIME)) }) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.HourglassBottom, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Screen time today", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                if (state.usageAccess) {
                    Text(UsageInfo.duration(WidgetText.totalToday(state.systemUsage)), color = Color.White, fontSize = 15.sp, modifier = Modifier.testTag("screen_total"))
                }
            }
            Spacer(Modifier.height(6.dp))
            if (!state.usageAccess) {
                Text("Needs Usage access to count screen time.", color = Soft, fontSize = 13.sp)
                TextButton(onClick = { onEvent(LauncherEvent.RequestUsageAccess) }, Modifier.testTag("screen_allow")) { Text("Allow Usage access") }
                return@Column
            }
            val top = WidgetText.topScreenTime(state.apps, state.systemUsage)
            if (top.isEmpty()) Text("No app used for a minute yet today", color = Soft, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                top.forEach { (app, ms) ->
                    Column(
                        Modifier.clip(RoundedCornerShape(10.dp)).clickable { onEvent(LauncherEvent.Launch(app)) }.padding(4.dp)
                            .testTag("screen_app_${app.label}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IconImage(app, icons, 36.dp, app.label)
                        Text(UsageInfo.duration(ms), color = Soft, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NoteWidget(text: String, modifier: Modifier, onEdit: () -> Unit) {
    WidgetCard(modifier, Color(0xFFFFF3A8).copy(alpha = 0.92f), onClick = onEdit) {
        Text(
            text.ifBlank { "Tap to write a note" },
            color = Color(0xFF3C3200).copy(alpha = if (text.isBlank()) 0.6f else 1f),
            fontSize = 15.sp, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxSize().testTag("note_text"),
        )
    }
}

/** Editor for a sticky note (shown above Home, not inside the widget). */
@Composable
internal fun NoteDialog(text: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(text) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(28.dp),
            color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.testTag("note_dialog"),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("Note", fontSize = 22.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it },
                    placeholder = { Text("Write something…") },
                    minLines = 4, maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("note_field"),
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onSave(draft.trim()) }, Modifier.testTag("note_save")) { Text("Save") }
                }
            }
        }
    }
}
