package com.arc.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.CityWeather
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldClock
import com.arc.launcher.data.weatherCity

/** Where weather comes from: the phone's location or a city the user picks. */
@Composable
internal fun WeatherPlaceDialog(look: Appearance, onEvent: (LauncherEvent) -> Unit, onDismiss: () -> Unit) {
    val current = look.weatherCity
    CityPickerDialog(
        initial = listOfNotNull(current), max = 1, title = "Weather location", tag = "weather_place_dialog",
        header = {
            Text(
                "Now: " + (current?.let { it.name + if (it.area.isNotBlank()) ", ${it.area}" else "" } ?: "your location"),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.testTag("weather_place_now"),
            )
            OutlinedButton(
                onClick = {
                    onEvent(LauncherEvent.SetAppearance(look.copy(weather = true, weatherPlace = "")))
                    onEvent(LauncherEvent.RequestLocation)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("weather_place_mine"),
            ) {
                Icon(Icons.Outlined.MyLocation, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Use my location")
            }
            Text("Or pick a city (no location permission needed):", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        },
        onSave = { picked ->
            onEvent(LauncherEvent.SetAppearance(look.copy(weather = true, weatherPlace = WorldClock.encode(picked.take(1)))))
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/** Picks the cities of a "Weather – cities" widget, keeping its Today/Week choice. */
@Composable
internal fun CityWeatherDialog(raw: String?, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val cfg = remember(raw) { CityWeather.decode(raw) }
    CityPickerDialog(
        cfg.cities, CityWeather.MAX, "Cities (up to ${CityWeather.MAX})", tag = "cityweather_dialog", saveTag = "cityweather_save",
        onSave = { onSave(CityWeather.encode(cfg.copy(cities = it))) }, onDismiss = onDismiss,
    )
}

/** Weather for several cities at once: today, or the coming week. */
@Composable
internal fun CityWeatherWidget(id: Int, raw: String?, now: Long, onEvent: (LauncherEvent) -> Unit, modifier: Modifier, onEdit: () -> Unit) {
    val cfg = remember(raw) { CityWeather.decode(raw) }
    val device = LocalDeviceInfo.current
    if (cfg.cities.isEmpty()) {
        WidgetCard(modifier, onClick = onEdit) {
            Column(Modifier.fillMaxSize().testTag("cityweather_empty"), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Weather for several cities", color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center)
                Text("Tap to add cities", color = Soft, fontSize = 12.sp)
            }
        }
        return
    }
    val weather by produceState(emptyMap<String, WeatherInfo>(), cfg.cities) {
        while (true) {
            val got = cfg.cities.mapNotNull { c -> device.weatherAt(c.lat!!, c.lon!!)?.let { key(c) to it } }.toMap()
            if (got.isNotEmpty()) value = got
            kotlinx.coroutines.delay(30 * 60_000L)
        }
    }
    val today = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
    fun setWeek(w: Boolean) = onEvent(LauncherEvent.SetNote(id, CityWeather.encode(cfg.copy(week = w))))
    WidgetCard(modifier, onClick = null) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tab("Today", !cfg.week, "cityweather_today") { setWeek(false) }
                Spacer(Modifier.width(4.dp))
                Tab("Week", cfg.week, "cityweather_week") { setWeek(true) }
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Outlined.Edit, "Edit cities", tint = Soft,
                    modifier = Modifier.size(26.dp).clip(RoundedCornerShape(13.dp)).clickable(onClick = onEdit).padding(4.dp).testTag("cityweather_edit"),
                )
            }
            Spacer(Modifier.size(4.dp))
            if (cfg.week) WeekTable(cfg.cities, weather, today, Modifier.fillMaxWidth().weight(1f))
            else LazyColumn(Modifier.fillMaxWidth().weight(1f).keepsOwnScroll().testTag("cityweather_list"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(cfg.cities, key = { key(it) }) { c -> TodayRow(c, weather[key(c)]) }
            }
        }
    }
}

private fun key(c: WorldClock.City) = c.name + "|" + c.lat + "|" + c.lon

@Composable
private fun Tab(label: String, on: Boolean, tag: String, onClick: () -> Unit) {
    Text(
        label, color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) Color.White else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 3.dp).testTag(tag),
    )
}

@Composable
private fun TodayRow(c: WorldClock.City, w: WeatherInfo?) {
    Row(Modifier.fillMaxWidth().testTag("cityweather_row_${c.name}"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.name, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(w?.description?.replaceFirstChar { it.uppercase() } ?: "…", color = Soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (w != null) {
            w.daily.firstOrNull()?.let { d ->
                Text("${d.maxC}° / ${d.minC}°", color = Soft, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp).testTag("cityweather_hilo_${c.name}"))
            }
            Text("${Weather.symbol(w.code)} ${w.tempC}°", color = Color.White, fontSize = 18.sp, modifier = Modifier.testTag("cityweather_temp_${c.name}"))
        }
    }
}

private val NameCol = 66.dp

/** One header of days and dates, then one row per city: icon, high and low for each day. */
@Composable
private fun WeekTable(cities: List<WorldClock.City>, weather: Map<String, WeatherInfo>, today: Long, modifier: Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val fit = ((maxWidth - NameCol) / 34.dp).toInt().coerceIn(3, 7)
        val days = (cities.firstNotNullOfOrNull { weather[key(it)]?.daily?.takeIf { d -> d.isNotEmpty() } }?.map { it.epochDay }
            ?: (0 until 7).map { today + it }).filter { it >= today }.take(fit)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                Spacer(Modifier.width(NameCol))
                days.forEach { d ->
                    Column(Modifier.weight(1f).testTag("cityweather_header_$d"), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(CityWeather.dayName(d, today), color = if (d == today) Color.White else Soft, fontSize = 10.sp, maxLines = 1)
                        Text(java.time.LocalDate.ofEpochDay(d).dayOfMonth.toString(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f).keepsOwnScroll().testTag("cityweather_list"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(cities, key = { key(it) }) { c ->
                    val w = weather[key(c)]
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.07f)).padding(vertical = 4.dp)
                            .testTag("cityweather_weekrow_${c.name}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.width(NameCol).padding(start = 6.dp)) {
                            Text(c.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            w?.let { Text("${it.tempC}° now", color = Soft, fontSize = 10.sp) }
                        }
                        days.forEach { day ->
                            val f = w?.daily?.firstOrNull { it.epochDay == day }
                            Column(Modifier.weight(1f).testTag("cityweather_day_${c.name}_$day"), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (f == null) Text("…", color = Soft, fontSize = 11.sp) else {
                                    Text(Weather.symbol(f.code), fontSize = 14.sp)
                                    Text("${f.maxC}°", color = Color.White, fontSize = 11.sp)
                                    Text("${f.minC}°", color = Soft, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
