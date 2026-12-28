package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BandEvent
import com.arc.launcher.data.BandEventKind
import com.arc.launcher.data.BandHistory
import com.arc.launcher.data.BandRecorder
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.CellBand
import com.arc.launcher.data.CellDetails
import com.arc.launcher.data.CityWeather
import com.arc.launcher.data.DayForecast
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.NetDetails
import com.arc.launcher.data.NetSnapshot
import com.arc.launcher.data.NetType
import com.arc.launcher.data.Traffic
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.WifiDetails
import com.arc.launcher.data.WorldClock
import com.arc.launcher.data.weatherCity
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalSecondTicks
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** v0.36: band switch history, weather location, clock fix and the multi-city weather widget. */
@RunWith(AndroidJUnit4::class)
class V036Test {
    @get:Rule val rule = createComposeRule()

    private fun lte(band: String?, cell: Long?, nr: String? = null, rsrp: Int = -95) = NetDetails(
        NetType.MOBILE,
        CellDetails(if (nr != null) "5G NSA" else "4G", "Jio", listOfNotNull(band?.let { CellBand(it, null, null) }, nr?.let { CellBand(it, null, null) }), cellId = cell, rsrp = rsrp),
    )
    private fun snap(d: NetDetails) = NetSnapshot.of(d)!!

    @Test fun switchesAreClassified() {
        val base = snap(lte("B3", 100))
        assertTrue(BandHistory.diff(null, base, 0).isEmpty())
        assertTrue(BandHistory.diff(base, base, 1).isEmpty())
        // 5G leg comes and goes.
        val add = BandHistory.diff(base, snap(lte("B3", 100, "n78")), 1).single()
        assertEquals(BandEvent(1, BandEventKind.NR_ADD, "B3", "n78", -95), add)
        val drop = BandHistory.diff(snap(lte("B3", 100, "n78")), base, 2).single()
        assertEquals(BandEventKind.NR_DROP, drop.kind); assertEquals("n78", drop.from)
        // Same tower, other band; other tower.
        assertEquals(BandEvent(3, BandEventKind.BAND, "B3", "B40", -95), BandHistory.diff(base, snap(lte("B40", 100)), 3).single())
        val tower = BandHistory.diff(base, snap(lte("B40", 200)), 4).single()
        assertEquals(BandEventKind.TOWER, tower.kind); assertEquals("100 (B3)", tower.from); assertEquals("200 (B40)", tower.to)
        // Blank readings are not changes.
        assertTrue(BandHistory.diff(base, snap(lte(null, null)), 5).isEmpty())
        // Mobile to Wi-Fi; Wi-Fi band.
        val wifi = snap(NetDetails(NetType.WIFI, wifi = WifiDetails("Home", 2437, rssi = -60)))
        assertEquals(BandEvent(6, BandEventKind.NETWORK, "4G", "Wi-Fi", -95), BandHistory.diff(base, wifi, 6).single())
        val wifi5 = snap(NetDetails(NetType.WIFI, wifi = WifiDetails("Home", 5180, rssi = -50)))
        assertEquals(BandEvent(7, BandEventKind.BAND, "2.4 GHz", "5 GHz", -60), BandHistory.diff(wifi, wifi5, 7).single())
        // 4G to 3G.
        val g3 = snap(NetDetails(NetType.MOBILE, CellDetails("3G", "Jio", dbm = -90)))
        assertEquals(BandEventKind.NETWORK, BandHistory.diff(base, g3, 8).single().kind)
    }

    @Test fun recorderKeepsHistoryAndSummarises() {
        var saved: String? = null
        val r = BandRecorder({ saved }, { saved = it })
        r.record(lte("B3", 100), 1_000)
        r.record(lte(null, null), 2_000) // a gap
        r.record(lte("B3", 100, "n78"), 3_000)
        r.record(lte("B3", 100), 4_000)
        r.record(lte("B40", 100), 5_000)
        val h = r.history()
        assertEquals(listOf(BandEventKind.BAND, BandEventKind.NR_DROP, BandEventKind.NR_ADD), h.map { it.kind })
        // Survives a restart.
        assertEquals(h, BandRecorder({ saved }, {}).history())
        assertTrue(BandHistory.summary(h, 6_000).startsWith("3 switches in the last hour"))
        assertEquals("No switches in the last hour", BandHistory.summary(h, 10_000_000))
        r.clear()
        assertTrue(r.history().isEmpty()); assertEquals("", saved)
        var big = emptyList<BandEvent>()
        repeat(250) { big = BandHistory.add(big, listOf(BandEvent(it.toLong(), BandEventKind.BAND, "a", "b"))) }
        assertEquals(BandHistory.MAX, big.size); assertEquals(249L, big.first().at)
    }

