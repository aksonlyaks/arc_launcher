package com.arc.launcher.cover

import androidx.compose.foundation.gestures.detectHorizontalDragGestures

import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dehaze
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.data.CalendarEvent
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.Standby
import com.arc.launcher.data.StandbyClock
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyLeft
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyState
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldClock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val NightRed = Color(0xFFD0342C)

/** Colours for this moment: the user's colour by day, all dim red at night. */
private class Ink(val main: Color, val soft: Color, val accent: Color, val card: Color, val night: Boolean)
private val PURPLE = listOf(Color(0xFFD96BB8), Color(0xFFA98BFF), Color(0xFF9B3FC4))
private val OCEAN = listOf(Color(0xFF1E9BF0), Color(0xFF63E6BE), Color(0xFF2FB36D))
private val LocalPalette = staticCompositionLocalOf { listOf(Color(0xFFD96BB8), Color(0xFFA98BFF), Color(0xFF9B3FC4)) }
private val LocalInk = staticCompositionLocalOf { Ink(Color.White, Color.White.copy(alpha = 0.6f), Color(0xFFFF9F0A), Color(0xFF1C1C1E), false) }

/** Everything standby shows besides the time. */
class StandbyData(
    val weather: WeatherInfo? = null,
    val alarm: Long? = null,
    val events: List<CalendarEvent> = emptyList(),
    val media: MediaInfo? = null,
    val notified: List<String> = emptyList(),
    val icon: (String) -> ImageBitmap? = { null },
    val photos: List<com.arc.launcher.data.StandbyPhoto> = emptyList(),
    /** Sunrise and sunset, minutes after midnight. */
    val sun: Pair<Int, Int>? = null,
    val cities: List<WorldClock.City> = emptyList(),
    val onMedia: (MediaCommand) -> Unit = {},
    /** The phone's town and position, for the world map. */
    val place: String? = null,
    val here: Pair<Double, Double>? = null,
    /** Media volume 0–1, and a change by a step (−1 / +1). */
    val volume: Float? = null,
    val onVolume: (Int) -> Unit = {},
    /** Turn-by-turn step while a maps app navigates; [onOpenNav] opens it. */
    val nav: com.arc.launcher.data.NavInfo? = null,
    val onOpenNav: () -> Unit = {},
    /** Puts Google Maps beside StandBy in split screen. */
    val onSplitMaps: () -> Unit = {},
    /** Notification cards (newest first); text is hidden while [locked] unless [noticeText]. */
    val notices: List<com.arc.launcher.data.NoticeCard> = emptyList(),
    val locked: Boolean = false,
    val noticeText: Boolean = false,
    val onNotice: (String) -> Unit = {},
    val onDismissNotice: (String) -> Unit = {},
)

/**
 * StandBy: swipe left/right between widgets, clock styles and photos; swipe up/down to change a widget or the
 * clock style. Red and dim at night; the layout drifts a little every minute; a tap closes it.
 */
@Composable
fun StandbyScreen(
    now: Long,
    is24: Boolean,
    data: StandbyData,
    cfg: StandbyConfig,
    state: StandbyState,
    redAtNight: Boolean,
    onState: ((StandbyState) -> StandbyState) -> Unit,
    animate: Boolean = true,
    /** StandBy has half the screen (Android split screen with Google Maps). */
    split: Boolean = false,
    /** Left clock size, see [com.arc.launcher.data.StandbyScale]; pinching it calls [onLeftScale]. */
    leftScale: Float = 1f,
    onLeftScale: (Float) -> Unit = {},
    onExit: () -> Unit,
) {
    val cal = remember(now) { Calendar.getInstance().apply { timeInMillis = now } }
    val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    val night = redAtNight && Standby.isNight(minute, cfg.nightStart, cfg.nightEnd)
    val accent = Color(cfg.color.argb)
    val ink = if (night) Ink(NightRed, NightRed.copy(alpha = 0.7f), NightRed, Color(0xFF140404), true)
              else Ink(Color.White, Color.White.copy(alpha = 0.6f), accent, Color(0xFF1C1C1E), false)
    val (dx, dy) = Standby.drift(now / 60_000)
    val pages = cfg.pages
    val pager = rememberPagerState(pages.indexOf(state.page).coerceAtLeast(0)) { pages.size }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { i -> onState { it.copy(page = pages[i]) } } }
    CompositionLocalProvider(
        LocalInk provides ink, LocalPalette provides cfg.color.palette.map { Color(it) },
        androidx.compose.material3.LocalTextStyle provides androidx.compose.material3.LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontFamily = StandbyFont)),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onExit)
                .testTag(if (night) "standby_night" else "standby"),
        ) {
            if (split) SplitStandby(now, is24, data) else {
            HorizontalPager(pager, Modifier.fillMaxSize().offset(dx.dp, dy.dp).testTag("standby_pager")) { i ->
                when (pages[i]) {
                    StandbyPage.WIDGETS -> WidgetsView(now, is24, data, state, animate, onState, leftScale, onLeftScale)
                    StandbyPage.CLOCKS -> ClocksView(now, is24, data, state, animate) { c -> onState { it.copy(clock = c) } }
                    StandbyPage.PHOTOS -> PhotosView(now, is24, data.photos)
                }
            }
            val m = data.media
            var hidden by remember { mutableStateOf<String?>(null) }
            val nav = data.nav
            if (nav != null) NavSplit(now, is24, nav, m, data)
            else if (m != null && m.playing && hidden != m.title) NowPlaying(now, m, data) { hidden = m.title }
            if (data.notified.isNotEmpty()) Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).testTag("standby_icons"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                data.notified.take(8).forEach { pkg ->
                    val bmp = data.icon(pkg)
                    if (bmp != null) Image(bmp, pkg, Modifier.size(18.dp).clip(CircleShape), colorFilter = if (night) grey else null)
                    else Box(Modifier.size(7.dp).clip(CircleShape).background(ink.soft))
                }
            }
            }
        }
    }
}

