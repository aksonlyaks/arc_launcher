package com.arc.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.arc.launcher.HomeItem
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.DragDrop
import com.arc.launcher.data.Folder
import com.arc.launcher.data.GridDrop
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.IconProvider
import com.arc.launcher.data.ResizeEdge
import com.arc.launcher.data.WidgetSpot
import kotlin.math.abs
import kotlin.math.roundToInt

/** An item being dragged: its key, where it was, where the finger went down (local) and how far it moved (px). */
private data class GridDrag(val key: String, val rect: GridRect, val start: Offset, val delta: Offset = Offset.Zero)

/** A widget being resized and the rect it would get. */
private data class GridResize(val id: Int, val rect: GridRect)

internal const val EDGE_DP = 20
internal const val EDGE_HOLD_MS = 700L

private fun Modifier.cell(r: GridRect, cw: Dp, ch: Dp) = this.offset(x = cw * r.x, y = ch * r.y).size(cw * r.w, ch * r.h)

/**
 * The positioned home grid: [HomeGrid.COLS]x[HomeGrid.ROWS] cells filling the available space. Icons and widgets sit
 * on their cells; dragging snaps to cells with an outline preview; widgets get resize handles in edit mode.
 */
@Composable
internal fun HomeCells(
    state: LauncherState,
    icons: IconProvider,
    menus: MenuBuilder,
    onEvent: (LauncherEvent) -> Unit,
    widgetContent: WidgetContent,
    page: Int = 0,
) {
    val ext = LocalHomeDrag.current
    var bounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { val b = it.boundsInRoot(); bounds = b; ext.pageBounds[page] = b }
            .testTag(if (page == 0) "home_cells" else "home_cells_$page"),
    ) {
        val density = LocalDensity.current
        val cw = maxWidth / HomeGrid.COLS
        val ch = maxHeight / HomeGrid.ROWS
        val cwPx = with(density) { cw.toPx() }
        val chPx = with(density) { ch.toPx() }
        var drag by remember { mutableStateOf<GridDrag?>(null) }
        // How far the dragged item moved. Read only in drawing and in small scopes, so a drag doesn't redraw all of Home.
        val dragDelta = remember { mutableStateOf(Offset.Zero) }
        var resize by remember { mutableStateOf<GridResize?>(null) }
        val occ = state.occupancy
        val latestOcc by rememberUpdatedState(occ)
        val editing = state.editMode

        fun planOf(d: GridDrag, items: Map<String, GridRect>): Pair<GridRect, GridDrop> {
            val left = d.rect.x * cwPx + d.delta.x
            val top = d.rect.y * chPx + d.delta.y
            val (x, y) = HomeGrid.snap(left, top, cwPx, chPx, d.rect.w, d.rect.h)
            val centre = Offset(left + cwPx * d.rect.w / 2, top + chPx * d.rect.h / 2)
            val inZone = abs(centre.x - (x + 0.5f) * cwPx) <= cwPx * DragDrop.MERGE_ZONE / 2 &&
                abs(centre.y - (y + 0.5f) * chPx) <= chPx * DragDrop.MERGE_ZONE / 2
            val draggingApp = Folder.idFromSlot(d.key) == null && HomeGrid.widgetId(d.key) == null
            val plan = HomeGrid.planDrop(items, d.key, x, y, inZone) { t -> draggingApp && HomeGrid.widgetId(t) == null }
            return GridRect(x, y, d.rect.w, d.rect.h, page) to plan
        }

        fun drop(d: GridDrag) {
            when (val p = planOf(d, latestOcc).second) {
                is GridDrop.Move -> onEvent(LauncherEvent.MoveItem(d.key, p.x, p.y))
                is GridDrop.Merge -> onEvent(LauncherEvent.DropOnHome(d.key, p.target))
                else -> Unit // snaps back
            }
        }

        val dragCallbacks = run {
            object {
                fun start(key: String, rect: GridRect, down: Offset) { resize = null; dragDelta.value = Offset.Zero; drag = GridDrag(key, rect, down) }
                fun move(key: String, local: Offset) { drag?.takeIf { it.key == key }?.let { dragDelta.value = local - it.start } }
                fun end(key: String) { drag?.takeIf { it.key == key }?.let { drop(it.copy(delta = dragDelta.value)) }; drag = null }
                fun cancel() { drag = null }
            }
        }

        // Cell guides while editing, so empty spots are visible.
        if (editing || drag != null || ext.app != null) {
            Canvas(Modifier.fillMaxSize()) {
                val inset = 4.dp.toPx()
                for (y in 0 until HomeGrid.ROWS) for (x in 0 until HomeGrid.COLS) {
                    drawRoundRect(
                        Color.White.copy(alpha = 0.08f),
                        topLeft = Offset(x * cwPx + inset, y * chPx + inset),
                        size = Size(cwPx - 2 * inset, chPx - 2 * inset),
                        cornerRadius = CornerRadius(12.dp.toPx()),
                    )
                }
            }
        }

        val currentResize = resize
        val currentDrag = drag

        Scoped {
        val currentDrag = drag?.copy(delta = dragDelta.value)
        // Holding a dragged item at the left / right edge moves it to the previous / next page (past the last adds one).
        val widthPx = constraints.maxWidth.toFloat()
        val edgePx = with(density) { EDGE_DP.dp.toPx() }
        val pages = state.layout.pages
        val edgeDir = currentDrag?.let { d ->
            val fx = d.rect.x * cwPx + d.start.x + d.delta.x
            when {
                fx < edgePx && page > 0 -> -1
                fx > widthPx - edgePx && (page < pages - 1 || pages < HomeGrid.MAX_PAGES) -> 1
                else -> 0
            }
        } ?: 0
        // An app dragged in from the drawer: preview its cell, and flip pages at the edges.
        val extApp = ext.app
        val b = bounds
        val shownPage = state.homePage.coerceIn(0, pages - 1)
        val extHere = extApp != null && b != null && page == shownPage && b.contains(ext.pointer)
        val extCell = if (extHere && b != null) {
            val x = ((ext.pointer.x - b.left) / cwPx).toInt().coerceIn(0, HomeGrid.COLS - 1)
            val y = ((ext.pointer.y - b.top) / chPx).toInt().coerceIn(0, HomeGrid.ROWS - 1)
            GridRect(x, y, page = page)
        } else null
        val extDir = if (extHere && b != null) {
            val fx = ext.pointer.x - b.left
            when {
                fx < edgePx && page > 0 -> -1
                fx > widthPx - edgePx && (page < pages - 1 || pages < HomeGrid.MAX_PAGES) -> 1
                else -> 0
            }
        } else 0
        LaunchedEffect(extDir, extApp) {
            if (extDir != 0 && extApp != null) {
                delay(EDGE_HOLD_MS)
                if (page + extDir >= pages) onEvent(LauncherEvent.AddPage) else onEvent(LauncherEvent.SetHomePage(page + extDir))
            }
        }
        val dragKey = currentDrag?.key
        LaunchedEffect(edgeDir, dragKey) {
            if (edgeDir != 0 && dragKey != null) {
                delay(EDGE_HOLD_MS)
                drag = null
                onEvent(LauncherEvent.MoveToPage(dragKey, page + edgeDir))
            }
        }
        if (edgeDir != 0 || extDir != 0) {
            Box(
                Modifier.align(if (edgeDir < 0 || extDir < 0) Alignment.CenterStart else Alignment.CenterEnd).fillMaxHeight().width(8.dp).zIndex(6f)
                    .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(4.dp)).testTag("page_edge"),
            )
        }
        val preview: Pair<GridRect, Boolean>? = when {
            currentDrag != null -> planOf(currentDrag, occ).let { (r, p) ->
                when (p) {
                    GridDrop.None -> null
                    is GridDrop.Merge -> (occ[p.target] ?: r) to true
                    else -> r to (p != GridDrop.Reject)
                }
            }
            currentResize != null -> currentResize.rect to HomeGrid.canPlace(occ, currentResize.rect, HomeGrid.widgetKey(currentResize.id))
            extCell != null && extApp != null -> extCell to HomeGrid.canPlace(occ, extCell, ignore = extApp.key)
            else -> null
        }
        preview?.let { (r, ok) ->
            val color = if (ok) Color.White else Color(0xFFFF6B6B)
            Box(
                Modifier.cell(r, cw, ch).padding(3.dp).zIndex(4f)
                    .border(2.dp, color.copy(alpha = 0.9f), RoundedCornerShape(16.dp))
                    .background(color.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .testTag("cell_drop_preview"),
            )
        }
        }

        val labels = state.appearance.showHomeLabels
        val base = LocalIconSize.current
        val fitted = minOf(base, cw - 14.dp, ch - 14.dp - (if (labels) 20.dp else 0.dp)).coerceAtLeast(24.dp)
        CompositionLocalProvider(LocalIconSize provides fitted) {
            state.homeItems.forEach { item ->
                val r = state.layout.cells[item.key]?.takeIf { it.page == page } ?: return@forEach
                key(item.key) {
                    IconCell(
                        item, r, cw, ch, state, icons, menus, onEvent,
                        dragged = currentDrag?.takeIf { it.key == item.key },
                        delta = dragDelta,
                        onDragStart = { down -> dragCallbacks.start(item.key, r, down) },
                        onDrag = { dragCallbacks.move(item.key, it) },
                        onDrop = { dragCallbacks.end(item.key) },
                        onCancel = { dragCallbacks.cancel() },
                    )
                }
            }
        }
        state.widgets.forEach { spot ->
            val r = spot.rect?.takeIf { it.page == page } ?: return@forEach
            key(spot.id) {
                WidgetCell(
                    spot, r, cw, ch, cwPx, chPx, editing,
                    min = state.widgetMins[spot.id] ?: (1 to 1),
                    dragged = currentDrag?.takeIf { it.key == HomeGrid.widgetKey(spot.id) },
                    delta = dragDelta,
                    resizing = currentResize?.id == spot.id,
                    widgetContent = widgetContent,
                    onEvent = onEvent,
                    onDragStart = { down -> dragCallbacks.start(HomeGrid.widgetKey(spot.id), r, down) },
                    onDrag = { dragCallbacks.move(HomeGrid.widgetKey(spot.id), it) },
                    onDrop = { dragCallbacks.end(HomeGrid.widgetKey(spot.id)) },
                    onCancel = { dragCallbacks.cancel() },
                )
                if (editing && currentDrag?.key != HomeGrid.widgetKey(spot.id)) {
                    ResizeFrame(
                        spot.id, r, cw, ch, cwPx, chPx, state.widgetMins[spot.id] ?: (1 to 1), onEvent,
                        onResize = { rect -> drag = null; resize = rect?.let { GridResize(spot.id, it) } },
                    )
                }
            }
        }
    }
}

