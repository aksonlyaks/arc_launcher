package com.arc.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import com.arc.launcher.data.Gesture
import kotlin.math.abs

/** Pure classification of a finished one-finger drag. Returns null when it isn't a vertical swipe. */
fun classifySwipe(dx: Float, dy: Float, minDistancePx: Float): Gesture? = when {
    abs(dy) < minDistancePx -> null
    abs(dy) <= abs(dx) -> null // more sideways than vertical: that's for pages
    dy < 0 -> Gesture.SWIPE_UP
    else -> Gesture.SWIPE_DOWN
}

const val SWIPE_MIN_DP = 48
const val FLING_DP_PER_S = 700

/**
 * Pure: a finished vertical drag counts as a swipe when it went far enough, or was a quick flick
 * (moved past twice the touch slop at fling speed) in the direction it moved.
 */
fun swipeOf(dx: Float, dy: Float, vy: Float, minDistancePx: Float, flingPx: Float, slop: Float): Gesture? {
    classifySwipe(dx, dy, minDistancePx)?.let { return it }
    if (abs(dy) <= abs(dx) || abs(dy) < 2 * slop || abs(vy) < flingPx || (vy < 0) != (dy < 0)) return null
    return if (dy < 0) Gesture.SWIPE_UP else Gesture.SWIPE_DOWN
}

/** Pure classification of a two-finger gesture by how much the finger spread changed. */
fun classifyPinch(startSpan: Float, endSpan: Float): Gesture? =
    if (startSpan > 0f && endSpan < startSpan * 0.7f) Gesture.PINCH_IN else null

/**
 * Detects home-screen gestures on empty space: vertical swipes, double tap, pinch-in and long press.
 * Icons consume their own touches, so taps and holds on icons never count here.
 */
/**
 * Areas (in window coordinates) where a widget scrolls its own content, so home swipes there are left alone and a
 * scroll at the end of a list doesn't open the drawer or the notification shade.
 */
class SwipeGuard {
    private val zones = java.util.concurrent.ConcurrentHashMap<Any, androidx.compose.ui.geometry.Rect>()
    fun set(key: Any, r: androidx.compose.ui.geometry.Rect) { zones[key] = r }
    fun remove(key: Any) { zones.remove(key) }
    fun blocks(p: Offset) = zones.values.any { it.contains(p) }
}

val LocalSwipeGuard = androidx.compose.runtime.staticCompositionLocalOf { SwipeGuard() }

/** Marks this scrolling area so home swipes starting on it are ignored. */
@androidx.compose.runtime.Composable
fun Modifier.keepsOwnScroll(): Modifier {
    val guard = LocalSwipeGuard.current
    val key = androidx.compose.runtime.remember { Any() }
    androidx.compose.runtime.DisposableEffect(guard) { onDispose { guard.remove(key) } }
    return this.onGloballyPositioned { guard.set(key, it.boundsInWindow()) }
}

fun Modifier.homeGestures(
    guard: SwipeGuard? = null,
    onLongPress: (Offset) -> Unit = {},
    /** True once a touch is clearly a vertical swipe (so the page swiper stays out of it), false when it ends. */
    onVertical: (Boolean) -> Unit = {},
    onGesture: (Gesture) -> Unit,
): Modifier {
    var origin = Offset.Zero
    return this
    .onGloballyPositioned { origin = it.positionInWindow() }
    .pointerInput(Unit) {
        // Swipes up and down are read here, before any child sees the touch, and never consumed. So they work
        // over widgets (a hosted Android widget takes every touch it gets), icons and the dock alike.
        val minSwipe = SWIPE_MIN_DP.dp.toPx()
        val flingSpeed = FLING_DP_PER_S.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (guard?.blocks(origin + down.position) == true) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            var vertical = false
            var last = down.position
            var released = false
            try {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (ev.changes.count { it.pressed } > 1) { vertical = false; break } // pinch
                    tracker.addPosition(c.uptimeMillis, c.position)
                    last = c.position
                    if (!c.pressed) { released = true; break }
                    if (!vertical) {
                        val d = c.position - down.position
                        // Only a quick start counts: after a long press the finger may be dragging an icon.
                        val quick = c.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                        if (abs(d.x) > slop && abs(d.x) >= abs(d.y)) break // sideways: leave it to the pages
                        if (abs(d.y) > slop && abs(d.y) > abs(d.x)) {
                            if (!quick) break
                            vertical = true; onVertical(true)
                        }
                    }
                }
            } finally {
                if (vertical) onVertical(false)
            }
            if (vertical && released) {
                val d = last - down.position
                val v = tracker.calculateVelocity()
                swipeOf(d.x, d.y, v.y, minSwipe, flingSpeed, slop)?.let(onGesture)
            }
        }
    }
    .pointerInput(Unit) {
        detectTapGestures(onDoubleTap = { onGesture(Gesture.DOUBLE_TAP) })
    }
    .pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = down.position
            var last = start
            var maxPointers = 1
            var startSpan = 0f
            var endSpan = 0f
            // Icons consume their own down events; a hold on an icon opens the icon's menu instead.
            val onChild = down.isConsumed
            var childDragged = false
            var moved = false
            var released = false

            suspend fun AwaitPointerEventScope.step() {
                val event = awaitPointerEvent()
                // An icon being dragged consumes its moves: that's not a home gesture.
                if (event.changes.any { it.isConsumed && it.pressed && it.previousPressed && it.position != it.previousPosition }) {
                    childDragged = true
                }
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    val span = (pressed[0].position - pressed[1].position).getDistance()
                    if (maxPointers < 2) startSpan = span
                    maxPointers = maxOf(maxPointers, pressed.size)
                    endSpan = span
                } else if (maxPointers == 1) {
                    event.changes.firstOrNull { it.id == down.id }?.let { last = it.position }
                }
                if ((last - start).getDistance() > viewConfiguration.touchSlop) moved = true
                released = event.changes.none { it.pressed }
            }

            // Phase 1: a still finger held long enough on empty space is a long press.
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (!released && !moved && maxPointers == 1 && !childDragged && !onChild) step()
                true
            }
            if (ended == null && !childDragged && !onChild) {
                onLongPress(start)
                while (!released) step()
                return@awaitEachGesture
            }
            while (!released) step()

            if (childDragged) return@awaitEachGesture
            // Swipes are reported by the first detector; this one only adds pinches.
            if (maxPointers >= 2) classifyPinch(startSpan, endSpan)?.let(onGesture)
        }
    }
}
