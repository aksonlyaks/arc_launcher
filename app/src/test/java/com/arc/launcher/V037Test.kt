package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.NetSpeed
import com.arc.launcher.data.NetType
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.data.Rate
import com.arc.launcher.data.SpeedPillMode
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.37: when the notch speed pill shows — while data moves, always, or only on mobile data. */
@RunWith(AndroidJUnit4::class)
class V037Test {
    @get:Rule val rule = createComposeRule()

    @Test fun pillModes() {
        val busy = Rate(500_000, 20_000); val quiet = Rate(1_000, 0)
        assertTrue(NetSpeed.showPill(SpeedPillMode.MOVING, busy, NetType.WIFI, true))
        assertFalse(NetSpeed.showPill(SpeedPillMode.MOVING, quiet, NetType.WIFI, true))
        assertTrue(NetSpeed.showPill(SpeedPillMode.ALWAYS, quiet, NetType.WIFI, true))
        assertTrue(NetSpeed.showPill(SpeedPillMode.ALWAYS, null, NetType.OFFLINE, true))
        assertTrue(NetSpeed.showPill(SpeedPillMode.MOBILE, busy, NetType.MOBILE, true))
        assertFalse(NetSpeed.showPill(SpeedPillMode.MOBILE, busy, NetType.WIFI, true))
        assertFalse(NetSpeed.showPill(SpeedPillMode.MOBILE, quiet, NetType.MOBILE, true))
        // Never with the screen off.
        SpeedPillMode.entries.forEach { assertFalse(NetSpeed.showPill(it, busy, NetType.MOBILE, false)) }
        // Saved and read back; older settings default to "while data moves".
        val s = NotchSettings(enabled = true, speed = true, speedMode = SpeedPillMode.MOBILE)
        assertEquals(SpeedPillMode.MOBILE, NotchSettings.decode(s.encode()).speedMode)
        assertEquals(SpeedPillMode.MOVING, NotchSettings.decode(emptyMap()).speedMode)
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun chooseModeInSettings() {
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Maps"))), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenSettings)
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(notch = NotchSettings(enabled = true))))
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false, accessibilityEnabled = true, notificationAccess = true)
        }
        rule.onNodeWithTag("notch_speed_mode_ALWAYS", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("notch_speed_toggle", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.appearance.notch.speed)
        rule.onNodeWithTag("notch_speed_mode_MOVING", useUnmergedTree = true).performScrollTo().assertIsSelected()
        rule.onNodeWithTag("notch_speed_mode_MOBILE", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(SpeedPillMode.MOBILE, vm.state.value.appearance.notch.speedMode)
        rule.onNodeWithTag("notch_speed_mode_ALWAYS", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(SpeedPillMode.ALWAYS, vm.state.value.appearance.notch.speedMode)
    }
}
