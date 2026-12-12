package com.arc.launcher

import com.arc.launcher.data.HomeLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val chrome = fakeApp("Chrome")
    private val phone = fakeApp("Phone")
    private val maps = fakeApp("Maps")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(source: FakeAppSource, store: InMemoryLayoutStore) =
        LauncherViewModel(source, store, dispatcher).also { it.refresh() }

    @Test fun firstRunSortsAppsAndSeedsDock() {
        val store = InMemoryLayoutStore()
        val vm = vm(FakeAppSource(listOf(phone, chrome, maps), dock = listOf(phone.key)), store)
        val s = vm.state.value
        assertTrue(s.loaded)
        assertEquals(listOf("Chrome", "Maps", "Phone"), s.apps.map { it.label })
        assertEquals(listOf(phone), s.dockApps)
        assertEquals(HomeLayout(dock = listOf(phone.key)), store.saved)
    }

    @Test fun savedLayoutIsRestoredAndPruned() {
        val store = InMemoryLayoutStore(HomeLayout(home = listOf(maps.key, "gone/Main"), dock = listOf(chrome.key)))
        val vm = vm(FakeAppSource(listOf(chrome, maps)), store)
        assertEquals(listOf(maps), vm.state.value.homeApps)
        assertEquals(listOf(chrome), vm.state.value.dockApps)
        assertEquals(listOf(maps.key), store.saved!!.home)
    }

    @Test fun pinEventsUpdateStateAndPersist() {
        val store = InMemoryLayoutStore(HomeLayout())
        val vm = vm(FakeAppSource(listOf(chrome, maps)), store)
        vm.onEvent(LauncherEvent.PinHome(maps))
        vm.onEvent(LauncherEvent.PinDock(chrome))
        assertEquals(listOf(maps), vm.state.value.homeApps)
        assertEquals(listOf(chrome), vm.state.value.dockApps)
        assertEquals(
            HomeLayout(home = listOf(maps.key), dock = listOf(chrome.key), cells = mapOf(maps.key to com.arc.launcher.data.GridRect(0, 0))),
            store.saved,
        )
        vm.onEvent(LauncherEvent.UnpinHome(maps))
        assertTrue(vm.state.value.homeApps.isEmpty())
        assertTrue(store.saved!!.home.isEmpty())
    }

    @Test fun drawerAndSearch() {
        val vm = vm(FakeAppSource(listOf(chrome, maps, phone)), InMemoryLayoutStore(HomeLayout()))
        vm.onEvent(LauncherEvent.OpenDrawer)
        vm.onEvent(LauncherEvent.Query("ma"))
        assertTrue(vm.state.value.drawerOpen)
        assertEquals(listOf(maps), vm.state.value.filteredApps)
        vm.onEvent(LauncherEvent.CloseDrawer)
        assertFalse(vm.state.value.drawerOpen)
        assertEquals("", vm.state.value.query)
    }

    @Test fun uninstalledAppDisappearsOnRefresh() {
        val source = FakeAppSource(listOf(chrome, maps))
        val store = InMemoryLayoutStore(HomeLayout(home = listOf(maps.key)))
        val vm = vm(source, store)
        source.apps = listOf(chrome)
        vm.refresh()
        assertEquals(listOf(chrome), vm.state.value.apps)
        assertTrue(vm.state.value.homeApps.isEmpty())
    }
}
