package com.arc.launcher.ui

import com.arc.launcher.data.weatherCity
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Place
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** The pieces of the time and date the clock styles show. Pure, so it is unit-tested. */
data class ClockParts(
    val hours: String, val minutes: String, val amPm: String?,
    /** "THU 16 NOVEMBER" */
    val dateLine: String,
    val day: String, val month: String, val year: String,
) {
    companion object {
        fun of(now: Long, is24: Boolean, locale: Locale = Locale.getDefault()): ClockParts {
            val d = Date(now)
            fun f(p: String) = SimpleDateFormat(p, locale).format(d)
            return ClockParts(
                hours = f(if (is24) "HH" else "hh"),
                minutes = f("mm"),
                amPm = if (is24) null else f("a").uppercase(locale),
                dateLine = (f("EEE") + " " + f("d MMMM")).uppercase(locale).replace(".", ""),
                day = f("dd"), month = f("MM"), year = f("yyyy"),
            )
        }
    }
}

@Composable
private fun rememberParts(now: Long): ClockParts {
    val ctx = LocalContext.current
    val is24 = remember(now) { android.text.format.DateFormat.is24HourFormat(ctx) }
    return remember(now, is24) { ClockParts.of(now, is24) }
}

/** Font size that makes text of [lines] lines fill [height] (with some air). */
@Composable
private fun fit(height: Dp, lines: Float): TextUnit = with(LocalDensity.current) { (height / lines).toSp() }

@Composable
internal fun ClockStyleWidget(kind: BuiltInWidget, now: Long, appearance: Appearance, onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val tap = { onEvent(LauncherEvent.WidgetTap(kind)) }
    when (kind) {
        BuiltInWidget.FLIP_WEATHER -> FlipWeatherWidget(now, appearance, onEvent, modifier, tap)
        BuiltInWidget.STACKED_TIME -> StackedTimeWidget(now, modifier, tap)
        BuiltInWidget.TWO_TONE -> TwoToneWidget(now, modifier, tap)
        BuiltInWidget.TIME_CARD -> TimeCardWidget(now, modifier, tap)
        BuiltInWidget.STACKED_DATE -> StackedDateWidget(now, modifier, tap)
        else -> Unit
    }
}

// ---- 1. Flip clock and weather ---------------------------------------------------------------------------