private val grey = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

private fun timeText(now: Long, is24: Boolean, zone: TimeZone? = null) =
    SimpleDateFormat(if (is24) "HH:mm" else "h:mm", Locale.getDefault()).apply { zone?.let { timeZone = it } }.format(Date(now))

/** Colons stay lit (blinking was turned off at the user's request). */
@Composable
private fun rememberBlink(@Suppress("UNUSED_PARAMETER") animate: Boolean): Boolean = true

/** Remembers a vertical pager's settled page and reports it. */
@Composable
private fun <T> rememberChoice(items: List<T>, current: T, onPick: (T) -> Unit): PagerState {
    val p = rememberPagerState(items.indexOf(current).coerceAtLeast(0)) { items.size }
    LaunchedEffect(p) { snapshotFlow { p.settledPage }.collect { if (items[it] != current) onPick(items[it]) } }
    return p
}

// ---------- Widgets view ----------

@Composable
private fun WidgetsView(
    now: Long, is24: Boolean, data: StandbyData, state: StandbyState, animate: Boolean, onChange: ((StandbyState) -> StandbyState) -> Unit,
    leftScale: Float = 1f, onLeftScale: (Float) -> Unit = {},
) {
    val ink = LocalInk.current
    var scale by remember(leftScale) { mutableFloatStateOf(com.arc.launcher.data.StandbyScale.clamp(leftScale)) }
    val shrink = com.arc.launcher.data.StandbyScale.text(scale)
    // Two-finger pinch resizes the left clock; one finger still swipes between clocks.
    val pinch = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var pinched = false
            do {
                val e = awaitPointerEvent()
                if (e.changes.count { it.pressed } >= 2) {
                    val z = e.calculateZoom()
                    if (z != 1f) { scale = com.arc.launcher.data.StandbyScale.clamp(scale * z); pinched = true }
                    e.changes.forEach { it.consume() }
                }
            } while (e.changes.any { it.pressed })
            if (pinched) onLeftScale(scale)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp).testTag("standby_widgets")) {
        val wide = maxWidth > maxHeight
        val left = rememberChoice(StandbyLeft.entries, state.left) { l -> onChange { it.copy(left = l) } }
        val right = rememberChoice(StandbyRight.entries, state.right) { r -> onChange { it.copy(right = r) } }
        // A new notification turns the right side to the cards for a few seconds, then back.
        val opened = remember { System.currentTimeMillis() }
        val newest = com.arc.launcher.data.Notices.fresh(data.notices, opened)
        LaunchedEffect(newest?.key, newest?.time) {
            if (newest == null || !animate) return@LaunchedEffect
            val back = right.currentPage
            val cards = StandbyRight.NOTIFICATIONS.ordinal
            if (back == cards) return@LaunchedEffect
            right.animateScrollToPage(cards)
            kotlinx.coroutines.delay(com.arc.launcher.data.Notices.PEEK_MS)
            if (right.currentPage == cards) right.animateScrollToPage(back)
        }
        // Flip, date and weather sit straight on black, like iPhone.
        @Composable fun Left(m: Modifier) = Card(m.then(pinch).testTag("standby_left_card"), bare = StandbyLeft.entries[left.currentPage] != StandbyLeft.DIGITAL && StandbyLeft.entries[left.currentPage] != StandbyLeft.ANALOG) {
            VerticalPager(left, Modifier.fillMaxSize().testTag("standby_left")) { i ->
                when (StandbyLeft.entries[i]) {
                    StandbyLeft.DIGITAL -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            val (hh, mm) = timeText(now, is24).split(':')
                            val on = rememberBlink(animate)
                            // Fill the card: five glyphs are about 2.75 em wide in Inter Display Bold.
                            val size = (minOf(maxWidth.value * 0.96f / 2.75f, maxHeight.value * 0.8f) * shrink).coerceAtLeast(24f)
                            val st = androidx.compose.ui.text.TextStyle(fontFamily = StandbyFont, fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold, letterSpacing = (-size * 0.03f).sp)
                            Row(Modifier.testTag("standby_time_row")) {
                                Text(hh, color = ink.main, style = st, modifier = Modifier.testTag("standby_time"))
                                Text(":", color = ink.main.copy(alpha = if (on) 1f else 0.15f), style = st, modifier = Modifier.testTag("standby_colon"))
                                Text(mm, color = ink.main, style = st)
                            }
                        }
                    }
                    StandbyLeft.FLIP -> FlipClock(now, is24, animate, shrink)
                    StandbyLeft.DATE -> DateCard(now, shrink)
                    StandbyLeft.ANALOG -> Box(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) { Dial(now, animate, Modifier.fillMaxHeight(shrink).aspectRatio(1f)) }
                }
            }
        }
        @Composable fun Right(m: Modifier) = Card(m, bare = StandbyRight.entries[right.currentPage] == StandbyRight.WEATHER) {
            VerticalPager(right, Modifier.fillMaxSize().testTag("standby_right")) { i ->
                when (StandbyRight.entries[i]) {
                    StandbyRight.MONTH -> MonthCard(now)
                    StandbyRight.CALENDAR -> CalendarCard(now, is24, data.events)
                    StandbyRight.WEATHER -> WeatherCard(data.weather)
                    StandbyRight.ALARM -> AlarmCard(now, is24, data.alarm)
                    StandbyRight.MUSIC -> MusicCard(data.media, data.onMedia)
                    StandbyRight.NOTIFICATIONS -> NoticeCards(now, data)
                }
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) { Left(Modifier.weight(com.arc.launcher.data.StandbyScale.weight(scale))); Right(Modifier.weight(1f)) }
        else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) { Left(Modifier.weight(1f)); Right(Modifier.weight(1f)) }
    }
}

