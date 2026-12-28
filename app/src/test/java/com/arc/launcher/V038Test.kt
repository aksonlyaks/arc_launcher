package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.CityWeather
import com.arc.launcher.data.DayForecast
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldClock
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** v0.38: week table for cities, widget scrolling kept off the home screen, place and high/low on the clock widget. */
@RunWith(AndroidJUnit4::class)
class V038Test {
    @get:Rule val rule = createComposeRule()

    private val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
    private val week = (0L until 7L).map { DayForecast(today + it, 0, 22 + it.toInt(), 10 + it.toInt()) }

    private class Fake(val week: List<DayForecast>, val place: String?) : DeviceInfo {
        override suspend fun weather() = WeatherInfo(19, 1, week, place)
        override suspend fun weatherAt(lat: Double, lon: Double) = WeatherInfo(20, 0, week)
    }

    private val events = mutableListOf<LauncherEvent>()

    private fun show(kind: BuiltInWidget, look: Appearance = Appearance(), note: String? = null): LauncherViewModel {
        val store = WidgetStore().apply { appearance = look }
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), store, Dispatchers.Unconfined, widgetSource = FakeWidgets())
            .also { it.refresh() }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == kind.provider }))
        note?.let { n -> vm.onEvent(LauncherEvent.SetNote(vm.state.value.widgets.last().id, n)) }
        val clock = flowOf(System.currentTimeMillis())
        val device = Fake(week, "Gwalior")
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides clock) {
                LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
            }
        }
        rule.onNodeWithTag("builtin_${kind.name.lowercase()}", useUnmergedTree = true).assertIsDisplayed()
        return vm
    }

    private fun waitFor(tag: String) = rule.waitUntil(15_000) {
        rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private val cities = CityWeather.encode(CityWeather.Config(WorldClock.CITIES.take(4), week = true))

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun weekIsOneTableWithDatesOnce() {
        show(BuiltInWidget.CITY_WEATHER, note = cities)
        waitFor("cityweather_weekrow_London")
        // One header for all cities, with the date.
        rule.onNodeWithTag("cityweather_header_$today", useUnmergedTree = true).assertExists()
        assertEquals(1, rule.onAllNodes(hasTestTag("cityweather_header_$today"), useUnmergedTree = true).fetchSemanticsNodes().size)
        // As many days as fit the width (at least 3), no sideways scrolling.
        rule.onNodeWithTag("cityweather_day_London_${today + 2}", useUnmergedTree = true).assertExists()
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasScrollAction() and hasTestTag("cityweather_weekrow_London"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun scrollingTheCityListDoesNotOpenDrawerOrShade() {
        val vm = show(BuiltInWidget.CITY_WEATHER, note = cities)
        waitFor("cityweather_weekrow_London")
        rule.onNodeWithTag("cityweather_list", useUnmergedTree = true).performTouchInput { swipeUp(durationMillis = 200) }
        rule.waitForIdle()
        assertFalse(vm.state.value.drawerOpen)
        rule.onNodeWithTag("cityweather_list", useUnmergedTree = true).performTouchInput { swipeDown(durationMillis = 200) }
        rule.waitForIdle()
        assertTrue(events.none { it is LauncherEvent.GestureDetected })
        // Empty home space still opens the drawer.
        rule.onNodeWithTag("home").performTouchInput { swipeUp(startY = bottom - 40f, endY = bottom - 700f, durationMillis = 200) }
        rule.waitForIdle()
        assertTrue(vm.state.value.drawerOpen)
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun clockWeatherShowsPlaceAndHighLow() {
        show(BuiltInWidget.FLIP_WEATHER, Appearance(weather = true))
        waitFor("flip_place")
        rule.onNodeWithTag("flip_place", useUnmergedTree = true).assertTextEquals("Gwalior")
        rule.onNodeWithTag("flip_max", useUnmergedTree = true).assertTextEquals("22°")
        rule.onNodeWithTag("flip_min", useUnmergedTree = true).assertTextEquals("10°")
        rule.onNodeWithTag("flip_day_max_0", useUnmergedTree = true).assertTextEquals("23°")
        rule.onNodeWithTag("flip_day_min_0", useUnmergedTree = true).assertTextEquals("11°")
    }
}
