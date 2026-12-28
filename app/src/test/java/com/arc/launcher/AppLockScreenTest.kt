package com.arc.launcher

import org.robolectric.annotation.Config
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLockScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Bank", "Chat", "Maps").map(::fakeApp)
    private val events = mutableListOf<LauncherEvent>()

    private fun show(): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(HomeLayout(home = listOf(apps[0].key))), Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false)
        }
        return vm
    }

    @Test fun homeMenuLocksAndUnlocks() {
        val vm = show()
        rule.onNodeWithTag("app_Bank").performTouchInput { longClick() }
        rule.onNodeWithText("Lock app").performClick()
        assertTrue(vm.state.value.isLocked(apps[0]))
        rule.onNodeWithTag("app_Bank").performTouchInput { longClick() }
        rule.onNodeWithText("Lock app").assertDoesNotExist()
        rule.onNodeWithText("Unlock app").performClick()
        assertEquals(LauncherEvent.SetLocked(apps[0], false), events.last())
    }

    // Section headers push Maps below a 470dp-tall test screen.
    @Config(qualifiers = "w411dp-h891dp")
    @Test fun drawerMenuOffersLock() {
        val vm = show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("app_Maps").performTouchInput { longClick() }
        rule.onNodeWithText("Lock app").performClick()
        assertEquals(listOf("Maps"), vm.state.value.lockedApps.map { it.label })
    }

    @Test fun settingsListPicksLockedApps() {
        val vm = show()
        vm.onEvent(LauncherEvent.SetLocked(apps[1], true))
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.waitForIdle()
        rule.onNodeWithTag("locked_apps").performScrollTo()
        rule.onNode(hasAnyAncestor(hasTestTag("locked_apps")) and hasText("1 locked", substring = true), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("locked_apps").performClick()
        rule.onNodeWithTag("lock_Chat").assertIsOn()
        rule.onNodeWithTag("lock_Bank").assertIsOff()
        rule.onNodeWithTag("lock_Bank").performClick()
        rule.onNodeWithTag("lock_Bank").assertIsOn()
        rule.onNodeWithTag("lock_Chat").performClick()
        assertEquals(LauncherEvent.SetLocked(apps[1], false), events.last())
        assertEquals(setOf(apps[0].key), vm.state.value.locked)
        rule.onNodeWithTag("lock_done").performClick()
        rule.onNodeWithTag("lock_list").assertDoesNotExist()
    }
}
