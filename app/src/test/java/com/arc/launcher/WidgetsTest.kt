package com.arc.launcher

import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.RecentApps
import com.arc.launcher.data.WidgetOption
import com.arc.launcher.data.WidgetSource
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.Widgets
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import org.junit.Test

class FakeWidgets(var opts: List<WidgetOption> = emptyList(), var gone: Set<Int> = emptySet()) : WidgetSource {
    override fun options() = opts
    override fun exists(id: Int) = id !in gone
}

class WidgetStore(var widgets: List<WidgetSpot> = emptyList(), var recents: List<String> = emptyList()) :
    com.arc.launcher.data.LayoutStore {
    var saved: HomeLayout? = HomeLayout()
    override fun load() = saved
    override fun save(layout: HomeLayout) { saved = layout }
    override fun loadWidgets() = widgets
    override fun saveWidgets(widgets: List<WidgetSpot>) { this.widgets = widgets }
    override fun loadRecents() = recents
    override fun saveRecents(recents: List<String>) { this.recents = recents }
    /** These tests were written for the 5x6 grid. */
    var appearance = com.arc.launcher.data.Appearance(gridSize = com.arc.launcher.data.GridSize.G5X6)
    /** Older tests predate the usage lists. */
    var prefs = NO_LISTS
    override fun loadPrefs() = prefs
    override fun savePrefs(prefs: com.arc.launcher.data.DrawerPrefs) { this.prefs = prefs }
    var usage: Map<String, com.arc.launcher.data.LaunchStat> = emptyMap()
    override fun loadUsage() = usage
    override fun saveUsage(usage: Map<String, com.arc.launcher.data.LaunchStat>) { this.usage = usage }
    override fun loadAppearance() = appearance
    override fun saveAppearance(appearance: com.arc.launcher.data.Appearance) { this.appearance = appearance }
}

