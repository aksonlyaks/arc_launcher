package com.arc.launcher.data

import kotlin.math.ceil
import kotlin.math.roundToInt

/** A rectangle of home-grid cells on home [page]: column [x], row [y], [w] columns wide and [h] rows tall. */
data class GridRect(val x: Int, val y: Int, val w: Int = 1, val h: Int = 1, val page: Int = 0) {
    val right get() = x + w
    val bottom get() = y + h
    val isCell get() = w == 1 && h == 1
    val area get() = w * h
    fun overlaps(o: GridRect) = page == o.page && x < o.right && o.x < right && y < o.bottom && o.y < bottom
    fun contains(cx: Int, cy: Int) = cx >= x && cx < right && cy >= y && cy < bottom
}

/** Which side(s) of a widget a resize handle moves. */
enum class ResizeEdge(val left: Boolean = false, val top: Boolean = false, val right: Boolean = false, val bottom: Boolean = false) {
    TOP_LEFT(left = true, top = true),
    TOP(top = true),
    TOP_RIGHT(top = true, right = true),
    RIGHT(right = true),
    BOTTOM_RIGHT(right = true, bottom = true),
    BOTTOM(bottom = true),
    BOTTOM_LEFT(bottom = true, left = true),
    LEFT(left = true),
}

/** What releasing a dragged home item does. */
sealed interface GridDrop {
    /** Released where it started: nothing changes. */
    data object None : GridDrop
    /** Doesn't fit there: the item snaps back. */
    data object Reject : GridDrop
    /** Moves to ([x], [y]); [swapWith] is the 1x1 item that trades places with it, if any. */
    data class Move(val x: Int, val y: Int, val swapWith: String? = null) : GridDrop
    /** An app dropped onto the centre of [target] (app → new folder, folder → joins it). */
    data class Merge(val target: String) : GridDrop
}

/**
 * The positioned home grid. Every home item (app, folder, widget) occupies a [GridRect]; items are keyed by their
 * slot key, widgets by [widgetKey]. All helpers are pure.
 */
object HomeGrid {
    /** Current grid size, set from the user's Appearance with [configure]. */
    var COLS = GridSize.G6X8.cols
        private set
    var ROWS = GridSize.G6X8.rows
        private set
    /** Number of home pages, set from the layout (see [HomeLayout.arranged]). */
    var PAGES = 1
        private set
    const val MAX_PAGES = 9
    /** Cells across all pages. */
    val CELLS get() = COLS * ROWS * PAGES

    fun configure(size: GridSize) { COLS = size.cols; ROWS = size.rows }
    fun setPages(pages: Int) { PAGES = pages.coerceIn(1, MAX_PAGES) }

    /** Pages in search order: [start] first, then the ones after it, then the ones before. */
    fun pageOrder(start: Int): List<Int> {
        val s = start.coerceIn(0, PAGES - 1)
        return (s until PAGES) + (0 until s)
    }
    private const val WIDGET_PREFIX = "widget:"

    /** Legacy (v0.10) widget rows were this many dp tall. */
    const val LEGACY_ROW_DP = 64
    /** Rough height of one cell, used only to convert legacy widget rows. */
    private const val LEGACY_CELL_DP = 96.0

    fun widgetKey(id: Int) = WIDGET_PREFIX + id
    fun widgetId(key: String): Int? = if (key.startsWith(WIDGET_PREFIX)) key.removePrefix(WIDGET_PREFIX).toIntOrNull() else null

    fun inBounds(r: GridRect) = r.page in 0 until PAGES && r.x >= 0 && r.y >= 0 && r.w >= 1 && r.h >= 1 && r.right <= COLS && r.bottom <= ROWS

    fun canPlace(items: Map<String, GridRect>, r: GridRect, ignore: String? = null): Boolean =
        inBounds(r) && items.none { (k, o) -> k != ignore && o.overlaps(r) }

    /**
     * First free spot (row by row, left to right) that fits a [w]x[h] item, trying page [startPage] first and then the
     * others (see [pageOrder]); only [startPage] when [onlyPage]. Null when there's no room.
     */
    fun findFreeSpot(items: Map<String, GridRect>, w: Int, h: Int, ignore: String? = null, startPage: Int = 0, onlyPage: Boolean = false): GridRect? {
        if (w !in 1..COLS || h !in 1..ROWS) return null
        val pages = if (onlyPage) listOf(startPage).filter { it in 0 until PAGES } else pageOrder(startPage)
        for (p in pages) for (y in 0..ROWS - h) for (x in 0..COLS - w) {
            val r = GridRect(x, y, w, h, p)
            if (canPlace(items, r, ignore)) return r
        }
        return null
    }

    fun freeCells(items: Map<String, GridRect>): Int = CELLS - items.values.filter(::inBounds).sumOf { it.area }

