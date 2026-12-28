package com.arc.launcher.ui

import com.arc.launcher.data.NotchPosition
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.data.AlertItem
import com.arc.launcher.data.CallItem
import com.arc.launcher.data.ChargingItem
import com.arc.launcher.data.SpeedItem
import com.arc.launcher.data.NetSpeed
import androidx.compose.material.icons.filled.Speed
import com.arc.launcher.data.MusicItem
import com.arc.launcher.data.NotchItem
import com.arc.launcher.data.NotchPick
import com.arc.launcher.data.TimerItem
import kotlinx.coroutines.delay

private val Green = Color(0xFF34C759)
private val Red = Color(0xFFFF3B30)
private val Orange = Color(0xFFFF9F0A)
private val Grey = Color(0xFF3A3A3C)
private val Dim = Color(0xFF9E9EA3)

/**
 * The dynamic notch. [height] is the closed pill's height (about the camera's). It grows to show [item];
 * null shows the empty pill when [idle] is on, else nothing. Tapping a call or song opens it up; it closes
 * again by itself after a few seconds.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DynamicNotch(
    item: NotchItem?,
    idle: Boolean,
    height: Dp = 34.dp,
    now: () -> Long = System::currentTimeMillis,
    position: NotchPosition = NotchPosition.TOP,
    onOpen: (Boolean) -> Unit = {},
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Full-screen video and games run in landscape: only a ringing phone shows then.
    val show = item.takeUnless { landscape && !(it is CallItem && it.incoming) }
    if (show == null && (!idle || landscape)) return

    var expanded by remember(show?.key) { mutableStateOf(false) }
    val open = expanded || (show is CallItem && show.incoming)
    LaunchedEffect(show?.key, expanded) { if (expanded) { delay(5_000); expanded = false } }
    val wantsRoom = show != null && open
    LaunchedEffect(wantsRoom) { onOpen(wantsRoom) }

    val corner = if (open) 30.dp else height / 2
    Box(
        Modifier
            .animateContentSize(spring(dampingRatio = 0.78f, stiffness = 420f))
            .clip(RoundedCornerShape(corner))
            .background(Color.Black)
            .combinedClickable(
                enabled = show != null,
                // Long-press on music: next equaliser preset.
                onLongClick = if (show is MusicItem) ({
                    com.arc.launcher.data.EqBus.update { it.copy(on = true).cycle(com.arc.launcher.data.EqBus.output.value) }
                    val name = com.arc.launcher.data.EqBus.settings.value.profileFor(com.arc.launcher.data.EqBus.output.value).name
                    com.arc.launcher.data.NotchBus.flash(AlertItem("eq", "android", "Sound: $name"), 2_000)
                }) else null,
            ) {
                when (show) {
                    is CallItem, is MusicItem -> expanded = !expanded
                    is TimerItem -> show.open?.invoke()
                    is AlertItem -> show.open?.invoke()
                    else -> Unit
                }
            }
            .testTag("notch_pill"),
    ) {
        CompositionLocalProvider(LocalNotchSide provides position.side) { AnimatedContent(
            targetState = show to open,
            transitionSpec = { fadeIn(tween(180, 90)) togetherWith fadeOut(tween(90)) },
            contentKey = { (i, o) -> (i?.let { it::class.simpleName } ?: "idle") + o },
            label = "notch",
        ) { (i, o) ->
            when {
                i == null -> Box((if (position.side) Modifier.size(height, height * 3.2f) else Modifier.size(height * 3.2f, height)).testTag("notch_idle"))
                i is CallItem && o && position.side -> CallTall(i, now)
                i is CallItem && o -> CallOpen(i, now)
                i is CallItem -> Compact(height, "notch_call_compact", { Icon(Icons.Filled.Call, null, tint = Green, modifier = Modifier.size(height * 0.5f)) }) {
                    Ticking(now) { t -> Text(NotchPick.clock(if (i.startedAt > 0) t - i.startedAt else 0), color = Green, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("notch_call_time")) }
                    Spacer(Modifier.weight(1f))
                    Wave(height * 0.45f)
                }
                i is MusicItem && o && position.side -> MusicTall(i)
                i is MusicItem && o -> MusicOpen(i)
                i is MusicItem -> Compact(height, "notch_music_compact", { Art(i.art, height * 0.62f, 6.dp) }) {
                    Spacer(Modifier.weight(1f))
                    Wave(height * 0.45f)
                }
                i is TimerItem -> Compact(height, "notch_timer", { Icon(Icons.Filled.Timer, null, tint = Orange, modifier = Modifier.size(height * 0.5f)) }) {
                    Spacer(Modifier.weight(1f))
                    Ticking(now) { t -> Text(NotchPick.timerText(i, t), color = Orange, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("notch_timer_text")) }
                }
                i is ChargingItem -> Compact(height, "notch_charging", { Icon(Icons.Filled.Bolt, null, tint = Green, modifier = Modifier.size(height * 0.55f)) }) {
                    Text("Charging", color = Color.White, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${i.level}%", color = Green, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("notch_charging_level"))
                }
                i is SpeedItem -> Compact(height, "notch_speed", { Icon(Icons.Filled.Speed, null, tint = SpeedBlue, modifier = Modifier.size(height * 0.5f)) }) {
                    Spacer(Modifier.weight(1f))
                    Text("↓" + NetSpeed.short(i.down), color = SpeedBlue, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.testTag("notch_speed_down"))
                    Text("↑" + NetSpeed.short(i.up), color = Green, fontSize = 12.sp, maxLines = 1, modifier = Modifier.testTag("notch_speed_up"))
                }
                i is AlertItem -> Compact(height, "notch_alert", { Art(i.icon, height * 0.62f, height, fallback = Icons.Filled.Notifications) }, wide = true) {
                    Text(i.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("notch_alert_title"))
                }
                else -> Box(Modifier.size(height * 3.2f, height))
            }
        } }
    }
}

private val SpeedBlue = Color(0xFF8AB4F8)

/** True when the notch sits on a side edge, so compact states stand upright. */
private val LocalNotchSide = staticCompositionLocalOf { false }

