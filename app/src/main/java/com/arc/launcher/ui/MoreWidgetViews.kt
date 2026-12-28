package com.arc.launcher.ui

import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.InputChip
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.arc.launcher.LauncherEvent
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.Compass
import com.arc.launcher.data.Countdown
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.Quotes
import com.arc.launcher.data.Steps
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun WeatherWidget(now: Long, appearance: Appearance, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val info = LocalDeviceInfo.current
    val weather by produceState<WeatherInfo?>(null, now, appearance.weather) { value = if (appearance.weather) info.weather() else null }
    WidgetCard(modifier, onClick = { onEvent(LauncherEvent.WidgetTap(BuiltInWidget.WEATHER)) }) {
        if (!appearance.weather) {
            Column {
                Text("See the weather here.", color = Soft, fontSize = 13.sp)
                TextButton(
                    onClick = { onEvent(LauncherEvent.SetAppearance(appearance.copy(weather = true))); onEvent(LauncherEvent.RequestLocation) },
                    modifier = Modifier.testTag("weather_allow"),
                ) { Text("Turn on weather") }
            }
            return@WidgetCard
        }
        val w = weather
        if (w == null) {
            Text("Getting weather…", color = Soft, fontSize = 13.sp, modifier = Modifier.testTag("weather_wait"))
            return@WidgetCard
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tall = maxHeight > 100.dp && maxWidth > 150.dp
            val wide = !tall && maxWidth > 200.dp
            val today: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(Weather.symbol(w.code), color = Color.White, fontSize = 26.sp)
                        Spacer(Modifier.width(6.dp))
                        Text("${w.tempC}°", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Light, modifier = Modifier.testTag("weather_temp"))
                        if (tall) {
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(w.description.replaceFirstChar { it.uppercase() }, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                w.daily.firstOrNull()?.let { Text("${it.maxC}° / ${it.minC}°", color = Soft, fontSize = 12.sp) }
                            }
                        }
                    }
                    if (!tall) {
                        Text(w.description.replaceFirstChar { it.uppercase() }, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        w.daily.firstOrNull()?.let { Text("${it.maxC}° / ${it.minC}°", color = Soft, fontSize = 12.sp) }
                    }
                }
            }
            val forecast: @Composable (Modifier) -> Unit = { m ->
                Row(m, horizontalArrangement = Arrangement.SpaceEvenly) {
                    w.daily.take(5).forEachIndexed { i, d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag("forecast_$i")) {
                            Text(
                                if (i == 0) "Today" else LocalDate.ofEpochDay(d.epochDay).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                                color = Soft, fontSize = 11.sp, maxLines = 1,
                            )
                            Text(Weather.symbol(d.code), color = Color.White, fontSize = 16.sp)
                            Text("${d.maxC}° ${d.minC}°", color = Color.White, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
            when {
                tall && w.daily.size > 1 -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                    today(Modifier)
                    forecast(Modifier.fillMaxWidth())
                }
                wide && w.daily.size > 1 -> Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    today(Modifier.weight(0.9f))
                    forecast(Modifier.weight(1.6f))
                }
                else -> today(Modifier.align(Alignment.CenterStart))
            }
        }
    }
}

