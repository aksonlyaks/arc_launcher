package com.arc.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.EdgeColors
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.EdgeMode
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.system.EdgeGlowView
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.nextColor
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V022Test {
    @get:Rule val rule = createComposeRule()

    // ---- Colour from the icon --------------------------------------------------------------------------

    private fun icon(tile: Int, logo: Int, logoShare: Int = 10): IntArray {
        val n = 40
        return IntArray(n * n) { i -> if ((i % n) in 15 until 15 + logoShare && (i / n) in 15 until 15 + logoShare) logo else tile }
    }
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test fun greenIconGlowsGreen() {
        val c = EdgeColors.pick(icon(0xFF25D366.toInt(), 0xFFFFFFFF.toInt()))
        assertTrue(g(c) >= 250); assertTrue(r(c) < 100 && b(c) < 150)
    }

    @Test fun blackOrWhiteIconGetsTheNeutralGlow() {
        assertEquals(EdgeColors.NEUTRAL, EdgeColors.pick(icon(0xFF000000.toInt(), 0xFFFFFFFF.toInt())))
        assertEquals(EdgeColors.NEUTRAL, EdgeColors.pick(icon(0xFFFFFFFF.toInt(), 0xFF202020.toInt())))
    }

    @Test fun smallRedLogoOnBlackStillCounts() {
        // A red logo on black, like a streaming app: the red wins over the black tile.
        val c = EdgeColors.pick(icon(0xFF000000.toInt(), 0xFFE50914.toInt(), logoShare = 16))
        assertTrue(r(c) >= 250); assertTrue(g(c) < 60)
    }

    // ---- Settings model ---------------------------------------------------------------------------------

    @Test fun settingsAreSaved() {
        val e = EdgeLight(true, EdgeMode.ALWAYS, 10, 60, setOf("pkg.a", "pkg.b"), mapOf("pkg.c" to EdgeLight.PALETTE[2]))
        assertEquals(e, EdgeLight.decode(e.encode()))
        val a = Appearance(edge = e)
        assertEquals(a, Appearance.decode(a.encode()))
        assertFalse(Appearance.decode(emptyMap()).edge.enabled)
        assertEquals(EdgeMode.PULSE, Appearance.decode(emptyMap()).edge.mode)
        assertEquals(5, Appearance.decode(emptyMap()).edge.pulseSeconds)
        assertEquals(12, EdgeLight.decode(EdgeLight(pulseSeconds = 12).encode()).pulseSeconds)
        assertEquals(EdgeLight.MAX_PULSE, EdgeLight.decode(mapOf("edge_pulse" to "99")).pulseSeconds)
    }

    @Test fun colourChoiceCyclesBackToTheIcons() {
        var m = emptyMap<String, Int>()
        m = nextColor(m, "p"); assertEquals(EdgeLight.PALETTE[0], m["p"])
        repeat(EdgeLight.PALETTE.size - 1) { m = nextColor(m, "p") }
        assertEquals(EdgeLight.PALETTE.last(), m["p"])
        m = nextColor(m, "p"); assertFalse("p" in m)
    }

    // ---- The glow ---------------------------------------------------------------------------------------

    @Test fun glowLightsTheEdgeOnly() {
        val v = EdgeGlowView(ApplicationProvider.getApplicationContext()).apply {
            color = 0xFF25D366.toInt(); widthDp = 8; strength = 1f
        }
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(400, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(800, android.view.View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 400, 800)
        val bmp = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val edge = bmp.getPixel(1, 400)
        assertTrue("edge alpha ${edge ushr 24}", (edge ushr 24) > 150)
        assertTrue(g(edge) > r(edge))
        assertEquals(0, bmp.getPixel(200, 400) ushr 24)
        // Faded out: nothing drawn.
        v.strength = 0f
        val clear = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(clear))
        assertEquals(0, clear.getPixel(1, 400) ushr 24)
    }

    // ---- Settings screen --------------------------------------------------------------------------------

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun settingsTurnOnAndChooseAppColours() {
        val events = mutableListOf<LauncherEvent>()
        val apps = listOf("Maps", "Phone").map(::fakeApp)
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false, accessibilityEnabled = false)
        }
        rule.onNodeWithTag("edge_mode").assertDoesNotExist()
        rule.onNodeWithTag("edge_on").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.appearance.edge.enabled)
        // Needs no accessibility service any more: notification access comes first.
        assertTrue(events.any { it == LauncherEvent.EnableNotificationAccess })
        assertTrue(events.none { it == LauncherEvent.EnableAccessibility })
        rule.onNodeWithTag("edge_needs").performScrollTo()
        rule.onNodeWithTag("edge_mode").performScrollTo()
        rule.onNodeWithTag("edge_pulse_label").performScrollTo().assertTextEquals("Pulse length · 5 s")
        rule.onNodeWithTag("edge_apps").performScrollTo().performClick()
        rule.onNodeWithTag("edge_color_Maps").performClick()
        rule.waitForIdle()
        assertEquals(EdgeLight.PALETTE[0], vm.state.value.appearance.edge.colors["pkg.maps"])
        rule.onNodeWithTag("edge_skip_Phone").performClick()
        rule.waitForIdle()
        assertEquals(setOf("pkg.phone"), vm.state.value.appearance.edge.excluded)
    }
}
