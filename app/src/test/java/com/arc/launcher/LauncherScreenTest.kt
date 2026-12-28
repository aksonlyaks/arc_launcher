package com.arc.launcher

import org.robolectric.annotation.Config
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeUp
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
class LauncherScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)
    private val events = mutableListOf<LauncherEvent>()

    private fun show(layout: HomeLayout = HomeLayout(), isDefault: Boolean = true): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(layout), Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, isDefault, { events += it; vm.onEvent(it) }, showClock = false)
        }
        return vm
    }

    @Test fun homeShowsPinnedAppsAndDock() {
        show(HomeLayout(home = listOf(fakeApp("Maps").key), dock = listOf(fakeApp("Phone").key)))
        rule.onNodeWithTag("app_Maps").assertIsDisplayed()
        rule.onNodeWithTag("dock").assertIsDisplayed()
        rule.onNodeWithTag("app_Phone").assertIsDisplayed()
        rule.onNodeWithTag("drawer").assertDoesNotExist()
    }

    @Test fun emptyHomeShowsHint() {
        show()
        rule.onNodeWithText("Long-press any app", substring = true).assertIsDisplayed()
    }

    @Test fun arrowOpensDrawerWithAllApps() {
        show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("drawer").assertIsDisplayed()
        rule.onNodeWithTag("app_Calculator").assertIsDisplayed()
        rule.onNodeWithTag("section_C").assertIsDisplayed()
        rule.onNodeWithTag("section_G").assertExists()
    }

    @Test fun swipeUpOpensDrawer() {
        val vm = show()
        rule.onNodeWithTag("home").performTouchInput { swipeUp() }
        rule.waitForIdle()
        assertTrue(vm.state.value.drawerOpen)
    }

    @Test fun searchFiltersAndShowsEmptyState() {
        show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("search_field").performTextInput("gm")
        rule.onNodeWithTag("app_Gmail").assertIsDisplayed()
        rule.onNodeWithTag("app_Chrome").assertDoesNotExist()
        rule.onNodeWithTag("search_field").performTextInput("qqq")
        rule.onNodeWithTag("no_results").assertIsDisplayed()
    }

    @Test fun tapLaunchesApp() {
        show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("app_Chrome").performClick()
        assertEquals(LauncherEvent.Launch(fakeApp("Chrome")), events.last())
    }

    // Section headers push Maps below a 470dp-tall test screen.
    @Config(qualifiers = "w411dp-h891dp")
    @Test fun longPressPinsAppToHome() {
        val vm = show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("app_Maps").performTouchInput { longClick() }
        rule.onNodeWithText("Pin to Home").performClick()
        assertEquals(listOf(fakeApp("Maps")), vm.state.value.homeApps)
        rule.onNodeWithTag("close_drawer").performClick()
        rule.onNodeWithTag("drawer").assertDoesNotExist()
        rule.onNodeWithTag("app_Maps").assertIsDisplayed()
    }

    @Test fun defaultBannerOnlyWhenNotDefault() {
        show(isDefault = false)
        rule.onNodeWithTag("default_banner").assertIsDisplayed()
        rule.onNodeWithText("Set default").performClick()
        assertEquals(LauncherEvent.SetDefaultLauncher, events.last())
    }
}
