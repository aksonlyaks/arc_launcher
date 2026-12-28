package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Gesture
import com.arc.launcher.data.GestureAction
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GestureScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Chrome", "Maps", "WhatsApp").map(::fakeApp)
    private val events = mutableListOf<LauncherEvent>()

    private fun show(a11y: Boolean = false): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false, accessibilityEnabled = a11y)
        }
        return vm
    }

    private fun gestures() = events.filterIsInstance<LauncherEvent.GestureDetected>().map { it.gesture }

    @Test fun swipeUpAndDownAreDetected() {
        val vm = show()
        rule.onNodeWithTag("home").performTouchInput { swipeDown() }
        rule.onNodeWithTag("home").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertEquals(listOf(Gesture.SWIPE_DOWN, Gesture.SWIPE_UP), gestures())
        assertTrue(vm.state.value.drawerOpen)
    }

    @Test fun doubleTapOnEmptySpaceIsDetected() {
        show()
        rule.onNodeWithTag("home").performTouchInput { doubleClick(center) }
        rule.waitForIdle()
        assertEquals(listOf(Gesture.DOUBLE_TAP), gestures())
    }

    @Test fun pinchInOpensSettings() {
        val vm = show()
        rule.onNodeWithTag("home").performTouchInput {
            pinch(
                start0 = center - Offset(140f, 0f), end0 = center - Offset(20f, 0f),
                start1 = center + Offset(140f, 0f), end1 = center + Offset(20f, 0f),
            )
        }
        rule.waitForIdle()
        assertEquals(listOf(Gesture.PINCH_IN), gestures())
        assertTrue(vm.state.value.settingsOpen)
        rule.onNodeWithTag("settings").assertIsDisplayed()
    }

    @Test fun drawerMenuOpensSettingsAndCloseReturnsHome() {
        show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("drawer_menu").performClick()
        rule.onNodeWithTag("menu_settings").performClick()
        rule.onNodeWithTag("settings").assertIsDisplayed()
        rule.onNodeWithTag("drawer").assertDoesNotExist()
        rule.onNodeWithTag("close_settings").performClick()
        rule.onNodeWithTag("settings").assertDoesNotExist()
    }

    @Test fun rebindGestureToSearchAndToAnApp() {
        val vm = show()
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("gesture_SWIPE_DOWN").assertTextContains("Open notifications", substring = true)
        rule.onNodeWithTag("gesture_SWIPE_DOWN").performScrollTo().performClick()
        rule.onNodeWithTag("action_search").performClick()
        rule.onNodeWithTag("gesture_SWIPE_DOWN").assertTextContains("Search apps", substring = true)
        assertEquals(GestureAction.OpenSearch, vm.actionFor(Gesture.SWIPE_DOWN))

        rule.onNodeWithTag("gesture_DOUBLE_TAP").performScrollTo().performClick()
        rule.onNodeWithTag("action_app").performClick()
        rule.onNodeWithTag("pickapp_WhatsApp").performScrollTo().performClick()
        rule.onNodeWithTag("gesture_DOUBLE_TAP").assertTextContains("Open WhatsApp", substring = true)
        assertEquals(GestureAction.LaunchApp(fakeApp("WhatsApp").key), vm.actionFor(Gesture.DOUBLE_TAP))
    }

    @Test fun searchGestureOpensDrawerFocused() {
        val vm = show()
        vm.onEvent(LauncherEvent.SetGesture(Gesture.SWIPE_DOWN, GestureAction.OpenSearch))
        rule.onNodeWithTag("home").performTouchInput { swipeDown() }
        rule.waitForIdle()
        rule.onNodeWithTag("drawer").assertIsDisplayed()
        assertTrue(events.contains(LauncherEvent.SearchFocused))
    }

    @Test fun accessibilityWarningOnlyWhenNeededAndOff() {
        val vm = show(a11y = false)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("a11y_warning").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Turn on").performScrollTo().performClick()
        assertEquals(LauncherEvent.EnableAccessibility, events.last())
        // rebinding double-tap away from Lock removes the need
        vm.onEvent(LauncherEvent.SetGesture(Gesture.DOUBLE_TAP, GestureAction.None))
        rule.onNodeWithTag("a11y_warning").assertDoesNotExist()
    }

    @Test fun noWarningWhenServiceOn() {
        val vm = show(a11y = true)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("a11y_warning").assertDoesNotExist()
        rule.onNodeWithText("On · some payment and bank apps refuse to open while this is on").assertExists()
    }
}
