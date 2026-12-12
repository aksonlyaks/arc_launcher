package com.arc.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.arc.launcher.data.AppInfo

/** An app dragged out of the drawer onto Home. Positions are in root coordinates. */
@Stable
class HomeDragState {
    /** The app being dragged, or null. */
    var app by mutableStateOf<AppInfo?>(null)
    var pointer by mutableStateOf(Offset.Zero)
    /** Where each home page's grid is on screen. */
    val pageBounds = mutableStateMapOf<Int, Rect>()
    var dockBounds by mutableStateOf<Rect?>(null)
    /** A vertical home swipe is in progress: the page swiper is paused so it can't take the gesture. */
    var verticalSwipe by mutableStateOf(false)
    /** The current touch changed the home page, so it isn't also a swipe up or down. */
    var paged = false
}

val LocalHomeDrag = staticCompositionLocalOf { HomeDragState() }

/**
 * On the launcher's root: follows the finger for the whole gesture (before children see it), and once
 * [HomeDragState.app] is set takes the gesture over, calling [onDrop] on release.
 */
fun Modifier.trackHomeDrag(drag: HomeDragState, onDrop: (AppInfo, Offset) -> Unit): Modifier = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        drag.pointer = down.position
        var released = false
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            drag.pointer = c.position
            val app = drag.app
            if (app != null) c.consume()
            if (!c.pressed) {
                released = true
                if (app != null) { drag.app = null; onDrop(app, c.position) }
                break
            }
        }
        if (!released) drag.app = null
    }
}

/**
 * Watches touches on a drawer icon without taking them: once [longPressed] is set (by the icon's long click),
 * moving past touch slop calls [onDragOut].
 */
fun Modifier.dragOutAfterLongPress(longPressed: MutableState<Boolean>, onDragOut: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        longPressed.value = false
        val slop = viewConfiguration.touchSlop
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed) break
            if (longPressed.value && (c.position - down.position).getDistance() > slop) {
                longPressed.value = false
                onDragOut()
                break
            }
        }
    }
}