    @Test fun weatherPlaceAndCitiesAreSaved() {
        val pune = WorldClock.City("Pune", "Asia/Kolkata", 18.52, 73.86, "Maharashtra, India")
        val look = Appearance(weather = true, weatherPlace = WorldClock.encode(listOf(pune)))
        val back = Appearance.decode(look.encode())
        assertEquals("Pune", back.weatherCity!!.name)
        assertNull(Appearance().weatherCity)
        val cfg = CityWeather.Config(listOf(pune, WorldClock.CITIES.first()), week = true)
        val decoded = CityWeather.decode(CityWeather.encode(cfg))
        assertTrue(decoded.week); assertEquals(listOf("Pune", "London"), decoded.cities.map { it.name })
        assertTrue(CityWeather.decode(null).cities.isEmpty())
        assertEquals(CityWeather.MAX, CityWeather.decode(CityWeather.encode(CityWeather.Config(List(12) { pune.copy(name = "P$it") }))).cities.size)
        assertEquals("Today", CityWeather.dayName(100, 100))
        assertTrue(BuiltInWidget.options().any { it.label == "Weather – cities" })
    }

    // ---- UI ----

    private val today = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
    private val week = (0L until 7L).map { DayForecast(today + it, if (it % 2 == 0L) 0 else 61, 30 + it.toInt(), 20) }

    private class Fake(val details: NetDetails? = null, val week: List<DayForecast> = emptyList()) : DeviceInfo {
        var saved: String? = null
        val recorder = BandRecorder({ saved }, { saved = it })
        override fun traffic() = Traffic(0, 0, 0)
        override fun netType() = details?.type ?: NetType.OFFLINE
        override suspend fun netDetails() = details?.also { recorder.record(it, System.currentTimeMillis()) }
        override fun bandRecorder() = recorder
        override suspend fun weather() = WeatherInfo(27, 0, week)
        override suspend fun weatherAt(lat: Double, lon: Double) = WeatherInfo(if (lat > 30) 12 else 29, 3, week)
        override suspend fun searchPlaces(query: String) = emptyList<WorldClock.City>()
    }

    private val events = mutableListOf<LauncherEvent>()