@Composable
private fun Card(m: Modifier, bare: Boolean = false, content: @Composable () -> Unit) =
    Box(m.fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(if (bare) Color.Transparent else LocalInk.current.card)) { content() }

@Composable
private fun CalendarCard(now: Long, is24: Boolean, events: List<CalendarEvent>) {
    val ink = LocalInk.current
    Column(Modifier.fillMaxSize().padding(18.dp).testTag("standby_calendar")) {
        Text(SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(now)).uppercase(), color = calendarHighlight(ink), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(SimpleDateFormat("d", Locale.getDefault()).format(Date(now)), color = ink.main, fontSize = 56.sp, fontWeight = FontWeight.Light)
        if (events.isEmpty()) Text("No more events today", color = ink.soft, fontSize = 14.sp)
        events.take(3).forEach { e ->
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(26.dp).background(calendarHighlight(ink)))
                Column(Modifier.padding(start = 8.dp)) {
                    Text(e.title, color = ink.main, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (e.allDay) "All day" else SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(e.begin)), color = ink.soft, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun WeatherCard(w: WeatherInfo?) {
    val ink = LocalInk.current
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp).testTag("standby_weather_card"), contentAlignment = Alignment.CenterStart) {
        if (w == null) { Text("Weather is off or loading", color = ink.soft, fontSize = 14.sp); return@BoxWithConstraints }
        val temp = minOf(maxHeight.value * 0.55f, maxWidth.value * 0.42f).coerceAtLeast(48f)
        val small = (temp * 0.2f).coerceIn(16f, 36f)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w.place ?: "Here", color = ink.main, fontSize = small.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).testTag("standby_weather_place"))
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.NearMe, null, tint = ink.main, modifier = Modifier.padding(start = 6.dp).size((small * 0.8f).dp))
            }
            Text("${w.tempC}°", color = ink.main, fontSize = temp.sp, fontWeight = FontWeight.Medium, lineHeight = temp.sp, letterSpacing = (-temp * 0.03f).sp, modifier = Modifier.testTag("standby_weather"))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(weatherIcon(w.code), null, tint = ink.main, modifier = Modifier.size((small * 1.1f).dp))
                Text(w.description.replaceFirstChar { it.uppercase() }, color = ink.main, fontSize = small.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
            }
            w.daily.firstOrNull()?.let { Text("H:${it.maxC}° L:${it.minC}°", color = ink.main, fontSize = small.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp).testTag("standby_hilo")) }
        }
    }
}

/** A Material icon for a WMO weather code. */
private fun weatherIcon(code: Int): androidx.compose.ui.graphics.vector.ImageVector = with(androidx.compose.material.icons.Icons.Rounded) {
    when (code) {
        0 -> WbSunny
        1, 2 -> WbCloudy
        3 -> Cloud
        45, 48 -> Dehaze
        in 51..67, in 80..82 -> Umbrella
        in 71..77, 85, 86 -> AcUnit
        in 95..99 -> Thunderstorm
        else -> Cloud
    }
}

/** iPhone-style date: "Thu Jul" with the day in red, then a huge day number. */
@Composable
private fun DateCard(now: Long, shrink: Float = 1f) {
    val ink = LocalInk.current
    val d = Date(now)
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp).testTag("standby_date"), contentAlignment = Alignment.CenterStart) {
        val big = (minOf(maxHeight.value * 0.7f, maxWidth.value * 0.6f) * shrink).coerceAtLeast(40f)
        val top = (big * 0.24f).coerceIn(20f, 60f)
        Column {
            Row {
                Text(SimpleDateFormat("EEE", Locale.getDefault()).format(d), color = if (ink.night) ink.main else Color(0xFFFF453A), fontSize = top.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("standby_date_day"))
                Text(" " + SimpleDateFormat("MMM", Locale.getDefault()).format(d), color = ink.soft, fontSize = top.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(SimpleDateFormat("d", Locale.getDefault()).format(d), color = ink.main, fontSize = big.sp, fontWeight = FontWeight.Medium, lineHeight = big.sp, letterSpacing = (-big * 0.03f).sp, modifier = Modifier.testTag("standby_date_num"))
        }
    }
}

/** Two flip cards (hours, minutes) that flip down when the time changes. */
@Composable
private fun FlipClock(now: Long, is24: Boolean, animate: Boolean, shrink: Float = 1f) {
    val (hh, mm) = timeText(now, is24).split(':')
    BoxWithConstraints(Modifier.fillMaxSize().padding(10.dp).testTag("standby_flip"), contentAlignment = Alignment.Center) {
        val cardH = minOf(maxHeight.value * 0.92f, maxWidth.value * 0.47f / 0.8f) * shrink
        val cardW = cardH * 0.8f
        Row(horizontalArrangement = Arrangement.spacedBy((cardW * 0.06f).dp)) {
            FlipCard(hh, cardW.dp, cardH.dp, animate, "standby_flip_hours")
            FlipCard(mm, cardW.dp, cardH.dp, animate, "standby_flip_minutes")
        }
    }
}

private val FlipTop = Color(0xFFF4F4F4)
private val FlipBottom = Color(0xFFD9D9D9)
private val FlipInk = Color(0xFF151515)

@Composable
private fun FlipCard(value: String, w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp, animate: Boolean, tag: String) {
    val ink = LocalInk.current
    var shown by remember { mutableStateOf(value) }
    var old by remember { mutableStateOf(value) }
    val turn = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        old = shown; shown = value
        if (animate) { turn.snapTo(0f); turn.animateTo(1f, tween(600)) } else turn.snapTo(1f)
    }
    val p = turn.value
    val face = if (ink.night) ink.card else FlipTop
    val faceLow = if (ink.night) ink.card else FlipBottom
    val digits = if (ink.night) ink.main else FlipInk
    val radius = RoundedCornerShape(h * 0.12f)
    @Composable fun Half(text: String, top: Boolean, m: Modifier = Modifier) = Box(
        m.width(w).height(h / 2).clip(if (top) RoundedCornerShape(topStart = h * 0.12f, topEnd = h * 0.12f) else RoundedCornerShape(bottomStart = h * 0.12f, bottomEnd = h * 0.12f))
            .background(Brush.verticalGradient(if (top) listOf(face, face.copy(alpha = 0.96f)) else listOf(faceLow, faceLow.copy(alpha = 0.92f)))),
    ) {
        Box(
            Modifier.width(w).wrapContentHeight(if (top) Alignment.Top else Alignment.Bottom, unbounded = true).height(h)
                .align(if (top) Alignment.TopCenter else Alignment.BottomCenter),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, color = digits, fontSize = (h.value * 0.5f).sp, fontWeight = FontWeight.Bold, letterSpacing = (-h.value * 0.015f).sp, maxLines = 1)
        }
    }
    Box(Modifier.size(w, h).clip(radius).testTag(tag)) {
        Column {
            Half(shown, top = true)          // new top waits behind the falling flap
            Half(if (p < 0.5f) old else shown, top = false)
        }
        if (p < 1f) {
            if (p < 0.5f) Half(old, top = true, Modifier.align(Alignment.TopCenter).graphicsLayer {
                rotationX = -180f * p; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f); cameraDistance = 12f * density
            })
            else Half(shown, top = false, Modifier.align(Alignment.BottomCenter).graphicsLayer {
                rotationX = 180f * (1f - p); transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f); cameraDistance = 12f * density
            })
        }
        // Split line with hinge tabs.
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(2.dp).background(Color.Black.copy(alpha = 0.45f)))
        Box(Modifier.align(Alignment.CenterStart).size(5.dp, 14.dp).background(Color(0xFF555555)))
        Box(Modifier.align(Alignment.CenterEnd).size(5.dp, 14.dp).background(Color(0xFF555555)))
        Text(value, color = Color.Transparent, fontSize = 1.sp, modifier = Modifier.testTag(tag + "_text"))
    }
}

