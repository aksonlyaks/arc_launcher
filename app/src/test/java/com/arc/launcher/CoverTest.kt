package com.arc.launcher

import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.CoverActivity
import com.arc.launcher.cover.CoverScreen
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BatteryInfo
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.ClockFace
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.ui.BigFace
import com.arc.launcher.ui.Dial
import com.arc.launcher.ui.DialFace
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalSecondTicks
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar
import java.util.Locale

/** v0.17: clock faces, cover screen, screensaver, weather. */
@RunWith(AndroidJUnit4::class)
class CoverTest {
    @get:Rule val rule = createComposeRule()

    /** Wed 13 Aug 2025, 06:40:20. */
    private val now = Calendar.getInstance().apply { set(2025, Calendar.AUGUST, 13, 6, 40, 20); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private class FakeDevice : DeviceInfo {
        override fun battery() = BatteryInfo(80, false)
        override suspend fun weather() = WeatherInfo(18, 3)
    }

    @Test fun dialMarks() {
        val m = Dial.marks(40f).associate { it.n to it.angleDeg }
        assertEquals(0f, m.getValue(40), 0.01f)
        assertEquals(-90f, m.getValue(25), 0.01f)
        assertEquals(90f, m.getValue(55), 0.01f)
        assertNull(m[10]) // behind the hour, not drawn
        assertEquals(3f, Dial.marks(59.5f).first { it.n == 0 }.angleDeg, 0.01f) // wraps past 59
        assertEquals("06", Dial.two(6))
    }

    @Test fun weatherParsingAndWords() {
        assertEquals(WeatherInfo(18, 3), Weather.parse("""{"current":{"time":"x","temperature_2m":17.6,"weather_code":3}}"""))
        assertNull(Weather.parse("not json"))
        assertEquals("overcast clouds", Weather.describe(3))
        assertEquals("overcast clouds · 18°", Weather.line(WeatherInfo(18, 3)))
        // Only a rough location (2 decimals, about 1 km) leaves the phone.
        assertTrue(Weather.url(12.971598, 77.594566).contains("latitude=12.97&longitude=77.59"))
    }

    @Test fun appearanceKeepsClockSettings() {
        val a = Appearance(cover = true, clockFace = ClockFace.BIG, weather = true)
        assertEquals(a, Appearance.decode(a.encode()))
        assertEquals(Appearance.KEYS.toSet(), a.encode().keys)
        assertFalse(Appearance().cover)
    }

    @Test fun dialFaceRenders() {
        rule.setContent { DialFace(now, BatteryInfo(80, false)) }
        rule.onNodeWithTag("face_dial").assertIsDisplayed()
    }

    @Test fun bigFaceShowsDateDayAndWeather() {
        rule.setContent { BigFace(now, WeatherInfo(18, 3)) }
        rule.onNodeWithText("13-AUGUST").assertExists()
        rule.onNodeWithText("WED").assertExists()
        rule.onNodeWithText("40").assertExists()
        rule.onNodeWithTag("face_weather").assertExists()
        rule.onNodeWithText("overcast clouds · 18°").assertExists()
    }

    @Test fun coverSwipeUpUnlocksButDownDoesNot() {
        var unlocks = 0
        rule.setContent {
            CompositionLocalProvider(LocalSecondTicks provides flowOf(now), LocalWidgetClock provides flowOf(now), LocalDeviceInfo provides FakeDevice()) {
                CoverScreen(ClockFace.BIG, onUnlock = { unlocks++ })
            }
        }
        rule.onNodeWithTag("cover_hint").assertIsDisplayed()
        rule.onNodeWithTag("cover").performTouchInput { swipeDown() }
        assertEquals(0, unlocks)
        rule.onNodeWithTag("cover").performTouchInput { swipeUp() }
        assertEquals(1, unlocks)
        rule.onNodeWithTag("face_weather").assertExists()
    }

    @Test fun screensaverHasNoUnlockHint() {
        rule.setContent {
            CompositionLocalProvider(LocalSecondTicks provides flowOf(now), LocalWidgetClock provides flowOf(now)) {
                CoverScreen(ClockFace.DIAL, onUnlock = {}, screensaver = true)
            }
        }
        rule.onNodeWithTag("face_dial").assertExists()
        rule.onNodeWithTag("cover_hint").assertDoesNotExist()
    }

    @Test fun clockWidgetsAndSettings() {
        val events = mutableListOf<LauncherEvent>()
        val store = WidgetStore()
        val vm = LauncherViewModel(FakeAppSource(emptyList()), store, Dispatchers.Unconfined).also { it.refresh() }
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalSecondTicks provides flowOf(now), LocalWidgetClock provides flowOf(now), LocalDeviceInfo provides FakeDevice()) {
                LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
            }
        }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == BuiltInWidget.DIAL_CLOCK.provider }))
        rule.onNodeWithTag("face_dial", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("builtin_dial_clock", useUnmergedTree = true).performClick()
        assertEquals(LauncherEvent.WidgetTap(BuiltInWidget.DIAL_CLOCK), events.last())

        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("perm_overlay").assertDoesNotExist()
        rule.onNodeWithTag("look_cover").performScrollTo().performClick()
        assertTrue(store.appearance.cover)
        rule.onNodeWithTag("perm_overlay").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("cover_preview").performScrollTo().performClick()
        assertEquals(LauncherEvent.PreviewCover, events.last())
        rule.onNodeWithTag("look_weather").performScrollTo().performClick()
        assertTrue(store.appearance.weather)
        assertEquals(LauncherEvent.RequestLocation, events.last())
        rule.onNodeWithTag("screensaver").performScrollTo().performClick()
        assertEquals(LauncherEvent.OpenScreensaverSettings, events.last())
        rule.onNodeWithTag("look_face").performScrollTo().performClick()
        rule.onNodeWithTag("look_face_BIG").performClick()
        assertEquals(ClockFace.BIG, store.appearance.clockFace)
    }
}

/** The real cover activity: shows above the lock screen and goes away when the phone is unlocked. */
@RunWith(AndroidJUnit4::class)
class CoverActivityTest {
    @get:Rule val rule = createAndroidComposeRule<CoverActivity>()

    @Test fun showsAndFinishesOnUnlock() {
        rule.onNodeWithTag("cover_hint").assertIsDisplayed()
        // Not locked (Robolectric): swiping up just closes it.
        rule.onNodeWithTag("cover").performTouchInput { swipeUp() }
        assertTrue(rule.activity.isFinishing)
    }

    @Test fun unlockingElsewhereClosesIt() {
        rule.activity.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue(rule.activity.isFinishing)
    }
}