@Composable
internal fun StepsWidget(now: Long, refresh: Long, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val info = LocalDeviceInfo.current
    val data by produceState<Triple<Boolean, Boolean, Int?>?>(null, now, refresh) {
        value = withContext(Dispatchers.IO) {
            val sensor = info.hasStepSensor()
            val access = info.hasActivityAccess()
            Triple(sensor, access, if (sensor && access) info.stepsToday() else null)
        }
    }
    WidgetCard(modifier, onClick = { onEvent(LauncherEvent.WidgetTap(BuiltInWidget.STEPS)) }) {
        val (sensor, access, steps) = data ?: return@WidgetCard
        when {
            !sensor -> Text("This phone has no step counter", color = Soft, fontSize = 13.sp, modifier = Modifier.testTag("steps_none"))
            !access -> Column {
                Text("Count your steps here.", color = Soft, fontSize = 13.sp)
                TextButton(onClick = { onEvent(LauncherEvent.RequestActivityAccess) }, Modifier.testTag("steps_allow")) { Text("Allow") }
            }
            else -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val ring = (minOf(maxWidth, maxHeight) * 0.9f).coerceIn(48.dp, 130.dp)
                Ring((steps ?: 0) / Steps.GOAL.toFloat(), ring, Color(0xFF81C995))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.AutoMirrored.Outlined.DirectionsWalk, null, tint = Soft, modifier = Modifier.size(16.dp))
                    Text(Steps.text(steps), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("steps_text"))
                    Text("steps", color = Soft, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
internal fun CompassWidget(modifier: Modifier) {
    val info = LocalDeviceInfo.current
    val flow = remember(info) { info.headings() }
    WidgetCard(modifier, onClick = null) {
        if (flow == null) {
            Text("This phone has no compass", color = Soft, fontSize = 13.sp, modifier = Modifier.testTag("compass_none"))
            return@WidgetCard
        }
        val heading by flow.collectAsState(0f)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // The dial turns so N points north; the red marker at the top is where the phone points.
                Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                    val r = size.minDimension / 2
                    drawCircle(Color.White.copy(alpha = 0.35f), r - 2f, style = Stroke(2f))
                    val tip = Path().apply {
                        moveTo(center.x, center.y - r + 2f); lineTo(center.x - r * 0.1f, center.y - r * 0.72f); lineTo(center.x + r * 0.1f, center.y - r * 0.72f); close()
                    }
                    drawPath(tip, Color(0xFFF28B82))
                }
                Box(Modifier.fillMaxSize().rotate(-heading), contentAlignment = Alignment.Center) {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val r = minOf(maxWidth, maxHeight) / 2 - 16.dp
                        listOf("N" to 0f, "E" to 90f, "S" to 180f, "W" to 270f).forEach { (l, a) ->
                            val rad = Math.toRadians(a.toDouble())
                            Text(
                                l, color = if (l == "N") Color(0xFFF28B82) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.align(Alignment.Center)
                                    .offset(r * Math.sin(rad).toFloat(), -r * Math.cos(rad).toFloat()),
                            )
                        }
                    }
                }
            }
            Text(Compass.text(heading), color = Color.White, fontSize = 13.sp, modifier = Modifier.testTag("compass_text"))
        }
    }
}

@Composable
internal fun QuoteWidget(id: Int, now: Long, modifier: Modifier) {
    var skip by rememberSaveable(id) { mutableIntStateOf(0) }
    val q = Quotes.forDay(Quotes.epochDay(now), skip)
    WidgetCard(modifier, onClick = { skip++ }) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text(
                "“${q.text}”", color = Color.White, fontSize = 15.sp, fontStyle = FontStyle.Italic,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).testTag("quote_text"),
            )
            Text("— ${q.by}", color = Soft, fontSize = 12.sp, maxLines = 1, modifier = Modifier.align(Alignment.End))
        }
    }
}

@Composable
internal fun CountdownWidget(raw: String?, now: Long, modifier: Modifier, onEdit: () -> Unit) {
    val c = Countdown.decode(raw)
    WidgetCard(modifier, onClick = onEdit) {
        if (c == null) {
            Text("Tap to count down to a date", color = Soft, fontSize = 13.sp, modifier = Modifier.testTag("countdown_empty"))
            return@WidgetCard
        }
        val days = Countdown.daysLeft(c.epochDay, now)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(c.label.ifBlank { "Countdown" }, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Countdown.text(days), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.testTag("countdown_text"))
            Text(Countdown.dateText(c.epochDay), color = Soft, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
internal fun MusicWidget(now: Long, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val info = LocalDeviceInfo.current
    val access by produceState(info.hasMediaAccess(), now) { value = info.hasMediaAccess() }
    WidgetCard(modifier, onClick = null) {
        if (!access) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MusicNote, null, tint = Soft, modifier = Modifier.size(18.dp))
                Text("Control music here", color = Soft, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1)
                TextButton(onClick = { onEvent(LauncherEvent.EnableNotificationAccess) }, Modifier.testTag("music_allow")) { Text("Allow") }
            }
            return@WidgetCard
        }
        val flow = remember(info) { info.media() }
        val media by (flow ?: kotlinx.coroutines.flow.flowOf(null)).collectAsState(null as MediaInfo?)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onEvent(LauncherEvent.Media(MediaCommand.OPEN)) },
            ) {
                val m = media
                Text(m?.title ?: "Nothing playing", color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("music_title"))
                if (m != null && m.artist.isNotBlank()) Text(m.artist, color = Soft, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { onEvent(LauncherEvent.Media(MediaCommand.PREVIOUS)) }, Modifier.testTag("music_prev")) {
                Icon(Icons.Filled.SkipPrevious, "Previous", tint = Color.White)
            }
            IconButton(onClick = { onEvent(LauncherEvent.Media(MediaCommand.PLAY_PAUSE)) }, Modifier.testTag("music_play")) {
                Icon(if (media?.playing == true) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (media?.playing == true) "Pause" else "Play", tint = Color.White)
            }
            IconButton(onClick = { onEvent(LauncherEvent.Media(MediaCommand.NEXT)) }, Modifier.testTag("music_next")) {
                Icon(Icons.Filled.SkipNext, "Next", tint = Color.White)
            }
        }
    }
}

