package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import androidx.compose.ui.geometry.Offset
import com.arc.launcher.data.WidgetOption
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.Config(qualifiers = "w360dp-h760dp")
class EditModeScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)
    private var previewed = 0

    private fun show(store: WidgetStore = WidgetStore(), widgets: FakeWidgets = FakeWidgets()): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = widgets)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false,
                widgetPreview = { previewed++; null })
        }
        return vm
    }

    private fun homeStore() = WidgetStore().apply {
        saved = HomeLayout(home = listOf(apps[1].key, apps[3].key), dock = listOf(apps[5].key))
    }

    @Test fun removeIconsInEditModeThenDone() {
        val store = homeStore()
        val vm = show(store)
        vm.onEvent(LauncherEvent.EnterEditMode)
        rule.onNodeWithTag("edit_hint").assertIsDisplayed()
        rule.onNodeWithTag("remove_Camera").performClick()
        assertEquals(listOf(apps[3].key), store.saved!!.home)
        rule.onNodeWithTag("remove_dock_Phone").performClick()
        assertTrue(store.saved!!.dock.isEmpty())
        // Tapping an icon in edit mode doesn't open it.
        rule.onNodeWithTag("app_Gmail").performClick()
        assertTrue(vm.state.value.recents.isEmpty())
        rule.onNodeWithTag("edit_done").performClick()
        assertFalse(vm.state.value.editMode)
        rule.onNodeWithTag("remove_Gmail").assertDoesNotExist()
        rule.onNodeWithTag("open_drawer").assertIsDisplayed()
    }

    @Test fun homeGesturesAreOffWhileEditing() {
        val vm = show(homeStore())
        vm.onEvent(LauncherEvent.EnterEditMode)
        rule.onNodeWithTag("home").performTouchInput { swipeUp() }
        assertFalse(vm.state.value.drawerOpen)
        assertTrue(vm.state.value.editMode)
    }

    private fun cellSize(): Pair<Float, Float> {
        val g = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot
        return g.width / HomeGrid.COLS to g.height / HomeGrid.ROWS
    }

    private fun cellCentre(x: Int, y: Int): Offset {
        val g = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot
        val (cw, ch) = cellSize()
        return Offset(g.left + cw * (x + 0.5f), g.top + ch * (y + 0.5f))
    }

    @Test fun editModeDragMovesIconToEmptyCellWithoutLongPress() {
        val store = homeStore()
        val vm = show(store)
        vm.onEvent(LauncherEvent.EnterEditMode)
        val from = rule.onNodeWithTag("app_Camera").fetchSemanticsNode().boundsInRoot.center
        val to = cellCentre(2, 3)
        rule.onNodeWithTag("app_Camera").performTouchInput {
            down(center)
            repeat(8) { i -> moveTo(center + (to - from) * ((i + 1) / 8f)) }
        }
        rule.onNodeWithTag("cell_drop_preview").assertExists()
        rule.onNodeWithTag("app_Camera").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(GridRect(2, 3), store.saved!!.cells[apps[1].key])
        assertTrue(vm.state.value.editMode)
        rule.onNodeWithTag("cell_drop_preview").assertDoesNotExist()
        assertTrue(vm.state.value.recents.isEmpty()) // not launched
    }

    @Test fun droppingIconOnWidgetSnapsBack() {
        val store = homeStore().apply { widgets = listOf(WidgetSpot(1, 2, x = 0, y = 3, cols = 5)) }
        val vm = show(store)
        vm.onEvent(LauncherEvent.EnterEditMode)
        val before = vm.state.value.layout.cells[apps[1].key]
        val from = rule.onNodeWithTag("app_Camera").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithTag("app_Camera").performTouchInput {
            down(center)
            repeat(8) { i -> moveTo(center + (cellCentre(2, 4) - from) * ((i + 1) / 8f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(before, vm.state.value.layout.cells[apps[1].key])
    }

    @Test fun widgetResizesByHandleAndMovesByDrag() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 1, x = 0, y = 0, cols = 2)))
        val vm = show(store)
        vm.onEvent(LauncherEvent.EnterEditMode)
        rule.onNodeWithTag("widget_up").assertDoesNotExist() // old control strip is gone
        val (cw, ch) = cellSize()
        rule.onNodeWithTag("resize_1").performTouchInput {
            down(center)
            repeat(6) { i -> moveTo(center + Offset(cw * 2, ch) * ((i + 1) / 6f)) }
        }
        rule.onNodeWithTag("cell_drop_preview").assertExists()
        rule.onNodeWithTag("resize_1").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(GridRect(0, 0, 4, 2), store.widgets.single().rect)

        // Drag the widget itself down two rows.
        rule.onNodeWithTag("widget_frame_1").performTouchInput {
            down(center)
            repeat(6) { i -> moveTo(center + Offset(0f, ch * 2) * ((i + 1) / 6f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(GridRect(0, 2, 4, 2), vm.state.value.widgets.single().rect)

        // The left edge can't be dragged past the grid.
        rule.onNodeWithTag("resize_1_left").performTouchInput {
            down(center)
            repeat(6) { i -> moveTo(center + Offset(-cw * 3, 0f) * ((i + 1) / 6f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(GridRect(0, 2, 4, 2), store.widgets.single().rect)
    }

    @Test fun widgetRemoveButtonInEditMode() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 1, 0, 0, 2), WidgetSpot(2, 2, 0, 1, 5)))
        val vm = show(store)
        vm.onEvent(LauncherEvent.EnterEditMode)
        rule.onNodeWithTag("widget_remove_2").performClick()
        assertEquals(listOf(1), vm.state.value.widgets.map { it.id })
        assertEquals(listOf(1), store.widgets.map { it.id })
        rule.onNodeWithTag("widget_2").assertDoesNotExist()
        rule.onNodeWithTag("edit_done").performClick()
        rule.onNodeWithTag("resize_1").assertDoesNotExist()
    }

    @Test fun addedWidgetTakesFirstFreeSpot() {
        val store = homeStore() // Camera (0,0), Gmail (1,0)
        val vm = show(store)
        vm.onEvent(LauncherEvent.AddWidget(42, rows = 2, cols = 3))
        rule.onNodeWithTag("widget_42").assertIsDisplayed()
        assertEquals(GridRect(2, 0, 3, 2), vm.state.value.widgets.single().rect)
        vm.onEvent(LauncherEvent.AddWidget(43, rows = 2, cols = 5))
        assertEquals(GridRect(0, 2, 5, 2), vm.state.value.widgets[1].rect)
    }

    @Test fun pullingDownAtTopClosesDrawer() {
        val vm = show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("drawer_grid").performTouchInput { swipeDown() }
        rule.waitForIdle()
        assertFalse(vm.state.value.drawerOpen)
    }

    @Test fun drawerMenuHasEditHome() {
        val vm = show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("drawer_menu").performClick()
        rule.onNodeWithTag("menu_edit_home").performClick()
        assertTrue(vm.state.value.editMode)
        assertFalse(vm.state.value.drawerOpen)
    }

    @Test fun widgetPickerShowsPreviewCards() {
        val opts = listOf(WidgetOption("pkg.clock/.A", "Alarm", "Clock", 1), WidgetOption("pkg.clock/.B", "Stopwatch", "Clock", 3, cols = 5))
        show(widgets = FakeWidgets(opts)).onEvent(LauncherEvent.OpenWidgetPicker)
        rule.onNodeWithTag("widget_list").performScrollToNode(androidx.compose.ui.test.hasTestTag("widget_option_Stopwatch"))
        rule.onNodeWithText("Clock").assertIsDisplayed()
        rule.onNodeWithTag("widget_option_Stopwatch").assertIsDisplayed()
        rule.onNodeWithText("5 × 3").assertIsDisplayed()
        rule.waitForIdle()
        assertEquals(2, previewed)
    }
}
