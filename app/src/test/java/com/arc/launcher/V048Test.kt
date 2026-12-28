package com.arc.launcher

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.DayForecast
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyLeft
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyState
import com.arc.launcher.data.WeatherInfo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar

/** v0.48: flip clock, iPhone-style date and weather. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
class V048Test {
    @get:Rule val rule = createComposeRule()
    private val now = Calendar.getInstance().apply { set(2026, Calendar.JULY, 13, 17, 25) }.timeInMillis

    private fun show(left: StandbyLeft, right: StandbyRight = StandbyRight.MONTH, data: StandbyData = StandbyData()) = rule.setContent {
        StandbyScreen(now, true, data, StandbyConfig(), StandbyState(StandbyPage.WIDGETS, left = left, right = right), false, {}, animate = false) {}
    }

    @Test fun flipClockShowsHoursAndMinutes() {
        show(StandbyLeft.FLIP)
        rule.onNodeWithTag("standby_flip_hours_text", useUnmergedTree = true).assertTextEquals("17")
        rule.onNodeWithTag("standby_flip_minutes_text", useUnmergedTree = true).assertTextEquals("25")
    }

    @Test fun dateCardLikeIphone() {
        show(StandbyLeft.DATE)
        rule.onNodeWithTag("standby_date_day", useUnmergedTree = true).assertTextEquals("Mon")
        rule.onNodeWithTag("standby_date_num", useUnmergedTree = true).assertTextEquals("13")
    }

    @Test fun weatherLikeIphone() {
        val w = WeatherInfo(22, 2, listOf(DayForecast(0, 2, 22, 13)), "London")
        show(StandbyLeft.DATE, StandbyRight.WEATHER, StandbyData(weather = w))
        rule.onNodeWithTag("standby_weather_place", useUnmergedTree = true).assertTextEquals("London")
        rule.onNodeWithTag("standby_weather", useUnmergedTree = true).assertTextEquals("22°")
        rule.onNodeWithTag("standby_hilo", useUnmergedTree = true).assertTextEquals("H:22° L:13°")
    }
}
