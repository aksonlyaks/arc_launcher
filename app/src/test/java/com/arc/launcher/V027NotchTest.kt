package com.arc.launcher

import android.content.Context
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.CallItem
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.MusicItem
import com.arc.launcher.data.NotchBus
import com.arc.launcher.data.NotchPosition
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.system.NotchOverlay
import com.arc.launcher.ui.DynamicNotch
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V027NotchTest {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val song = MusicItem("m", "music", "Song", "Band", playing = true)

    @Test fun positionIsSaved() {
        NotchPosition.entries.forEach { p ->
            assertEquals(p, NotchSettings.decode(NotchSettings(position = p).encode()).position)
        }
        assertEquals(NotchPosition.TOP, NotchSettings.decode(emptyMap()).position)
        assertEquals(150, NotchSettings.decode(NotchSettings(offsetY = 150).encode()).offsetY)
    }

    private fun mine(): List<WindowManager.LayoutParams> {
        val shadow = shadowOf(ctx.getSystemService(WindowManager::class.java)) as ShadowWindowManagerImpl
        return shadow.views.mapNotNull { it.layoutParams as? WindowManager.LayoutParams }.filter { it.title == "Arc dynamic notch" }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun windowSitsClearOfTheStatusBarOrOnAnEdge() {
        NotchBus.clear()
        val overlay = NotchOverlay(ctx)
        NotchBus.put(song)
        val d = ctx.resources.displayMetrics.density
        overlay.update(NotchSettings(enabled = true, position = NotchPosition.TOP))
        idle()
        var p = mine().single()
        assertEquals(Gravity.TOP or Gravity.CENTER_HORIZONTAL, p.gravity)
        assertTrue("below the status bar", p.y >= (20 * d).toInt())
        assertEquals("hugs the compact pill", WindowManager.LayoutParams.WRAP_CONTENT, p.width)

        overlay.update(NotchSettings(enabled = true, position = NotchPosition.BOTTOM))
        idle(); p = mine().single()
        assertEquals(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, p.gravity)
        assertTrue("above the navigation bar", p.y > 0)

        overlay.update(NotchSettings(enabled = true, position = NotchPosition.LEFT, offsetY = -100))
        idle(); p = mine().single()
        assertEquals(Gravity.LEFT or Gravity.CENTER_VERTICAL, p.gravity)
        assertEquals((-100 * d).toInt(), p.y)

        overlay.update(NotchSettings(enabled = true, position = NotchPosition.RIGHT))
        idle(); p = mine().single()
        assertEquals(Gravity.RIGHT or Gravity.CENTER_VERTICAL, p.gravity)

        NotchBus.clear(); idle()
        overlay.destroy()
    }

    @Test fun openingTellsTheWindowFirst() {
        val calls = mutableListOf<Boolean>()
        rule.setContent {
            DynamicNotch(CallItem("k", "d", "Daisy", incoming = true), idle = false, position = NotchPosition.LEFT, onOpen = { calls += it })
        }
        rule.waitForIdle()
        assertEquals(listOf(true), calls)
        val b = rule.onNodeWithTag("notch_call_incoming", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("side call opens taller, not wider", b.height > b.width * 2)
        rule.onNodeWithTag("notch_answer", useUnmergedTree = true).assertExists()
    }

    @Test fun sideCompactStandsUpright() {
        rule.setContent { DynamicNotch(song, idle = false, position = NotchPosition.RIGHT) }
        val b = rule.onNodeWithTag("notch_music_compact", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("taller than wide", b.height > b.width * 2)
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun callBlockerIsFirstAndPositionCanBePicked() {
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps").map(::fakeApp)), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenSettings)
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(notch = NotchSettings(enabled = true))))
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { vm.onEvent(it) }, showClock = false, accessibilityEnabled = false, notificationAccess = true)
        }
        val call = rule.onNodeWithTag("call_block_row").fetchSemanticsNode().boundsInRoot
        val look = rule.onNodeWithTag("look_clock").fetchSemanticsNode().boundsInRoot
        assertTrue("call blocker above the launcher options", call.bottom <= look.top)

        rule.onNodeWithTag("notch_pos_BOTTOM").performScrollTo().performClick()
        assertEquals(NotchPosition.BOTTOM, vm.state.value.appearance.notch.position)
    }
}
