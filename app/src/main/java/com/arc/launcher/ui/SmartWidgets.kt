package com.arc.launcher.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.data.ClipBus
import com.arc.launcher.data.ClipHistory
import com.arc.launcher.data.Parcel
import com.arc.launcher.data.ParcelParser
import com.arc.launcher.data.ParcelStatus
import com.arc.launcher.data.SmartCardsBus
import com.arc.launcher.system.ClipCapture
import kotlinx.coroutines.delay

private val Green = Color(0xFF4ADE80)

@Composable
private fun Header(title: String, action: String?, tag: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (action != null) Text(
            action, color = Soft, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(horizontal = 6.dp, vertical = 2.dp).testTag(tag),
        )
    }
}

/** Brief "Copied" note that clears itself. */
@Composable
private fun rememberCopiedNote(): Pair<String?, (String) -> Unit> {
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(note) { if (note != null) { delay(1_500); note = null } }
    return note to { s: String -> note = s }
}

/** Last copied texts: tap to copy again, long-press to pin. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ClipboardWidget(now: Long, modifier: Modifier) {
    val ctx = LocalContext.current
    val items by ClipBus.items.collectAsState()
    val (note, setNote) = rememberCopiedNote()
    WidgetCard(modifier, onClick = null) {
        Column(Modifier.fillMaxSize()) {
            Header(note ?: "Clipboard", if (items.any { !it.pinned }) "Clear" else null, "clip_clear") { ClipBus.update(ClipHistory::clear) }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Copy something, then come back Home", color = Soft, fontSize = 12.sp, modifier = Modifier.testTag("clip_empty"))
                }
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize().keepsOwnScroll().testTag("clip_list")) {
                itemsIndexed(items, key = { _, c -> c.text }) { i, c ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                onClick = { ClipCapture.copy(ctx, c.text); setNote("Copied") },
                                onLongClick = { ClipBus.update { ClipHistory.togglePin(it, c.text) }; setNote(if (c.pinned) "Unpinned" else "Pinned") },
                            )
                            .padding(vertical = 5.dp, horizontal = 2.dp).testTag("clip_item_$i"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (c.pinned) Icon(Icons.Filled.PushPin, "Pinned", tint = Soft, modifier = Modifier.size(12.dp).testTag("clip_pin_$i"))
                        Text(c.text.replace('\n', ' '), color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        Text(ClipHistory.age(c.at, now), color = Soft, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

/** The latest one-time code (hidden until tapped) and deliveries in progress. */
@Composable
internal fun CodesWidget(onEvent: (LauncherEvent) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val otp by SmartCardsBus.otp.collectAsState()
    val parcels by SmartCardsBus.parcels.collectAsState()
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(15_000) } }
    var shown by remember(otp) { mutableStateOf(false) }
    val (note, setNote) = rememberCopiedNote()
    val code = otp?.takeUnless { it.expired(now) }
    WidgetCard(modifier, onClick = null) {
        Column(Modifier.fillMaxSize()) {
            Header(note ?: "Codes & deliveries", null, "codes_none") {}
            if (code == null && parcels.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("OTPs and delivery updates from notifications show here", color = Soft, fontSize = 12.sp, modifier = Modifier.testTag("codes_empty"))
                }
                return@Column
            }
            if (code != null) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🔑", fontSize = 16.sp)
                Column(Modifier.weight(1f).padding(start = 6.dp).clickable { shown = !shown }) {
                    Text(
                        if (shown) code.code else "•".repeat(code.code.length), color = Color.White, fontSize = 20.sp,
                        fontFamily = FontFamily.Monospace, letterSpacing = 2.sp, modifier = Modifier.testTag("otp_code"),
                    )
                    val mins = ((com.arc.launcher.data.OtpParser.LIFETIME - (now - code.at)) / 60_000 + 1).coerceAtLeast(1)
                    Text("${code.from} · ${if (shown) "" else "tap to show · "}gone in ${mins}m", color = Soft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("otp_from"))
                }
                Text(
                    "Copy", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Green).clickable { ClipCapture.copy(ctx, code.code, sensitive = true); setNote("Code copied") }
                        .padding(horizontal = 12.dp, vertical = 6.dp).testTag("otp_copy"),
                )
            }
            if (parcels.isNotEmpty()) LazyColumn(Modifier.fillMaxSize().keepsOwnScroll().testTag("parcel_list")) {
                itemsIndexed(parcels, key = { _, p -> p.key }) { i, p -> ParcelRow(i, p, onEvent) }
            }
        }
    }
}

@Composable
private fun ParcelRow(i: Int, p: Parcel, onEvent: (LauncherEvent) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onEvent(LauncherEvent.OpenPackage(p.pkg)) }
            .padding(vertical = 4.dp).testTag("parcel_$i"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (p.status == ParcelStatus.DELIVERED) "✅" else "📦", fontSize = 15.sp)
        Column(Modifier.weight(1f).padding(start = 6.dp)) {
            Text(p.item, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("parcel_item_$i"))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.status.title, color = if (p.status == ParcelStatus.DELIVERED) Green else Soft, fontSize = 11.sp, modifier = Modifier.testTag("parcel_status_$i"))
                ParcelParser.SHOPS[p.pkg]?.let { Text(" · $it", color = Soft, fontSize = 11.sp) }
                Spacer(Modifier.width(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    (0..3).forEach { s -> Box(Modifier.size(5.dp).clip(CircleShape).background(if (s <= p.status.step) Green else Color.White.copy(alpha = 0.25f))) }
                }
            }
        }
        Icon(
            Icons.Filled.Close, "Remove", tint = Soft,
            modifier = Modifier.size(28.dp).clip(CircleShape).clickable { SmartCardsBus.dismissParcel(p.key) }.padding(6.dp).testTag("parcel_dismiss_$i"),
        )
    }
}
