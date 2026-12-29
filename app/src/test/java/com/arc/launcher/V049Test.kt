package com.arc.launcher

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.49: StandBy clock and weather fill their halves. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class V049Test {
    @get:Rule val rule = createComposeRule()

    @Test fun digitalClockAndWeatherFillTheScreen() {
        val w = WeatherInfo(19, 1, listOf(DayForecast(0, 1, 23, 17)), "Gwalior")
        rule.setContent {
            StandbyScreen(System.currentTimeMillis(), true, StandbyData(weather = w), StandbyConfig(),
                StandbyState(StandbyPage.WIDGETS, left = StandbyLeft.DIGITAL, right = StandbyRight.WEATHER), false, {}, animate = false) {}
        }
        rule.waitForIdle()
        val row = rule.onNodeWithTag("standby_time_row", useUnmergedTree = true).getBoundsInRoot()
        val card = rule.onNodeWithTag("standby_left", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("clock ${row.width} of ${card.width}", row.width > card.width * 0.65f)
        val temp = rule.onNodeWithTag("standby_weather", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("temp ${temp.height}", temp.height > 170.dp)
    }
}
