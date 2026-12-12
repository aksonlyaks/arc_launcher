package com.arc.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.Gesture
import com.arc.launcher.data.GlyphMaker
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.IconProvider
import com.arc.launcher.data.IconStyle
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.swipeOf
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class V021Test {
    @get:Rule val rule = createComposeRule()

    // ---- Glyphs -------------------------------------------------------------------------------------------

    private val n = 40
    private fun canvas(fill: Int) = IntArray(n * n) { fill }
    private fun square(px: IntArray, color: Int, from: Int = 14, to: Int = 26) {
        for (y in from until to) for (x in from until to) px[y * n + x] = color
    }

    @Test fun logoOnAClearLayerKeepsItsShape() {
        val fg = canvas(0); square(fg, 0xFF34A853.toInt())
        val out = GlyphMaker.derive(fg, fg, n, n)!!
        assertEquals(0xFFFFFFFF.toInt(), out[20 * n + 20])
        assertEquals(0, out[2 * n + 20] ushr 24)
    }

    @Test fun logoOnAFullTileIsCutFromTheTileColour() {
        val px = canvas(0xFF1A73E8.toInt()); square(px, 0xFFFFFFFF.toInt())
        val out = GlyphMaker.derive(null, px, n, n)!!
        assertTrue(out[20 * n + 20] ushr 24 > 200)
        assertEquals(0, out[5 * n + 20] ushr 24)
    }

    @Test fun plainTileGivesNoGlyph() {
        assertNull(GlyphMaker.derive(null, canvas(0xFF1A73E8.toInt()), n, n))
        // A foreground that fills the whole icon isn't a logo either; nor is a flat tile behind it.
        assertNull(GlyphMaker.derive(canvas(0xFF000000.toInt()), canvas(0xFF000000.toInt()), n, n))
    }

    @Test fun styleIsSaved() {
        val a = Appearance(iconStyle = IconStyle.GREY_ON_BLACK)
        assertEquals(a, Appearance.decode(a.encode()))
        assertEquals(IconStyle.ORIGINAL, Appearance.decode(emptyMap()).iconStyle)
        assertFalse(IconStyle.ORIGINAL.unified)
        assertEquals(8, IconStyle.entries.size)
    }

    // ---- Swipe classification ----------------------------------------------------------------------------

    @Test fun quickFlickCountsEvenWhenShort() {
        // 30px up at fling speed: a swipe. Same distance slowly: not one.
        assertEquals(Gesture.SWIPE_UP, swipeOf(2f, -30f, -2000f, 100f, 1000f, 8f))
        assertNull(swipeOf(2f, -30f, -200f, 100f, 1000f, 8f))
        assertEquals(Gesture.SWIPE_UP, swipeOf(0f, -150f, -10f, 100f, 1000f, 8f))
        // Sideways or barely moved: never.
        assertNull(swipeOf(80f, -60f, -3000f, 100f, 1000f, 8f))
        assertNull(swipeOf(0f, -10f, -3000f, 100f, 1000f, 8f))
    }

    // ---- On screen ---------------------------------------------------------------------------------------

    /** Behaves like a hosted Android widget: takes every touch, in every pass. */
    private val greedyWidget: com.arc.launcher.ui.WidgetContent = { _, _, m ->
        Box(
            m.fillMaxSize().testTag("greedy").pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        listOf(PointerEventPass.Initial, PointerEventPass.Main).forEach { pass ->
                            awaitPointerEvent(pass).changes.forEach { it.consume() }
                        }
                    }
                }
            },
        )
    }

    @Test fun swipeUpOverAWidgetOpensTheDrawer() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(5, 3, x = 0, y = 1, cols = 5)))
        store.saved = HomeLayout(home = listOf(fakeApp("Maps").key))
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps", "Phone").map(::fakeApp)), store, Dispatchers.Unconfined, widgetSource = FakeWidgets())
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false, widgetContent = greedyWidget)
        }
        rule.onNodeWithTag("greedy").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue(vm.state.value.drawerOpen)
    }

    @Test fun swipeUpStartingOnAnIconOpensTheDrawer() {
        val store = InMemoryLayoutStore(HomeLayout(home = listOf(fakeApp("Maps").key)))
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps", "Phone").map(::fakeApp)), store, Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        rule.onNodeWithTag("app_Maps").performTouchInput {
            swipeUp(startY = centerY, endY = centerY - 300f)
        }
        rule.waitForIdle()
        assertTrue(vm.state.value.drawerOpen)
    }

    private object Glyphs : IconProvider {
        val bmp by lazy { ImageBitmap(8, 8) }
        override suspend fun icon(app: AppInfo, shaped: Boolean): ImageBitmap? = bmp
        override suspend fun glyph(app: AppInfo): ImageBitmap? = if (app.label == "Maps") bmp else null
    }

    @Test fun unifiedStyleShowsGlyphsAndGreyFallback() {
        val store = InMemoryLayoutStore(HomeLayout(home = listOf("Maps", "Phone").map { fakeApp(it).key }))
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps", "Phone").map(::fakeApp)), store, Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(iconStyle = IconStyle.WHITE_ON_BLACK)))
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, Glyphs, true, vm::onEvent, showClock = false)
        }
        rule.onNodeWithTag("glyph_Maps", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("grey_Phone", useUnmergedTree = true).assertIsDisplayed()
        // Back to original icons.
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(iconStyle = IconStyle.ORIGINAL)))
        rule.waitForIdle()
        rule.onNodeWithTag("unified_Maps", useUnmergedTree = true).assertDoesNotExist()
    }
}