/** Where the pill sits inside its window or preview box. */
fun notchAlignment(p: NotchPosition) = when (p) {
    NotchPosition.TOP -> Alignment.TopCenter
    NotchPosition.BOTTOM -> Alignment.BottomCenter
    NotchPosition.LEFT -> Alignment.CenterStart
    NotchPosition.RIGHT -> Alignment.CenterEnd
}

/** The pill grown sideways: [lead] on the left, [content] to the right of it, the camera gap between. */
@Composable
private fun Compact(height: Dp, tag: String, lead: @Composable () -> Unit, wide: Boolean = false, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    if (LocalNotchSide.current) {
        // Upright capsule on a side edge: the icon, then a little live mark.
        Column(
            Modifier.width(height).height(height * 3.4f).padding(vertical = height * 0.3f).testTag(tag),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
        ) {
            lead()
            Wave(height * 0.4f)
        }
        return
    }
    Row(
        Modifier.height(height).width(if (wide) height * 8f else height * 6.2f).padding(horizontal = height * 0.28f).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lead()
        content()
    }
}

@Composable
private fun CallOpen(c: CallItem, now: () -> Long) {
    Row(
        Modifier.widthIn(min = 300.dp, max = 360.dp).padding(horizontal = 12.dp, vertical = 12.dp).testTag(if (c.incoming) "notch_call_incoming" else "notch_call_open"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Grey), contentAlignment = Alignment.Center) {
            if (c.photo != null) Image(c.photo.asImageBitmap(), null, Modifier.size(46.dp), contentScale = ContentScale.Crop)
            else Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (c.incoming) Text("Incoming call", color = Dim, fontSize = 12.sp)
            else Ticking(now) { t -> Text(NotchPick.clock(if (c.startedAt > 0) t - c.startedAt else 0), color = Green, fontSize = 12.sp) }
            Text(c.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("notch_call_name"))
        }
        if (c.incoming) {
            RoundButton(Icons.Filled.CallEnd, Red, "notch_decline", c.decline)
            Spacer(Modifier.width(10.dp))
            RoundButton(Icons.Filled.Call, Green, "notch_answer", c.answer)
        } else {
            if (c.speaker != null) { RoundButton(Icons.Filled.VolumeUp, Grey, "notch_speaker", c.speaker); Spacer(Modifier.width(10.dp)) }
            RoundButton(Icons.Filled.CallEnd, Red, "notch_hangup", c.hangUp)
        }
    }
}

