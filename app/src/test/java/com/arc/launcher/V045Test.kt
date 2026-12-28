package com.arc.launcher

import android.graphics.Bitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.AppShortcut
import com.arc.launcher.data.DockContext
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.NavBus
import com.arc.launcher.data.NavInfo
import com.arc.launcher.data.ShortcutSource
import com.arc.launcher.data.Shortcuts
import com.arc.launcher.data.SmartDockConfig
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyState
import com.arc.launcher.ui.AppShortcutsWidget
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar

/** v0.45: app shortcuts, Add to Smart dock, StandBy split screen with Google Maps. */
@RunWith(AndroidJUnit4::class)
class V045Test {
    @get:Rule val rule = createComposeRule()
    private val maps = fakeApp("Maps")
    private val launched = mutableListOf<String>()

    private inner class FakeShortcuts : ShortcutSource {
        val list = listOf(AppShortcut(maps.packageName, "nav_home", "Navigate home"), AppShortcut(maps.packageName, "nav_work", "Navigate to work"))
        override fun forPackage(pkg: String) = list.filter { it.pkg == pkg }
        override fun all() = list
        override fun launch(s: AppShortcut): Boolean { launched += s.id; return true }
        override fun icon(s: AppShortcut): Bitmap? = null
    }

    @After fun clear() { Shortcuts.source = null }

    private fun show(): LauncherViewModel {
        Shortcuts.source = FakeShortcuts()
        val vm = LauncherViewModel(FakeAppSource(listOf(maps, fakeApp("Phone"))), InMemoryLayoutStore(HomeLayout(home = listOf(maps.key))), Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        return vm
    }

    @Test fun codecAndToggle() {
        val a = AppShortcut("p", "1", "New chat")
        val list = Shortcuts.decode(Shortcuts.encode(listOf(a)))
        assertEquals("New chat", list.single().label)
        assertEquals(a, Shortcuts.fromMenuTitle(Shortcuts.menuTitle(a)))
        assertEquals(null, Shortcuts.fromMenuTitle("App info"))
        var picked = emptyList<AppShortcut>()
        repeat(10) { picked = Shortcuts.toggle(picked, AppShortcut("p", "$it", "s$it")) }
        assertEquals(Shortcuts.WIDGET, picked.size)
        assertEquals(Shortcuts.WIDGET - 1, Shortcuts.toggle(picked, picked[0]).size)
    }

    @Test fun smartDockToggleTurnsRuleOnAndCaps() {
        var c = SmartDockConfig()
        c = c.toggleApp(DockContext.CAR, "a")
        assertTrue(c.rule(DockContext.CAR).on)
        assertEquals(listOf("a"), c.rule(DockContext.CAR).apps)
        repeat(6) { c = c.toggleApp(DockContext.CAR, "x$it") }
        assertEquals(SmartDockConfig.MAX, c.rule(DockContext.CAR).apps.size)
        c = c.toggleApp(DockContext.CAR, "a")
        assertFalse("a" in c.rule(DockContext.CAR).apps)
    }

    @Test fun onlyGoogleMapsDrivesNavigation() {
        assertEquals(setOf("com.google.android.apps.maps"), NavBus.APPS)
    }

    @Test fun longPressShowsAppShortcutsAndLaunches() {
        show()
        rule.onNodeWithTag("app_Maps").performTouchInput { longClick() }
        rule.onNodeWithTag("app_shortcut_0", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Navigate to work").assertExists()
        rule.onNodeWithTag("app_shortcut_0").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf("nav_home"), launched)
    }

    @Test fun longPressAddsToSmartDock() {
        val vm = show()
        rule.onNodeWithTag("app_Maps").performTouchInput { longClick() }
        rule.onNodeWithText("Add to Smart dock…").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("smart_pick_CAR").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("smart_pick_save").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        val car = vm.state.value.appearance.smartDock.rule(DockContext.CAR)
        assertTrue(car.on)
        assertEquals(listOf(maps.key), car.apps)
    }

    @Test fun shortcutsWidgetLaunches() {
        Shortcuts.source = FakeShortcuts()
        var edited = false
        val raw = Shortcuts.encode(FakeShortcuts().list)
        rule.setContent { AppShortcutsWidget(raw, androidx.compose.ui.Modifier) { edited = true } }
        rule.onNodeWithTag("shortcut_chip_nav_work").performClick()
        assertEquals(listOf("nav_work"), launched)
        rule.onNodeWithTag("shortcuts_edit").performClick()
        assertTrue(edited)
    }

    @Config(qualifiers = "w445dp-h411dp-land")
    @Test fun splitScreenShowsTurnMusicAndTime() {
        val now = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 9); set(Calendar.MINUTE, 5) }.timeInMillis
        var opened = false
        val data = StandbyData(
            nav = NavInfo("k", NavBus.GOOGLE_MAPS, "300 m", "Turn right", "8 min"), media = MediaInfo("Song", "Artist", true, "p"),
            onOpenNav = { opened = true },
        )
        rule.setContent { StandbyScreen(now, true, data, StandbyConfig(), StandbyState(), false, {}, animate = false, split = true) {} }
        rule.onNodeWithTag("standby_split", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_split_music", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("standby_split_time", useUnmergedTree = true).assertTextEquals("09:05")
        rule.onNodeWithTag("standby_nav_split").assertDoesNotExist()
        rule.onNodeWithTag("standby_split_nav").performClick()
        assertTrue(opened)
    }

    @Config(qualifiers = "w891dp-h411dp-land")
    @Test fun fullScreenNavOffersSplit() {
        var split = false
        val data = StandbyData(nav = NavInfo("k", NavBus.GOOGLE_MAPS, "1 km", "Keep left", ""), onSplitMaps = { split = true })
        rule.setContent { StandbyScreen(System.currentTimeMillis(), true, data, StandbyConfig(), StandbyState(), false, {}, animate = false) {} }
        rule.onNodeWithTag("standby_split_maps", useUnmergedTree = true).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(split)
    }
}