@Composable
private fun FlipWeatherWidget(now: Long, appearance: Appearance, onEvent: (LauncherEvent) -> Unit, modifier: Modifier, tap: () -> Unit) {
    val p = rememberParts(now)
    val info = LocalDeviceInfo.current
    val weather by produceState<WeatherInfo?>(null, now, appearance.weather) { value = if (appearance.weather) info.weather() else null }
    Box(modifier.glass(LocalGlass.current).clickable(onClick = tap).padding(10.dp)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val showWeather = maxHeight > 150.dp
            // The flip cards take whatever the weather lines and the forecast strip don't need, so no gap is left.
            val cardH = if (showWeather) (maxHeight - 150.dp).coerceIn(maxHeight * 0.4f, maxHeight * 0.62f) else maxHeight
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(cardH), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FlipCard(p.hours, Modifier.weight(1f).fillMaxSize(), "flip_hours")
                    FlipCard(p.minutes, Modifier.weight(1f).fillMaxSize(), "flip_minutes", corner = p.amPm)
                }
                if (!showWeather) return@Column
                Spacer(Modifier.height(6.dp))
                val w = weather
                var placeSheet by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                if (placeSheet) WeatherPlaceDialog(appearance, onEvent) { placeSheet = false }
                // The weather half sets the weather place; the clock half opens the Clock app.
                Row(Modifier.fillMaxWidth().clickable { placeSheet = true }.testTag("flip_weather"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val place = w?.place ?: appearance.weatherCity?.name
                        if (place != null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Place, null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text(
                                place, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.testTag("flip_place"),
                            )
                        }
                        Text(
                            w?.description?.replaceFirstChar { it.uppercase() } ?: if (appearance.weather) "Getting weather…" else "Weather off",
                            color = if (place != null) Soft else Color.White, fontSize = if (place != null) 12.sp else 13.sp, maxLines = 1, softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.testTag("flip_condition"),
                        )
                        Text(p.dateLine.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }, color = Soft, fontSize = 11.sp, maxLines = 1)
                    }
                    if (w != null) {
                        Text(Weather.symbol(w.code), fontSize = 22.sp)
                        Spacer(Modifier.width(4.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${w.tempC}°", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Light, modifier = Modifier.testTag("flip_temp"))
                            w.daily.firstOrNull()?.let {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("flip_hilo")) {
                                    Icon(Icons.Filled.ArrowUpward, "High", tint = Color(0xFFFFB74D), modifier = Modifier.size(11.dp))
                                    Text("${it.maxC}°", color = Color.White, fontSize = 11.sp, modifier = Modifier.testTag("flip_max"))
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Filled.ArrowDownward, "Low", tint = Color(0xFF81D4FA), modifier = Modifier.size(11.dp))
                                    Text("${it.minC}°", color = Soft, fontSize = 11.sp, modifier = Modifier.testTag("flip_min"))
                                }
                            }
                        }
                    }
                }
                if (w != null && w.daily.size > 1) {
                    Spacer(Modifier.height(6.dp).weight(1f))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        w.daily.drop(1).take(5).forEachIndexed { i, d ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag("flip_day_$i")) {
                                Text(LocalDate.ofEpochDay(d.epochDay).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2).uppercase(), color = Soft, fontSize = 10.sp)
                                Text(Weather.symbol(d.code), fontSize = 16.sp)
                                Text("${d.maxC}°", color = Color.White, fontSize = 12.sp, modifier = Modifier.testTag("flip_day_max_$i"))
                                Text("${d.minC}°", color = Soft, fontSize = 11.sp, modifier = Modifier.testTag("flip_day_min_$i"))
                            }
                        }
                    }
                } else if (!appearance.weather) {
                    Text(
                        "Turn on weather", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp).clickable {
                            onEvent(LauncherEvent.SetAppearance(appearance.copy(weather = true))); onEvent(LauncherEvent.RequestLocation)
                        }.testTag("flip_weather_on"),
                    )
                }
            }
        }
    }
}

/** A flip-clock card: light panel split across the middle; flips over when its number changes. */
@Composable
private fun FlipCard(value: String, modifier: Modifier, tag: String, corner: String? = null) {
    var shown by remember { mutableStateOf(value) }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        turn.animateTo(90f, tween(220, easing = FastOutLinearInEasing))
        shown = value
        turn.snapTo(-90f)
        turn.animateTo(0f, tween(260, easing = LinearOutSlowInEasing))
    }
    BoxWithConstraints(
        modifier
            .graphicsLayer { rotationX = turn.value; cameraDistance = 12f * density }
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFFF4F4F4), Color(0xFFDADADA), Color(0xFFC9C9C9), Color(0xFFE6E6E6))))
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            shown, color = Color(0xFF151515), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            fontSize = fit(minOf(maxHeight * 0.85f, maxWidth * 0.62f), 1.2f), maxLines = 1,
        )
        // The split between the two halves, with its hinges.
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.Black.copy(alpha = 0.45f)))
        Box(Modifier.align(Alignment.CenterStart).size(4.dp, 10.dp).background(Color(0xFF555555)))
        Box(Modifier.align(Alignment.CenterEnd).size(4.dp, 10.dp).background(Color(0xFF555555)))
        corner?.let {
            Text(it, color = Color(0xFF333333), fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp))
        }
    }
}

// ---- 2. Stacked time ---------------------------------------------------------------------------------------

