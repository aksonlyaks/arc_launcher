package com.arc.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.DayForecast
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.Standby
import com.arc.launcher.data.StandbyClock
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyLeft
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyPhoto
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyState
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Calendar

/** v0.42: StandBy screens like iPhone's — bold colour digits, month grid, world map, now playing, photo captions. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class V042Test {
    @get:Rule val rule = createComposeRule()

    private fun at(h: Int, m: Int = 0) = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis

    @Test fun monthGridStartsOnMonday() {
        val june2026 = Standby.monthGrid(2026, 6)   // 1 June 2026 is a Monday
        assertEquals(1, june2026.first()); assertEquals(30, june2026.size)
        val feb2026 = Standby.monthGrid(2026, 2)    // 1 Feb 2026 is a Sunday
        assertEquals(6, feb2026.takeWhile { it == null }.size); assertEquals(28, feb2026.filterNotNull().size)
    }

    @Test fun worldMapLandSunAndNight() {
        fun land(lat: Double, lon: Double) = WorldMap.cell(lat, lon).let { (x, y) -> WorldMap.isLand(x.toInt(), y.toInt()) }
        assertTrue(land(23.0, 79.0))      // India
        assertTrue(land(-15.0, -55.0))    // Brazil
        assertFalse(land(0.0, -30.0))     // Atlantic
        assertFalse(land(-30.0, 80.0))    // Indian Ocean
        val equinoxNoon = ZonedDateTime.of(2026, 3, 20, 12, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        val (lat, lon) = WorldMap.subsolar(equinoxNoon)
        assertTrue("lat $lat", kotlin.math.abs(lat) < 2.5); assertTrue("lon $lon", kotlin.math.abs(lon) < 2)
        assertTrue(WorldMap.isDay(51.5, 0.0, lat, lon)); assertFalse(WorldMap.isDay(35.0, 139.0 + 40, lat, lon + 180 - 179))
        val june = ZonedDateTime.of(2026, 6, 21, 0, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        assertTrue(WorldMap.subsolar(june).first > 21)
    }

    @Test fun mediaPositionMovesWhilePlaying() {
        val m = MediaInfo("a", "b", true, "p", duration = 200_000, position = 10_000, positionAt = 1_000)
        assertEquals(15_000, m.positionNow(6_000))
        assertEquals(10_000, m.copy(playing = false).positionNow(6_000))
        assertEquals(200_000, m.positionNow(10_000_000))
        assertEquals(0, m.copy(duration = 0).positionNow(6_000))
    }

    private fun show(state: StandbyState, data: StandbyData = StandbyData(), now: Long = at(14, 5), cfg: StandbyConfig = StandbyConfig()) {
        var s by mutableStateOf(state)
        rule.setContent { StandbyScreen(now, true, data, cfg, s, redAtNight = true, onState = { f -> s = f(s) }, animate = false) {} }
    }

    @Test fun boldDigitsAndMonthAndWeather() {
        show(StandbyState(StandbyPage.WIDGETS, left = StandbyLeft.ANALOG, right = StandbyRight.MONTH))
        rule.onNodeWithTag("standby_month", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_today", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_dial", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun weatherCardShowsPlaceTempAndHighLow() {
        val today = java.time.LocalDate.now().toEpochDay()
        show(StandbyState(right = StandbyRight.WEATHER), StandbyData(weather = WeatherInfo(21, 0, listOf(DayForecast(today, 0, 21, 9)), "Seattle")))
        rule.onNodeWithTag("standby_weather", useUnmergedTree = true).assertTextEquals("21°")
        rule.onNodeWithTag("standby_hilo", useUnmergedTree = true).assertTextEquals("H:21°  L:9°")
    }

    @Test fun boldClockSplitsDigits() {
        show(StandbyState(StandbyPage.CLOCKS, StandbyClock.BOLD), now = at(9, 41))
        rule.onNodeWithTag("standby_bold_hours", useUnmergedTree = true).assertTextEquals("09")
    }

    @Test fun worldMapShowsPlaceAndTime() {
        show(StandbyState(StandbyPage.CLOCKS, StandbyClock.MAP), StandbyData(place = "Gwalior", here = 26.2 to 78.2), now = at(9, 41))
        rule.onNodeWithTag("standby_map", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_map_place", useUnmergedTree = true).assertTextEquals("➤ Gwalior")
        rule.onNodeWithTag("standby_map_time", useUnmergedTree = true).assertTextEquals("09:41")
    }

    @Test fun nowPlayingTakesOverAndControlsMusic() {
        val sent = mutableListOf<MediaCommand>()
        var vol = 0
        val m = MediaInfo("All I Need", "LP Giobbi", true, "p", duration = 300_000, position = 100_000, positionAt = System.currentTimeMillis())
        show(StandbyState(), StandbyData(media = m, onMedia = { sent += it }, volume = 0.5f, onVolume = { vol += it }))
        rule.onNodeWithTag("standby_np_title", useUnmergedTree = true).assertTextEquals("All I Need")
        rule.onNodeWithTag("standby_np_left", useUnmergedTree = true).assertTextContains("-3:", substring = true)
        rule.onNodeWithTag("standby_np_PLAY_PAUSE", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("standby_vol_up", useUnmergedTree = true).performClick()
        assertEquals(listOf(MediaCommand.PLAY_PAUSE), sent); assertEquals(1, vol)
        rule.onNodeWithTag("standby_np_close", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("standby_now_playing", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun photoShowsTimeTopRightWithPlaceAndDate() {
        val img = ImageBitmap(40, 20)
        val date = java.util.GregorianCalendar(2019, 3, 10).timeInMillis
        show(StandbyState(StandbyPage.PHOTOS), StandbyData(photos = listOf(StandbyPhoto(img, "Greenpoint Terminal Market", date))), cfg = StandbyConfig(photos = true, photoFolder = "content://x"))
        rule.onNodeWithTag("standby_photo_place", useUnmergedTree = true).assertTextEquals("Greenpoint Terminal Market")
        rule.onNodeWithTag("standby_photo_date", useUnmergedTree = true).assertTextContains("2019", substring = true)
        rule.onNodeWithTag("standby_photo_time", useUnmergedTree = true).assertTextEquals("14:05")
    }
}
