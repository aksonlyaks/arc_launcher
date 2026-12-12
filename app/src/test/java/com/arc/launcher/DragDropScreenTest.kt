package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DragDropScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)
    private val events = mutableListOf<LauncherEvent>()

    private fun show(): LauncherViewModel {
        val layout = HomeLayout(home = apps.take(4).map { it.key })
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(layout), Dispatchers.Unconfined, newId = { "f1" })
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false)
        }
        return vm
    }

    private fun centre(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center
    private fun slotBounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** Long-press [tag], then drag by [by] (root pixels) in small steps and release. */
    private fun dragBy(tag: String, by: Offset) {
        rule.onNodeWithTag(tag).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            val steps = 10
            repeat(steps) { moveBy(by / steps.toFloat()) }
            up()
        }
        rule.waitForIdle()
    }

    @Test fun tapStillLaunches() {
        show()
        rule.onNodeWithTag("app_Gmail").performClick()
        assertEquals(LauncherEvent.Launch(fakeApp("Gmail")), events.last())
    }

    @Test fun longPressWithoutDragShowsMenu() {
        val vm = show()
        rule.onNodeWithTag("app_Maps").performTouchInput { longClick() }
        rule.onNodeWithText("Remove from Home").assertIsDisplayed().performClick()
        assertEquals(listOf("Camera", "Chrome", "Gmail"), vm.state.value.homeApps.map { it.label })
    }

    /** Centre of grid cell ([x], [y]) in root pixels. */
    private fun cellCentre(x: Int, y: Int): Offset {
        val g = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot
        val cw = g.width / HomeGrid.COLS
        val ch = g.height / HomeGrid.ROWS
        return Offset(g.left + cw * (x + 0.5f), g.top + ch * (y + 0.5f))
    }

    @Test fun dragToEmptyCellMovesIcon() {
        val vm = show()
        dragBy("app_Camera", cellCentre(3, 4) - centre("app_Camera"))
        assertEquals(GridRect(3, 4), vm.state.value.layout.cells[apps[0].key])
        assertEquals(listOf("Chrome", "Gmail", "Maps", "Camera"), vm.state.value.homeApps.map { it.label })
        assertTrue(events.any { it is LauncherEvent.MoveItem })
        rule.onNodeWithText("Remove from Home").assertDoesNotExist() // menu closed once the drag began
        rule.onNodeWithTag("cell_drop_preview").assertDoesNotExist()
    }

    @Test fun dragToEdgeOfAnotherIconSwaps() {
        val vm = show()
        val slot2 = slotBounds("slot_2")
        // Aim near the left edge of Gmail's cell, outside its merge zone.
        val target = Offset(slot2.left + slot2.width * 0.2f, slot2.center.y)
        dragBy("app_Camera", target - centre("app_Camera"))
        assertEquals(GridRect(2, 0), vm.state.value.layout.cells[apps[0].key])
        assertEquals(GridRect(0, 0), vm.state.value.layout.cells[apps[2].key])
        assertEquals(listOf("Gmail", "Chrome", "Camera", "Maps"), vm.state.value.homeApps.map { it.label })
    }

    @Test fun dropAppOnAppCreatesFolder() {
        val vm = show()
        dragBy("app_Maps", centre("slot_1") - centre("app_Maps"))
        val items = vm.state.value.homeItems
        assertEquals(3, items.size)
        val folder = items[1] as HomeItem.FolderItem
        assertEquals(listOf("Chrome", "Maps"), folder.apps.map { it.label })
        assertEquals(GridRect(1, 0), vm.state.value.layout.cells[folder.key])
        rule.onNodeWithTag("folder_Folder 1").assertIsDisplayed()
    }

    @Test fun dropAppOnFolderAddsIt() {
        val vm = show()
        dragBy("app_Maps", centre("slot_1") - centre("app_Maps"))
        dragBy("app_Gmail", centre("slot_1") - centre("app_Gmail"))
        val folder = vm.state.value.homeItems[1] as HomeItem.FolderItem
        assertEquals(listOf("Chrome", "Maps", "Gmail"), folder.apps.map { it.label })
    }

    @Test fun draggingIconDoesNotOpenDrawer() {
        val vm = show()
        dragBy("app_Maps", Offset(0f, -400f))
        assertFalse(vm.state.value.drawerOpen)
        assertTrue(events.none { it is LauncherEvent.GestureDetected })
    }

    @Test fun quickSwipeStartingOnIconStillOpensDrawer() {
        val vm = show()
        rule.onNodeWithTag("app_Maps").performTouchInput { swipeUp(startY = centerY, endY = centerY - 600f, durationMillis = 200) }
        rule.waitForIdle()
        assertTrue(vm.state.value.drawerOpen)
    }
}
