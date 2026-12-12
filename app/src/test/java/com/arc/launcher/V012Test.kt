package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.GridSize
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** v0.12: grid size setting, optional clock, long-press-drag for widgets outside edit mode. */
@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.Config(qualifiers = "w360dp-h760dp")
class V012Test {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)

    private fun vm(store: WidgetStore) =
        LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = FakeWidgets()).also { it.refresh() }

    private fun show(store: WidgetStore, showClock: Boolean = true): LauncherViewModel {
        val vm = vm(store)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = showClock)
        }
        return vm
    }

    @Test fun appearanceDefaultsAndRoundTrip() {
        val d = Appearance()
        assertEquals(GridSize.G6X8, d.gridSize)
        assertFalse(d.homeClock)
        val a = Appearance(gridSize = GridSize.G7X10, homeClock = true)
        assertEquals(a, Appearance.decode(a.encode()))
        assertEquals(GridSize.G6X8, Appearance.decode(mapOf("grid" to "bogus")).gridSize)
        assertEquals("6 × 8", GridSize.G6X8.title)
    }

    @Test fun changingGridSizeReconfiguresAndKeepsItemsOnGrid() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 2, x = 0, y = 0, cols = 5))).apply {
            appearance = Appearance(gridSize = GridSize.G7X10)
            saved = HomeLayout(home = listOf(apps[0].key, apps[1].key), cells = mapOf(apps[0].key to GridRect(6, 9), apps[1].key to GridRect(0, 2)))
        }
        val vm = vm(store)
        assertEquals(7, HomeGrid.COLS)
        assertEquals(GridRect(6, 9), vm.state.value.layout.cells[apps[0].key])

        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(gridSize = GridSize.G5X6)))
        assertEquals(5 to 6, HomeGrid.COLS to HomeGrid.ROWS)
        assertEquals(GridSize.G5X6, store.appearance.gridSize)
        val cells = vm.state.value.layout.cells
        // The icon that was off the smaller grid gets a free cell; the one that still fits stays.
        assertTrue(cells.getValue(apps[0].key).let { HomeGrid.inBounds(it) })
        assertEquals(GridRect(0, 2), cells[apps[1].key])
        assertEquals(GridRect(0, 0, 5, 2), vm.state.value.widgets.single().rect)
    }

    @Test fun clockIsOffByDefaultAndCanBeTurnedOn() {
        val store = WidgetStore()
        val vm = show(store)
        rule.onNodeWithTag("clock").assertDoesNotExist()
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(homeClock = true)))
        rule.onNodeWithTag("clock").assertIsDisplayed()
    }

    @Test fun settingsCycleGridAndToggleClock() {
        val vm = show(WidgetStore(), showClock = false)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("look_grid").performScrollTo().performClick()
        rule.onNodeWithTag("look_grid_G5X7").performClick()
        assertEquals(GridSize.G5X7, vm.state.value.appearance.gridSize) // WidgetStore starts at 5x6
        rule.onNodeWithTag("look_clock").performScrollTo().performClick()
        assertTrue(vm.state.value.appearance.homeClock)
    }

    private fun cellSize(): Pair<Float, Float> {
        val g = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot
        return g.width / HomeGrid.COLS to g.height / HomeGrid.ROWS
    }

    @Test fun longPressDragMovesWidgetWithoutEditMode() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 1, x = 0, y = 0, cols = 2)))
        val vm = show(store, showClock = false)
        assertFalse(vm.state.value.editMode)
        val (_, ch) = cellSize()
        rule.onNodeWithTag("widget_1").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(6) { i -> moveTo(center + Offset(0f, ch * 2) * ((i + 1) / 6f)) }
        }
        rule.onNodeWithTag("cell_drop_preview").assertExists()
        rule.onNodeWithTag("widget_1").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(GridRect(0, 2, 2, 1), store.widgets.single().rect)
        assertFalse(vm.state.value.editMode)
        rule.onNodeWithTag("widget_edit").assertDoesNotExist() // no menu after a drag
    }

    @Test fun longPressReleaseOpensWidgetMenuAndQuickMoveDoesNothing() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 1, x = 0, y = 0, cols = 2)))
        show(store, showClock = false)
        val (_, ch) = cellSize()
        // A quick swipe (no hold) is left to the widget / home gestures: nothing moves.
        rule.onNodeWithTag("widget_1").performTouchInput {
            down(center)
            repeat(4) { i -> moveTo(center + Offset(0f, ch * 2) * ((i + 1) / 4f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(GridRect(0, 0, 2, 1), store.widgets.single().rect)
        // Hold and release → menu.
        rule.onNodeWithTag("widget_1").performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            up()
        }
        rule.onNodeWithTag("widget_edit").assertIsDisplayed()
    }
}
