package com.arc.launcher.cover

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.data.ClockFace
import com.arc.launcher.ui.ClockFaceView
import com.arc.launcher.ui.LocalWidgetClock

/**
 * The cover shown above the lock screen (and, with [screensaver], while charging).
 * Swiping up calls [onUnlock]; the system then asks for the PIN or fingerprint.
 */
@Composable
fun CoverScreen(face: ClockFace, onUnlock: () -> Unit, screensaver: Boolean = false) {
    val minDrag = with(LocalDensity.current) { 120.dp.toPx() }
    // Screensaver: drift a few dp every minute so nothing burns into the screen.
    val minute by LocalWidgetClock.current.collectAsState(remember { System.currentTimeMillis() })
    val drift = if (screensaver) ((minute / 60_000) % 5).toInt() * 3 else 0
    Box(
        Modifier.fillMaxSize()
            .background(if (face == ClockFace.DIAL || screensaver) Color.Black else Color.Black.copy(alpha = 0.25f))
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total < -minDrag) onUnlock() },
                ) { _, dy -> total += dy }
            }
            .testTag("cover"),
    ) {
        ClockFaceView(
            face, Modifier.fillMaxSize().systemBarsPadding().offset(x = drift.dp, y = drift.dp),
            seconds = true, showBattery = face == ClockFace.DIAL,
        )
        if (!screensaver) {
            Text(
                "Swipe up to unlock", color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp).testTag("cover_hint"),
            )
        }
    }
}