    private fun show(kind: BuiltInWidget, device: DeviceInfo, look: Appearance = Appearance()): LauncherViewModel {
        val store = WidgetStore().apply { appearance = look }
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), store, Dispatchers.Unconfined, widgetSource = FakeWidgets())
            .also { it.refresh() }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == kind.provider }))
        val ticks = MutableStateFlow(1L); val clock = flowOf(System.currentTimeMillis())
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides clock, LocalSecondTicks provides ticks, com.arc.launcher.ui.LocalIoDispatcher provides Dispatchers.Unconfined) {
                LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
            }
        }
        rule.onNodeWithTag("builtin_${kind.name.lowercase()}", useUnmergedTree = true).assertIsDisplayed()
        return vm
    }

    private fun waitFor(tag: String, unmerged: Boolean = true) = rule.waitUntil(15_000) {
        rule.onAllNodes(hasTestTag(tag), useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty()
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun detailsShowSwitchHistory() {
        val device = Fake(lte("B3", 100))
        device.recorder.record(lte("B3", 100, "n78"), System.currentTimeMillis() - 60_000)
        device.recorder.record(lte("B3", 100), System.currentTimeMillis() - 30_000)
        device.recorder.record(lte("B40", 200), System.currentTimeMillis() - 10_000)
        show(BuiltInWidget.SPEED, device)
        runCatching { waitFor("net_info") }.onFailure { java.io.File("/tmp/tree1.txt").writeText(rule.onRoot(useUnmergedTree = true).printToString()); throw it }
        rule.onNodeWithTag("net_info", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("band_summary").performScrollTo()
        rule.onNodeWithTag("band_summary").assertTextEquals("3 switches in the last hour · most: Tower change")
        rule.onNodeWithTag("band_event_0").assertExists()
        rule.onNodeWithTag("band_clear").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(device.recorder.history().isEmpty())
        rule.onNodeWithTag("band_summary").assertTextEquals("No switches in the last hour")
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun clockWeatherHalfIsTappable() {
        show(BuiltInWidget.FLIP_WEATHER, Fake(week = week), Appearance(weather = true))
        waitFor("flip_weather")
        rule.onNodeWithTag("flip_weather", useUnmergedTree = true).assert(androidx.compose.ui.test.hasClickAction())
    }

    // A text field in a dialog never settles on large Robolectric screens.
    @Config(qualifiers = "w320dp-h470dp")
    @Test fun weatherPlaceSheetPicksACityOrMyLocation() {
        val look = MutableStateFlow(Appearance(weather = true))
        var open = MutableStateFlow(true)
        rule.setContent {
            val l by look.collectAsState(); val o by open.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides Fake()) {
                if (o) com.arc.launcher.ui.WeatherPlaceDialog(l, { e -> events += e; if (e is LauncherEvent.SetAppearance) look.value = e.appearance }) { open.value = false }
            }
        }
        rule.onNodeWithTag("weather_place_now").assertTextEquals("Now: your location")
        rule.onNodeWithTag("city_Tokyo").performClick()
        rule.waitForIdle()
        assertEquals("Tokyo", look.value.weatherCity!!.name)
        assertTrue(look.value.weather)
        rule.onNodeWithTag("weather_place_dialog").assertDoesNotExist()
        open.value = true
        rule.waitForIdle()
        rule.onNodeWithTag("weather_place_now").assertTextEquals("Now: Tokyo, Japan")
        rule.onNodeWithTag("weather_place_mine").performClick()
        rule.waitForIdle()
        assertNull(look.value.weatherCity)
        assertTrue(LauncherEvent.RequestLocation in events)
    }

    // A text field in a dialog never settles on large Robolectric screens.
    @Config(qualifiers = "w320dp-h470dp")
    @Test fun cityWeatherWidgetTodayAndWeek() {
        val vm = show(BuiltInWidget.CITY_WEATHER, Fake(week = week))
        rule.onNodeWithTag("cityweather_empty", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("cityweather_dialog").assertIsDisplayed()
        rule.onNodeWithTag("city_Tokyo").performScrollTo().performClick()
        rule.onNodeWithTag("city_list").performScrollToNode(hasTestTag("city_Dubai"))
        rule.onNodeWithTag("city_Dubai").performClick()
        rule.onNodeWithTag("cityweather_save").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle()
        runCatching { waitFor("cityweather_temp_Tokyo") }.onFailure { java.io.File("/tmp/tree2.txt").writeText(rule.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).printToString()); throw it }
        rule.onNodeWithTag("cityweather_temp_Tokyo", useUnmergedTree = true).assertTextEquals("☁ 12°")
        rule.onNodeWithTag("cityweather_list", useUnmergedTree = true).performScrollToNode(hasTestTag("cityweather_row_Dubai"))
        rule.onNodeWithTag("cityweather_temp_Dubai", useUnmergedTree = true).assertTextEquals("☁ 29°")
        rule.onNodeWithTag("cityweather_hilo_Tokyo", useUnmergedTree = true).assertTextEquals("30° / 20°")

        rule.onNodeWithTag("cityweather_list", useUnmergedTree = true).performScrollToNode(hasTestTag("cityweather_row_Tokyo"))
        rule.onNodeWithTag("cityweather_week", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.notes.values.any { it.startsWith("W\t") })
        waitFor("cityweather_weekrow_Tokyo")
        rule.onNodeWithTag("cityweather_day_Tokyo_$today", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("cityweather_header_$today", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("cityweather_day_Tokyo_${today + 2}", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("cityweather_today", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.notes.values.any { it.startsWith("T\t") })
    }
}