/** This month as a grid, today circled. */
@Composable
private fun MonthCard(now: Long) {
    val ink = LocalInk.current
    val d = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val cells = Standby.monthGrid(d.year, d.monthValue)
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp).testTag("standby_month")) {
        val rows = (cells.size + 6) / 7
        val cellH = ((maxHeight.value - 44) / (rows + 1)).coerceIn(14f, 48f)
        val font = (cellH * 0.55f).coerceIn(10f, 24f).sp
        Column {
            Text(d.month.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()).uppercase(), color = calendarHighlight(ink), fontSize = (font.value + 4).sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("standby_month_name"))
            Row(Modifier.fillMaxWidth()) {
                java.time.DayOfWeek.entries.forEachIndexed { i, wd ->
                    Text(wd.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()), color = if (i >= 5) ink.soft else ink.main, fontSize = font, fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().height(cellH.dp), verticalAlignment = Alignment.CenterVertically) {
                    (0 until 7).forEach { i ->
                        val day = week.getOrNull(i)
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (day != null) {
                                val today = day == d.dayOfMonth
                                Box(
                                    Modifier.size((cellH * 0.92f).dp).clip(CircleShape).background(if (today) calendarHighlight(ink) else Color.Transparent)
                                        .then(if (today) Modifier.testTag("standby_today") else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) { Text("$day", color = if (today) Color.Black else ink.main, fontSize = font, fontWeight = FontWeight.SemiBold) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlarmCard(now: Long, is24: Boolean, alarm: Long?) {
    val ink = LocalInk.current
    Column(Modifier.fillMaxSize().padding(18.dp).testTag("standby_alarm_card"), verticalArrangement = Arrangement.Center) {
        Text("⏰ ALARM", color = ink.accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        val a = alarm?.takeIf { it > now }
        if (a == null) Text("No alarm set", color = ink.soft, fontSize = 20.sp)
        else {
            Text(SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(a)), color = ink.main, fontSize = 52.sp, fontWeight = FontWeight.Light, modifier = Modifier.testTag("standby_alarm"))
            val mins = (a - now) / 60_000
            Text("in ${mins / 60}h ${mins % 60}m · " + SimpleDateFormat("EEE", Locale.getDefault()).format(Date(a)), color = ink.soft, fontSize = 14.sp)
        }
    }
}

@Composable
private fun MusicCard(m: MediaInfo?, onMedia: (MediaCommand) -> Unit) {
    val ink = LocalInk.current
    Column(Modifier.fillMaxSize().padding(22.dp).testTag("standby_music"), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (m == null) { Text("Nothing playing", color = ink.soft, fontSize = 18.sp); return@Column }
        Text(m.title, color = ink.main, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(m.artist, color = ink.soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Controls(m, onMedia, 34.dp, "standby_media_")
    }
}

/** Rewind, play/pause and forward as clean white icons. */
@Composable
private fun Controls(m: MediaInfo, onMedia: (MediaCommand) -> Unit, size: Dp, tag: String) {
    val ink = LocalInk.current
    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(size * 1.1f), verticalAlignment = Alignment.CenterVertically) {
        listOf(
            androidx.compose.material.icons.Icons.Rounded.FastRewind to MediaCommand.PREVIOUS,
            (if (m.playing) androidx.compose.material.icons.Icons.Rounded.Pause else androidx.compose.material.icons.Icons.Rounded.PlayArrow) to MediaCommand.PLAY_PAUSE,
            androidx.compose.material.icons.Icons.Rounded.FastForward to MediaCommand.NEXT,
        ).forEach { (icon, c) ->
            androidx.compose.material3.Icon(
                icon, c.name, tint = ink.main,
                modifier = Modifier.size(if (c == MediaCommand.PLAY_PAUSE) size * 1.25f else size).clip(CircleShape).clickable { onMedia(c) }.testTag("$tag${c.name}"),
            )
        }
    }
}

// ---------- Clock styles ----------

@Composable
private fun ClocksView(now: Long, is24: Boolean, data: StandbyData, state: StandbyState, animate: Boolean, onPick: (StandbyClock) -> Unit) {
    val p = rememberChoice(StandbyClock.entries, state.clock, onPick)
    VerticalPager(p, Modifier.fillMaxSize().testTag("standby_clocks")) { i ->
        Box(Modifier.fillMaxSize().testTag("standby_clock_${StandbyClock.entries[i].name}"), contentAlignment = Alignment.Center) {
            when (StandbyClock.entries[i]) {
                StandbyClock.BOLD -> BoldClock(now, is24, animate)
                StandbyClock.PURPLE -> BoldClock(now, is24, animate, PURPLE)
                StandbyClock.OCEAN -> BoldClock(now, is24, animate, OCEAN)
                StandbyClock.ANALOG -> Dial(now, animate, Modifier.fillMaxHeight().padding(16.dp).aspectRatio(1f))
                StandbyClock.MAP -> MapClock(now, is24, data)
                StandbyClock.WORLD -> WorldClocks(now, is24, data.cities, animate)
            }
        }
    }
}

@Composable
private fun BoldClock(now: Long, is24: Boolean, animate: Boolean, fixed: List<Color>? = null) {
    val ink = LocalInk.current
    val palette = fixed ?: LocalPalette.current
    val on = rememberBlink(animate)
    val t = timeText(now, is24)
    val (hh, mm) = t.split(':')
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val size = minOf(maxHeight.value * 0.78f, maxWidth.value / (t.length * 0.6f)).coerceAtLeast(48f)
        val font = androidx.compose.ui.text.TextStyle(fontFamily = StandbyFont, fontSize = size.sp, fontWeight = FontWeight.Black, letterSpacing = (-size * 0.04f).sp, lineHeight = size.sp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("standby_bold_time")) {
            Text(hh, color = if (ink.night) ink.main else palette[0], style = font, modifier = Modifier.testTag("standby_bold_hours"))
            // Colon: two dots, the lower one see-through over the next digit.
            Column(Modifier.padding(horizontal = (size * 0.02f).dp), verticalArrangement = Arrangement.spacedBy((size * 0.12f).dp)) {
                val dim = if (on) 1f else 0.25f
                Box(Modifier.size((size * 0.17f).dp).clip(CircleShape).background(ink.main.copy(alpha = (if (ink.night) 0.8f else 0.55f) * dim)).testTag("standby_colon_dot"))
                Box(Modifier.size((size * 0.17f).dp).clip(CircleShape).background(ink.main.copy(alpha = (if (ink.night) 0.5f else 0.35f) * dim)))
            }
            Text(mm[0].toString(), color = if (ink.night) ink.main else palette[1], style = font)
            Text(mm[1].toString(), color = if (ink.night) ink.main else palette[2], style = font)
        }
        Text(t, color = Color.Transparent, fontSize = 1.sp, modifier = Modifier.testTag("standby_bold_text"))
    }
}

/** Analog dial with a smooth second hand (hidden at night). */
@Composable
private fun Dial(now: Long, animate: Boolean, modifier: Modifier, zone: TimeZone? = null, seconds: Boolean = true) {
    val ink = LocalInk.current
    var ms by remember { mutableLongStateOf(now) }
    if (seconds && animate && !ink.night) LaunchedEffect(Unit) { while (true) withFrameMillis { ms = System.currentTimeMillis() } } else ms = now
    val cal = (if (zone != null) Calendar.getInstance(zone) else Calendar.getInstance()).apply { timeInMillis = ms }
    val sec = cal.get(Calendar.SECOND) + cal.get(Calendar.MILLISECOND) / 1000f
    val min = cal.get(Calendar.MINUTE) + sec / 60f
    val hr = cal.get(Calendar.HOUR) + min / 60f
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val face = remember { runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, com.arc.launcher.R.font.inter_semibold) }.getOrNull() ?: android.graphics.Typeface.DEFAULT_BOLD }
    Canvas(modifier.testTag("standby_dial")) {
        val r = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        drawCircle(ink.card, r, c)
        for (i in 0 until 60) rotate(i * 6f, c) {
            val major = i % 5 == 0
            drawLine(if (major) ink.main else ink.soft.copy(alpha = 0.4f), Offset(c.x, c.y - r * 0.94f), Offset(c.x, c.y - r * (if (major) 0.82f else 0.88f)), if (major) 5f else 2f, StrokeCap.Round)
        }
        // Numbers 1–12.
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true; color = android.graphics.Color.argb((ink.main.alpha * 255).toInt(), (ink.main.red * 255).toInt(), (ink.main.green * 255).toInt(), (ink.main.blue * 255).toInt())
            textSize = r * 0.2f; textAlign = android.graphics.Paint.Align.CENTER; typeface = face
        }
        for (n in 1..12) {
            val a = Math.toRadians(n * 30.0 - 90)
            val x = c.x + r * 0.66f * kotlin.math.cos(a).toFloat()
            val y = c.y + r * 0.66f * kotlin.math.sin(a).toFloat() + paint.textSize * 0.36f
            drawContext.canvas.nativeCanvas.drawText("$n", x, y, paint)
        }
        rotate(hr * 30f, c) { drawLine(ink.main, c, Offset(c.x, c.y - r * 0.5f), 12f, StrokeCap.Round) }
        rotate(min * 6f, c) { drawLine(ink.main, c, Offset(c.x, c.y - r * 0.78f), 8f, StrokeCap.Round) }
        if (seconds && !ink.night) rotate(sec * 6f, c) { drawLine(Color(0xFFFF9F0A), Offset(c.x, c.y + r * 0.12f), Offset(c.x, c.y - r * 0.9f), 3f, StrokeCap.Round) }
        drawCircle(if (ink.night) ink.main else Color(0xFFFF9F0A), 9f, c)
        drawCircle(Color.Black, 3.5f, c)
    }
}

private fun hm(minute: Int, is24: Boolean): String {
    val h = minute / 60; val m = minute % 60
    return if (is24) "%02d:%02d".format(h, m) else "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
}

@Composable
private fun WorldClocks(now: Long, is24: Boolean, cities: List<WorldClock.City>, animate: Boolean = false) {
    val ink = LocalInk.current
    val list = cities.ifEmpty { WorldClock.CITIES.take(3) }.take(4)
    val today = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.DAY_OF_YEAR)
    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp).testTag("standby_world"), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        list.forEach { c ->
            val tz = TimeZone.getTimeZone(c.zone)
            val day = Calendar.getInstance(tz).apply { timeInMillis = now }.get(Calendar.DAY_OF_YEAR)
            val label = when { day == today -> "Today"; day > today || (today > 360 && day < 5) -> "Tomorrow"; else -> "Yesterday" }
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                    Dial(now, animate, Modifier.fillMaxSize(), tz, seconds = false)
                }
                Text(c.name, color = ink.main, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 6.dp).testTag("standby_world_city"))
                Text("$label · ${timeText(now, is24, tz)}", color = ink.soft, fontSize = 13.sp)
            }
        }
    }
}

