package com.arc.launcher.data

/**
 * A widget on Home: system appWidgetId [id], occupying [cols]x[rows] grid cells from column [x], row [y].
 * x/y = -1 means "not placed yet" (a v0.10 widget, whose [rows] are legacy 64dp rows); [HomeGrid.arrange] places it.
 */
data class WidgetSpot(val id: Int, val rows: Int = 2, val x: Int = -1, val y: Int = -1, val cols: Int = HomeGrid.COLS, val page: Int = 0) {
    val placed get() = x >= 0 && y >= 0
    val rect: GridRect? get() = if (placed) GridRect(x, y, cols, rows, page) else null
    fun at(r: GridRect) = copy(x = r.x, y = r.y, cols = r.w, rows = r.h, page = r.page)
}

/** A widget the user can add, from an installed app. [provider] is a flattened ComponentName. Size is in grid cells. */
data class WidgetOption(val provider: String, val label: String, val appLabel: String, val rows: Int, val cols: Int = HomeGrid.COLS)

interface WidgetSource {
    fun options(): List<WidgetOption>
    /** False when the widget's app was uninstalled. */
    fun exists(id: Int): Boolean = true
    /** Smallest size (cols to rows) the widget may be resized to. */
    fun minSize(id: Int): Pair<Int, Int> = 1 to 1
    /** Preview picture shown in the widget picker. */
    suspend fun preview(option: WidgetOption): androidx.compose.ui.graphics.ImageBitmap? = null
}

object NoWidgets : WidgetSource {
    override fun options() = emptyList<WidgetOption>()
}

object Widgets {
    const val MIN_ROWS = 1
    val MAX_ROWS get() = HomeGrid.ROWS

    fun add(list: List<WidgetSpot>, spot: WidgetSpot) =
        if (list.any { it.id == spot.id }) list else list + spot.copy(rows = spot.rows.coerceIn(MIN_ROWS, MAX_ROWS))

    fun remove(list: List<WidgetSpot>, id: Int) = list.filterNot { it.id == id }

    /** "id:rows:x:y:cols[:page]" per widget; unplaced widgets keep the old "id:rows" form. */
    fun encode(list: List<WidgetSpot>) = list.joinToString(",") {
        when {
            !it.placed -> "${it.id}:${it.rows}"
            it.page > 0 -> "${it.id}:${it.rows}:${it.x}:${it.y}:${it.cols}:${it.page}"
            else -> "${it.id}:${it.rows}:${it.x}:${it.y}:${it.cols}"
        }
    }

    fun decode(raw: String?): List<WidgetSpot> = raw.orEmpty().split(",").mapNotNull { part ->
        val bits = part.trim().split(":")
        val id = bits.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
        val rows = bits.getOrNull(1)?.toIntOrNull()?.coerceIn(MIN_ROWS, MAX_ROWS) ?: 2
        val x = bits.getOrNull(2)?.toIntOrNull()
        val y = bits.getOrNull(3)?.toIntOrNull()
        val cols = bits.getOrNull(4)?.toIntOrNull()
        val page = bits.getOrNull(5)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (x != null && y != null && cols != null && x >= 0 && y >= 0) WidgetSpot(id, rows, x, y, cols.coerceIn(1, HomeGrid.COLS), page)
        else WidgetSpot(id, rows)
    }.distinctBy { it.id }
}

/** Launch history for the drawer's "Recent" row: newest first, no duplicates. */
object RecentApps {
    const val KEEP = 20
    const val SHOW = 5

    fun record(recents: List<String>, key: String): List<String> = (listOf(key) + recents.filterNot { it == key }).take(KEEP)

    fun encode(recents: List<String>) = recents.joinToString("\n")
    fun decode(raw: String?) = raw.orEmpty().split("\n").filter { it.isNotBlank() }.distinct()
}