@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class WidgetsTest {
    @Test fun encodeDecodeRoundTrip() {
        val list = listOf(WidgetSpot(7, 2), WidgetSpot(12, 4, x = 1, y = 2, cols = 3))
        assertEquals(list, Widgets.decode(Widgets.encode(list)))
        assertEquals(WidgetSpot(5, 3), Widgets.decode("5:3").single()) // v0.10 format: not placed yet
        assertEquals(emptyList<WidgetSpot>(), Widgets.decode(null))
        assertEquals(listOf(WidgetSpot(3, 2), WidgetSpot(4, Widgets.MAX_ROWS)), Widgets.decode("3,bad,4:99,3:1"))
    }

    @Test fun cellsFromProviderSize() {
        assertEquals(1, HomeGrid.cellsForDp(40, HomeGrid.ROWS))
        assertEquals(2, HomeGrid.cellsForDp(110, HomeGrid.ROWS))
        assertEquals(4, HomeGrid.cellsForDp(250, HomeGrid.COLS))
        assertEquals(HomeGrid.ROWS, HomeGrid.cellsForDp(2000, HomeGrid.ROWS))
        assertEquals(1, HomeGrid.cellsForDp(0, HomeGrid.ROWS))
    }

    @Test fun addAndRemove() {
        val list = listOf(WidgetSpot(1, 1), WidgetSpot(2, 2), WidgetSpot(3, 3))
        assertEquals(listOf(1, 3), Widgets.remove(list, 2).map { it.id })
        assertEquals(list, Widgets.add(list, WidgetSpot(2, 5)))
        assertEquals(Widgets.MAX_ROWS, Widgets.add(emptyList(), WidgetSpot(9, 99)).single().rows)
    }

    @Test fun recentsNewestFirstWithoutDuplicates() {
        var r = emptyList<String>()
        listOf("a", "b", "c", "a").forEach { r = RecentApps.record(r, it) }
        assertEquals(listOf("a", "c", "b"), r)
        repeat(30) { r = RecentApps.record(r, "x$it") }
        assertEquals(RecentApps.KEEP, r.size)
        assertEquals(r, RecentApps.decode(RecentApps.encode(r)))
    }

    private fun vm(store: WidgetStore, widgets: FakeWidgets = FakeWidgets(), apps: List<String> = listOf("Camera", "Maps", "Phone", "Gmail", "Notes", "Clock", "Files")) =
        LauncherViewModel(FakeAppSource(apps.map(::fakeApp)), store, Dispatchers.Unconfined, widgetSource = widgets).also { it.refresh() }

    @Test fun widgetLifecycleIsSaved() {
        val store = WidgetStore()
        store.saved = HomeLayout(home = listOf("Camera", "Maps", "Phone", "Gmail", "Notes", "Clock", "Files").map { fakeApp(it).key })
        val vm = vm(store)
        // 7 apps fill row 0 and two cells of row 1.
        vm.onEvent(LauncherEvent.AddWidget(5, rows = 2, cols = 4))
        assertEquals(WidgetSpot(5, 2, x = 0, y = 2, cols = 4), store.widgets.single())
        vm.onEvent(LauncherEvent.AddWidget(9, rows = 1, cols = 2))
        assertEquals(GridRect(2, 1, 2, 1), vm.state.value.widgets[1].rect)
        vm.onEvent(LauncherEvent.ResizeWidget(5, GridRect(0, 2, 5, 3)))
        vm.onEvent(LauncherEvent.MoveItem(HomeGrid.widgetKey(9), 0, 5))
        assertEquals(listOf(WidgetSpot(5, 3, 0, 2, 5), WidgetSpot(9, 1, 0, 5, 2)), store.widgets)
        // Overlapping resize is rejected.
        vm.onEvent(LauncherEvent.ResizeWidget(9, GridRect(0, 4, 2, 2)))
        assertEquals(GridRect(0, 5, 2, 1), vm.state.value.widgets[1].rect)
        vm.onEvent(LauncherEvent.RemoveWidget(9))
        assertEquals(listOf(WidgetSpot(5, 3, 0, 2, 5)), vm.state.value.widgets)
        assertEquals(listOf(WidgetSpot(5, 3, 0, 2, 5)), store.widgets)
    }

    @Test fun addWidgetWhenHomeIsFullAddsAPage() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 6, 0, 0, 5)))
        val vm = vm(store, apps = emptyList())
        assertFalse(vm.state.value.homeHasRoom)
        assertTrue(vm.addWidget(2, 1, 1))
        assertEquals(2, vm.state.value.layout.pages)
        assertEquals(1, vm.state.value.homePage)
        assertEquals(com.arc.launcher.data.GridRect(0, 0, 1, 1, page = 1), store.widgets.single { it.id == 2 }.rect)
    }

    @Test fun legacyWidgetsMigrateToTopAndPushIconsDown() {
        val apps = listOf("Camera", "Maps", "Phone", "Gmail", "Notes", "Clock", "Files")
        val store = WidgetStore(widgets = listOf(WidgetSpot(3, 2), WidgetSpot(4, 1)))
        store.saved = HomeLayout(home = apps.map { fakeApp(it).key })
        val vm = vm(store, apps = apps)
        val s = vm.state.value
        assertEquals(listOf(GridRect(0, 0, 5, 2), GridRect(0, 2, 5, 1)), s.widgets.map { it.rect })
        assertEquals(GridRect(0, 3), s.layout.cells[fakeApp("Camera").key])
        assertEquals(GridRect(1, 4), s.layout.cells[fakeApp("Files").key])
        assertEquals(apps.size, s.homeItems.size)
        assertEquals(s.widgets, store.widgets)
        assertEquals(s.layout, store.saved)
    }

    @Test fun widgetsOfUninstalledAppsAreDropped() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1), WidgetSpot(2)))
        val vm = vm(store, FakeWidgets(gone = setOf(1)))
        assertEquals(listOf(2), vm.state.value.widgets.map { it.id })
    }

    @Test fun pickerOpensWithOptionsAndClosesOnPick() {
        val opt = WidgetOption("pkg.clock/.W", "Clock", "Clock", 2)
        val vm = vm(WidgetStore(), FakeWidgets(listOf(opt)))
        vm.onEvent(LauncherEvent.OpenDrawer)
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        assertEquals(listOf(opt), vm.state.value.widgetOptions!!.filter { it.appLabel != "Arc" })
        assertTrue(!vm.state.value.drawerOpen)
        vm.onEvent(LauncherEvent.PickWidget(opt))
        assertNull(vm.state.value.widgetOptions)
    }

    @Test fun recentAppsSkipHiddenAndUninstalled() {
        val store = WidgetStore(recents = listOf("pkg.gone/Main"))
        val vm = vm(store)
        val apps = vm.state.value.apps.associateBy { it.label }
        listOf("Camera", "Maps", "Phone", "Gmail", "Notes", "Clock").forEach { vm.onEvent(LauncherEvent.Launch(apps.getValue(it))) }
        assertEquals(listOf("Clock", "Notes", "Gmail", "Phone", "Maps"), vm.state.value.recentApps.map { it.label })
        vm.onEvent(LauncherEvent.Hide(apps.getValue("Notes")))
        assertEquals(listOf("Clock", "Gmail", "Phone", "Maps", "Camera"), vm.state.value.recentApps.map { it.label })
        assertEquals("pkg.clock/Main", store.recents.first())
    }
}