// ---------- Photos ----------

@Composable
private fun PhotosView(now: Long, is24: Boolean, photos: List<com.arc.launcher.data.StandbyPhoto>) {
    val ink = LocalInk.current
    Box(Modifier.fillMaxSize().testTag("standby_photos")) {
        if (photos.isEmpty()) Text("No photos found in the chosen folder", color = ink.soft, fontSize = 16.sp, modifier = Modifier.align(Alignment.Center))
        val pick = photos.getOrNull(((now / 60_000) % photos.size.coerceAtLeast(1)).toInt())
        if (pick != null) {
            Image(
                pick.image, null, Modifier.fillMaxSize().graphicsLayer { alpha = if (ink.night) 0.35f else 1f },
                contentScale = ContentScale.Crop, colorFilter = if (ink.night) ColorFilter.tint(NightRed, BlendMode.Multiply) else null,
            )
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)))))
        }
        val white = Color.White.copy(alpha = if (ink.night) 0.5f else 0.95f)
        // Bottom right, like iPhone: place, then a big rounded time, then the date.
        val round = StandbyFont
        Column(Modifier.align(Alignment.BottomEnd).padding(horizontal = 28.dp, vertical = 22.dp), horizontalAlignment = Alignment.End) {
            pick?.place?.let { Text(it, color = white, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.testTag("standby_photo_place")) }
            Text(
                timeText(now, is24), color = white, fontSize = 76.sp, fontWeight = FontWeight.SemiBold, fontFamily = round,
                style = androidx.compose.ui.text.TextStyle(fontFamily = StandbyFont, shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 2f), 8f)),
                modifier = Modifier.testTag("standby_photo_time"),
            )
            pick?.date?.let {
                Text(
                    SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault()).format(Date(it)).uppercase(), color = white.copy(alpha = 0.85f),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = round, letterSpacing = 1.sp, modifier = Modifier.testTag("standby_photo_date"),
                )
            }
        }
    }
}

