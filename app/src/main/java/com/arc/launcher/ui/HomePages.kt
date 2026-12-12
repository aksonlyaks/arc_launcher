package com.arc.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.stopScroll
import kotlin.math.abs
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.IconProvider

/** Home pages: a single grid, or a horizontal pager of grids when there's more than one page. */
@Composable
internal fun HomePages(
    state: LauncherState,
    icons: IconProvider,
    menus: MenuBuilder,
    onEvent: (LauncherEvent) -> Unit,
    widgetContent: WidgetContent,
) {
    val pages = state.layout.pages
    if (pages <= 1) {
        HomeCells(state, icons, menus, onEvent, widgetContent, page = 0)
        return
    }
    val pager = rememberPagerState(initialPage = state.homePage.coerceIn(0, pages - 1)) { state.layout.pages }
    val shown by rememberUpdatedState(state.homePage)
    val send by rememberUpdatedState(onEvent)
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { if (it != shown) send(LauncherEvent.SetHomePage(it)) }
    }
    LaunchedEffect(state.homePage, pages) {
        val target = state.homePage.coerceIn(0, pages - 1)
        if (pager.currentPage != target) pager.animateScrollToPage(target)
    }
    val drag = LocalHomeDrag.current
    val scope = rememberCoroutineScope()
    HorizontalPager(
        pager, Modifier.fillMaxSize().pageSwipe(pager, scope, drag).testTag("home_pager"),
        beyondViewportPageCount = 1,
        // Paging is driven by pageSwipe, which only takes clearly sideways swipes (the built-in one grabs
        // any swipe that drifts a little sideways, so swipes up sometimes changed the page).
        userScrollEnabled = false,
    ) { p ->
        HomeCells(state, icons, menus, onEvent, widgetContent, page = p)
    }
}

/** Dots for the home pages; in edit mode also "Remove page" (asks first when the page isn't empty). */
@Composable
internal fun PageDots(state: LauncherState, onEvent: (LauncherEvent) -> Unit) {
    val pages = state.layout.pages
    if (pages <= 1) return
    val current = state.homePage.coerceIn(0, pages - 1)
    var confirm by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("page_dots"),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pages) { i ->
            Box(
                Modifier.clip(CircleShape).clickable { onEvent(LauncherEvent.SetHomePage(i)) }.padding(6.dp).testTag("page_dot_$i"),
            ) {
                Box(
                    Modifier.size(if (i == current) 8.dp else 6.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = if (i == current) 0.95f else 0.45f)),
                )
            }
        }
        if (state.editMode) {
            TextButton(
                onClick = {
                    val empty = state.occupancy.values.none { it.page == current }
                    if (empty) onEvent(LauncherEvent.RemovePage(current)) else confirm = true
                },
                modifier = Modifier.testTag("remove_page"),
            ) { Text("Remove page", color = Color.White) }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Remove this page?") },
            text = { Text("Its apps go back to the app drawer and its widgets are removed.") },
            confirmButton = {
                TextButton(onClick = { confirm = false; onEvent(LauncherEvent.RemovePage(current)) }, Modifier.testTag("confirm_remove_page")) {
                    Text("Remove")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

/** Pure: is this movement (past touch slop) a page swipe? Only when it goes more sideways than up or down. */
fun isPageSwipe(dx: Float, dy: Float, slop: Float): Boolean? = when {
    abs(dx) <= slop && abs(dy) <= slop -> null // not decided yet
    abs(dx) > abs(dy) * 1.2f && abs(dx) > slop -> true
    else -> false
}

/** Pure: which page to settle on after a page swipe. */
fun settlePage(current: Int, offsetFraction: Float, velocityX: Float, flingPx: Float, pages: Int): Int {
    val target = when {
        velocityX < -flingPx -> if (offsetFraction > -0.5f) current + 1 else current
        velocityX > flingPx -> if (offsetFraction < 0.5f) current - 1 else current
        else -> current + kotlin.math.round(offsetFraction).toInt()
    }
    return target.coerceIn(0, pages - 1)
}

/**
 * Sideways swipes change the page; anything mostly vertical is left alone (so swipe up always opens the drawer).
 * Reads touches after the children, so a drag an icon or widget already took (it consumes its moves) isn't a page swipe.
 */
private fun Modifier.pageSwipe(pager: PagerState, scope: CoroutineScope, drag: HomeDragState): Modifier =
    pointerInput(pager) {
        val fling = 400.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            drag.paged = false
            if (drag.app != null) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
            var paging = false
            while (true) {
                val ev = awaitPointerEvent(PointerEventPass.Final)
                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (ev.changes.count { it.pressed } > 1) break
                if (!c.pressed) break
                tracker.addPosition(c.uptimeMillis, c.position)
                if (!paging) {
                    if (c.isConsumed) return@awaitEachGesture // an icon or widget is using this drag
                    val d = c.position - down.position
                    when (isPageSwipe(d.x, d.y, slop)) {
                        null -> continue
                        false -> return@awaitEachGesture
                        true -> {
                            paging = true
                            drag.paged = true
                            scope.launch { pager.stopScroll() }
                            // Start from where the slop was crossed so the page follows the finger.
                            pager.dispatchRawDelta(-(d.x - kotlin.math.sign(d.x) * slop))
                            c.consume()
                        }
                    }
                } else {
                    pager.dispatchRawDelta(-(c.position.x - c.previousPosition.x))
                    c.consume()
                }
            }
            if (paging) {
                val v = tracker.calculateVelocity().x
                val target = settlePage(pager.currentPage, pager.currentPageOffsetFraction, v, fling, pager.pageCount)
                scope.launch { pager.animateScrollToPage(target) }
            }
        }
    }