@Composable
private fun MusicOpen(m: MusicItem) {
    Column(Modifier.widthIn(min = 300.dp, max = 360.dp).padding(14.dp).testTag("notch_music_open")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Art(m.art, 52.dp, 10.dp, clickable = m.open)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(m.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("notch_music_title"))
                if (m.artist.isNotBlank()) Text(m.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Wave(22.dp)
        }
        Row(Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTap(Icons.Filled.SkipPrevious, "notch_prev", 30.dp, m.previous)
            IconTap(if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "notch_play", 40.dp, m.playPause)
            IconTap(Icons.Filled.SkipNext, "notch_next", 30.dp, m.next)
        }
    }
}

/** The open call on a side edge: the capsule grows taller, everything stacked top to bottom. */
@Composable
private fun CallTall(c: CallItem, now: () -> Long) {
    Column(
        Modifier.width(92.dp).padding(vertical = 14.dp, horizontal = 6.dp).testTag(if (c.incoming) "notch_call_incoming" else "notch_call_open"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Grey), contentAlignment = Alignment.Center) {
            if (c.photo != null) Image(c.photo.asImageBitmap(), null, Modifier.size(46.dp), contentScale = ContentScale.Crop)
            else Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Text(c.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.testTag("notch_call_name"))
        if (c.incoming) Text("Calling", color = Dim, fontSize = 11.sp)
        else Ticking(now) { t -> Text(NotchPick.clock(if (c.startedAt > 0) t - c.startedAt else 0), color = Green, fontSize = 12.sp) }
        if (c.incoming) {
            RoundButton(Icons.Filled.Call, Green, "notch_answer", c.answer)
            RoundButton(Icons.Filled.CallEnd, Red, "notch_decline", c.decline)
        } else {
            if (c.speaker != null) RoundButton(Icons.Filled.VolumeUp, Grey, "notch_speaker", c.speaker)
            RoundButton(Icons.Filled.CallEnd, Red, "notch_hangup", c.hangUp)
        }
    }
}

/** Music on a side edge: art, then the controls in a column. */
@Composable
private fun MusicTall(m: MusicItem) {
    Column(
        Modifier.width(92.dp).padding(vertical = 14.dp, horizontal = 6.dp).testTag("notch_music_open"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Art(m.art, 56.dp, 12.dp, clickable = m.open)
        Text(m.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.testTag("notch_music_title"))
        IconTap(Icons.Filled.SkipPrevious, "notch_prev", 30.dp, m.previous)
        IconTap(if (m.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "notch_play", 40.dp, m.playPause)
        IconTap(Icons.Filled.SkipNext, "notch_next", 30.dp, m.next)
    }
}

@Composable
private fun RoundButton(icon: ImageVector, color: Color, tag: String, onClick: (() -> Unit)?) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).background(color).clickable(enabled = onClick != null) { onClick?.invoke() }.testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun IconTap(icon: ImageVector, tag: String, size: Dp, onClick: (() -> Unit)?) {
    Icon(icon, null, tint = Color.White, modifier = Modifier.size(size).clip(CircleShape).clickable(enabled = onClick != null) { onClick?.invoke() }.testTag(tag))
}

@Composable
private fun Art(bmp: android.graphics.Bitmap?, size: Dp, corner: Dp, clickable: (() -> Unit)? = null, fallback: ImageVector = Icons.Filled.MusicNote) {
    val m = Modifier.size(size).clip(RoundedCornerShape(corner)).background(Grey).let { if (clickable != null) it.clickable { clickable() } else it }
    Box(m, contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(size), contentScale = ContentScale.Crop)
        else Icon(fallback, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
    }
}

/** Recomposes [content] with the time, once a second. */
@Composable
private fun Ticking(now: () -> Long, content: @Composable (Long) -> Unit) {
    var t by remember { mutableLongStateOf(now()) }
    LaunchedEffect(Unit) { while (true) { delay(1_000 - (now() % 1_000)); t = now() } }
    content(t)
}

/** Bouncing bars, green to orange, like a voice or music level. */
@Composable
private fun Wave(height: Dp) {
    val tr = rememberInfiniteTransition(label = "wave")
    val phase by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val bars = 7
    Row(Modifier.height(height).testTag("notch_wave"), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        for (k in 0 until bars) {
            val h = 0.3f + 0.7f * (0.5f + 0.5f * kotlin.math.sin((phase * 2f + k * 0.37f) * 2f * Math.PI.toFloat())).let { it * it }
            Box(
                Modifier.width(2.5.dp).height(height * h).clip(RoundedCornerShape(2.dp))
                    .background(Brush.verticalGradient(listOf(Green, Orange))),
            )
        }
    }
}
