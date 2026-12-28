package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Bands
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.CellBand
import com.arc.launcher.data.CellDetails
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.LinkQuality
import com.arc.launcher.data.NetDetails
import com.arc.launcher.data.NetQuality
import com.arc.launcher.data.NetType
import com.arc.launcher.data.Quality
import com.arc.launcher.data.Traffic
import com.arc.launcher.data.WifiDetails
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

/** v0.35: band, tower, signal, Wi-Fi link and link quality in the speed widget. */
@RunWith(AndroidJUnit4::class)
class V035Test {
    @get:Rule val rule = createComposeRule()

    @Test fun bandsFromChannels() {
        assertEquals(CellBand("B3", 1800, 1350), Bands.lte(1350))
        assertEquals("B40", Bands.lte(38750)!!.name)
        assertEquals("B28", Bands.lte(9410)!!.name)
        assertEquals("B41", Bands.lte(40000)!!.name)
        // A band the modem reports wins over the lookup.
        assertEquals("B5", Bands.lte(1350, reported = 5)!!.name)
        assertNull(Bands.lte(null)); assertNull(Bands.lte(99_999))
        assertEquals(CellBand("n78", 3550, 636_666), Bands.nr(636_666))
        assertEquals("n28", Bands.nr(151_600)!!.name)
        assertEquals("n258", Bands.nr(2_070_831)!!.name)
        assertEquals("B3 (1800 MHz)", Bands.lte(1350)!!.text)
        assertEquals(36, Bands.wifiChannel(5180)); assertEquals(6, Bands.wifiChannel(2437)); assertEquals(1, Bands.wifiChannel(5955))
        assertEquals("5 GHz", Bands.wifiBand(5180)); assertEquals("2.4 GHz", Bands.wifiBand(2437)); assertEquals("6 GHz", Bands.wifiBand(6115))
        assertEquals("Wi-Fi 6", Bands.wifiStandard(6)); assertNull(Bands.wifiStandard(0))
    }

    @Test fun qualityRatings() {
        assertEquals(Quality.EXCELLENT, NetQuality.cell(-85, true))
        assertEquals(Quality.GOOD, NetQuality.cell(-100, true))
        assertEquals(Quality.FAIR, NetQuality.cell(-112, true))
        assertEquals(Quality.POOR, NetQuality.cell(-120, true))
        assertEquals(Quality.GOOD, NetQuality.cell(-80, false))
        assertEquals(Quality.NONE, NetQuality.cell(null, true))
        assertEquals(Quality.EXCELLENT, NetQuality.wifi(-50)); assertEquals(Quality.FAIR, NetQuality.wifi(-72)); assertEquals(Quality.NONE, NetQuality.wifi(-127))
        assertEquals(LinkQuality(20, 13), NetQuality.probe(listOf(30, 20, 40, 30)))
        assertEquals("Good", LinkQuality(20, 10).label)
        assertEquals("Okay", LinkQuality(120, 30).label)
        assertEquals("Laggy", LinkQuality(300, 10).label)
        assertNull(NetQuality.probe(emptyList()))
    }

    private val jio = CellDetails(
        "5G NSA", "Jio", listOf(CellBand("B3", 1800, 1350), CellBand("n78", 3550, 636_666)),
        cellId = 123_456_789, tac = 4021, pci = 211, rsrp = -95, rsrq = -11, sinr = 14,
    )

    @Test fun summaries() {
        assertEquals("Jio 5G NSA · B3 · Good", NetDetails(NetType.MOBILE, jio).summary())
        val wifi = WifiDetails("HomeNet", 5180, "Wi-Fi 6", -52, 866, 433)
        assertEquals("HomeNet · 5 GHz · Excellent", NetDetails(NetType.WIFI, jio, wifi).summary())
        assertEquals(Quality.EXCELLENT, NetDetails(NetType.WIFI, jio, wifi).signalQuality())
        assertEquals("Offline", NetDetails(NetType.OFFLINE).summary())
    }

    private class FakeNet(var details: NetDetails) : DeviceInfo {
        override fun traffic() = Traffic(0, 0, 0)
        override fun netType() = details.type
        override suspend fun netDetails() = details
        override suspend fun linkProbe() = LinkQuality(24, 3)
    }

    private val events = mutableListOf<LauncherEvent>()

    private fun waitFor(tag: String) = rule.waitUntil(5_000) {
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun show(device: DeviceInfo) {
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), WidgetStore(), Dispatchers.Unconfined, widgetSource = FakeWidgets())
            .also { it.refresh() }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == BuiltInWidget.SPEED.provider }))
        val ticks = MutableStateFlow(1L)
        val clock = flowOf(0L)
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides clock, LocalSecondTicks provides ticks, com.arc.launcher.ui.LocalIoDispatcher provides Dispatchers.Unconfined) {
                LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
            }
        }
        rule.onNodeWithTag("builtin_speed", useUnmergedTree = true).assertIsDisplayed()
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun summaryLineAndDetailsSheet() {
        val wifi = WifiDetails("HomeNet", 5180, "Wi-Fi 6", -52, 866, 433)
        show(FakeNet(NetDetails(NetType.WIFI, jio, wifi)))
        waitFor("net_summary")
        rule.onNodeWithTag("net_summary", useUnmergedTree = true).assertTextEquals("HomeNet · 5 GHz · Excellent")
        rule.onNodeWithTag("net_bars_4", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("net_info", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("net_sheet").assertIsDisplayed()
        rule.onNodeWithTag("net_wifi_band").assertTextEquals("5 GHz · ch 36 · Wi-Fi 6")
        rule.onNodeWithTag("net_wifi_signal").assertTextEquals("-52 dBm · Excellent")
        rule.onNodeWithTag("net_wifi_link").assertTextEquals("↓ 866 / ↑ 433 Mbps")
        rule.onNodeWithTag("net_cell_tech").performScrollTo().assertTextEquals("Jio · 5G NSA")
        rule.onNodeWithTag("net_cell_band").performScrollTo().assertTextEquals("B3 (1800 MHz), n78 (3550 MHz)")
        rule.onNodeWithTag("net_cell_tower").performScrollTo().assertTextEquals("Cell 123456789 · TAC 4021 · PCI 211")
        rule.onNodeWithTag("net_cell_signal").performScrollTo().assertTextEquals("-95 dBm · Good")
        rule.onNodeWithTag("net_cell_quality").performScrollTo().assertTextEquals("-11 dB · 14 dB")
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("24 ms · 3 ms · Good")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("net_link").performScrollTo().assertTextEquals("24 ms · 3 ms · Good")
        rule.onNodeWithTag("net_allow").assertDoesNotExist()
        rule.onNodeWithTag("net_sheet_close").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("net_sheet").assertDoesNotExist()
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun asksForLocationWhenBandAndTowerAreHidden() {
        val noId = CellDetails("4G", "Airtel", rsrp = -108, rsrq = -14, sinr = 3)
        show(FakeNet(NetDetails(NetType.MOBILE, noId, locationNeeded = true)))
        waitFor("net_summary")
        rule.onNodeWithTag("net_summary", useUnmergedTree = true).assertTextEquals("Airtel 4G · Fair")
        rule.onNodeWithTag("net_info", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("net_cell_band").assertTextEquals("—")
        rule.onNodeWithTag("net_cell_tower").assertTextEquals("—")
        rule.onNodeWithTag("net_allow").performScrollTo().performClick()
        assertTrue(LauncherEvent.RequestNetDetailsAccess in events)
    }
}
