package com.arc.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.data.BatteryInfo
import com.arc.launcher.data.ClockFace
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Second ticks for the clock faces (tests swap in a fixed time). Runs off the main thread. */
val LocalSecondTicks = staticCompositionLocalOf<Flow<Long>> { secondTicks() }

fun secondTicks(clock: () -> Long = System::currentTimeMillis): Flow<Long> = flow {
    while (true) {
        val t = clock()
        emit(t)
        delay((1_000 - t % 1_000).coerceIn(50, 1_000))
    }
}.flowOn(Dispatchers.Default)

/** Pure: the numbers on a rotating ring and where they sit. Angle 0 = pointing right, at [value]. */
object Dial {
    data class Mark(val n: Int, val angleDeg: Float)

    fun marks(value: Float, count: Int = 60, maxAngle: Float = 100f): List<Mark> = (0 until count).mapNotNull { n ->
        var a = (n - value) * (360f / count)
        while (a > 180f) a -= 360f
        while (a <= -180f) a += 360f
        if (abs(a) <= maxAngle) Mark(n, a) else null
    }

    fun two(n: Int) = n.toString().padStart(2, '0')
}

/** Picks the face. [seconds] false on Home (a still dial is easier on the battery). */
@Composable
fun ClockFaceView(
    face: ClockFace,
    modifier: Modifier = Modifier,
    seconds: Boolean = true,
    showBattery: Boolean = false,
) {
    val info = LocalDeviceInfo.current
    val now by (if (seconds) LocalSecondTicks.current else LocalWidgetClock.current).collectAsState(remember { System.currentTimeMillis() })
    val minute = now / 60_000
    val battery by produceState<BatteryInfo?>(null, minute) { value = withContext(Dispatchers.IO) { info.battery() } }
    val weather by produceState<WeatherInfo?>(null, minute / 15) { value = runCatching { info.weather() }.getOrNull() }
    when (face) {
        ClockFace.DIAL -> DialFace(now, if (showBattery) battery else null, modifier, seconds)
        ClockFace.BIG -> BigFace(now, weather, modifier)
    }
}

/** Big hour on the left, rotating minute and second rings, date on the right. */
@Composable
fun DialFace(now: Long, battery: BatteryInfo?, modifier: Modifier = Modifier, seconds: Boolean = true) {
    val measurer = rememberTextMeasurer()
    val ctx = LocalContext.current
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val hour = cal.get(Calendar.HOUR_OF_DAY).let { if (is24) it else (it % 12).let { h -> if (h == 0) 12 else h } }
    val minute = cal.get(Calendar.MINUTE)
    val sec = cal.get(Calendar.SECOND) + if (seconds) (now % 1000) / 1000f else 0f
    val date = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(now)).uppercase()
    val day = SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(now)).uppercase()
    Box(modifier.testTag("face_dial")) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val r2 = minOf(w * 0.36f, h * 0.46f)
            val r1 = r2 * 0.62f
            val cx = w * 0.30f
            val cy = h * (if (battery != null) 0.46f else 0.5f)
            val unit = r2 / 40f // ~ 1 "point" at phone size

            // Second ring: ticks every second, numbers every 5.
            Dial.marks(sec).forEach { m ->
                val rad = Math.toRadians(m.angleDeg.toDouble())
                val fade = fade(m.angleDeg)
                val long = m.n % 5 == 0
                val rOut = r2
                val rIn = r2 - if (long) 3.2f * unit else 1.8f * unit
                if (abs(m.angleDeg) > 4f) drawLine(
                    Color.White.copy(alpha = 0.55f * fade),
                    Offset(cx + rIn * cos(rad).toFloat(), cy + rIn * sin(rad).toFloat()),
                    Offset(cx + rOut * cos(rad).toFloat(), cy + rOut * sin(rad).toFloat()),
                    strokeWidth = 0.35f * unit,
                )
                if (long && abs(m.angleDeg) > 6f) {
                    label(measurer, Dial.two(m.n), cx, cy, r2 - 7f * unit, rad, 3.4f * unit, Color.White.copy(alpha = 0.8f * fade), FontWeight.Medium)
                }
            }
            // Minute ring: numbers every 5, small ticks between.
            Dial.marks(minute + if (seconds) sec / 60f else 0f).forEach { m ->
                val rad = Math.toRadians(m.angleDeg.toDouble())
                val fade = fade(m.angleDeg)
                if (m.n % 5 == 0) {
                    if (abs(m.angleDeg) > 14f) {
                        label(measurer, Dial.two(m.n), cx, cy, r1, rad, 4.2f * unit, Color.White.copy(alpha = 0.85f * fade), FontWeight.Medium)
                    }
                } else {
                    val r = r1 + 4.5f * unit
                    drawCircle(Color.White.copy(alpha = 0.35f * fade), 0.35f * unit, Offset(cx + r * cos(rad).toFloat(), cy + r * sin(rad).toFloat()))
                }
            }
            // The pill around the current minute and second.
            val pillLeft = cx + r1 - 6f * unit
            val pillRight = cx + r2 + 1.5f * unit
            val pillH = 9f * unit
            drawRoundRect(
                Color.White, Offset(pillLeft, cy - pillH / 2), Size(pillRight - pillLeft, pillH),
                CornerRadius(pillH / 2), style = Stroke(0.45f * unit),
            )
            label(measurer, Dial.two(minute), cx, cy, r1, 0.0, 5.6f * unit, Color.White, FontWeight.Bold)
            label(measurer, ":", cx, cy, (r1 + r2 - 7f * unit) / 2 + 1.5f * unit, 0.0, 3.6f * unit, Color.White.copy(alpha = 0.8f), FontWeight.Bold)
            if (seconds) label(measurer, Dial.two(sec.toInt()), cx, cy, r2 - 7f * unit, 0.0, 3.6f * unit, Color.White, FontWeight.Bold)

            // Hour, right-aligned just left of the minute ring.
            val hourText = measurer.measure(Dial.two(hour), TextStyle(color = Color.White, fontSize = (13f * unit).toSp(), fontWeight = FontWeight.Medium))
            drawText(hourText, topLeft = Offset(cx + r1 - 8.5f * unit - hourText.size.width, cy - hourText.size.height / 2f))

            // Date on the right when there's room.
            val dateX = cx + r2 + 6f * unit
            if (w - dateX > 22f * unit) {
                val d1 = measurer.measure(date, TextStyle(color = Color.White.copy(alpha = 0.8f), fontSize = (2.6f * unit).toSp(), letterSpacing = (0.3f * unit).toSp()))
                val d2 = measurer.measure(day, TextStyle(color = Color.White, fontSize = (2.9f * unit).toSp(), fontWeight = FontWeight.Bold, letterSpacing = (0.3f * unit).toSp()))
                val x = dateX + ((w - dateX) - maxOf(d1.size.width, d2.size.width)) / 2f
                drawText(d1, topLeft = Offset(x, cy - d1.size.height - 0.5f * unit))
                drawText(d2, topLeft = Offset(x, cy + 0.5f * unit))
            }
            battery?.let {
                val t = measurer.measure("▮ ${it.percent}%" + if (it.charging) " ⚡" else "", TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = (3f * unit).toSp()))
                drawText(t, topLeft = Offset((w - t.size.width) / 2f, h - t.size.height - 18f * unit))
            }
        }
    }
}

