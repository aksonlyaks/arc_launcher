package com.arc.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.StandbyClock
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyState
import com.arc.launcher.data.WorldClock
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar

/** v0.43: blinking colons, Purple/Ocean styles, analog world clocks, cleaner music. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class V043Test {
    @get:Rule val rule = createComposeRule()
    private fun at(h: Int, m: Int = 0) = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis

    private fun show(state: StandbyState, data: StandbyData = StandbyData(), cfg: StandbyConfig = StandbyConfig()) {
        var s by mutableStateOf(state)
        rule.setContent { StandbyScreen(at(9, 16), true, data, cfg, s, redAtNight = false, onState = { f -> s = f(s) }, animate = false) {} }
    }

    @Test fun clockStylesAreTheNewSet() {
        assertEquals(listOf("BOLD", "PURPLE", "OCEAN", "ANALOG", "MAP", "WORLD"), StandbyClock.entries.map { it.name })
        // An old saved style falls back to Bold.
        assertEquals(StandbyClock.BOLD, StandbyState.decode("CLOCKS,SOLAR,DIGITAL,MONTH").clock)
    }

    @Test fun oceanClockShowsDigitsAndColon() {
        show(StandbyState(StandbyPage.CLOCKS, StandbyClock.OCEAN))
        rule.onNodeWithTag("standby_clock_OCEAN", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_bold_hours", useUnmergedTree = true).assertTextEquals("09")
        rule.onNodeWithTag("standby_colon_dot", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun widgetClockHasSeparateColon() {
        show(StandbyState())
        rule.onNodeWithTag("standby_time", useUnmergedTree = true).assertTextEquals("09")
        rule.onNodeWithTag("standby_colon", useUnmergedTree = true).assertTextEquals(":")
    }

    @Test fun worldClocksAreAnalogDials() {
        show(StandbyState(StandbyPage.CLOCKS, StandbyClock.WORLD), cfg = StandbyConfig(cities = WorldClock.encode(WorldClock.CITIES.take(3))))
        rule.onAllNodes(hasTestTag("standby_dial"), useUnmergedTree = true).assertCountEquals(3)
        rule.onAllNodes(hasTestTag("standby_world_city"), useUnmergedTree = true).assertCountEquals(3)
    }

    @Test fun musicUsesIconControls() {
        val sent = mutableListOf<MediaCommand>()
        val m = MediaInfo("Tera Mera Rishta", "Mustafa Zahid", true, "p", duration = 349_000, position = 28_000, positionAt = System.currentTimeMillis())
        show(StandbyState(), StandbyData(media = m, onMedia = { sent += it }))
        rule.onNodeWithTag("standby_np_title", useUnmergedTree = true).assertTextEquals("Tera Mera Rishta")
        rule.onNodeWithTag("standby_np_NEXT", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("standby_np_PREVIOUS", useUnmergedTree = true).performClick()
        assertEquals(listOf(MediaCommand.NEXT, MediaCommand.PREVIOUS), sent)
        rule.onNodeWithTag("standby_np_close", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("standby_media_PLAY_PAUSE", useUnmergedTree = true).assertDoesNotExist()  // widgets view shows Month by default
    }

    @Test fun musicCardIconsWork() {
        val sent = mutableListOf<MediaCommand>()
        show(StandbyState(right = StandbyRight.MUSIC), StandbyData(media = MediaInfo("A", "B", false, "p"), onMedia = { sent += it }))
        rule.onNodeWithTag("standby_media_PLAY_PAUSE", useUnmergedTree = true).performClick()
        assertEquals(listOf(MediaCommand.PLAY_PAUSE), sent)
    }
}

