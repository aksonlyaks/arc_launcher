package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.DrawerSort
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.IconSize
import com.arc.launcher.data.LaunchStat
import com.arc.launcher.data.LaunchStats
import com.arc.launcher.data.SystemUsage
import com.arc.launcher.data.UsageInfo
import com.arc.launcher.data.UsageSource
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** v0.14: drag from the drawer to Home, drawer sort / icon size, Details view. */
@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.Config(qualifiers = "w360dp-h760dp")
class DrawerV014Test {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)
    private val hour = TimeUnit.HOURS.toMillis(1)
    private val now = 1_000L * hour

    private class FakeUsage(var access: Boolean, val data: Map<String, SystemUsage>) : UsageSource {
        override fun hasAccess() = access
        override fun load(packages: Collection<String>) = data.filterKeys { it in packages }
    }

    private val usage = FakeUsage(
        access = false,
        data = mapOf(
            "pkg.chrome" to SystemUsage(installed = 5, lastUsed = now - 2 * hour, todayMs = 25 * 60_000L, weekMs = 190 * 60_000L, sizeBytes = 120L shl 20),
            "pkg.maps" to SystemUsage(installed = 9),
            "pkg.gmail" to SystemUsage(installed = 1, lastUsed = now - 30 * 60_000L),
        ),
    )

    private fun vm(store: WidgetStore) = LauncherViewModel(
        FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = FakeWidgets(), usageSource = usage, now = { now },
    ).also { it.refresh() }

    private fun show(store: WidgetStore): LauncherViewModel {
        val vm = vm(store)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
        }
        return vm
    }

    private val events = mutableListOf<LauncherEvent>()
    private fun key(label: String) = apps.first { it.label == label }.key
    private fun app(label: String): AppInfo = apps.first { it.label == label }

    @Test fun launchStatsRecordAndEncode() {
        var s = LaunchStats.record(emptyMap(), "a", 10)
        s = LaunchStats.record(s, "a", 20)
        s = LaunchStats.record(s, "b", 15)
        assertEquals(LaunchStat(2, 20), s["a"])
        assertEquals(s, LaunchStats.decode(LaunchStats.encode(s)))
        assertTrue(LaunchStats.decode("junk\nx\t1").isEmpty())
    }

    @Test fun sortOrders() {
        val launches = mapOf(key("Maps") to LaunchStat(5, now - 5 * hour), key("Camera") to LaunchStat(2, now - hour))
        val sys = usage.data
        fun names(s: DrawerSort) = UsageInfo.sort(apps, s, launches, sys).map { it.label }
        assertEquals(apps.map { it.label }, names(DrawerSort.NAME))
        assertEquals(listOf("Maps", "Camera", "Chrome"), names(DrawerSort.MOST_USED).take(3))
        assertEquals(listOf("Gmail", "Camera", "Chrome", "Maps"), names(DrawerSort.RECENT).take(4))
        assertEquals(listOf("Maps", "Chrome", "Gmail"), names(DrawerSort.INSTALLED).take(3))
    }

    @Test fun detailLines() {
        val launches = mapOf(key("Chrome") to LaunchStat(1, now - 3 * hour))
        assertEquals(listOf("Last used 2 h ago"), UsageInfo.lines(app("Chrome"), launches, usage.data, false, now))
        assertEquals(
            listOf("Last used 2 h ago", "Screen time 25m today · 3h 10m this week · 120 MB"),
            UsageInfo.lines(app("Chrome"), launches, usage.data, true, now),
        )
        assertEquals("Last used never", UsageInfo.lines(app("Phone"), emptyMap(), emptyMap(), false, now).single())
        assertEquals("yesterday", UsageInfo.ago(now - 30 * hour, now))
        assertEquals("1.5 GB", UsageInfo.size(3L shl 29))
    }

    @Test fun launchesAreCountedAndSaved() {
        val store = WidgetStore()
        val vm = vm(store)
        vm.recordLaunch(app("Maps"))
        vm.recordLaunch(app("Maps"))
        assertEquals(LaunchStat(2, now), vm.state.value.launches[key("Maps")])
        assertEquals(2, store.usage[key("Maps")]?.count)
    }

    @Test fun placeOnHomeUsesTheCellOrTheNearestFreeOne() {
        val store = WidgetStore().apply { saved = HomeLayout(home = listOf(key("Camera")), cells = mapOf(key("Camera") to GridRect(2, 3))) }
        val vm = vm(store)
        vm.onEvent(LauncherEvent.PlaceOnHome(app("Maps"), 0, 4, 1))
        assertEquals(GridRect(4, 1), store.saved!!.cells[key("Maps")])
        // Occupied → first free spot instead.
        vm.onEvent(LauncherEvent.PlaceOnHome(app("Gmail"), 0, 2, 3))
        assertEquals(GridRect(0, 0), store.saved!!.cells[key("Gmail")])
        // Already on Home → it moves.
        vm.onEvent(LauncherEvent.PlaceOnHome(app("Camera"), 0, 0, 5))
        assertEquals(GridRect(0, 5), store.saved!!.cells[key("Camera")])
        assertEquals(3, store.saved!!.home.size)
    }

    @Test fun drawerMenuSortsAndResizes() {
        val store = WidgetStore()
        val vm = show(store)
        vm.recordLaunch(app("Phone"))
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("drawer_sort").performScrollTo().performClick()
        rule.onNodeWithTag("drawer_sort_MOST_USED").performClick()
        assertEquals(DrawerSort.MOST_USED, vm.state.value.prefs.sort)
        assertEquals(DrawerSort.MOST_USED, store.prefs.sort)
        rule.onNodeWithTag("section_C").assertDoesNotExist() // no A–Z headers
        assertEquals("Phone", vm.state.value.sortedApps.first().label)
        rule.onNodeWithTag("drawer_icons").performScrollTo().performClick()
        rule.onNodeWithTag("drawer_icons_LARGE").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(IconSize.LARGE, vm.state.value.prefs.iconSize)
        rule.onNodeWithTag("close_settings").performScrollTo().performClick()
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.onNodeWithTag("drawer_grid").assertIsDisplayed()
    }

    @Test fun detailsViewShowsUsageAndAsksForAccess() {
        val vm = show(WidgetStore())
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("drawer_view").performScrollTo().performClick()
        rule.onNodeWithTag("drawer_view_DETAILS").performClick()
        rule.mainClock.advanceTimeBy(500) // let the dropdown finish closing
        rule.onNodeWithTag("close_settings").performScrollTo().performClick()
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.onNodeWithTag("drawer_details").assertIsDisplayed()
        rule.onNodeWithText("Last used 30 min ago").assertIsDisplayed() // Gmail, from Android
        rule.onNodeWithTag("usage_access").performClick()
        assertTrue(events.toString(), LauncherEvent.RequestUsageAccess in events)
        // Access granted → banner goes, screen time shows.
        usage.access = true
        vm.onEvent(LauncherEvent.RefreshUsage)
        rule.onNodeWithTag("usage_banner").assertDoesNotExist()
        rule.onNodeWithText("Screen time 25m today · 3h 10m this week · 120 MB").assertExists()
    }

    @Test fun longPressThenDragFromDrawerPlacesAppOnHome() {
        val store = WidgetStore().apply { saved = HomeLayout(home = listOf(key("Camera")), cells = mapOf(key("Camera") to GridRect(0, 0))) }
        val vm = show(store)
        val g = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot
        val cw = g.width / HomeGrid.COLS
        val ch = g.height / HomeGrid.ROWS
        val target = Offset(g.left + cw * 3.5f, g.top + ch * 2.5f) // cell (3, 2)
        vm.onEvent(LauncherEvent.OpenDrawer)
        val node = rule.onNodeWithTag("app_Maps")
        val start = node.fetchSemanticsNode().boundsInRoot
        node.performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            val local = target - start.topLeft
            repeat(10) { i -> moveTo(center + (local - center) * ((i + 1) / 10f)) }
        }
        rule.waitForIdle()
        assertFalse(vm.state.value.drawerOpen)
        rule.onNodeWithTag("drag_ghost").assertExists()
        rule.onNodeWithTag("cell_drop_preview").assertExists()
        rule.onNodeWithTag("launcher_root").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(GridRect(3, 2), store.saved!!.cells[key("Maps")])
        rule.onNodeWithTag("drag_ghost").assertDoesNotExist()
    }

    @Test fun longPressWithoutMovingStillShowsTheMenu() {
        val vm = show(WidgetStore())
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.onNodeWithTag("app_Maps").performTouchInput { longClick() }
        rule.onNodeWithText("Pin to Home").assertIsDisplayed()
        assertTrue(vm.state.value.drawerOpen)
    }
}