private fun fade(angleDeg: Float): Float = (1f - (abs(angleDeg) / 100f)).coerceIn(0f, 1f).let { 0.15f + 0.85f * it * it }

private fun DrawScope.label(
    m: TextMeasurer, text: String, cx: Float, cy: Float, r: Float, rad: Double, sizePx: Float, color: Color, weight: FontWeight,
) {
    val t = m.measure(text, TextStyle(color = color, fontSize = sizePx.toSp(), fontWeight = weight))
    val x = cx + r * cos(rad).toFloat()
    val y = cy + r * sin(rad).toFloat()
    drawText(t, topLeft = Offset(x - t.size.width / 2f, y - t.size.height / 2f))
}

/** Lays a child out sideways, reading bottom to top, taking the space it needs once turned. */
private fun Modifier.sideways(): Modifier = this
    .layout { measurable, c ->
        val p = measurable.measure(Constraints(minWidth = c.minHeight, maxWidth = c.maxHeight, minHeight = c.minWidth, maxHeight = c.maxWidth))
        layout(p.height, p.width) { p.place(-(p.width - p.height) / 2, (p.width - p.height) / 2) }
    }
    .rotate(-90f)

/** "6 40" big and sideways with the date, weather and day, on the left edge. */
@Composable
fun BigFace(now: Long, weather: WeatherInfo?, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val is24 = android.text.format.DateFormat.is24HourFormat(ctx)
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val hour = cal.get(Calendar.HOUR_OF_DAY).let { if (is24) it else (it % 12).let { h -> if (h == 0) 12 else h } }
    val minute = Dial.two(cal.get(Calendar.MINUTE))
    val date = SimpleDateFormat("d-MMMM", Locale.getDefault()).format(Date(now)).uppercase()
    val day = SimpleDateFormat("EEE", Locale.getDefault()).format(Date(now)).uppercase()
    BoxWithConstraints(modifier.testTag("face_big")) {
        // Scale with the short side of the space once turned (the screen's height).
        val scale = (maxHeight.value / 760f).coerceIn(0.35f, 1.4f)
        Box(Modifier.align(Alignment.TopStart).padding(start = (6 * scale).dp, top = (110 * scale).dp).sideways()) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(date, color = Color.White, fontSize = (30 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Weather.line(weather)?.let {
                        Text(it, color = Color.White.copy(alpha = 0.85f), fontSize = (14 * scale).sp, maxLines = 1, modifier = Modifier.testTag("face_weather"))
                    }
                }
                Spacer(Modifier.width((14 * scale).dp))
                Column(verticalArrangement = Arrangement.Bottom) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(hour.toString(), color = Color.White, fontSize = (92 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(minute, color = Color.White, fontSize = (34 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(bottom = (16 * scale).dp))
                    }
                    Text(day, color = Color.White, fontSize = (28 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
