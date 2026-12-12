package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToLog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WidgetSource
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.WorldClock
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.19: roomier drawer with an A–Z rail, world clock search and weather, resize grips and the widget's own minimum. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class V019Test {
    @get:Rule val rule = createComposeRule()

    private val now = 1_765_706_400_000L // 14 Dec 2025 10:00 UTC

    private class Device : DeviceInfo {
        val searched = mutableListOf<String>()
        override suspend fun weatherAt(lat: Double, lon: Double) = WeatherInfo(if (lat > 50) 9 else 28, 0)
        override suspend fun searchPlaces(query: String): List<WorldClock.City> {
            searched += query
            return listOf(WorldClock.City("Bengaluru", "Asia/Kolkata", 12.97, 77.59, "Karnataka, India"))
        }
    }

    private fun launch(vm: LauncherViewModel, device: DeviceInfo = Device()) {
        val ticks = flowOf(now)
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides ticks) {
                LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
            }
        }
    }

    // ---- world clock ----

    @Test fun worldClockKeepsSearchedPlacesAndReadsOldLists() {
        val blr = WorldClock.City("Bengaluru", "Asia/Kolkata", 12.9716, 77.5946, "Karnataka, India")
        val london = WorldClock.CITIES.first()
        assertEquals(listOf(london, blr), WorldClock.decode(WorldClock.encode(listOf(london, blr))))
        // v0.18 stored bare zone ids.
        assertEquals(listOf("Tokyo", "India"), WorldClock.decode("Asia/Tokyo,Asia/Kolkata").map { it.name })
        // Broken entries fall back to the defaults.
        assertEquals(listOf("London", "New York", "Tokyo"), WorldClock.decode("x|Not/AZone").map { it.name })
        val json = """{"results":[{"name":"Mysuru","latitude":12.3,"longitude":76.65,"timezone":"Asia/Kolkata","admin1":"Karnataka","country":"India"},
            {"name":"Nowhere","latitude":1,"longitude":1}]}"""
        assertEquals(listOf(WorldClock.City("Mysuru", "Asia/Kolkata", 12.3, 76.65, "Karnataka, India")), WorldClock.parseSearch(json))
        assertTrue(WorldClock.searchUrl("São Paulo").endsWith("name=S%C3%A3o+Paulo"))
        assertEquals(listOf("India"), WorldClock.localMatches("new delhi").map { it.name })
    }

    private fun worldClock(rect: GridRect): Pair<LauncherViewModel, Int> {
        val store = WidgetStore().apply { appearance = com.arc.launcher.data.Appearance() }
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), store, Dispatchers.Unconfined, widgetSource = FakeWidgets(), now = { now })
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == BuiltInWidget.WORLD_CLOCK.provider }))
        val id = vm.state.value.widgets.single().id
        vm.onEvent(LauncherEvent.ResizeWidget(id, rect))
        return vm to id
    }

    @Test fun bigWorldClockShowsWeatherAndBiggerTime() {
        val (vm, _) = worldClock(GridRect(0, 0, HomeGrid.COLS, 2))
        launch(vm)
        rule.waitUntil(3_000) { runCatching { rule.onNodeWithTag("worldclock_weather_London", useUnmergedTree = true).assertExists() }.isSuccess }
        rule.onNodeWithTag("worldclock_weather_London", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("worldclock_weather_Tokyo", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun smallWorldClockHasNoWeather() {
        val (vm, _) = worldClock(GridRect(0, 0, 2, 1))
        launch(vm)
        rule.onNodeWithTag("worldclock_London", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("worldclock_weather_London", useUnmergedTree = true).assertDoesNotExist()
    }

    // A text field in a dialog never settles on large Robolectric screens; the default screen is fine.
    @Config(qualifiers = "w320dp-h470dp")
    @Test fun anyPlaceCanBeSearchedAndAdded() {
        val device = Device()
        val (vm, id) = worldClock(GridRect(0, 0, HomeGrid.COLS, 1))
        launch(vm, device)
        rule.onNodeWithTag("builtin_world_clock", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("chosen_Tokyo").performClick() // drop Tokyo to make room
        rule.onNodeWithTag("city_search").performTextInput("Benga")
        rule.waitUntil(3_000) { runCatching { rule.onNodeWithTag("city_Bengaluru").assertExists() }.isSuccess }
        rule.onNodeWithTag("city_Bengaluru").performClick()
        rule.onNodeWithTag("worldclock_save").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        val saved = WorldClock.decode(vm.state.value.notes[id])
        assertEquals(listOf("London", "New York", "Bengaluru"), saved.map { it.name })
        assertEquals(12.97, saved.last().lat!!, 0.01)
        assertTrue(device.searched.any { it.startsWith("Benga") })
        rule.onNodeWithTag("worldclock_Bengaluru", useUnmergedTree = true).assertIsDisplayed()
    }

    // ---- drawer ----

    @Test fun drawerIsOneGridWithAnAzRail() {
        val names = ('A'..'Z').flatMap { c -> listOf("${c}alpha", "${c}beta") }
        val vm = LauncherViewModel(FakeAppSource(names.map(::fakeApp)), WidgetStore(), Dispatchers.Unconfined)
        vm.refresh()
        launch(vm)
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.waitForIdle()
        rule.onNodeWithTag("az_scrubber").assertIsDisplayed()
        rule.onNodeWithTag("section_W").assertDoesNotExist() // far down, not composed yet
        rule.onNodeWithTag("az_W").performTouchInput { down(center) }
        rule.onNodeWithTag("az_bubble").assertIsDisplayed()
        rule.onNodeWithTag("az_W").performTouchInput { up() }
        rule.waitForIdle()
        rule.onNodeWithTag("section_W").assertIsDisplayed()
        rule.onNodeWithTag("app_Walpha", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("az_bubble").assertDoesNotExist() // gone once the finger lifts
    }

    // ---- resizing ----

    private fun edit(min: Pair<Int, Int>, spot: WidgetSpot): Pair<LauncherViewModel, WidgetStore> {
        val store = WidgetStore(widgets = listOf(spot))
        val source = object : WidgetSource {
            override fun options() = emptyList<com.arc.launcher.data.WidgetOption>()
            override fun minSize(id: Int) = min
        }
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), store, Dispatchers.Unconfined, widgetSource = source)
        vm.refresh()
        launch(vm)
        vm.onEvent(LauncherEvent.EnterEditMode)
        return vm to store
    }

    private fun cell(): Pair<Float, Float> {
        val g = rule.onNodeWithTag("home_cells").fetchSemanticsNode().boundsInRoot
        return g.width / HomeGrid.COLS to g.height / HomeGrid.ROWS
    }

    @Test fun widgetCantShrinkBelowItsOwnSize() {
        val (vm, store) = edit(3 to 2, WidgetSpot(1, 2, x = 0, y = 0, cols = 3))
        val (cw, ch) = cell()
        rule.onNodeWithTag("resize_1").performTouchInput {
            down(center)
            repeat(6) { i -> moveTo(center + Offset(-cw * 2, -ch) * ((i + 1) / 6f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(GridRect(0, 0, 3, 2), store.widgets.single().rect)
        // Growing still works.
        rule.onNodeWithTag("resize_1_right").performTouchInput {
            down(center)
            repeat(6) { i -> moveTo(center + Offset(cw, 0f) * ((i + 1) / 6f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(GridRect(0, 0, 4, 2), vm.state.value.widgets.single().rect)
    }

    @Test fun smallestWidgetStillMovesFromItsMiddle() {
        val (vm, _) = edit(1 to 1, WidgetSpot(1, 1, x = 1, y = 1, cols = 1))
        val (cw, ch) = cell()
        rule.onNodeWithTag("widget_frame_1").performTouchInput {
            down(center)
            repeat(6) { i -> moveTo(center + Offset(cw * 2, ch * 2) * ((i + 1) / 6f)) }
            up()
        }
        rule.waitForIdle()
        assertEquals(GridRect(3, 3, 1, 1), vm.state.value.widgets.single().rect)
    }

    @Test fun cellsForUsesRealCellSize() {
        assertEquals(2, HomeGrid.cellsFor(110f, 72f, 5))
        assertEquals(1, HomeGrid.cellsFor(40f, 72f, 5))
        assertEquals(5, HomeGrid.cellsFor(900f, 72f, 5))
    }
}
