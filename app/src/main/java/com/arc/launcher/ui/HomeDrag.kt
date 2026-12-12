package com.arc.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CancellationException

/** Callbacks for [longPressDrag]. Positions are local to the element the modifier is on. */
class DragCallbacks(
    val onTap: () -> Unit,
    /** The press became a long press (show the menu, give haptic feedback). */
    val onLongPress: () -> Unit,
    /** The finger moved (after a long press, or straight away in edit mode): dragging begins. Gets the down position. */
    val onDragStart: (Offset) -> Unit,
    val onDrag: (Offset) -> Unit,
    val onDrop: () -> Unit,
    val onCancel: () -> Unit,
)

private const val TAP = 1
private const val MOVED = 2

/**
 * Tap → [DragCallbacks.onTap]. Hold → [DragCallbacks.onLongPress]; then moving past touch slop starts a drag
 * that ends with [DragCallbacks.onDrop] on release. A move before the long press is left alone so the
 * home screen's swipe gestures still work when they start on an icon.
 */
fun Modifier.longPressDrag(key: Any?, instant: Boolean = false, callbacks: () -> DragCallbacks): Modifier = pointerInput(key, instant) {
    awaitEachGesture {
        val cb = callbacks()
        val down = awaitFirstDown()
        down.consume()
        val slop = viewConfiguration.touchSlop
        val phase1 = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var r = 0
            while (r == 0) {
                val ev = awaitPointerEvent()
                val c = ev.changes.firstOrNull { it.id == down.id }
                r = when {
                    c == null || ev.changes.count { it.pressed } > 1 -> MOVED
                    !c.pressed -> { c.consume(); TAP }
                    (c.position - down.position).getDistance() > slop -> MOVED
                    else -> 0
                }
            }
            r
        }
        var dragging = false
        when (phase1) {
            TAP -> { cb.onTap(); return@awaitEachGesture }
            // In edit mode a move starts the drag straight away; otherwise it's left to the home swipe gestures.
            MOVED -> if (instant) { dragging = true; cb.onDragStart(down.position) } else return@awaitEachGesture
            else -> cb.onLongPress()
        }
        try {
            while (true) {
                val ev = awaitPointerEvent()
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) { c.consume(); break }
                if (!dragging && (c.position - down.position).getDistance() > slop) {
                    dragging = true
                    cb.onDragStart(down.position)
                }
                if (dragging) { c.consume(); cb.onDrag(c.position) }
            }
        } catch (e: CancellationException) {
            if (dragging) cb.onCancel()
            throw e
        }
        if (dragging) cb.onDrop()
    }
}

/**
 * For views that handle their own touches (hosted widgets): watches touches before the child does, leaving taps and
 * scrolls to it. Holding still for a long press takes over: [DragCallbacks.onLongPress] fires, the child gets a cancel,
 * and moving drags ([DragCallbacks.onDragStart] / [DragCallbacks.onDrag] / [DragCallbacks.onDrop]). Releasing a long
 * press without moving calls [DragCallbacks.onTap] (used to open the menu).
 */
fun Modifier.longPressDragOver(key: Any?, enabled: Boolean, callbacks: () -> DragCallbacks): Modifier =
    if (!enabled) this else pointerInput(key) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val cb = callbacks()
            val slop = viewConfiguration.touchSlop
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var done = false
                while (!done) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id }
                    done = c == null || !c.pressed || ev.changes.count { it.pressed } > 1 ||
                        (c.position - down.position).getDistance() > slop
                }
                true
            }
            if (ended != null) return@awaitEachGesture // a tap or a scroll: the widget keeps it
            cb.onLongPress()
            var dragging = false
            try {
                while (true) {
                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (!c.pressed) break
                    if (!dragging && (c.position - down.position).getDistance() > slop) {
                        dragging = true
                        cb.onDragStart(down.position)
                    }
                    if (dragging) cb.onDrag(c.position)
                }
            } catch (e: CancellationException) {
                if (dragging) cb.onCancel()
                throw e
            }
            if (dragging) cb.onDrop() else cb.onTap()
        }
    }
