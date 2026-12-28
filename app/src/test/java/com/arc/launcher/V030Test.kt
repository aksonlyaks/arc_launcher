package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.30: icons per row in the drawer, and an A–Z bar that can sit on the left and swells in a wave. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class V030Test {
    @get:Rule val rule = createComposeRule()

    private fun drawer(): LauncherViewModel {
        val names = ('A'..'Z').flatMap { c -> (1..8).map { "$c$it" } }
        val vm = LauncherViewModel(FakeAppSource(names.map(::fakeApp)), WidgetStore(), Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.waitForIdle()
        return vm
    }

    private fun top(label: String) = rule.onNodeWithTag("app_$label", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

    @Test fun iconsPerRowIsSavedAndUsed() {
        val vm = drawer()
        for (n in listOf(3, 4, 5, 6)) {
            vm.onEvent(LauncherEvent.SetDrawerColumns(n))
            rule.waitForIdle()
            assertEquals(n, vm.state.value.prefs.columns)
            val order = (1..8).map { "A$it" }
            val row = order.take(n).map(::top)
            assertTrue("first $n on one row: $row", row.all { it == row.first() })
            assertTrue("${n + 1}th app starts a new row", top(order[n]) > row.first())
        }
        vm.onEvent(LauncherEvent.SetDrawerColumns(0))
        rule.waitForIdle()
        assertEquals(0, vm.state.value.prefs.columns)
    }

    @Test fun azBarSitsLeftByDefaultAndCanMoveRight() {
        val vm = drawer()
        assertTrue(vm.state.value.prefs.azLeft)
        val width = rule.onRoot().fetchSemanticsNode().boundsInRoot.width
        assertTrue(rule.onNodeWithTag("az_scrubber").fetchSemanticsNode().boundsInRoot.left < width / 4)
        vm.onEvent(LauncherEvent.SetAzLeft(false))
        rule.waitForIdle()
        assertTrue(rule.onNodeWithTag("az_scrubber").fetchSemanticsNode().boundsInRoot.right > width * 3 / 4)
    }

    @Test fun lettersNearTheFingerSwellAndLeanInward() {
        drawer()
        fun box(c: Char) = rule.onNodeWithTag("az_$c").fetchSemanticsNode().boundsInRoot
        val restM = box('M'); val restA = box('A')
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("az_M").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        val m = box('M'); val n = box('N'); val a = box('A')
        assertTrue("M leans in from the left edge: $restM -> $m", m.left > restM.left + 10f)
        assertTrue("M swells: $m", m.width > restM.width * 1.5f)
        assertTrue("N, next door, swells less than M", n.width < m.width && n.left > restM.left)
        assertEquals("A, far away, stays put", restA.left, a.left, 1f)
        rule.onNodeWithTag("az_bubble").assertExists()
        rule.onNodeWithTag("az_M").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals("wave settles once the finger lifts", restM.left, box('M').left, 1f)
    }
}