    fun itemAt(items: Map<String, GridRect>, cx: Int, cy: Int, ignore: String? = null, page: Int = 0): String? =
        items.entries.firstOrNull { (k, r) -> k != ignore && r.page == page && r.contains(cx, cy) }?.key

    /**
     * Decides what dropping [key] with its top-left at ([x], [y]) does.
     * Free space → move. A 1x1 item over another 1x1 item → merge when [inMergeZone] and [canMerge] allow, else swap.
     * Anything else (overlap, out of bounds) → reject.
     */
    fun planDrop(
        items: Map<String, GridRect>,
        key: String,
        x: Int,
        y: Int,
        inMergeZone: Boolean = false,
        canMerge: (target: String) -> Boolean = { false },
    ): GridDrop {
        val r = items[key] ?: return GridDrop.Reject
        val target = r.copy(x = x, y = y)
        if (target == r) return GridDrop.None
        if (canPlace(items, target, ignore = key)) return GridDrop.Move(x, y)
        if (!r.isCell || !inBounds(target)) return GridDrop.Reject
        val other = itemAt(items, x, y, ignore = key, page = r.page) ?: return GridDrop.Reject
        if (items[other]?.isCell != true) return GridDrop.Reject
        if (inMergeZone && canMerge(other)) return GridDrop.Merge(other)
        return GridDrop.Move(x, y, swapWith = other)
    }

    /** Moves [key] to ([x], [y]), swapping with a 1x1 item there. Null when the move isn't allowed. */
    fun move(items: Map<String, GridRect>, key: String, x: Int, y: Int): Map<String, GridRect>? =
        when (val d = planDrop(items, key, x, y)) {
            GridDrop.None -> items
            is GridDrop.Move -> {
                val r = items.getValue(key)
                val out = LinkedHashMap(items)
                out[key] = r.copy(x = d.x, y = d.y)
                d.swapWith?.let { out[it] = items.getValue(it).copy(x = r.x, y = r.y) }
                out
            }
            else -> null
        }

    /**
     * The rectangle after dragging [edge] of [r] by [dCols] columns and [dRows] rows, clamped to the grid and to at
     * least [minW]x[minH] (and at most the whole grid). The opposite side stays put.
     */
    fun resize(r: GridRect, edge: ResizeEdge, dCols: Int, dRows: Int, minW: Int = 1, minH: Int = 1): GridRect {
        val mw = minW.coerceIn(1, COLS)
        val mh = minH.coerceIn(1, ROWS)
        var left = r.x
        var right = r.right
        var top = r.y
        var bottom = r.bottom
        if (edge.left) left = (r.x + dCols).coerceIn(0, right - mw)
        if (edge.right) right = (r.right + dCols).coerceIn(left + mw, COLS)
        if (edge.top) top = (r.y + dRows).coerceIn(0, bottom - mh)
        if (edge.bottom) bottom = (r.bottom + dRows).coerceIn(top + mh, ROWS)
        return GridRect(left, top, right - left, bottom - top, r.page)
    }

    /** Applies a resize of [key] to [rect]. Null when it would overlap another item, leave the grid or go below the minimum. */
    fun applyResize(items: Map<String, GridRect>, key: String, rect: GridRect, minW: Int = 1, minH: Int = 1): Map<String, GridRect>? {
        if (key !in items) return null
        if (rect.w < minW.coerceIn(1, COLS) || rect.h < minH.coerceIn(1, ROWS)) return null
        if (!canPlace(items, rect, ignore = key)) return null
        return LinkedHashMap(items).apply { put(key, rect) }
    }

    /** Top-left cell for an item of [w]x[h] cells whose top-left corner is at ([leftPx], [topPx]). */
    fun snap(leftPx: Float, topPx: Float, cellW: Float, cellH: Float, w: Int, h: Int): Pair<Int, Int> {
        if (cellW <= 0f || cellH <= 0f) return 0 to 0
        val x = (leftPx / cellW).roundToInt().coerceIn(0, (COLS - w).coerceAtLeast(0))
        val y = (topPx / cellH).roundToInt().coerceIn(0, (ROWS - h).coerceAtLeast(0))
        return x to y
    }

    /** Cells needed for a widget dimension of [dp] (Android's "70 × n − 30" sizing rule), clamped to [max]. */
    /** Cells needed for [dp] when a cell is [cellDp] wide (widget padding of 8 dp included). */
    fun cellsFor(dp: Float, cellDp: Float, max: Int): Int =
        if (cellDp <= 0f) 1 else ceil((dp - 8f) / cellDp - 0.05f).toInt().coerceIn(1, max)

    fun cellsForDp(dp: Int, max: Int): Int = ceil((dp + 30) / 70.0).toInt().coerceIn(1, max)

