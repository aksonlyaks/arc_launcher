package com.arc.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.EdgeEffect
import com.arc.launcher.data.EdgeFx
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.EdgeMode
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.MatrixRain
import com.arc.launcher.system.EdgeGlowView
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.speedLabel
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V024Test {
    @get:Rule val rule = createComposeRule()

    // ---- Settings model ---------------------------------------------------------------------------------

    @Test fun effectSettingsAreSaved() {
        val e = EdgeLight(enabled = true, effect = EdgeEffect.MOVING, speed = 80, streaks = 2)
        assertEquals(e, EdgeLight.decode(e.encode()))
        assertEquals(Appearance(edge = e), Appearance.decode(Appearance(edge = e).encode()))
        val old = EdgeLight.decode(emptyMap())
        assertEquals(EdgeEffect.GLOW, old.effect); assertEquals(50, old.speed); assertEquals(1, old.streaks)
        val bad = EdgeLight.decode(mapOf("edge_effect" to "SPARKLE", "edge_speed" to "500", "edge_streaks" to "9"))
        assertEquals(EdgeEffect.GLOW, bad.effect); assertEquals(EdgeLight.MAX_SPEED, bad.speed); assertEquals(2, bad.streaks)
        assertTrue(EdgeEffect.entries.filter { it != EdgeEffect.GLOW }.all { it.animated })
    }

    // ---- Timing maths -----------------------------------------------------------------------------------

    @Test fun speedBreathingAndRotation() {
        assertEquals(0.5f, EdgeFx.speedFactor(EdgeLight.MIN_SPEED), 1e-4f)
        assertEquals(1f, EdgeFx.speedFactor(50), 1e-4f)
        assertEquals(2f, EdgeFx.speedFactor(EdgeLight.MAX_SPEED), 1e-4f)
        // Breathing starts bright, is dimmest half way through the 3 s breath, stays within 0.2–1.
        assertEquals(1f, EdgeFx.breath(0f, 50), 1e-3f)
        assertEquals(0.2f, EdgeFx.breath(1.5f, 50), 1e-3f)
        assertEquals(1f, EdgeFx.breath(3f, 50), 1e-3f)
        assertEquals(0.2f, EdgeFx.breath(0.75f, 100), 1e-3f) // twice as fast
        (0..60).map { EdgeFx.breath(it / 10f, 30) }.forEach { assertTrue(it in 0.2f..1f) }
        // One lap every 2.5 s at normal speed.
        assertEquals(180f, EdgeFx.angle(1.25f, 50), 1e-2f)
        assertEquals(0f, EdgeFx.angle(2.5f, 50), 1e-2f)
        assertEquals("Slow", speedLabel(20)); assertEquals("Normal", speedLabel(50)); assertEquals("Fast", speedLabel(90))
    }

    @Test fun matrixRainFallsAndStartsAgain() {
        val m = MatrixRain(lanes = 4, rows = 40)
        val before = m.head.copyOf()
        m.step(0.5f, 1f)
        for (i in 0 until 4) assertTrue(m.head[i] > before[i])
        // A cell at the head is fully lit, cells along the trail fade, cells below the head are dark.
        m.head[0] = 20f; m.trail[0] = 10
        assertEquals(1f, m.level(0, 20), 1e-4f)
        assertEquals(0.5f, m.level(0, 15), 1e-4f)
        assertEquals(0f, m.level(0, 21), 1e-4f)
        assertEquals(0f, m.level(0, 9), 1e-4f)
        // Every drop leaves the screen and starts again above it.
        repeat(400) { m.step(0.1f, 2f) }
        for (i in 0 until 4) assertTrue("lane $i at ${m.head[i]}", m.head[i] - m.trail[i] <= 40)
        assertTrue(m.glyph.all { it in EdgeFx.GLYPHS.indices })
    }

    // ---- Drawing ----------------------------------------------------------------------------------------

    private fun render(effect: EdgeEffect, color: Int = 0xFF25D366.toInt()): Bitmap {
        val v = EdgeGlowView(ApplicationProvider.getApplicationContext()).apply {
            this.color = color; widthDp = 8; strength = 1f; this.effect = effect
        }
        v.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 400, 800)
        return Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    }

    private fun alpha(p: Int) = p ushr 24
    private fun litAlongLeft(b: Bitmap) = (0 until 800 step 8).count { y -> (0 until 6).any { alpha(b.getPixel(it, y)) > 120 } }

    @Test fun everyEffectDrawsOnTheEdgeAndLeavesTheMiddleClear() {
        for (e in EdgeEffect.entries) {
            val b = render(e)
            java.io.File("/tmp/fx_$e.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val edgePx = (0 until 800 step 4).flatMap { y -> listOf(0, 1, 2, 4, 8, 12, 20, 391, 395, 398).map { b.getPixel(it, y) } } +
                (0 until 400 step 4).flatMap { x -> listOf(1, 4, 795, 798).map { b.getPixel(x, it) } }
            assertTrue("$e lights nothing", edgePx.any { alpha(it) > 100 })
            assertEquals("$e covers the middle", 0, alpha(b.getPixel(200, 400)))
        }
    }

    @Test fun movingLightLightsOnlyPartOfTheEdge() {
        val glow = litAlongLeft(render(EdgeEffect.GLOW))
        val moving = litAlongLeft(render(EdgeEffect.MOVING))
        assertTrue("glow $glow vs moving $moving", moving < glow * 0.8)
    }

    @Test fun rainbowIsMultiColouredWhateverTheApp() {
        val b = render(EdgeEffect.RAINBOW, color = 0xFF25D366.toInt())
        val hues = listOf(b.getPixel(2, 400), b.getPixel(397, 400), b.getPixel(200, 2), b.getPixel(200, 797))
            .filter { alpha(it) > 100 }
            .map { FloatArray(3).also { hsv -> android.graphics.Color.colorToHSV(it, hsv) }[0] }
        assertTrue("hues $hues", hues.size >= 3 && hues.max() - hues.min() > 90)
    }

    // ---- Settings screen --------------------------------------------------------------------------------

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun chooseAnEffectInSettings() {
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps").map(::fakeApp)), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.SetAppearance(Appearance(edge = EdgeLight(enabled = true))))
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { vm.onEvent(it) }, showClock = false, accessibilityEnabled = true)
        }
        rule.onNodeWithTag("edge_preview").performScrollTo()
        // Plain glow: no speed.
        rule.onNodeWithTag("edge_speed").assertDoesNotExist()
        rule.onNodeWithTag("edge_effect").performScrollTo().performClick()
        rule.onNodeWithTag("edge_effect_MOVING").performClick()
        rule.waitForIdle()
        assertEquals(EdgeEffect.MOVING, vm.state.value.appearance.edge.effect)
        rule.onNodeWithTag("edge_speed_label").performScrollTo().assertTextEquals("Speed · Normal")
        rule.onNodeWithTag("edge_streaks").performScrollTo().performClick()
        rule.onNodeWithTag("edge_streaks_2").performClick()
        rule.waitForIdle()
        assertEquals(2, vm.state.value.appearance.edge.streaks)
        rule.onNodeWithTag("edge_battery_note").assertDoesNotExist()
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.let { it.copy(edge = it.edge.copy(mode = EdgeMode.ALWAYS, effect = EdgeEffect.MATRIX)) }))
        rule.waitForIdle()
        rule.onNodeWithTag("edge_streaks").assertDoesNotExist()
        rule.onNodeWithTag("edge_battery_note").performScrollTo()
    }
}
