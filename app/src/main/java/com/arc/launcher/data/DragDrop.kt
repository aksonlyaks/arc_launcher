package com.arc.launcher.data

/** A slot's rectangle in some shared coordinate space (pixels). */
data class SlotBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2
    fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
}

/** What happens when a dragged home item is released. */
sealed interface DropTarget {
    /** Nothing changes (dropped where it started, or outside the grid). */
    data object None : DropTarget
    /** Move the dragged item to slot [index]. */
    data class Reorder(val index: Int) : DropTarget
    /** Drop the dragged app onto the item at [index]: makes a folder, or joins an existing folder. */
    data class Merge(val index: Int) : DropTarget
}

object DragDrop {
    /** Fraction of a slot (around its centre) that counts as "onto" the item rather than "beside" it. */
    const val MERGE_ZONE = 0.5f

    /**
     * Decides the drop result for a pointer at ([x], [y]).
     * - Over the centre of another slot and [canMerge] says yes for it → [DropTarget.Merge].
     * - Elsewhere over another slot → [DropTarget.Reorder] to that slot.
     * - Below/after the last slot within the grid area → reorder to the end.
     * - Over its own slot or outside every slot → [DropTarget.None].
     */
    fun target(
        slots: List<SlotBounds>,
        from: Int,
        x: Float,
        y: Float,
        canMerge: (Int) -> Boolean = { true },
    ): DropTarget {
        if (from !in slots.indices) return DropTarget.None
        val hit = slots.indexOfFirst { it.contains(x, y) }
        if (hit == -1) {
            // Past the last item on its row or below it: move to the end.
            val last = slots.last()
            val pastLast = (y >= last.top && y < last.bottom && x >= last.right) || y >= last.bottom
            val withinGrid = x >= slots.minOf { it.left } && x < slots.maxOf { it.right } + last.width
            return if (pastLast && withinGrid && from != slots.lastIndex) DropTarget.Reorder(slots.lastIndex) else DropTarget.None
        }
        if (hit == from) return DropTarget.None
        val s = slots[hit]
        val inCentre = kotlin.math.abs(x - s.centerX) <= s.width * MERGE_ZONE / 2 &&
            kotlin.math.abs(y - s.centerY) <= s.height * MERGE_ZONE / 2
        return if (inCentre && canMerge(hit)) DropTarget.Merge(hit) else DropTarget.Reorder(hit)
    }
}
