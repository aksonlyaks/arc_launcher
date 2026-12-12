package com.arc.launcher

import com.arc.launcher.data.DrawerPrefs
import com.arc.launcher.data.Folder
import com.arc.launcher.data.HomeLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DrawerExtrasViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val chrome = fakeApp("Chrome")
    private val maps = fakeApp("Maps")
    private val photos = fakeApp("Photos")
    private var ids = 0

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(store: InMemoryLayoutStore = InMemoryLayoutStore(HomeLayout()), apps: FakeAppSource = FakeAppSource(listOf(chrome, maps, photos))) =
        LauncherViewModel(apps, store, dispatcher, newId = { "id${++ids}" }).also { it.refresh() }

    @Test fun hideRemovesFromDrawerAndSearchAndPersists() {
        val store = InMemoryLayoutStore(HomeLayout())
        val vm = vm(store)
        vm.onEvent(LauncherEvent.Hide(maps))
        val s = vm.state.value
        assertEquals(listOf(chrome, photos), s.visibleApps)
        assertEquals(listOf(maps), s.hiddenApps)
        assertTrue(s.sections.flatMap { it.second }.none { it == maps })
        vm.onEvent(LauncherEvent.Query("map"))
        assertTrue(vm.state.value.filteredApps.isEmpty())
        assertEquals(setOf(maps.key), store.prefs.hidden)

        vm.onEvent(LauncherEvent.Unhide(maps))
        assertEquals(listOf(maps), vm.state.value.filteredApps)
        assertTrue(store.prefs.hidden.isEmpty())
    }

    @Test fun hiddenAndViewModeAreRestoredOnStart() {
        val vm = vm(InMemoryLayoutStore(HomeLayout(), DrawerPrefs(hidden = setOf(chrome.key), listView = true)))
        assertTrue(vm.state.value.prefs.listView)
        assertEquals(listOf(chrome), vm.state.value.hiddenApps)
    }

    @Test fun toggleViewFlipsAndPersists() {
        val store = InMemoryLayoutStore(HomeLayout())
        val vm = vm(store)
        vm.onEvent(LauncherEvent.ToggleDrawerView)
        assertTrue(store.prefs.listView)
        vm.onEvent(LauncherEvent.ToggleDrawerView)
        assertFalse(vm.state.value.prefs.listView)
    }

    @Test fun newFolderGetsNumberedNameAndAppears() {
        val vm = vm(InMemoryLayoutStore(HomeLayout(home = listOf(maps.key))))
        vm.onEvent(LauncherEvent.AddToFolder(maps, null))
        vm.onEvent(LauncherEvent.AddToFolder(chrome, "id1"))
        val item = vm.state.value.homeItems.single() as HomeItem.FolderItem
        assertEquals("Folder 1", item.folder.name)
        assertEquals(listOf(maps, chrome), item.apps)
        vm.onEvent(LauncherEvent.AddToFolder(photos, null))
        assertEquals("Folder 2", vm.state.value.layout.folders[1].name)
    }

    @Test fun openFolderClosesWhenItsLastAppIsRemoved() {
        val vm = vm()
        vm.onEvent(LauncherEvent.AddToFolder(maps, null))
        vm.onEvent(LauncherEvent.OpenFolder("id1"))
        assertEquals("id1", vm.state.value.openFolder!!.folder.id)
        vm.onEvent(LauncherEvent.RemoveFromFolder("id1", maps))
        assertNull(vm.state.value.openFolderId)
        assertTrue(vm.state.value.layout.folders.isEmpty())
    }

    @Test fun homeButtonClosesFolder() {
        val vm = vm()
        vm.onEvent(LauncherEvent.AddToFolder(maps, null))
        vm.onEvent(LauncherEvent.OpenFolder("id1"))
        vm.closeDrawer()
        assertNull(vm.state.value.openFolder)
    }

    @Test fun refreshDropsUninstalledFolderApps() {
        val source = FakeAppSource(listOf(chrome, maps))
        val store = InMemoryLayoutStore(HomeLayout(home = listOf("folder:f"), folders = listOf(Folder("f", "F", listOf(maps.key, chrome.key)))))
        val vm = vm(store, source)
        source.apps = listOf(chrome)
        vm.refresh()
        assertEquals(listOf(chrome), (vm.state.value.homeItems.single() as HomeItem.FolderItem).apps)
    }
}