/** Gives [content] its own recomposition scope, so state it reads (the drag position) only redraws it. */
@Composable
private fun Scoped(content: @Composable () -> Unit) = content()

/** How far resize grips reach outside a widget, so its middle stays free for moving it. */
private val GRIP_OUT = 14.dp

/**
 * Resize grips around a widget in edit mode: slim bars on the edges and brackets on the corners, sitting mostly
 * outside the widget. Never smaller than [min] cells.
 */
@Composable
private fun ResizeFrame(
    id: Int, r: GridRect, cw: Dp, ch: Dp, cwPx: Float, chPx: Float, min: Pair<Int, Int>,
    onEvent: (LauncherEvent) -> Unit, onResize: (GridRect?) -> Unit,
) {
    // A widget already smaller than its minimum (from an older version) may keep its size but not shrink further.
    val minW = min.first.coerceAtMost(r.w)
    val minH = min.second.coerceAtMost(r.h)
    fun target(edge: ResizeEdge, acc: Offset) =
        HomeGrid.resize(r, edge, (acc.x / cwPx).roundToInt(), (acc.y / chPx).roundToInt(), minW, minH)
    Box(
        Modifier.offset(x = cw * r.x - GRIP_OUT + 4.dp, y = ch * r.y - GRIP_OUT + 4.dp)
            .size(cw * r.w + GRIP_OUT * 2 - 8.dp, ch * r.h + GRIP_OUT * 2 - 8.dp)
            .zIndex(6f),
    ) {
        ResizeEdge.entries.filter { it != ResizeEdge.TOP_LEFT }.forEach { edge ->
            val tag = if (edge == ResizeEdge.BOTTOM_RIGHT) "resize_$id" else "resize_${id}_${edge.name.lowercase()}"
            ResizeHandle(
                edge, tag, Modifier.align(edge.alignment()),
                onMove = { acc -> onResize(target(edge, acc)) },
                onEnd = { acc ->
                    val t = target(edge, acc)
                    onResize(null)
                    if (t != r) onEvent(LauncherEvent.ResizeWidget(id, t))
                },
                onCancel = { onResize(null) },
            )
        }
    }
}