    /** Converts a v0.10 widget height (rows of [LEGACY_ROW_DP]) into grid rows. */
    fun legacyRows(rows: Int): Int = ceil(rows * LEGACY_ROW_DP / LEGACY_CELL_DP).toInt().coerceIn(1, ROWS)

    /** Result of [arrange]. */
    data class Arrangement(
        val cells: Map<String, GridRect>,
        val widgets: List<WidgetSpot>,
        /** Home keys that found no free cell (they stay in the drawer). */
        val dropped: List<String>,
        val droppedWidgets: List<Int>,
    )

    /**
     * Gives every home item a valid, non-overlapping place. Also migrates the old list layout:
     * 1. placed widgets that fit keep their place; 2. apps/folders with a valid cell keep it;
     * 3. unplaced (legacy) widgets stack at the top, full width, shrinking if needed to leave room for the icons;
     * 4. remaining icons fill free cells row by row. Items that can't fit anywhere are dropped (last resort).
     */
    fun arrange(home: List<String>, cells: Map<String, GridRect>, widgets: List<WidgetSpot>, startPage: Int = 0): Arrangement {
        val occ = LinkedHashMap<String, GridRect>()
        val placedWidgets = LinkedHashMap<Int, WidgetSpot>()
        val pendingWidgets = mutableListOf<WidgetSpot>()
        val droppedWidgets = mutableListOf<Int>()
        widgets.distinctBy { it.id }.forEach { w ->
            val r = w.rect
            if (r != null && canPlace(occ, r)) { occ[widgetKey(w.id)] = r; placedWidgets[w.id] = w } else pendingWidgets += w
        }
        val keys = home.distinct()
        val pendingApps = mutableListOf<String>()
        keys.forEach { k ->
            val r = cells[k]
            if (r != null && r.isCell && canPlace(occ, r)) occ[k] = r else pendingApps += k
        }
        var stackY = 0
        fun wantW(w: WidgetSpot) = (if (w.placed) w.cols else COLS).coerceIn(1, COLS)
        pendingWidgets.forEachIndexed { i, w ->
            val wantW = wantW(w)
            // Cells to keep free: the waiting icons plus one row for each widget still to place.
            val reserve = pendingApps.size + pendingWidgets.drop(i + 1).sumOf { wantW(it) }
            val wantH = (if (w.placed) w.rows else legacyRows(w.rows)).coerceIn(1, ROWS)
            var spot: GridRect? = null
            var smallest: GridRect? = null
            for (h in wantH downTo 1) {
                val stacked = GridRect(0, stackY, wantW, h).takeIf { !w.placed && canPlace(occ, it) }
                val r = stacked ?: findFreeSpot(occ, wantW, h, startPage = startPage) ?: continue
                smallest = r
                // Leave room for the icons still waiting for a cell.
                if (freeCells(occ) - r.area >= reserve) { spot = r; break }
            }
            val r = spot ?: smallest ?: findFreeSpot(occ, 1, 1, startPage = startPage)
            if (r == null) { droppedWidgets += w.id; return@forEachIndexed }
            occ[widgetKey(w.id)] = r
            placedWidgets[w.id] = w.at(r)
            if (!w.placed && r.x == 0 && r.y == stackY) stackY = r.bottom
        }
        val dropped = mutableListOf<String>()
        pendingApps.forEach { k ->
            val r = findFreeSpot(occ, 1, 1, startPage = startPage)
            if (r == null) dropped += k else occ[k] = r
        }
        val outCells = LinkedHashMap<String, GridRect>()
        keys.forEach { k -> occ[k]?.let { outCells[k] = it } }
        val outWidgets = widgets.distinctBy { it.id }.mapNotNull { placedWidgets[it.id] }
        return Arrangement(outCells, outWidgets, dropped, droppedWidgets)
    }

    /** All items on the grid: icons from [cells] plus [widgets] under their [widgetKey]. */
    fun occupancy(cells: Map<String, GridRect>, widgets: List<WidgetSpot>): Map<String, GridRect> {
        val out = LinkedHashMap(cells)
        widgets.forEach { w -> w.rect?.let { out[widgetKey(w.id)] = it } }
        return out
    }

    /** Row-major reading order of [keys] by their cells. */
    fun readingOrder(keys: List<String>, cells: Map<String, GridRect>): List<String> =
        keys.sortedWith(compareBy({ cells[it]?.page ?: Int.MAX_VALUE }, { cells[it]?.y ?: Int.MAX_VALUE }, { cells[it]?.x ?: Int.MAX_VALUE }))

    /** Items after removing [page]: its items are gone, later pages move down one. */
    fun removePage(items: Map<String, GridRect>, page: Int): Map<String, GridRect> =
        items.filterValues { it.page != page }.mapValues { (_, r) -> if (r.page > page) r.copy(page = r.page - 1) else r }
}
