package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.GridSize
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.Widgets
import com.arc.launcher.data.decodeCells
import com.arc.launcher.data.encodeCells
import com.arc.launcher.ui.EDGE_HOLD_MS
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** v0.13: multiple home pages. */
@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.Config(qualifiers = "w360dp-h760dp")
class HomePagesTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)

    private fun vm(store: WidgetStore) =
        LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = FakeWidgets()).also { it.refresh() }

    private fun show(store: WidgetStore): LauncherViewModel {
        val vm = vm(store)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        return vm
    }

    /** Camera on page 0, Gmail on page 1, a widget on page 1. */
    private fun twoPages() = WidgetStore(widgets = listOf(WidgetSpot(7, 1, x = 0, y = 2, cols = 2, page = 1))).apply {
        saved = HomeLayout(
            home = listOf(apps[1].key, apps[3].key),
            cells = mapOf(apps[1].key to GridRect(0, 0), apps[3].key to GridRect(1, 1, page = 1)),
            pages = 2,
        )
    }

    @Test fun pagesSurviveEncoding() {
        val cells = mapOf("a" to GridRect(1, 2), "b" to GridRect(3, 4, page = 2))
        assertEquals(cells, decodeCells(encodeCells(cells)))
        val ws = listOf(WidgetSpot(1, 2, 0, 0, 3), WidgetSpot(2, 1, 1, 1, 2, page = 3))
        assertEquals(ws, Widgets.decode(Widgets.encode(ws)))
        // Old (single page) data still reads as page 0.
        assertEquals(GridRect(0, 0), decodeCells("""{"a":[0,0]}""")["a"])
    }

    @Test fun gridPlacementIsPerPage() {
        HomeGrid.configure(GridSize.G5X6); HomeGrid.setPages(2)
        val items = mapOf("a" to GridRect(0, 0), "w" to GridRect(0, 0, 5, 6, page = 1))
        // Same cell on another page doesn't overlap.
        assertTrue(HomeGrid.canPlace(items, GridRect(0, 0, page = 1).copy(page = 0).copy(x = 1)))
        assertFalse(HomeGrid.canPlace(items, GridRect(2, 2, page = 1)))
        assertTrue(HomeGrid.canPlace(mapOf("a" to GridRect(0, 0)), GridRect(0, 0, page = 1)))
        assertFalse(HomeGrid.inBounds(GridRect(0, 0, page = 2)))
        assertEquals(GridRect(1, 0), HomeGrid.findFreeSpot(items, 1, 1, startPage = 1))
        assertNull(HomeGrid.findFreeSpot(items, 1, 1, startPage = 1, onlyPage = true))
        assertEquals(listOf(1, 2, 0), run { HomeGrid.setPages(3); HomeGrid.pageOrder(1) })
        assertEquals(mapOf("a" to GridRect(0, 0)), HomeGrid.removePage(items, 1))
        assertEquals(mapOf("w" to GridRect(0, 0, 5, 6)), HomeGrid.removePage(items, 0))
        HomeGrid.setPages(1)
    }

    @Test fun addMoveAndRemovePages() {
        val store = twoPages()
        val vm = vm(store)
        assertEquals(2, vm.state.value.layout.pages)
        vm.onEvent(LauncherEvent.AddPage)
        assertEquals(3, store.saved!!.pages)
        assertEquals(2, vm.state.value.homePage)

        // Camera moves to the new third page.
        vm.onEvent(LauncherEvent.MoveToPage(apps[1].key, 2))
        assertEquals(GridRect(0, 0, page = 2), store.saved!!.cells[apps[1].key])
        // Moving past the last page adds one.
        vm.onEvent(LauncherEvent.MoveToPage(apps[1].key, 3))
        assertEquals(4, vm.state.value.layout.pages)
        assertEquals(3, vm.state.value.homePage)

        // Removing page 1 sends Gmail back to the drawer, deletes the widget and shifts later pages down.
        vm.onEvent(LauncherEvent.RemovePage(1))
        val l = vm.state.value.layout
        assertEquals(3, l.pages)
        assertFalse(l.isOnHome(apps[3].key))
        assertTrue(vm.state.value.widgets.isEmpty())
        assertEquals(GridRect(0, 0, page = 2), l.cells[apps[1].key])
        assertEquals(2, vm.state.value.homePage)
    }

    @Test fun pinningGoesToTheCurrentPage() {
        val store = twoPages()
        val vm = vm(store)
        vm.onEvent(LauncherEvent.SetHomePage(1))
        vm.onEvent(LauncherEvent.PinHome(apps[4]))
        assertEquals(1, store.saved!!.cells.getValue(apps[4].key).page)
        vm.onEvent(LauncherEvent.SetHomePage(5))
        assertEquals(1, vm.state.value.homePage) // clamped
    }

    @Test fun pagerShowsDotsAndSwipesBetweenPages() {
        val vm = show(twoPages())
        rule.onNodeWithTag("page_dots").assertIsDisplayed()
        rule.onNodeWithTag("app_Camera").assertIsDisplayed()
        rule.onNodeWithTag("home_pager").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(1, vm.state.value.homePage)
        rule.onNodeWithTag("app_Gmail").assertIsDisplayed()
        rule.onNodeWithTag("widget_7").assertIsDisplayed()
        rule.onNodeWithTag("page_dot_0").performClick()
        rule.waitForIdle()
        assertEquals(0, vm.state.value.homePage)
        rule.onNodeWithTag("app_Camera").assertIsDisplayed()
    }

    @Test fun singlePageHasNoPagerOrDots() {
        show(WidgetStore())
        rule.onNodeWithTag("home_pager").assertDoesNotExist()
        rule.onNodeWithTag("page_dots").assertDoesNotExist()
    }

    @Test fun editBarAddsAndRemovesPages() {
        val vm = show(WidgetStore())
        vm.onEvent(LauncherEvent.EnterEditMode)
        rule.onNodeWithTag("edit_add_page").performClick()
        rule.waitForIdle()
        assertEquals(2, vm.state.value.layout.pages)
        assertEquals(1, vm.state.value.homePage)
        // The new page is empty, so it goes without asking.
        rule.onNodeWithTag("remove_page").performClick()
        rule.waitForIdle()
        assertEquals(1, vm.state.value.layout.pages)
    }

    @Test fun removingAPageWithItemsAsksFirst() {
        val vm = show(twoPages())
        vm.onEvent(LauncherEvent.EnterEditMode)
        rule.onNodeWithTag("remove_page").performClick() // page 0 holds Camera
        rule.onNodeWithTag("confirm_remove_page").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(1, vm.state.value.layout.pages)
        assertFalse(vm.state.value.layout.isOnHome(apps[1].key))
        assertTrue(vm.state.value.layout.isOnHome(apps[3].key))
    }

    @Test fun holdingADraggedIconAtTheEdgeMovesItToTheNextPage() {
        val store = WidgetStore().apply {
            saved = HomeLayout(home = listOf(apps[1].key), cells = mapOf(apps[1].key to GridRect(0, 0)))
        }
        val vm = show(store)
        vm.onEvent(LauncherEvent.EnterEditMode)
        val width = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot.width
        rule.onNodeWithTag("app_Camera").performTouchInput {
            down(center)
            repeat(8) { i -> moveTo(center + Offset(width, 0f) * ((i + 1) / 8f)) }
        }
        rule.onNodeWithTag("page_edge").assertExists()
        rule.mainClock.advanceTimeBy(EDGE_HOLD_MS + 200)
        rule.waitForIdle()
        assertEquals(2, vm.state.value.layout.pages)
        assertEquals(1, store.saved!!.cells.getValue(apps[1].key).page)
    }

    @Test fun slightlyDiagonalSwipeUpOnPagedHomeOpensDrawer() {
        val vm = show(twoPages())
        rule.onNodeWithTag("home_pager").performTouchInput {
            down(center)
            repeat(12) { i -> moveTo(center + Offset(60f, -500f) * ((i + 1) / 12f)) }
            up()
        }
        rule.waitForIdle()
        assertTrue(vm.state.value.drawerOpen)
        assertEquals(0, vm.state.value.homePage)
    }

    @Test fun steepDiagonalSwipeUpNeverChangesThePage() {
        // Goes nearly as far sideways as up: before v0.15 the page swiper took this.
        val vm = show(twoPages())
        rule.onNodeWithTag("home_pager").performTouchInput {
            down(center)
            repeat(12) { i -> moveTo(center + Offset(-330f, -420f) * ((i + 1) / 12f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(0, vm.state.value.homePage)
        assertTrue(vm.state.value.drawerOpen)
    }

    @Test fun sidewaysSwipeWithSomeLiftChangesPageButDoesNotOpenDrawer() {
        val vm = show(twoPages())
        rule.onNodeWithTag("home_pager").performTouchInput {
            down(center)
            repeat(10) { i -> moveTo(center + Offset(-500f, -160f) * ((i + 1) / 10f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(1, vm.state.value.homePage)
        assertFalse(vm.state.value.drawerOpen)
    }

    @Test fun pageSwipeRules() {
        assertEquals(null, com.arc.launcher.ui.isPageSwipe(5f, -5f, 8f))
        assertEquals(true, com.arc.launcher.ui.isPageSwipe(20f, -10f, 8f))
        assertEquals(false, com.arc.launcher.ui.isPageSwipe(12f, -12f, 8f))
        assertEquals(false, com.arc.launcher.ui.isPageSwipe(3f, -20f, 8f))
        assertEquals(1, com.arc.launcher.ui.settlePage(0, 0.2f, -900f, 400f, 3)) // flick left
        assertEquals(0, com.arc.launcher.ui.settlePage(0, 0.3f, 0f, 400f, 3)) // slow, not far enough
        assertEquals(1, com.arc.launcher.ui.settlePage(0, 0.6f, 0f, 400f, 3))
        assertEquals(0, com.arc.launcher.ui.settlePage(0, -0.2f, 900f, 400f, 3)) // can't go before the first
    }
}
