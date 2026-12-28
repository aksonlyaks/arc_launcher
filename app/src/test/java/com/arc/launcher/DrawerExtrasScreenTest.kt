package com.arc.launcher

import org.robolectric.annotation.Config
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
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
class DrawerExtrasScreenTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)
    private var ids = 0

    private fun show(layout: HomeLayout = HomeLayout()): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(layout), Dispatchers.Unconfined, newId = { "id${++ids}" })
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        return vm
    }

    private fun openDrawer() = rule.onNodeWithTag("open_drawer").performClick()
    private fun longPress(tag: String) = rule.onNodeWithTag(tag).performTouchInput { longClick() }

    @Test fun hideAndUnhideFromDrawer() {
        val vm = show()
        openDrawer()
        longPress("app_Gmail")
        rule.onNodeWithText("Hide app").performClick()
        rule.onNodeWithTag("app_Gmail").assertDoesNotExist()

        rule.onNodeWithTag("drawer_menu").performClick()
        rule.onNodeWithText("Hidden apps (1)").assertIsDisplayed()
        rule.onNodeWithTag("menu_hidden").performClick()
        rule.onNodeWithTag("unhide_Gmail").performClick()
        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithTag("app_Gmail").assertIsDisplayed()
        assertTrue(vm.state.value.prefs.hidden.isEmpty())
    }

    @Test fun toggleListAndGridView() {
        val vm = show()
        openDrawer()
        rule.onNodeWithTag("drawer_grid").assertExists()
        vm.onEvent(LauncherEvent.SetDrawerView(com.arc.launcher.data.DrawerView.LIST))
        rule.onNodeWithTag("drawer_list").assertExists()
        rule.onNodeWithTag("app_Chrome").assertIsDisplayed()
        assertTrue(vm.state.value.prefs.listView)

        vm.onEvent(LauncherEvent.SetDrawerView(com.arc.launcher.data.DrawerView.GRID))
        rule.onNodeWithTag("drawer_grid").assertExists()
    }

    @Test fun createFolderFromHomeAppAndOpenIt() {
        val vm = show(HomeLayout(home = listOf(fakeApp("Maps").key)))
        longPress("app_Maps")
        rule.onNodeWithText("Add to folder…").performClick()
        rule.onNodeWithTag("pick_new").performClick()
        rule.onNodeWithTag("folder_Folder 1").assertIsDisplayed()
        rule.onNodeWithTag("app_Maps").assertDoesNotExist()

        // add a second app from the drawer into the existing folder
        openDrawer()
        longPress("app_Chrome")
        rule.onNodeWithText("Add to folder…").performClick()
        rule.onNodeWithTag("pick_Folder 1").performClick()
        rule.onNodeWithTag("close_drawer").performClick()

        rule.onNodeWithTag("folder_Folder 1").performClick()
        rule.onNodeWithTag("folder_dialog").assertIsDisplayed()
        rule.onNodeWithTag("app_Maps").assertIsDisplayed()
        rule.onNodeWithTag("app_Chrome").assertIsDisplayed()
        assertEquals(listOf(fakeApp("Maps"), fakeApp("Chrome")), vm.state.value.openFolder!!.apps)
    }

    @Test fun renameFolderAndRemoveApps() {
        val vm = show(HomeLayout(home = listOf(fakeApp("Maps").key, fakeApp("Phone").key)))
        vm.onEvent(LauncherEvent.AddToFolder(fakeApp("Maps"), null))
        vm.onEvent(LauncherEvent.AddToFolder(fakeApp("Phone"), "id1"))
        rule.onNodeWithTag("folder_Folder 1").performClick()
        rule.onNodeWithTag("folder_name").performTextReplacement("Travel")
        rule.runOnIdle { vm.onEvent(LauncherEvent.CloseFolder) } // same as back / tap outside -> saves name
        rule.waitForIdle()
        rule.onNodeWithTag("folder_dialog").assertDoesNotExist()
        rule.onNodeWithTag("folder_Travel").assertIsDisplayed()

        rule.onNodeWithTag("folder_Travel").performClick()
        longPress("app_Phone")
        rule.onNodeWithText("Remove from folder").performClick()
        longPress("app_Maps")
        rule.onNodeWithText("Remove from folder").performClick()
        // last app removed: folder disappears and dialog closes
        rule.onNodeWithTag("folder_dialog").assertDoesNotExist()
        rule.onNodeWithTag("folder_Travel").assertDoesNotExist()
        assertTrue(vm.state.value.layout.folders.isEmpty())
    }

    // Section headers push Maps below a 470dp-tall test screen.
    @Config(qualifiers = "w411dp-h891dp")
    @Test fun drawerMenuOmitsPinAndFolderForAppInsideFolder() {
        val vm = show(HomeLayout(home = listOf(fakeApp("Maps").key)))
        vm.onEvent(LauncherEvent.AddToFolder(fakeApp("Maps"), null))
        openDrawer()
        longPress("app_Maps")
        rule.onNodeWithText("Hide app").assertIsDisplayed()
        rule.onNodeWithText("Pin to Home").assertDoesNotExist()
        rule.onNodeWithText("Add to folder…").assertDoesNotExist()
    }
}