/** Dotted world map with the day/night line, the sun, cities and the local time. */
@Composable
private fun MapClock(now: Long, is24: Boolean, data: StandbyData) {
    val ink = LocalInk.current
    val orange = if (ink.night) ink.main else Color(0xFFFF9F0A)
    val (sunLat, sunLon) = com.arc.launcher.data.WorldMap.subsolar(now)
    Box(Modifier.fillMaxSize().testTag("standby_map")) {
        Canvas(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 16.dp)) {
            val W = com.arc.launcher.data.WorldMap.W; val H = com.arc.launcher.data.WorldMap.H
            val cw = size.width / W; val ch = size.height / H
            val dot = minOf(cw, ch) * 0.32f
            val latSpan = com.arc.launcher.data.WorldMap.LAT_TOP - com.arc.launcher.data.WorldMap.LAT_BOTTOM
            for (row in 0 until H) for (col in 0 until W) if (com.arc.launcher.data.WorldMap.isLand(col, row)) {
                val lat = com.arc.launcher.data.WorldMap.LAT_TOP - latSpan * (row + 0.5) / H
                val lon = -180 + 360.0 * (col + 0.5) / W
                val day = com.arc.launcher.data.WorldMap.isDay(lat, lon, sunLat, sunLon)
                drawCircle(if (day) ink.main.copy(alpha = 0.85f) else ink.main.copy(alpha = 0.3f), dot, Offset((col + 0.5f) * cw, (row + 0.5f) * ch))
            }
            // Day/night line.
            val path = androidx.compose.ui.graphics.Path()
            for (x in 0..W * 2) {
                val lon = -180 + 180.0 * x / W
                val lat = com.arc.launcher.data.WorldMap.terminatorLat(lon, sunLat, sunLon)
                val px = (x / 2f) * cw
                val py = ((com.arc.launcher.data.WorldMap.LAT_TOP - lat) / latSpan * size.height).toFloat()
                if (x == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, ink.main.copy(alpha = 0.7f), style = Stroke(2f))
            fun at(lat: Double, lon: Double) = com.arc.launcher.data.WorldMap.cell(lat, lon).let { (x, y) -> Offset(x * cw, y * ch) }
            val sunY = sunLat.coerceIn(com.arc.launcher.data.WorldMap.LAT_BOTTOM, com.arc.launcher.data.WorldMap.LAT_TOP)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF8E8E93)), at(sunY, sunLon), ch * 2.4f), ch * 2.2f, at(sunY, sunLon), alpha = if (ink.night) 0.4f else 0.9f)
            (data.cities.ifEmpty { WorldClock.CITIES.take(6) }).forEach { c ->
                if (c.lat != null && c.lon != null) drawCircle(orange, dot * 1.8f, at(c.lat, c.lon))
            }
            data.here?.let { (lat, lon) -> drawCircle(orange, dot * 2.6f, at(lat, lon), style = Stroke(3f)); drawCircle(orange, dot * 1.4f, at(lat, lon)) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 28.dp, bottom = 22.dp)) {
            Text("➤ " + (data.place ?: "Your time"), color = orange, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("standby_map_place"))
            Text(
                SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(now)),
                color = ink.main, fontSize = 48.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("standby_map_time"),
            )
        }
    }
}