@Composable
private fun IconCell(
    item: HomeItem,
    r: GridRect,
    cw: Dp,
    ch: Dp,
    state: LauncherState,
    icons: IconProvider,
    menus: MenuBuilder,
    onEvent: (LauncherEvent) -> Unit,
    dragged: GridDrag?,
    delta: State<Offset>,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val menuOpen = remember(item.key) { mutableStateOf(false) }
    val editing = state.editMode
    val latestItem by rememberUpdatedState(item)
    val latestEditing by rememberUpdatedState(editing)
    val isDragged = dragged != null
    val onTap = {
        when (val it = latestItem) {
            is HomeItem.App -> if (!latestEditing) onEvent(LauncherEvent.Launch(it.app))
            is HomeItem.FolderItem -> onEvent(LauncherEvent.OpenFolder(it.folder.id))
        }
    }
    val callbacks = rememberUpdatedState(
        DragCallbacks(
            onTap = onTap,
            onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuOpen.value = true
            },
            onDragStart = { down -> menuOpen.value = false; onDragStart(down) },
            onDrag = onDrag,
            onDrop = onDrop,
            onCancel = onCancel,
        )
    )
    Box(
        Modifier
            .cell(r, cw, ch)
            .zIndex(if (isDragged) 5f else 1f)
            .semantics {
                onClick { onTap(); true }
                onLongClick { menuOpen.value = true; true }
            }
            .longPressDrag(item.key, instant = editing) { callbacks.value }
            .testTag(if (r.page == 0) "slot_${r.y * HomeGrid.COLS + r.x}" else "slot_${r.page}_${r.y * HomeGrid.COLS + r.x}"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .wiggle(editing && !isDragged)
                .graphicsLayer {
                    if (isDragged) {
                        val shift = delta.value
                        translationX = shift.x
                        translationY = shift.y
                        scaleX = 1.1f; scaleY = 1.1f; alpha = 0.85f
                    }
                },
        ) {
            when (item) {
                is HomeItem.App -> AppIcon(
                    app = item.app,
                    icons = icons,
                    showLabel = state.appearance.showHomeLabels,
                    onClick = onTap,
                    menu = { menus.forApp(item.app, MenuPlace.HOME) },
                    menuState = menuOpen,
                    badge = state.badgeFor(item.app),
                )
                is HomeItem.FolderItem -> FolderIcon(item, icons, onEvent, Modifier, menuState = menuOpen, badge = state.badgeFor(item.apps))
            }
            if (editing && !isDragged) {
                when (item) {
                    is HomeItem.App -> RemoveButton("remove_${item.app.label}", Modifier.align(Alignment.TopStart)) {
                        onEvent(LauncherEvent.UnpinHome(item.app))
                    }
                    is HomeItem.FolderItem -> RemoveButton("remove_folder_${item.folder.name}", Modifier.align(Alignment.TopStart)) {
                        onEvent(LauncherEvent.DeleteFolder(item.folder.id))
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCell(
    spot: WidgetSpot,
    r: GridRect,
    cw: Dp,
    ch: Dp,
    cwPx: Float,
    chPx: Float,
    editing: Boolean,
    min: Pair<Int, Int>,
    dragged: GridDrag?,
    delta: State<Offset>,
    resizing: Boolean,
    widgetContent: WidgetContent,
    onEvent: (LauncherEvent) -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val isDragged = dragged != null
    val haptics = LocalHapticFeedback.current
    // Outside edit mode: long-press then drag moves the widget; long-press and release opens its menu.
    val holdCallbacks = rememberUpdatedState(
        DragCallbacks(
            onTap = { menuOpen = true },
            onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            onDragStart = onDragStart, onDrag = onDrag, onDrop = onDrop, onCancel = onCancel,
        )
    )
    val callbacks = rememberUpdatedState(
        DragCallbacks(
            onTap = {}, onLongPress = {},
            onDragStart = onDragStart, onDrag = onDrag, onDrop = onDrop, onCancel = onCancel,
        )
    )
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.cell(r, cw, ch).zIndex(if (isDragged || resizing) 5f else 2f).padding(4.dp)
            .semantics { onLongClick { menuOpen = true; true } }
            .longPressDragOver(HomeGrid.widgetKey(spot.id), enabled = !editing) { holdCallbacks.value }
            .testTag("widget_${spot.id}"),
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                if (isDragged) {
                    val shift = delta.value
                    translationX = shift.x
                    translationY = shift.y
                    alpha = 0.85f
                }
            },
        ) {
            widgetContent(spot, {}, Modifier.fillMaxSize())
            if (editing) {
                // Covers the widget so touches move it instead of reaching the widget.
                Box(
                    Modifier.fillMaxSize().clip(shape).background(Color.Black.copy(alpha = 0.30f))
                        .border(2.dp, Color.White.copy(alpha = 0.9f), shape)
                        .longPressDrag(HomeGrid.widgetKey(spot.id), instant = true) { callbacks.value }
                        .testTag("widget_frame_${spot.id}"),
                )
                if (!isDragged) {
                    RemoveButton("widget_remove_${spot.id}", Modifier.align(Alignment.TopStart).padding(4.dp)) { onEvent(LauncherEvent.RemoveWidget(spot.id)) }
                }
            }
        }
        DropdownMenu(expanded = menuOpen && !editing, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Move & resize") },
                onClick = { menuOpen = false; onEvent(LauncherEvent.EnterEditMode) },
                modifier = Modifier.testTag("widget_edit"),
            )
            DropdownMenuItem(
                text = { Text("Remove") },
                onClick = { menuOpen = false; onEvent(LauncherEvent.RemoveWidget(spot.id)) },
                modifier = Modifier.testTag("widget_remove"),
            )
        }
    }
}

private fun ResizeEdge.alignment(): Alignment = when (this) {
    ResizeEdge.TOP_LEFT -> Alignment.TopStart
    ResizeEdge.TOP -> Alignment.TopCenter
    ResizeEdge.TOP_RIGHT -> Alignment.TopEnd
    ResizeEdge.RIGHT -> Alignment.CenterEnd
    ResizeEdge.BOTTOM_RIGHT -> Alignment.BottomEnd
    ResizeEdge.BOTTOM -> Alignment.BottomCenter
    ResizeEdge.BOTTOM_LEFT -> Alignment.BottomStart
    ResizeEdge.LEFT -> Alignment.CenterStart
}

/** A grip on a widget's frame (bar on an edge, bracket on a corner); reports how far (px) it has been dragged. */
@Composable
private fun ResizeHandle(
    edge: ResizeEdge,
    tag: String,
    modifier: Modifier,
    onMove: (Offset) -> Unit,
    onEnd: (Offset) -> Unit,
    onCancel: () -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    val corner = (edge.left || edge.right) && (edge.top || edge.bottom)
    val horizontalBar = !corner && (edge.top || edge.bottom)
    Box(
        modifier
            .size(width = if (horizontalBar) 44.dp else 24.dp, height = if (!corner && !horizontalBar) 44.dp else 24.dp)
            .pointerInput(edge) {
                // Measured from where the finger went down (the grip itself doesn't move while resizing).
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var started = false
                    var acc = Offset.Zero
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) { c.consume(); break }
                            acc = c.position - down.position
                            if (!started && acc.getDistance() > viewConfiguration.touchSlop) started = true
                            if (started) { c.consume(); move(acc) }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        if (started) cancel()
                        throw e
                    }
                    if (started) end(acc)
                }
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = 3.dp.toPx()
            val c = Color.White
            // The widget's edge runs through the middle of the grip.
            val cx = size.width / 2
            val cy = size.height / 2
            if (corner) {
                val arm = 10.dp.toPx()
                val sx = if (edge.left) 1f else -1f
                val sy = if (edge.top) 1f else -1f
                drawLine(c, Offset(cx, cy), Offset(cx + sx * arm, cy), w, cap = StrokeCap.Round)
                drawLine(c, Offset(cx, cy), Offset(cx, cy + sy * arm), w, cap = StrokeCap.Round)
            } else if (horizontalBar) {
                drawLine(c, Offset(cx - 11.dp.toPx(), cy), Offset(cx + 11.dp.toPx(), cy), w + 1, cap = StrokeCap.Round)
            } else {
                drawLine(c, Offset(cx, cy - 11.dp.toPx()), Offset(cx, cy + 11.dp.toPx()), w + 1, cap = StrokeCap.Round)
            }
        }
    }
}
