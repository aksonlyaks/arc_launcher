package com.arc.launcher

import com.arc.launcher.data.GridDrop
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.HomeGrid.COLS
import com.arc.launcher.data.HomeGrid.ROWS
import com.arc.launcher.data.ResizeEdge
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.decodeCells
import com.arc.launcher.data.encodeCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class HomeGridTest {
    @org.junit.Before fun grid5x6() { com.arc.launcher.data.HomeGrid.configure(com.arc.launcher.data.GridSize.G5X6); com.arc.launcher.data.HomeGrid.setPages(1) }

    private val w = HomeGrid.widgetKey(1)
    private val items = mapOf(
        "a" to GridRect(0, 0),
        "b" to GridRect(1, 0),
        "folder:f" to GridRect(2, 0),
        w to GridRect(0, 1, 3, 2),
    )

    @Test fun canPlaceChecksBoundsAndOverlap() {
        assertTrue(HomeGrid.canPlace(items, GridRect(3, 0)))
        assertFalse(HomeGrid.canPlace(items, GridRect(1, 0)))
        assertTrue(HomeGrid.canPlace(items, GridRect(1, 0), ignore = "b"))
        assertFalse(HomeGrid.canPlace(items, GridRect(2, 2, 2, 1))) // clips the widget
        assertFalse(HomeGrid.canPlace(items, GridRect(COLS - 1, 0, 2, 1)))
        assertFalse(HomeGrid.canPlace(items, GridRect(0, ROWS)))
        assertFalse(HomeGrid.canPlace(items, GridRect(-1, 4)))
    }

    @Test fun findFreeSpotScansRowByRow() {
        assertEquals(GridRect(3, 0), HomeGrid.findFreeSpot(items, 1, 1))
        assertEquals(GridRect(3, 0, 2, 2), HomeGrid.findFreeSpot(items, 2, 2))
        assertEquals(GridRect(0, 3, 5, 3), HomeGrid.findFreeSpot(items, 5, 3))
        assertNull(HomeGrid.findFreeSpot(items, 5, 4))
        assertNull(HomeGrid.findFreeSpot(items, COLS + 1, 1))
        val full = mapOf("x" to GridRect(0, 0, COLS, ROWS))
        assertNull(HomeGrid.findFreeSpot(full, 1, 1))
        assertEquals(0, HomeGrid.freeCells(full))
    }

    @Test fun planDropMovesSwapsMergesAndRejects() {
        assertEquals(GridDrop.None, HomeGrid.planDrop(items, "a", 0, 0))
        assertEquals(GridDrop.Move(4, 5), HomeGrid.planDrop(items, "a", 4, 5))
        assertEquals(GridDrop.Move(1, 0, swapWith = "b"), HomeGrid.planDrop(items, "a", 1, 0))
        assertEquals(GridDrop.Merge("b"), HomeGrid.planDrop(items, "a", 1, 0, inMergeZone = true) { true })
        assertEquals(GridDrop.Move(1, 0, swapWith = "b"), HomeGrid.planDrop(items, "a", 1, 0, inMergeZone = true) { false })
        // Onto a widget, or a widget onto icons: snaps back.
        assertEquals(GridDrop.Reject, HomeGrid.planDrop(items, "a", 1, 1))
        assertEquals(GridDrop.Reject, HomeGrid.planDrop(items, w, 0, 0))
        assertEquals(GridDrop.Move(2, 3), HomeGrid.planDrop(items, w, 2, 3))
        assertEquals(GridDrop.Reject, HomeGrid.planDrop(items, w, 3, 3)) // off the right edge
        assertEquals(GridDrop.Reject, HomeGrid.planDrop(items, "missing", 3, 3))
    }

    @Test fun moveAppliesSwap() {
        val m = HomeGrid.move(items, "a", 2, 0)!!
        assertEquals(GridRect(2, 0), m["a"])
        assertEquals(GridRect(0, 0), m["folder:f"])
        assertEquals(GridRect(4, 4), HomeGrid.move(items, "b", 4, 4)!!["b"])
        assertNull(HomeGrid.move(items, w, 1, 0))
    }

    @Test fun resizeFromEachSideKeepsTheOppositeSide() {
        val r = GridRect(1, 1, 2, 2)
        assertEquals(GridRect(1, 1, 4, 3), HomeGrid.resize(r, ResizeEdge.BOTTOM_RIGHT, 2, 1))
        assertEquals(GridRect(0, 0, 3, 3), HomeGrid.resize(r, ResizeEdge.TOP_LEFT, -1, -1))
        assertEquals(GridRect(1, 1, 2, 1), HomeGrid.resize(r, ResizeEdge.BOTTOM, 0, -1))
        assertEquals(GridRect(2, 1, 1, 2), HomeGrid.resize(r, ResizeEdge.LEFT, 5, 0)) // can't cross the right side
        assertEquals(GridRect(1, 1, 2, 2), HomeGrid.resize(r, ResizeEdge.TOP, 0, 0))
        // Clamped to the grid…
        assertEquals(GridRect(1, 1, COLS - 1, ROWS - 1), HomeGrid.resize(r, ResizeEdge.BOTTOM_RIGHT, 99, 99))
        assertEquals(GridRect(0, 0, 3, 3), HomeGrid.resize(r, ResizeEdge.TOP_LEFT, -9, -9))
        // …and to the widget's minimum size.
        assertEquals(GridRect(1, 1, 2, 2), HomeGrid.resize(r, ResizeEdge.BOTTOM_RIGHT, -5, -5, minW = 2, minH = 2))
        assertEquals(GridRect(1, 1, 1, 1), HomeGrid.resize(r, ResizeEdge.BOTTOM_RIGHT, -5, -5))
    }

    @Test fun applyResizeRejectsOverlapAndTooSmall() {
        assertNull(HomeGrid.applyResize(items, w, GridRect(0, 1, 3, 3).copy(y = 0)))
        assertEquals(GridRect(0, 1, 5, 4), HomeGrid.applyResize(items, w, GridRect(0, 1, 5, 4))!![w])
        assertNull(HomeGrid.applyResize(items, w, GridRect(0, 1, 1, 1), minW = 2))
        assertNull(HomeGrid.applyResize(items, w, GridRect(0, 1, 6, 1)))
        assertNull(HomeGrid.applyResize(items, "nope", GridRect(4, 4)))
    }

    @Test fun snapRoundsToNearestCellAndClamps() {
        assertEquals(1 to 2, HomeGrid.snap(110f, 190f, 100f, 100f, 1, 1))
        assertEquals(2 to 2, HomeGrid.snap(160f, 249f, 100f, 100f, 1, 1))
        assertEquals((COLS - 2) to 0, HomeGrid.snap(9999f, -50f, 100f, 100f, 2, 1))
        assertEquals(0 to (ROWS - 3), HomeGrid.snap(-10f, 9999f, 100f, 100f, 1, 3))
    }

    @Test fun arrangeKeepsValidCellsAndFillsTheRest() {
        val a = HomeGrid.arrange(
            home = listOf("a", "b", "c", "d"),
            cells = mapOf("a" to GridRect(4, 5), "b" to GridRect(4, 5), "c" to GridRect(9, 9)),
            widgets = listOf(WidgetSpot(7, 2, x = 0, y = 0, cols = 2)),
        )
        assertEquals(GridRect(4, 5), a.cells["a"])
        assertEquals(GridRect(2, 0), a.cells["b"]) // collided with a
        assertEquals(GridRect(3, 0), a.cells["c"]) // out of bounds
        assertEquals(GridRect(4, 0), a.cells["d"])
        assertEquals(listOf(WidgetSpot(7, 2, 0, 0, 2)), a.widgets)
        assertTrue(a.dropped.isEmpty())
    }

    @Test fun legacyWidgetsShrinkToLeaveRoomForIcons() {
        val apps = (1..20).map { "app$it" }
        val a = HomeGrid.arrange(apps, emptyMap(), listOf(WidgetSpot(1, 5), WidgetSpot(2, 3)))
        assertTrue(a.dropped.isEmpty())
        assertEquals(20, a.cells.size)
        val rects = a.widgets.map { it.rect!! }
        assertEquals(GridRect(0, 0, 5, 1), rects[0])
        assertEquals(GridRect(0, 1, 5, 1), rects[1])
        assertEquals(GridRect(0, 2), a.cells["app1"])
    }

    @Test fun itemsThatCannotFitAreDroppedAsLastResort() {
        val apps = (1..31).map { "app$it" }
        val a = HomeGrid.arrange(apps, emptyMap(), emptyList())
        assertEquals(listOf("app31"), a.dropped)
        val b = HomeGrid.arrange(listOf("x"), emptyMap(), listOf(WidgetSpot(1, 6, 0, 0, 5), WidgetSpot(2, 1, 0, 0, 1)))
        assertEquals(listOf("x"), b.dropped)
        assertEquals(listOf(2), b.droppedWidgets)
    }

    @Test fun legacyRowsConvert() {
        assertEquals(1, HomeGrid.legacyRows(1))
        assertEquals(2, HomeGrid.legacyRows(2))
        assertEquals(4, HomeGrid.legacyRows(5))
    }

    @Test fun cellsEncodeRoundTrip() {
        val cells = mapOf("pkg/A" to GridRect(1, 2), "folder:x" to GridRect(4, 5))
        assertEquals(cells, decodeCells(encodeCells(cells)))
        assertEquals(emptyMap<String, GridRect>(), decodeCells(null))
        assertEquals(emptyMap<String, GridRect>(), decodeCells("not json"))
    }
}
