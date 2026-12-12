package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BadgeStyle
import com.arc.launcher.data.Folder
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BadgesScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Chat", "Mail", "Maps", "Phone", "Notes").map(::fakeApp)
    private val events = mutableListOf<LauncherEvent>()
    private val badges = MutableStateFlow(
        mapOf(apps[0].packageName to 3, apps[1].packageName to 2, apps[3].packageName to 120),
    )

    private fun show(access: Boolean = true): LauncherViewModel {
        val layout = HomeLayout(
            home = listOf(apps[0].key, "folder:f"),
            dock = listOf(apps[3].key, apps[4].key),
            folders = listOf(Folder("f", "Work", listOf(apps[1].key, apps[2].key))),
        )
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(layout), Dispatchers.Unconfined, badges = badges)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false, notificationAccess = access)
        }
        return vm
    }

    @Test fun countsShowOnHomeDockAndFolder() {
        show()
        rule.onNodeWithTag("badge_Chat").assertIsDisplayed().assertTextEquals("3")
        rule.onNodeWithTag("badge_Phone").assertTextEquals("99+")
        rule.onNodeWithTag("badge_Notes").assertDoesNotExist()
        rule.onNodeWithTag("badge_folder_Work").assertTextEquals("2")
        rule.onNodeWithTag("folder_Work").performClick()
        rule.onNodeWithTag("badge_Mail").assertTextEquals("2")
        rule.onNodeWithTag("badge_Maps").assertDoesNotExist()
    }

    @Test fun drawerShowsBadgesAndUpdatesLive() {
        show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("badge_Mail").assertTextEquals("2")
        badges.value = mapOf(apps[1].packageName to 5)
        rule.waitForIdle()
        rule.onNodeWithTag("badge_Mail").assertTextEquals("5")
        rule.onNodeWithTag("badge_Chat").assertDoesNotExist()
    }

    @Test fun dotStyleHidesNumbers() {
        val vm = show()
        vm.onEvent(LauncherEvent.SetAppearance(Appearance(badgeStyle = BadgeStyle.DOT)))
        rule.waitForIdle()
        rule.onNodeWithTag("badge_Chat").assertExists()
        rule.onNodeWithText("3").assertDoesNotExist()
    }

    @Test fun settingsShowsStatusAndOpensAccessSettings() {
        val vm = show(access = false)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.waitForIdle()
        rule.onNodeWithTag("perm_badges").performScrollTo()
        rule.onNode(hasAnyAncestor(hasTestTag("perm_badges")) and hasText("Off", substring = true)).assertExists()
        rule.onNode(hasAnyAncestor(hasTestTag("perm_badges")) and hasText("Allow")).performClick()
        assertEquals(LauncherEvent.EnableNotificationAccess, events.last())
        rule.onNodeWithTag("look_badges").performScrollTo().performClick()
        rule.onNodeWithTag("look_badges_DOT").performClick()
        assertEquals(BadgeStyle.DOT, vm.state.value.appearance.badgeStyle)
    }

    @Test fun settingsShowsOnWhenGranted() {
        val vm = show(access = true)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.waitForIdle()
        rule.onNodeWithTag("perm_badges").performScrollTo()
        rule.onNode(hasAnyAncestor(hasTestTag("perm_badges")) and hasText("On ·", substring = true)).assertExists()
    }
}