/** Full-screen music while something plays: cover on the left; title, controls and progress on the right. */
@Composable
private fun NowPlaying(now: Long, m: MediaInfo, data: StandbyData, onHide: () -> Unit) {
    val ink = LocalInk.current
    var tick by remember { mutableLongStateOf(now) }
    LaunchedEffect(m) { while (true) { tick = System.currentTimeMillis(); kotlinx.coroutines.delay(1_000) } }
    // A soft, dark tint from the cover's own colours.
    val tint = remember(m.art) {
        m.art?.let { runCatching { android.graphics.Bitmap.createScaledBitmap(it, 1, 1, true).getPixel(0, 0) }.getOrNull() }
            ?.let { Color(it).copy(alpha = 1f) } ?: Color(0xFF3A2A30)
    }
    val bg = if (ink.night) Color.Black else androidx.compose.ui.graphics.lerp(tint, Color.Black, 0.25f)
    // Behind everything: the cover itself, heavily blurred (Android 12+), else its colour.
    if (!ink.night && m.art != null && android.os.Build.VERSION.SDK_INT >= 31) Image(
        m.art.asImageBitmap(), null, Modifier.fillMaxSize().blur(80.dp).testTag("standby_np_backdrop"), contentScale = ContentScale.Crop,
    )
    Row(
        Modifier.fillMaxSize().background(
            if (!ink.night && m.art != null && android.os.Build.VERSION.SDK_INT >= 31) Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.45f)))
            else Brush.horizontalGradient(listOf(bg, androidx.compose.ui.graphics.lerp(bg, Color.Black, 0.35f)))
        )
            .clickable(remember { MutableInteractionSource() }, null) {}.padding(horizontal = 36.dp, vertical = 28.dp).testTag("standby_now_playing"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(22.dp)).background(ink.card), contentAlignment = Alignment.Center) {
            val art = m.art
            if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = if (ink.night) ColorFilter.tint(NightRed, BlendMode.Multiply) else null)
            else androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.MusicNote, null, tint = ink.soft, modifier = Modifier.size(72.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.AutoMirrored.Rounded.VolumeUp, "Volume", tint = ink.soft,
                    modifier = Modifier.size(26.dp).clip(CircleShape).clickable { data.onVolume(1) }.testTag("standby_vol_up"),
                )
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.AutoMirrored.Rounded.VolumeDown, "Volume down", tint = ink.soft.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 10.dp).size(22.dp).clip(CircleShape).clickable { data.onVolume(-1) }.testTag("standby_vol_down"),
                )
                Spacer(Modifier.weight(1f))
                data.icon(m.packageName)?.let { Image(it, null, Modifier.size(24.dp).clip(CircleShape), colorFilter = if (ink.night) grey else null) }
                androidx.compose.material3.Icon(
                    androidx.compose.material.icons.Icons.Rounded.Close, "Hide", tint = ink.soft.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 12.dp).size(22.dp).clip(CircleShape).clickable(onClick = onHide).testTag("standby_np_close"),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(m.title, color = ink.main, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("standby_np_title"))
            Text(m.artist, color = ink.soft, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Controls(m, data.onMedia, 44.dp, "standby_np_")
            Spacer(Modifier.weight(1f))
            if (m.duration > 0) {
                val pos = m.positionNow(tick)
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(ink.main.copy(alpha = 0.22f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(pos.toFloat() / m.duration).background(ink.main.copy(alpha = 0.85f)).testTag("standby_np_progress"))
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(mmss(pos), color = ink.soft, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text("-" + mmss(m.duration - pos), color = ink.soft, fontSize = 12.sp, modifier = Modifier.testTag("standby_np_left"))
                }
            }
        }
    }
}

/** Like Android Auto: the next turn on the left; music (or the clock) on the right. */
@Composable
private fun NavStep(nav: com.arc.launcher.data.NavInfo, big: Boolean) {
    val ink = LocalInk.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        val arrow = nav.arrow
        if (arrow != null) Image(arrow.asImageBitmap(), null, Modifier.size(if (big) 72.dp else 52.dp), colorFilter = ColorFilter.tint(ink.main))
        else Text("➤", color = ink.main, fontSize = if (big) 56.sp else 40.sp)
        Text(nav.distance, color = ink.main, fontSize = if (big) 40.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.padding(start = 14.dp).testTag("standby_nav_distance"))
    }
    Text(nav.instruction, color = ink.main, fontSize = if (big) 24.sp else 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp).testTag("standby_nav_step"))
    if (nav.eta.isNotBlank()) Text(nav.eta, color = ink.main.copy(alpha = 0.75f), fontSize = if (big) 16.sp else 14.sp, modifier = Modifier.padding(top = 8.dp).testTag("standby_nav_eta"))
}

