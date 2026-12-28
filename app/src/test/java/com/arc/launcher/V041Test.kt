package com.arc.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.CalendarEvent
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.Standby
import com.arc.launcher.data.StandbyClock
import com.arc.launcher.data.StandbyColor
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyLeft
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyState
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar

/** v0.41: iPhone-style StandBy. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
class V041Test {
    @get:Rule val rule = createComposeRule()

    private fun at(h: Int, m: Int = 0) = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis

    @Test fun configAndStateRoundTrip() {
        val c = StandbyConfig(StandbyColor.GREEN, 21 * 60, 6 * 60 + 30, true, "content://x/tree/primary%3APictures", false, WorldClock.encode(WorldClock.CITIES.take(2)))
        assertEquals(c, StandbyConfig.decode(c.encode()))
        assertEquals(c, Appearance.decode(Appearance(standbyCfg = c).encode()).standbyCfg)
        assertEquals(StandbyConfig(), StandbyConfig.decode("bad"))
        assertEquals(StandbyPage.entries, c.pages)
        assertEquals(2, c.copy(photoFolder = "").pages.size)
        val s = StandbyState(StandbyPage.CLOCKS, StandbyClock.MAP, StandbyLeft.ANALOG, StandbyRight.MUSIC)
        assertEquals(s, StandbyState.decode(s.encode()))
        assertEquals(StandbyState(), StandbyState.decode(null))
    }

    @Test fun sunriseAndSunsetAreSensible() {
        // Delhi, 21 June: sunrise about 05:24, sunset about 19:22 IST.
        val (rise, set) = Standby.sun(28.61, 77.21, LocalDate.of(2026, 6, 21), ZoneId.of("Asia/Kolkata"))!!
        assertTrue("rise $rise", rise in 5 * 60 + 10..5 * 60 + 40)
        assertTrue("set $set", set in 19 * 60 + 5..19 * 60 + 35)
        // London, 21 December: about 08:04 and 15:54.
        val (lr, ls) = Standby.sun(51.51, -0.13, LocalDate.of(2026, 12, 21), ZoneId.of("Europe/London"))!!
        assertTrue(lr in 7 * 60 + 50..8 * 60 + 20); assertTrue(ls in 15 * 60 + 40..16 * 60 + 10)
        assertNull(Standby.sun(80.0, 0.0, LocalDate.of(2026, 6, 21), ZoneId.of("UTC")))
        assertEquals(0.5f, Standby.sunProgress(12 * 60, 6 * 60, 18 * 60), 0.001f)
        assertTrue(Standby.isNight(21 * 60 + 30, 21 * 60, 6 * 60))
    }

    private fun show(state: StandbyState, cfg: StandbyConfig = StandbyConfig(), now: Long = at(14, 5), data: StandbyData = StandbyData(), onExit: () -> Unit = {}): () -> StandbyState {
        var s by mutableStateOf(state)
        rule.setContent { StandbyScreen(now, true, data, cfg, s, redAtNight = true, onState = { f -> s = f(s) }, animate = false, onExit = onExit) }
        return { s }
    }

    @Test fun widgetsViewShowsClockAndCalendarAndSwipesRightSide() {
        val events = listOf(CalendarEvent(1, "Standup", at(15), at(16), false))
        val s = show(StandbyState(right = StandbyRight.CALENDAR), data = StandbyData(events = events, weather = WeatherInfo(27, 0, place = "Gwalior")))
        rule.onNodeWithTag("standby_widgets", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_time", useUnmergedTree = true).assertTextEquals("14")
        rule.onNodeWithTag("standby_calendar", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_right", useUnmergedTree = true).performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals(StandbyRight.WEATHER, s().right)
        rule.onNodeWithTag("standby_weather", useUnmergedTree = true).assertTextEquals("27°")
        rule.onNodeWithTag("standby_left", useUnmergedTree = true).performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals(StandbyLeft.ANALOG, s().left)
        assertEquals(StandbyRight.WEATHER, s().right)
    }

    @Test fun swipeSidewaysToClockStylesAndUpToChange() {
        val s = show(StandbyState())
        rule.onNodeWithTag("standby_pager", useUnmergedTree = true).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(StandbyPage.CLOCKS, s().page)
        rule.onNodeWithTag("standby_bold_hours", useUnmergedTree = true).assertTextEquals("14")
        rule.onNodeWithTag("standby_clocks", useUnmergedTree = true).performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals(StandbyClock.PURPLE, s().clock)
    }

    @Test fun eachClockStyleDraws() {
        val cfg = StandbyConfig(cities = WorldClock.encode(WorldClock.CITIES.take(2)))
        var clock by mutableStateOf(StandbyClock.BOLD)
        rule.setContent {
            androidx.compose.runtime.key(clock) {
                StandbyScreen(at(14, 5), true, StandbyData(sun = 6 * 60 to 18 * 60), cfg, StandbyState(StandbyPage.CLOCKS, clock), true, {}, animate = false) {}
            }
        }
        for (c in StandbyClock.entries) {
            clock = c
            rule.waitForIdle()
            rule.onNodeWithTag("standby_clock_${c.name}", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test fun musicCardControlsMusicWithoutClosing() {
        val sent = mutableListOf<MediaCommand>()
        var closed = false
        show(StandbyState(right = StandbyRight.MUSIC), data = StandbyData(media = MediaInfo("Kesariya", "Arijit Singh", false, "p"), onMedia = { sent += it })) { closed = true }
        rule.onNodeWithTag("standby_media_NEXT", useUnmergedTree = true).performClick()
        assertEquals(listOf(MediaCommand.NEXT), sent)
        assertEquals(false, closed)
        rule.onNodeWithTag("standby").performClick()
        assertTrue(closed)
    }

    @Test fun nightIsRedAndPhotosPageAppearsWithFolder() {
        val s = show(StandbyState(StandbyPage.PHOTOS), cfg = StandbyConfig(photos = true, photoFolder = "content://x"), now = at(23, 10))
        rule.onNodeWithTag("standby_night").assertIsDisplayed()
        rule.onNodeWithTag("standby_photos", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_photo_time", useUnmergedTree = true).assertTextEquals("23:10")
        assertEquals(StandbyPage.PHOTOS, s().page)
    }
}
