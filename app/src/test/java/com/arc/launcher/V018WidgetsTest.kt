package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.Compass
import com.arc.launcher.data.Countdown
import com.arc.launcher.data.DayForecast
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.GlassTint
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.Quotes
import com.arc.launcher.data.Steps
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WorldClock
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar

/** v0.18: weather, steps, compass, quote, countdown, music and world clock widgets, plus the glass look. */
@RunWith(AndroidJUnit4::class)
class V018WidgetsTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Chrome", "Maps").map(::fakeApp)
    /** Mon 14 Dec 2026, 10:00 local. */
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 14, 10, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val today = LocalDate.of(2026, 12, 14).toEpochDay()

    private class FakeDevice(
        val weather: WeatherInfo? = null,
        val stepSensor: Boolean = true,
        var activity: Boolean = true,
        val compass: Flow<Float>? = flowOf(90f),
        val mediaAccess: Boolean = true,
        val playing: MediaInfo? = null,
    ) : DeviceInfo {
        val commands = mutableListOf<MediaCommand>()
        override suspend fun weather() = weather
        override fun hasStepSensor() = stepSensor
        override fun hasActivityAccess() = activity
        override suspend fun stepsToday() = 4_321
        override fun headings() = compass
        override fun hasMediaAccess() = mediaAccess
        override fun media(): Flow<MediaInfo?> = flowOf(playing)
        override fun mediaCommand(command: MediaCommand) { commands += command }
    }

    private val events = mutableListOf<LauncherEvent>()

    private fun show(kind: BuiltInWidget, device: DeviceInfo = FakeDevice(), look: Appearance = Appearance()): LauncherViewModel {
        val store = WidgetStore().apply { appearance = look }
        val vm = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = FakeWidgets(), now = { now })
            .also { it.refresh() }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == kind.provider }))
        val ticks = flowOf(now)
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides ticks) {
                LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
            }
        }
        rule.onNodeWithTag("builtin_${kind.name.lowercase()}", useUnmergedTree = true).assertIsDisplayed()
        return vm
    }

    // ---- pure logic ----

    @Test fun allSevenAreInThePicker() {
        val names = BuiltInWidget.options().map { it.label }
        listOf("Weather & forecast", "Steps today", "Compass", "Daily quote", "Countdown", "Music controls", "World clock")
            .forEach { assertTrue(it, it in names) }
    }

    @Test fun weatherParsesTheForecast() {
        val json = """{"current":{"temperature_2m":24.6,"weather_code":3},
            "daily":{"time":["2026-12-14","2026-12-15"],"weather_code":[3,61],"temperature_2m_max":[27.2,25.0],"temperature_2m_min":[18.4,17.6]}}"""
        val w = Weather.parse(json)!!
        assertEquals(25, w.tempC)
        assertEquals(listOf(DayForecast(today, 3, 27, 18), DayForecast(today + 1, 61, 25, 18)), w.daily)
        assertTrue(Weather.url(12.97, 77.59).contains("daily=weather_code,temperature_2m_max,temperature_2m_min"))
        // Older cached replies without a forecast still parse.
        assertEquals(WeatherInfo(20, 0), Weather.parse("""{"current":{"temperature_2m":20,"weather_code":0}}"""))
        assertEquals("☂", Weather.symbol(61))
    }

    @Test fun stepsCountFromMidnightAndSurviveReboots() {
        val (first, base) = Steps.today(10_000f, null, today)
        assertEquals(0, first)
        assertEquals(1_250, Steps.today(11_250f, base, today).first)
        // Phone restarted: the counter starts again at 0.
        val (afterReboot, newBase) = Steps.today(300f, base, today)
        assertEquals(300, afterReboot)
        assertEquals(500, Steps.today(500f, newBase, today).first)
        // Next day starts from zero.
        assertEquals(0, Steps.today(12_000f, base, today + 1).first)
    }

    @Test fun compassDirections() {
        assertEquals("N", Compass.direction(0f))
        assertEquals("N", Compass.direction(350f))
        assertEquals("NE", Compass.direction(40f))
        assertEquals("W", Compass.direction(-90f))
        assertEquals("180° S", Compass.text(180f))
    }

    @Test fun countdownMaths() {
        val c = Countdown.Config(today + 18, "New Year")
        assertEquals(c, Countdown.decode(Countdown.encode(c)))
        assertNull(Countdown.decode(""))
        assertEquals(18L, Countdown.daysLeft(c.epochDay, now))
        assertEquals("18 days", Countdown.text(18))
        assertEquals("Today", Countdown.text(0))
        assertEquals("1 day", Countdown.text(1))
        assertEquals("3 days ago", Countdown.text(-3))
    }

    @Test fun worldClockMaths() {
        assertEquals(listOf("London", "New York", "Tokyo"), WorldClock.decode(null).map { it.name })
        val two = WorldClock.CITIES.filter { it.name in setOf("Dubai", "India") }
        assertEquals(two, WorldClock.decode(WorldClock.encode(two)))
        val utc = ZoneId.of("UTC")
        val t = java.time.ZonedDateTime.of(2026, 12, 14, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals("+5:30", WorldClock.offset(t, "Asia/Kolkata", utc))
        assertEquals("−5 h", WorldClock.offset(t, "America/New_York", utc))
        assertEquals("Same time", WorldClock.offset(t, "Europe/London", utc))
        assertEquals("15:30", WorldClock.time(t, "Asia/Kolkata", true))
    }

    @Test fun quotesChangeDailyAndCoverTheList() {
        assertTrue(Quotes.ALL.size >= 100)
        assertTrue(Quotes.forDay(today) != Quotes.forDay(today + 1))
        assertTrue(Quotes.forDay(today) != Quotes.forDay(today, skip = 1))
        assertEquals(Quotes.ALL.size, (0 until Quotes.ALL.size).map { Quotes.forDay(today + it) }.toSet().size)
    }

    @Test fun glassSettingsAreSaved() {
        val look = Appearance(glassTint = GlassTint.OCEAN, glassOpacity = 55)
        assertEquals(look, Appearance.decode(look.encode()))
        assertEquals(90, Appearance.decode(mapOf("glass_opacity" to "200")).glassOpacity)
        assertEquals(35, Appearance().glassOpacity)
    }

    // ---- on screen ----

    @Test @org.robolectric.annotation.Config(qualifiers = "w411dp-h891dp") // a typical phone
    fun weatherWidgetShowsTodayAndForecast() {
        val daily = (0..4).map { DayForecast(today + it, if (it == 1) 61 else 0, 28 - it, 18) }
        show(BuiltInWidget.WEATHER, FakeDevice(weather = WeatherInfo(26, 2, daily)), Appearance(weather = true))
        rule.onNodeWithTag("weather_temp", useUnmergedTree = true).assertTextContains("26°")
        rule.onNodeWithTag("forecast_4", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun weatherOffOffersToTurnItOn() {
        val vm = show(BuiltInWidget.WEATHER)
        rule.onNodeWithTag("weather_allow", useUnmergedTree = true).performClick()
        assertTrue(vm.state.value.appearance.weather)
        assertTrue(LauncherEvent.RequestLocation in events)
    }

    @Test fun stepsWidget() {
        show(BuiltInWidget.STEPS)
        rule.onNodeWithTag("steps_text", useUnmergedTree = true).assertTextContains("4,321")
    }

    @Test fun stepsAsksForPermission() {
        show(BuiltInWidget.STEPS, FakeDevice(activity = false))
        rule.onNodeWithTag("steps_allow", useUnmergedTree = true).performClick()
        assertTrue(LauncherEvent.RequestActivityAccess in events)
    }

    @Test fun compassWidget() {
        show(BuiltInWidget.COMPASS)
        rule.onNodeWithTag("compass_text", useUnmergedTree = true).assertTextContains("90° E")
    }

    @Test fun compassMissing() {
        show(BuiltInWidget.COMPASS, FakeDevice(compass = null))
        rule.onNodeWithTag("compass_none", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun quoteTapShowsAnother() {
        show(BuiltInWidget.QUOTE)
        val first = Quotes.forDay(today).text
        rule.onNodeWithTag("quote_text", useUnmergedTree = true).assertTextContains(first, substring = true)
        rule.onNodeWithTag("builtin_quote", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("quote_text", useUnmergedTree = true).assertTextContains(Quotes.forDay(today, 1).text, substring = true)
    }

    @Test fun countdownIsSetFromItsDialog() {
        val vm = show(BuiltInWidget.COUNTDOWN)
        rule.onNodeWithTag("countdown_empty", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("countdown_label").performTextReplacement("Trip")
        rule.onNodeWithTag("countdown_save").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        val id = vm.state.value.widgets.single().id
        val saved = Countdown.decode(vm.state.value.notes[id])
        assertNotNull(saved)
        assertEquals("Trip", saved!!.label)
        // Shows the days left.
        vm.onEvent(LauncherEvent.SetNote(id, Countdown.encode(Countdown.Config(today + 18, "Trip"))))
        rule.onNodeWithTag("countdown_text", useUnmergedTree = true).assertTextContains("18 days")
    }

    @Test fun musicShowsSongAndSendsCommands() {
        val device = FakeDevice(playing = MediaInfo("Kesariya", "Arijit Singh", playing = true, packageName = "pkg.music"))
        show(BuiltInWidget.MUSIC, device)
        rule.onNodeWithTag("music_title", useUnmergedTree = true).assertTextContains("Kesariya")
        rule.onNodeWithTag("music_play", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("music_next", useUnmergedTree = true).performClick()
        assertTrue(LauncherEvent.Media(MediaCommand.PLAY_PAUSE) in events)
        assertTrue(LauncherEvent.Media(MediaCommand.NEXT) in events)
    }

    @Test fun musicAsksForNotificationAccess() {
        show(BuiltInWidget.MUSIC, FakeDevice(mediaAccess = false))
        rule.onNodeWithTag("music_allow", useUnmergedTree = true).performClick()
        assertTrue(LauncherEvent.EnableNotificationAccess in events)
    }

    @Test fun worldClockCitiesAreChosen() {
        val vm = show(BuiltInWidget.WORLD_CLOCK)
        rule.onNodeWithTag("worldclock_Tokyo", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("builtin_world_clock", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("city_Tokyo").performClick() // untick
        rule.onNodeWithTag("city_list").performScrollToNode(hasTestTag("city_India"))
        rule.onNodeWithTag("city_India").performClick()
        rule.onNodeWithTag("worldclock_save").performSemanticsAction(SemanticsActions.OnClick)
        val id = vm.state.value.widgets.single().id
        assertEquals(listOf("London", "New York", "India"), WorldClock.decode(vm.state.value.notes[id]).map { it.name })
        rule.onNodeWithTag("worldclock_India", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun glassTintIsPickedInSettings() {
        val vm = show(BuiltInWidget.QUOTE)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("glass_tint").performScrollTo().performClick()
        rule.onNodeWithTag("glass_tint_OCEAN").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(GlassTint.OCEAN, vm.state.value.appearance.glassTint)
        rule.onNodeWithTag("glass_opacity").performScrollTo().assertIsDisplayed()
    }
}
