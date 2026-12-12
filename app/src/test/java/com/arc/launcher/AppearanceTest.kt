package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Accent
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.IconSize
import com.arc.launcher.data.SharedPrefsLayoutStore
import com.arc.launcher.data.ThemeMode
import com.arc.launcher.data.next
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LauncherTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun encodeDecodeAndFallbacks() {
        val a = Appearance(ThemeMode.LIGHT, Accent.PINK, IconSize.LARGE, showHomeLabels = false)
        assertEquals(a, Appearance.decode(a.encode()))
        assertEquals(Appearance(), Appearance.decode(mapOf("theme" to "NEON", "labels" to "maybe")))
    }

    @Test fun cyclingWrapsAround() {
        assertEquals(ThemeMode.DARK, ThemeMode.SYSTEM.next())
        assertEquals(ThemeMode.SYSTEM, ThemeMode.LIGHT.next())
        assertEquals(IconSize.SMALL, IconSize.LARGE.next())
        assertEquals(Accent.WALLPAPER, Accent.PURPLE.next())
    }

    @Test fun sharedPrefsRoundTrip() {
        val store = SharedPrefsLayoutStore(ApplicationProvider.getApplicationContext())
        assertEquals(Appearance(), store.loadAppearance())
        val a = Appearance(ThemeMode.DARK, Accent.GREEN, IconSize.SMALL, false)
        store.saveAppearance(a)
        assertEquals(a, store.loadAppearance())
    }

    private fun show(store: InMemoryAppearanceStore): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Maps"))), store, Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherTheme(s.appearance) { LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false) }
        }
        return vm
    }

    class InMemoryAppearanceStore(var look: Appearance = Appearance()) : com.arc.launcher.data.LayoutStore {
        override fun load() = HomeLayout(home = listOf(fakeApp("Maps").key))
        override fun save(layout: HomeLayout) {}
        override fun loadAppearance() = look
        override fun saveAppearance(appearance: Appearance) { look = appearance }
    }

    @Test fun settingsRowsCycleAndPersist() {
        val store = InMemoryAppearanceStore()
        val vm = show(store)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("look_theme").assertTextContains("Follow system", substring = true).performClick()
        rule.onNodeWithTag("look_theme_menu").assertIsDisplayed() // a dropdown of all choices
        rule.onNodeWithTag("look_theme_DARK").assertIsDisplayed()
        rule.onNodeWithTag("look_theme_LIGHT").performClick()
        rule.onNodeWithTag("look_theme").assertTextContains("Light", substring = true) // light theme renders fine
        rule.onNodeWithTag("look_accent").performClick()
        rule.onNodeWithTag("look_accent_BLUE").performScrollTo().performClick()
        rule.onNodeWithTag("look_icons").performScrollTo().performClick()
        rule.onNodeWithTag("look_icons_LARGE").performClick()
        assertEquals(Appearance(ThemeMode.LIGHT, Accent.BLUE, IconSize.LARGE), store.look)
    }

    @Test fun hidingHomeLabels() {
        val store = InMemoryAppearanceStore()
        val vm = show(store)
        rule.onNodeWithText("Maps").assertExists()
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("look_labels").performScrollTo().performClick()
        assertFalse(store.look.showHomeLabels)
        rule.onNodeWithTag("close_settings").performClick()
        rule.onNodeWithTag("app_Maps").assertExists()
        rule.onNodeWithText("Maps").assertDoesNotExist()
    }

    @Test fun wallpaperRowSendsEvent() {
        val events = mutableListOf<LauncherEvent>()
        val vm = LauncherViewModel(FakeAppSource(emptyList()), InMemoryAppearanceStore(), Dispatchers.Unconfined)
        vm.refresh(); vm.onEvent(LauncherEvent.OpenSettings)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false)
        }
        rule.onNodeWithTag("look_wallpaper").performScrollTo().performClick()
        assertEquals(LauncherEvent.ChangeWallpaper, events.last())
    }
}
