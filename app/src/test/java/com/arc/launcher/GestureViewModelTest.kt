package com.arc.launcher

import com.arc.launcher.data.Gesture
import com.arc.launcher.data.GestureAction
import com.arc.launcher.data.GestureConfig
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
class GestureViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val chrome = fakeApp("Chrome")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private class GestureStore(var gestures: GestureConfig = GestureConfig()) : com.arc.launcher.data.LayoutStore {
        override fun load() = HomeLayout()
        override fun save(layout: HomeLayout) {}
        override fun loadGestures() = gestures
        override fun saveGestures(config: GestureConfig) { gestures = config }
    }

    private fun vm(store: GestureStore = GestureStore(), source: FakeAppSource = FakeAppSource(listOf(chrome))) =
        LauncherViewModel(source, store, dispatcher).also { it.refresh() }

    @Test fun swipeUpOpensDrawerByDefault() {
        val vm = vm()
        vm.onEvent(LauncherEvent.GestureDetected(Gesture.SWIPE_UP))
        assertTrue(vm.state.value.drawerOpen)
        assertFalse(vm.state.value.focusSearch)
    }

    @Test fun searchActionOpensDrawerWithFocusFlagThatClearsOnce() {
        val vm = vm(GestureStore(GestureConfig().with(Gesture.SWIPE_DOWN, GestureAction.OpenSearch)))
        vm.onEvent(LauncherEvent.GestureDetected(Gesture.SWIPE_DOWN))
        assertTrue(vm.state.value.drawerOpen && vm.state.value.focusSearch)
        vm.onEvent(LauncherEvent.SearchFocused)
        assertFalse(vm.state.value.focusSearch)
    }

    @Test fun pinchOpensSettingsAndHomeButtonClosesIt() {
        val vm = vm()
        vm.onEvent(LauncherEvent.GestureDetected(Gesture.PINCH_IN))
        assertTrue(vm.state.value.settingsOpen)
        vm.closeDrawer()
        assertFalse(vm.state.value.settingsOpen)
    }

    @Test fun systemActionsDoNotChangeState() {
        val vm = vm()
        val before = vm.state.value
        vm.onEvent(LauncherEvent.GestureDetected(Gesture.DOUBLE_TAP)) // lock screen: Activity's job
        assertEquals(before, vm.state.value)
        assertEquals(GestureAction.LockScreen, vm.actionFor(Gesture.DOUBLE_TAP))
    }

    @Test fun setGestureUpdatesAndPersists() {
        val store = GestureStore()
        val vm = vm(store)
        vm.onEvent(LauncherEvent.SetGesture(Gesture.DOUBLE_TAP, GestureAction.LaunchApp(chrome.key)))
        assertEquals(GestureAction.LaunchApp(chrome.key), vm.actionFor(Gesture.DOUBLE_TAP))
        assertEquals(GestureAction.LaunchApp(chrome.key), store.gestures[Gesture.DOUBLE_TAP])
    }

    @Test fun uninstalledGestureAppResetsOnRefresh() {
        val source = FakeAppSource(listOf(chrome))
        val vm = vm(GestureStore(GestureConfig().with(Gesture.DOUBLE_TAP, GestureAction.LaunchApp(chrome.key))), source)
        source.apps = emptyList()
        vm.refresh()
        assertEquals(GestureAction.LockScreen, vm.actionFor(Gesture.DOUBLE_TAP))
    }
}
