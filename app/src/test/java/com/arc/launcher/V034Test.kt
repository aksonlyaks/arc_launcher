package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.ChargingItem
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.MusicItem
import com.arc.launcher.data.NetSpeed
import com.arc.launcher.data.NetType
import com.arc.launcher.data.NotchPick
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.data.Rate
import com.arc.launcher.data.SpeedItem
import com.arc.launcher.data.SpeedTestResult
import com.arc.launcher.data.SpeedTestStage
import com.arc.launcher.data.SpeedUnit
import com.arc.launcher.data.Traffic
import com.arc.launcher.ui.DynamicNotch
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalSecondTicks
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.CompletableDeferred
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

/** v0.34: internet speed widget, notch speed pill and speed test. */
@RunWith(AndroidJUnit4::class)
class V034Test {
    @get:Rule val rule = createComposeRule()

    @Test fun rateAndFormatting() {
        val r = NetSpeed.rate(Traffic(1_000, 500, 0), Traffic(2_501_000, 120_500, 1_000))
        assertEquals(Rate(2_500_000, 120_000), r)
        // Half a second: doubled. Counter reset: 0. No time: 0.
        assertEquals(Rate(2_000, 0), NetSpeed.rate(Traffic(0, 900, 0), Traffic(1_000, 100, 500)))
        assertEquals(Rate(0, 0), NetSpeed.rate(Traffic(0, 0, 5), Traffic(9, 9, 5)))
        assertEquals("2.5 MB/s", NetSpeed.format(2_500_000, SpeedUnit.MB_S))
        assertEquals("340 KB/s", NetSpeed.format(340_123, SpeedUnit.MB_S))
        assertEquals("120 MB/s", NetSpeed.format(120_000_000, SpeedUnit.MB_S))
        assertEquals("20.0 Mbps", NetSpeed.format(2_500_000, SpeedUnit.MBPS))
        assertEquals("800 kbps", NetSpeed.format(100_000, SpeedUnit.MBPS))
        assertEquals("1.20 Gbps", NetSpeed.format(150_000_000, SpeedUnit.MBPS))
        assertEquals("2.4M", NetSpeed.short(2_400_000)); assertEquals("12M", NetSpeed.short(12_400_000)); assertEquals("180K", NetSpeed.short(180_000))
        assertEquals(20.0, NetSpeed.mbps(2_500_000, 1_000), 0.001)
        assertEquals("45.3", NetSpeed.mbpsText(45.26)); assertEquals("312", NetSpeed.mbpsText(312.4))
        assertEquals(SpeedUnit.MBPS, SpeedUnit.of("mbps")); assertEquals(SpeedUnit.MB_S, SpeedUnit.of(null))
        var h = emptyList<Rate>(); repeat(40) { h = NetSpeed.push(h, Rate(it.toLong(), 0)) }
        assertEquals(NetSpeed.HISTORY, h.size); assertEquals(39L, h.last().down)
    }

    @Test fun notchSpeedIsOptInAndLowestPriority() {
        val speed = SpeedItem(2_000_000, 50_000)
        val song = MusicItem("m", "p", "Song", "Artist", playing = true)
        val off = NotchSettings(enabled = true)
        assertNull(NotchPick.pick(listOf(speed), null, off))
        val on = off.copy(speed = true)
        assertEquals(speed, NotchPick.pick(listOf(speed), null, on))
        assertEquals(song, NotchPick.pick(listOf(speed, song), null, on))
        assertEquals(ChargingItem(50), NotchPick.pick(listOf(speed), ChargingItem(50), on))
        // Saved and read back.
        assertTrue(NotchSettings.decode(on.encode()).speed)
        assertTrue(!NotchSettings.decode(emptyMap()).speed)
        assertTrue(BuiltInWidget.options().any { it.label == "Internet speed" })
    }

    @Test fun notchPillShowsSpeeds() {
        rule.setContent { DynamicNotch(SpeedItem(2_400_000, 180_000), idle = false) }
        rule.onNodeWithTag("notch_speed", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("notch_speed_down", useUnmergedTree = true).assertTextEquals("↓2.4M")
        rule.onNodeWithTag("notch_speed_up", useUnmergedTree = true).assertTextEquals("↑180K")
    }

    private class FakeNet(var supported: Boolean = true) : DeviceInfo {
        var rx = 0L; var tx = 0L
        val gate = CompletableDeferred<SpeedTestResult?>()
        var tests = 0
        override fun traffic() = if (supported) Traffic(rx, tx, 0) else null
        override fun netType() = NetType.WIFI
        override suspend fun speedTest(progress: (SpeedTestStage) -> Unit): SpeedTestResult? {
            tests++
            progress(SpeedTestStage.Download(48.2))
            return gate.await()
        }
    }

    private fun show(device: DeviceInfo, ticks: MutableStateFlow<Long>): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), WidgetStore(), Dispatchers.Unconfined, widgetSource = FakeWidgets())
            .also { it.refresh() }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == BuiltInWidget.SPEED.provider }))
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides flowOf(0L), LocalSecondTicks provides ticks, com.arc.launcher.ui.LocalIoDispatcher provides Dispatchers.Unconfined) {
                LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
            }
        }
        rule.onNodeWithTag("builtin_speed", useUnmergedTree = true).assertIsDisplayed()
        return vm
    }

    private fun textOf(tag: String) = rule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes()
        .firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun widgetShowsLiveSpeedTogglesUnitAndRunsATest() {
        val net = FakeNet()
        val ticks = MutableStateFlow(1_000L)
        val vm = show(net, ticks)
        rule.onNodeWithTag("speed_net", useUnmergedTree = true).assertTextEquals("Wi-Fi")
        net.rx = 2_500_000; net.tx = 120_000
        ticks.value = 2_000L
        rule.waitForIdle()
        // Readings come off the main thread; wait for them.
        rule.waitUntil(5_000) { textOf("speed_down") == "2.5 MB/s" }
        rule.onNodeWithTag("speed_down", useUnmergedTree = true).assertTextEquals("2.5 MB/s")
        rule.onNodeWithTag("speed_up", useUnmergedTree = true).assertTextEquals("120 KB/s")

        rule.onNodeWithTag("speed_unit", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.notes.values.contains("mbps"))
        rule.waitUntil(5_000) { textOf("speed_down") == "20.0 Mbps" }

        rule.onNodeWithTag("builtin_speed", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("speed_stage", useUnmergedTree = true).assertTextContains("48.2 Mbps", substring = true)
        // A second tap while testing doesn't start another.
        rule.onNodeWithTag("builtin_speed", useUnmergedTree = true).performClick()
        assertEquals(1, net.tests)
        net.gate.complete(SpeedTestResult(48.2, 12.04, 18))
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("speed_result"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("speed_result", useUnmergedTree = true).assertTextEquals("Test ↓ 48.2 ↑ 12.0 Mbps · 18 ms")
    }

    @Test fun failedTestAndPhonesWithoutCounters() {
        val net = FakeNet(supported = false)
        show(net, MutableStateFlow(1L))
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("speed_unsupported"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("speed_unsupported", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("builtin_speed", useUnmergedTree = true).performClick()
        net.gate.complete(null)
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("speed_failed"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("speed_failed", useUnmergedTree = true).assertIsDisplayed()
    }
}