@Composable
private fun StackedTimeWidget(now: Long, modifier: Modifier, tap: () -> Unit) {
    val p = rememberParts(now)
    Box(modifier.glass(LocalGlass.current).clickable(onClick = tap).padding(8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val big = fit(minOf(maxHeight * 0.42f, maxWidth * 0.55f), 1.15f)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(p.hours, color = Color.White, fontSize = big, fontWeight = FontWeight.Light, lineHeight = big * 0.95f, modifier = Modifier.testTag("stacked_hours"))
                Text(p.minutes, color = Color.White, fontSize = big, fontWeight = FontWeight.Light, lineHeight = big * 0.95f, modifier = Modifier.testTag("stacked_minutes"))
                Text(p.dateLine, color = Soft, fontSize = (big.value * 0.16f).coerceIn(10f, 18f).sp, letterSpacing = 1.sp, maxLines = 1, modifier = Modifier.testTag("stacked_date"))
            }
        }
    }
}

// ---- 3. Two-tone stacked ------------------------------------------------------------------------------------

@Composable
private fun TwoToneWidget(now: Long, modifier: Modifier, tap: () -> Unit) {
    val p = rememberParts(now)
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier.glass(LocalGlass.current).clickable(onClick = tap).padding(8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val big = fit(minOf(maxHeight * 0.5f, maxWidth * 0.6f), 1.1f)
            val lift = with(LocalDensity.current) { (big * 0.42f).toDp() }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.TopCenter) {
                    Text(p.hours, color = Color.White.copy(alpha = 0.85f), fontSize = big, fontWeight = FontWeight.Light, modifier = Modifier.testTag("twotone_hours"))
                    Text(
                        p.minutes, color = accent, fontSize = big, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(top = lift * 1.25f).testTag("twotone_minutes"),
                    )
                }
                Text(
                    SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date(now)), color = Color.White,
                    fontSize = (big.value * 0.17f).coerceIn(10f, 18f).sp, modifier = Modifier.offset(y = -lift * 0.3f).testTag("twotone_date"),
                )
            }
        }
    }
}

// ---- 4. Time card -------------------------------------------------------------------------------------------

@Composable
private fun TimeCardWidget(now: Long, modifier: Modifier, tap: () -> Unit) {
    val p = rememberParts(now)
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.clip(RoundedCornerShape(24.dp)).background(cs.primaryContainer).clickable(onClick = tap).padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val big = fit(minOf(maxHeight * 0.7f, maxWidth * 0.36f), 1.15f)
            val roomy = maxHeight > 90.dp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${p.hours}:${p.minutes}", color = cs.onPrimaryContainer, fontSize = big, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.testTag("timecard_time"))
                if (roomy) {
                    Text(
                        p.dateLine.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) } + (p.amPm?.let { " · $it" } ?: ""),
                        color = cs.onPrimaryContainer.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1,
                    )
                }
            }
        }
    }
}

// ---- 5. Stacked date ----------------------------------------------------------------------------------------

@Composable
private fun StackedDateWidget(now: Long, modifier: Modifier, tap: () -> Unit) {
    val p = rememberParts(now)
    Box(modifier.glass(LocalGlass.current).clickable(onClick = tap).padding(8.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val big = fit(minOf(maxHeight * 0.3f, maxWidth * 0.42f), 1.1f)
            // Four digits must fit across too.
            val yearSize = minOf(big.value, fit(maxWidth * 0.3f, 1.1f).value).sp
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(p.day, color = Color.White, fontSize = big, fontWeight = FontWeight.Bold, lineHeight = big, modifier = Modifier.testTag("date_day"))
                Text(p.month, color = Color.White.copy(alpha = 0.8f), fontSize = big, fontWeight = FontWeight.Bold, lineHeight = big, modifier = Modifier.testTag("date_month"))
                Text(p.year, color = Color.White.copy(alpha = 0.4f), fontSize = yearSize, fontWeight = FontWeight.Bold, lineHeight = yearSize, maxLines = 1, modifier = Modifier.testTag("date_year"))
            }
        }
    }
}