/** StandBy's half of Android split screen, next to Google Maps: the next turn, then music, with the time slid down. */
@Composable
private fun SplitStandby(now: Long, is24: Boolean, data: StandbyData) {
    val ink = LocalInk.current
    val nav = data.nav
    val m = data.media
    Column(
        Modifier.fillMaxSize().background(Color.Black).padding(14.dp).testTag("standby_split"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (nav != null) Column(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp))
                .background(if (ink.night) ink.card else Color(0xFF0B6E4F)).clickable(onClick = data.onOpenNav).padding(18.dp).testTag("standby_split_nav"),
            verticalArrangement = Arrangement.Center,
        ) { NavStep(nav, big = false) }
        if (m != null) Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp)).background(ink.card).testTag("standby_split_music")) {
            MusicCard(m, data.onMedia)
        }
        Column(
            Modifier.fillMaxWidth().then(if (nav == null && m == null) Modifier.weight(1f) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom,
        ) {
            Text(timeText(now, is24), color = ink.main, fontSize = if (nav == null && m == null) 96.sp else 44.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.testTag("standby_split_time"))
            Text(java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()).format(java.util.Date(now)), color = ink.soft, fontSize = 15.sp)
        }
    }
}

@Composable
private fun NavSplit(now: Long, is24: Boolean, nav: com.arc.launcher.data.NavInfo, m: MediaInfo?, data: StandbyData) {
    val ink = LocalInk.current
    Row(
        Modifier.fillMaxSize().background(Color.Black).clickable(remember { MutableInteractionSource() }, null) {}
            .padding(16.dp).testTag("standby_nav_split"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier.weight(1.1f).fillMaxHeight().clip(RoundedCornerShape(28.dp))
                .background(if (ink.night) ink.card else Color(0xFF0B6E4F)).clickable(onClick = data.onOpenNav).padding(24.dp).testTag("standby_nav"),
            verticalArrangement = Arrangement.Center,
        ) {
            NavStep(nav, big = true)
            Text(
                "⧉  Split with Google Maps", color = ink.main, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 18.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.16f))
                    .clickable(onClick = data.onSplitMaps).padding(horizontal = 16.dp, vertical = 9.dp).testTag("standby_split_maps"),
            )
        }
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).background(ink.card)) {
            if (m != null) MusicCard(m, data.onMedia)
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(timeText(now, is24), color = ink.main, fontSize = 72.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("standby_nav_time"))
                    Text(java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.getDefault()).format(java.util.Date(now)), color = ink.soft, fontSize = 18.sp)
                }
            }
        }
    }
}

private fun mmss(ms: Long): String { val s = ms / 1000; return "%d:%02d".format(s / 60, s % 60) }

/** One font for every StandBy view (Inter Display, close to iPhone's look); only the weight changes. */
internal val StandbyFont = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.arc.launcher.R.font.inter_light, FontWeight.Light),
    androidx.compose.ui.text.font.Font(com.arc.launcher.R.font.inter_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.arc.launcher.R.font.inter_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(com.arc.launcher.R.font.inter_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(com.arc.launcher.R.font.inter_bold, FontWeight.Bold),
    androidx.compose.ui.text.font.Font(com.arc.launcher.R.font.inter_black, FontWeight.Black),
)

/** Calendar highlights are iPhone orange (dim at night). */
private val CalendarOrange = Color(0xFFFF9F0A)
private fun calendarHighlight(ink: Ink) = if (ink.night) ink.accent else CalendarOrange

/** StandBy's notification cards: swipe one sideways to clear it, tap to open its app. */
@Composable
private fun NoticeCards(now: Long, data: StandbyData) {
    val ink = LocalInk.current
    val list = data.notices
    if (list.isEmpty()) {
        Box(Modifier.fillMaxSize().testTag("standby_notices_empty"), contentAlignment = Alignment.Center) {
            Text("No notifications", color = ink.soft, fontSize = 18.sp)
        }
        return
    }
    androidx.compose.foundation.lazy.LazyColumn(
        Modifier.fillMaxSize().padding(10.dp).testTag("standby_notices"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(list.size, key = { list[it].key }) { i ->
            val c = list[i]
            val (title, text) = com.arc.launcher.data.Notices.shown(c, data.locked, data.noticeText)
            var dx by remember { mutableFloatStateOf(0f) }
            Row(
                Modifier.fillMaxWidth().graphicsLayer { translationX = dx; alpha = 1f - (kotlin.math.abs(dx) / 600f).coerceIn(0f, 0.8f) }
                    .clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = if (ink.night) 0.06f else 0.1f))
                    .pointerInput(c.key) {
                        detectHorizontalDragGestures(
                            onDragEnd = { if (kotlin.math.abs(dx) > size.width * 0.35f) data.onDismissNotice(c.key) else dx = 0f },
                            onDragCancel = { dx = 0f },
                        ) { ch, d -> ch.consume(); dx += d }
                    }
                    .clickable { data.onNotice(c.key) }.padding(12.dp).testTag("standby_notice_$i"),
                verticalAlignment = Alignment.Top,
            ) {
                val icon = data.icon(c.pkg)
                if (icon != null) Image(icon, null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                else Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(ink.card))
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, color = ink.main, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("standby_notice_title_$i"))
                        Text(ago(now, c.time), color = ink.soft, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
                    }
                    if (text.isNotBlank()) Text(text, color = ink.main.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("standby_notice_text_$i"))
                    if (title != c.app) Text(c.app, color = ink.soft, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

private fun ago(now: Long, t: Long): String {
    val m = ((now - t) / 60_000).coerceAtLeast(0)
    return when { m < 1 -> "now"; m < 60 -> "${m}m"; m < 24 * 60 -> "${m / 60}h"; else -> "${m / 1440}d" }
}