/**
 * Up to three places. Text grows with the widget; with room to spare each place also shows its weather.
 * Tall and narrow widgets list the places as rows.
 */
@Composable
internal fun WorldClockWidget(raw: String?, now: Long, modifier: Modifier, onEdit: () -> Unit) {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val cities = remember(raw) { WorldClock.decode(raw) }
    val device = LocalDeviceInfo.current
    WidgetCard(modifier, onClick = onEdit) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val rows = maxHeight > maxWidth * 1.1f && cities.size > 1
            val showWeather = if (rows) maxHeight >= 150.dp && maxWidth >= 140.dp else maxHeight >= 96.dp && maxWidth >= 200.dp
            val weather by produceState(emptyMap<String, WeatherInfo>(), cities, showWeather) {
                if (!showWeather) return@produceState
                while (true) {
                    val got = cities.filter { it.hasPlace }.mapNotNull { c -> device.weatherAt(c.lat!!, c.lon!!)?.let { c.zone + c.name to it } }.toMap()
                    if (got.isNotEmpty()) value = got
                    kotlinx.coroutines.delay(30 * 60_000L)
                }
            }
            val n = cities.size.coerceAtLeast(1)
            // Font size from the space each place gets.
            val slotW = if (rows) maxWidth else maxWidth / n
            val slotH = if (rows) maxHeight / n else maxHeight
            val timeSp = minOf(slotW.value * (if (rows) 0.16f else 0.24f), slotH.value * (if (rows) 0.42f else 0.30f)).coerceIn(16f, 48f)
            val nameSp = (timeSp * 0.42f).coerceIn(11f, 18f)
            val smallSp = (timeSp * 0.34f).coerceIn(10f, 15f)
            @Composable
            fun Name(c: WorldClock.City) = Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (WorldClock.isNight(now, c.zone)) Icons.Outlined.DarkMode else Icons.Outlined.LightMode, null, tint = Soft, modifier = Modifier.size(nameSp.dp))
                Spacer(Modifier.width(4.dp))
                Text(c.name, color = Soft, fontSize = nameSp.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            @Composable
            fun WeatherLine(c: WorldClock.City) {
                val w = weather[c.zone + c.name] ?: return
                Text(
                    "${Weather.symbol(w.code)} ${w.tempC}°", color = Color.White, fontSize = (smallSp + 1).sp, maxLines = 1,
                    modifier = Modifier.testTag("worldclock_weather_${c.name}"),
                )
            }
            if (rows) {
                Column(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                    cities.forEach { c ->
                        Row(Modifier.fillMaxWidth().testTag("worldclock_${c.name}"), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Name(c)
                                Text(WorldClock.offset(now, c.zone), color = Soft, fontSize = smallSp.sp, maxLines = 1)
                            }
                            if (showWeather) { WeatherLine(c); Spacer(Modifier.width(10.dp)) }
                            Text(WorldClock.time(now, c.zone, is24), color = Color.White, fontSize = timeSp.sp, maxLines = 1, fontWeight = FontWeight.Light)
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    cities.forEach { c ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).testTag("worldclock_${c.name}")) {
                            Name(c)
                            Text(
                                WorldClock.time(now, c.zone, is24), color = Color.White, fontSize = timeSp.sp, maxLines = 1,
                                fontWeight = if (timeSp > 26f) FontWeight.Light else FontWeight.Normal,
                            )
                            Text(WorldClock.offset(now, c.zone), color = Soft, fontSize = smallSp.sp, maxLines = 1)
                            if (showWeather) { Spacer(Modifier.height(4.dp)); WeatherLine(c) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CountdownDialog(raw: String?, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val old = Countdown.decode(raw)
    var label by remember { mutableStateOf(old?.label.orEmpty()) }
    val start = (old?.epochDay ?: (LocalDate.now().toEpochDay() + 30)) * 86_400_000L
    val picker = rememberDatePickerState(initialSelectedDateMillis = start)
    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(16.dp).testTag("countdown_dialog")) {
            Column(Modifier.padding(vertical = 16.dp)) {
                OutlinedTextField(
                    value = label, onValueChange = { label = it }, singleLine = true,
                    label = { Text("What are you counting down to?") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("countdown_label"),
                )
                DatePicker(picker, title = null, headline = null, showModeToggle = false)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            val day = (picker.selectedDateMillis ?: start).let { java.time.Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay() }
                            onSave(Countdown.encode(Countdown.Config(day, label.trim())))
                        },
                        modifier = Modifier.testTag("countdown_save"),
                    ) { Text("Save") }
                }
            }
        }
    }
}

/** Pick up to three places: search any city or town worldwide, or tap a popular one. */
@Composable
internal fun WorldClockDialog(raw: String?, onSave: (String) -> Unit, onDismiss: () -> Unit) =
    CityPickerDialog(WorldClock.decode(raw), WorldClock.MAX, "Places (up to ${WorldClock.MAX})", onSave = { onSave(WorldClock.encode(it)) }, onDismiss = onDismiss)

/**
 * Search any city or town, or tap a popular one. With [max] 1 a tap picks that place and saves at once.
 * [header] sits above the search (the weather sheet puts "Use my location" there).
 */
@Composable
internal fun CityPickerDialog(
    initial: List<WorldClock.City>,
    max: Int,
    title: String,
    tag: String = "worldclock_dialog",
    saveTag: String = "worldclock_save",
    header: @Composable () -> Unit = {},
    onSave: (List<WorldClock.City>) -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val device = LocalDeviceInfo.current
    // null = not searched / offline; waits a moment after typing stops.
    val online by produceState<List<WorldClock.City>?>(null, query) {
        value = null
        if (query.trim().length < 2) return@produceState
        kotlinx.coroutines.delay(350)
        value = device.searchPlaces(query)
    }
    val local = WorldClock.localMatches(query)
    val found = (local + online.orEmpty()).fold(emptyList<WorldClock.City>()) { acc, c -> if (acc.any { WorldClock.same(it, c) }) acc else acc + c }
    val single = max == 1
    val full = !single && chosen.size >= max
    fun toggle(c: WorldClock.City) {
        if (single) { onSave(listOf(c)); return }
        val on = chosen.any { WorldClock.same(it, c) }
        chosen = if (on) chosen.filterNot { WorldClock.same(it, c) } else if (!full) chosen + c else chosen
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.testTag(tag)) {
            Column(Modifier.padding(20.dp)) {
                Text(title, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(10.dp))
                header()
                // Chosen places, tap ✕ to drop one.
                if (!single) Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    chosen.forEach { c ->
                        InputChip(
                            selected = true, onClick = { toggle(c) },
                            label = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = { Icon(Icons.Filled.Close, "Remove ${c.name}", Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("chosen_${c.name}"),
                        )
                    }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Search any city or town") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("city_search"),
                )
                if (query.trim().length >= 2 && online == null && local.isEmpty()) {
                    Text("Searching…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("city_searching"))
                } else if (query.isNotBlank() && found.isEmpty() && online != null) {
                    Text("No places found", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("city_none"))
                }
                LazyColumn(Modifier.heightIn(max = 320.dp).testTag("city_list")) {
                    items(found, key = { it.zone + "|" + it.name + "|" + it.area }) { c ->
                        val on = chosen.any { WorldClock.same(it, c) }
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = on || !full) { toggle(c) }.padding(vertical = 2.dp).testTag("city_${c.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = on, onCheckedChange = null, enabled = on || !full)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(c.name, color = MaterialTheme.colorScheme.onSurface)
                                if (c.area.isNotBlank()) Text(c.area, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    if (!single) TextButton(onClick = { onSave(chosen) }, enabled = chosen.isNotEmpty(), modifier = Modifier.testTag(saveTag)) { Text("Save") }
                }
            }
        }
    }
}
