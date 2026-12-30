package com.arc.launcher.ui

import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arc.launcher.data.Imd
import com.arc.launcher.data.ImdPrefs
import com.arc.launcher.data.ImdSat
import com.arc.launcher.data.ImdView
import com.arc.launcher.system.ImdImage
import com.arc.launcher.system.ImdRepository
import com.arc.launcher.system.WeatherRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodes a saved picture; GIF radar loops are animated on Android 9+. */
private fun decode(img: ImdImage): Drawable? = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(img.file))
    else android.graphics.drawable.BitmapDrawable(null, android.graphics.BitmapFactory.decodeFile(img.file.path))
}.getOrNull()

@Composable
private fun ImdPicture(img: ImdImage?, modifier: Modifier) {
    val drawable = remember(img?.file?.path, img?.fetchedAt) { img?.let { decode(it) } }
    if (drawable == null) return
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER; adjustViewBounds = false } },
        update = { v -> v.setImageDrawable(drawable); (drawable as? Animatable)?.start() },
        modifier = modifier,
    )
}

private fun ago(t: Long): String {
    val m = ((System.currentTimeMillis() - t) / 60_000).coerceAtLeast(0)
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; else -> "${m / 60} h ago" }
}

/** Widget with IMD's latest satellite or radar picture. */
@Composable
internal fun ImdWidget(raw: String?, modifier: Modifier, onSave: (String) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember(raw) { ImdPrefs.decode(raw) }
    val here = remember { runCatching { WeatherRepository.lastPlace(ctx) }.getOrNull() }
    val station = remember(prefs, here) { Imd.station(prefs, here) }
    var img by remember(prefs, station) { mutableStateOf(ImdRepository.cached(ctx, prefs, station.id)) }
    var error by remember(prefs, station) { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var force by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var pickStation by remember { mutableStateOf(false) }
    // Loads now, on retry, and each time Home comes back (the repository skips pictures newer than 30 minutes).
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    LaunchedEffect(prefs, station, tick) {
        ImdRepository.load(ctx, prefs, station.id, force).onSuccess { img = it; error = null }
            .onFailure { error = "Couldn't reach IMD. Tap to retry." }
        force = false
    }
    fun save(p: ImdPrefs) = onSave(p.encode())
    WidgetCard(modifier.testTag("imd_widget"), onClick = null) {
        Column(Modifier.fillMaxSize().padding(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ImdView.entries.forEach { v ->
                    Chip(v.title, prefs.view == v, "imd_view_${v.name}") { save(prefs.copy(view = v)) }
                }
                if (prefs.view == ImdView.SATELLITE) Chip(prefs.sat.title, false, "imd_sat") {
                    save(prefs.copy(sat = ImdSat.entries[(prefs.sat.ordinal + 1) % ImdSat.entries.size]))
                } else Box {
                    Chip("📍 ${station.id}", false, "imd_station") { pickStation = true }
                    DropdownMenu(pickStation, { pickStation = false }) {
                        Imd.STATIONS.sortedBy { it.id }.forEach { s ->
                            DropdownMenuItem(text = { Text(s.id) }, onClick = { pickStation = false; save(prefs.copy(station = s.id)) })
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.3f))
                .clickable { if (img != null) full = true else { force = true; tick++ } }, contentAlignment = Alignment.Center) {
                if (img != null) ImdPicture(img, Modifier.fillMaxSize())
                else Text(error ?: "Loading from IMD…", color = Soft, fontSize = 13.sp, modifier = Modifier.testTag("imd_status"))
            }
            Text(
                img?.let { "${Imd.CREDIT} · ${it.label} · ${ago(it.fetchedAt)}" + (if (error != null) " · offline" else "") } ?: Imd.CREDIT_FULL,
                color = Soft, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp).testTag("imd_caption"),
            )
        }
    }
    if (full && img != null) Dialog({ full = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        val t = rememberTransformableState { z, p, _ -> scale = (scale * z).coerceIn(1f, 6f); pan = if (scale == 1f) Offset.Zero else pan + p }
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { full = false }) {
            ImdPicture(img, Modifier.fillMaxSize().transformable(t).graphicsLayer { scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y })
            Text(img!!.label + " · " + ago(img!!.fetchedAt) + "\n" + Imd.CREDIT_FULL, color = Color.White, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).testTag("imd_full_credit"))
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, tag: String, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.White.copy(alpha = 0.15f))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp).testTag(tag),
    )
}
