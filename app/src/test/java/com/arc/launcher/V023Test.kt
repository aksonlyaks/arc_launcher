package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.DayForecast
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.ui.ClockParts
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Calendar
import java.util.Locale

/** v0.23: five 3×3 clock styles, and live samples of Arc's widgets in the picker. */
@RunWith(AndroidJUnit4::class)
class V023Test {
    @get:Rule val rule = createComposeRule()

    private fun at(h: Int, m: Int) = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 14, h, m, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    @Test fun clockParts() {
        val p = ClockParts.of(at(10, 5), is24 = true, Locale.UK)
        assertEquals("10", p.hours); assertEquals("05", p.minutes); assertNull(p.amPm)
        assertEquals("MON 14 DECEMBER", p.dateLine)
        assertEquals(Triple("14", "12", "2026"), Triple(p.day, p.month, p.year))
        val q = ClockParts.of(at(22, 5), is24 = false, Locale.US)
        assertEquals("10", q.hours); assertEquals("PM", q.amPm)
    }

    @Test fun newStylesAreThreeByThree() {
        listOf(BuiltInWidget.FLIP_WEATHER, BuiltInWidget.STACKED_TIME, BuiltInWidget.TWO_TONE, BuiltInWidget.TIME_CARD, BuiltInWidget.STACKED_DATE)
            .forEach { assertEquals(3 to 3, it.cols to it.rows); assert(it.isClock) }
    }

    private class Device(val w: WeatherInfo?) : DeviceInfo { override suspend fun weather() = w }

    private val weather = WeatherInfo(
        21, 3, (0..5).map { DayForecast(LocalDate.of(2026, 12, 14).toEpochDay() + it, if (it % 2 == 0) 0 else 61, 24 + it, 15) },
    )

    private fun show(kind: BuiltInWidget?, look: Appearance = Appearance(weather = true)): LauncherViewModel {
        val store = WidgetStore().apply { appearance = look }
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps").map(::fakeApp)), store, Dispatchers.Unconfined, widgetSource = FakeWidgets())
        vm.refresh()
        if (kind != null) {
            vm.onEvent(LauncherEvent.OpenWidgetPicker)
            vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == kind.provider }))
        }
        val ticks = flowOf(at(10, 5))
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides Device(weather), LocalWidgetClock provides ticks) {
                LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
            }
        }
        return vm
    }

    @org.robolectric.annotation.Config(qualifiers = "w392dp-h850dp")
    @Test fun flipClockShowsTimeAndWeather() {
        val vm = show(BuiltInWidget.FLIP_WEATHER)
        val spot = vm.state.value.widgets.single()
        assertEquals(3 to 3, spot.cols to spot.rows)
        rule.onNodeWithTag("flip_hours", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("flip_temp", useUnmergedTree = true).assertTextEquals("21°")
        rule.onNodeWithTag("flip_day_0", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun otherStylesShowTheirParts() {
        show(BuiltInWidget.STACKED_TIME)
        rule.onNodeWithTag("stacked_minutes", useUnmergedTree = true).assertTextEquals("05")
    }

    @Test fun stackedDate() {
        show(BuiltInWidget.STACKED_DATE)
        rule.onNodeWithTag("date_year", useUnmergedTree = true).assertTextEquals("2026")
    }

    @org.robolectric.annotation.Config(qualifiers = "w392dp-h850dp")
    @Test fun pickerShowsLiveSamplesAndTapPicks() {
        val vm = show(null)
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        rule.waitForIdle()
        val tag = "widget_sample_${BuiltInWidget.TWO_TONE.provider}"
        rule.onNodeWithTag("widget_list").performScrollToNode(hasTestTag("widget_option_${BuiltInWidget.TWO_TONE.label}"))
        rule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("twotone_minutes", useUnmergedTree = true).assertTextEquals("05")
        rule.onNodeWithTag(tag, useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(BuiltInWidget.TWO_TONE, BuiltInWidget.of(vm.state.value.widgets.single().id))
    }
}
