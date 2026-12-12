package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.LaunchStat
import com.arc.launcher.data.NotificationTally
import com.arc.launcher.data.SystemUsage
import com.arc.launcher.data.UsageLists
import com.arc.launcher.data.UsageSource
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.20: Most used / Least used / Most notifications lists in the drawer, usage tint, and their switches. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class V020Test {
    @get:Rule val rule = createComposeRule()

    private val names = listOf("Amazon", "Calendar", "Chrome", "Gmail", "Maps", "Phone", "Teams", "WhatsApp", "YouTube")
    private val apps = names.map(::fakeApp) + AppInfo("Amazon Pay", "pkg.amazon", "Pay")
    private fun app(n: String) = apps.first { it.label == n }
    private val h = 3_600_000L
    private val now = 1_765_706_400_000L
    private val week = mapOf(
        "pkg.whatsapp" to 9 * h, "pkg.youtube" to 5 * h, "pkg.chrome" to 3 * h, "pkg.amazon" to 2 * h, "pkg.gmail" to h,
        "pkg.maps" to h / 2, "pkg.teams" to h / 6,
    ).mapValues { (_, ms) -> SystemUsage(weekMs = ms, lastUsed = now - h) }

    private class Usage(val data: Map<String, SystemUsage>) : UsageSource {
        override fun hasAccess() = true
        override fun load(packages: Collection<String>) = data.filterKeys { it in packages }
    }

    // ---- logic ----

    @Test fun tallyCountsAWeekAndForgetsOlderDays() {
        var log = NotificationTally.record(emptyMap(), "pkg.whatsapp", 100)
        log = NotificationTally.record(log, "pkg.whatsapp", 100)
        log = NotificationTally.record(log, "pkg.gmail", 104)
        assertEquals(mapOf("pkg.whatsapp" to 2, "pkg.gmail" to 1), NotificationTally.week(log, 104))
        assertEquals(log, NotificationTally.decode(NotificationTally.encode(log)))
        // Eight days on, day 100 has dropped out.
        log = NotificationTally.record(log, "pkg.maps", 108)
        assertEquals(mapOf("pkg.gmail" to 1, "pkg.maps" to 1), NotificationTally.week(log, 108))
        assertFalse(100L in log)
    }

    @Test fun listsRankAndShowOneEntryPerPackage() {
        val most = UsageLists.mostUsed(apps, week, emptyMap(), true).map { it.label }
        assertEquals(listOf("WhatsApp", "YouTube", "Chrome", "Amazon", "Gmail"), most)
        val least = UsageLists.leastUsed(apps, week, emptyMap(), true, exclude = UsageLists.mostUsed(apps, week, emptyMap(), true))
        // Never used first (Calendar, Phone), then the least screen time. Amazon Pay shares Amazon's figures: left out.
        assertEquals(listOf("Calendar", "Phone", "Teams", "Maps"), least.map { it.label })
        // Without Usage access, Arc's own launch counts are used.
        val launches = mapOf(app("Phone").key to LaunchStat(4, now), app("Maps").key to LaunchStat(1, now))
        assertEquals(listOf("Phone", "Maps"), UsageLists.mostUsed(apps, emptyMap(), launches, false).map { it.label })
        assertEquals(listOf("Gmail", "WhatsApp"), UsageLists.mostNotifying(apps, mapOf("pkg.whatsapp" to 3, "pkg.gmail" to 12)).map { it.label })
        val tints = UsageLists.tints(apps, week, emptyMap(), true)
        assertEquals(1f, tints["pkg.whatsapp"]!!, 0.001f)
        assertTrue(tints["pkg.teams"]!! < 0.1f)
        assertFalse("pkg.phone" in tints)
    }

    // ---- screen ----

    private val notify = MutableStateFlow(mapOf("pkg.gmail" to 14, "pkg.teams" to 6))

    private fun show(store: WidgetStore = WidgetStore().apply { prefs = com.arc.launcher.data.DrawerPrefs() }): LauncherViewModel {
        val vm = LauncherViewModel(
            FakeAppSource(apps), store, Dispatchers.Unconfined, usageSource = Usage(week), notifyWeek = notify, now = { now },
        )
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        return vm
    }

    @Test fun drawerShowsTheThreeLists() {
        val vm = show()
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.onNodeWithTag("list_most").assertIsDisplayed()
        rule.onNodeWithTag("list_most_WhatsApp", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("list_most_caption_WhatsApp", useUnmergedTree = true).assertTextEquals("9h 0m")
        rule.onNodeWithTag("list_least_caption_Calendar", useUnmergedTree = true).assertTextEquals("Never")
        rule.onNodeWithTag("list_notified_caption_Gmail", useUnmergedTree = true).assertTextEquals("14 alerts")
        // New notifications show up straight away.
        notify.value = mapOf("pkg.maps" to 30)
        rule.onNodeWithTag("list_notified_caption_Maps", useUnmergedTree = true).assertTextEquals("30 alerts")
    }

    @Test fun switchesInSettingsHideEachList() {
        val store = WidgetStore().apply { prefs = com.arc.launcher.data.DrawerPrefs() }
        val vm = show(store)
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("toggle_list_least").performScrollTo().performClick()
        rule.onNodeWithTag("toggle_list_notified").performScrollTo().performClick()
        rule.onNodeWithTag("toggle_usage_tint").performScrollTo().performClick()
        val p = vm.state.value.prefs
        assertTrue(p.showMostUsed)
        assertFalse(p.showLeastUsed || p.showNotified || p.usageTint)
        assertFalse(store.prefs.showLeastUsed) // saved
        rule.onNodeWithTag("close_settings").performScrollTo().performClick()
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.onNodeWithTag("list_most").assertIsDisplayed()
        rule.onNodeWithTag("list_least").assertDoesNotExist()
        rule.onNodeWithTag("list_notified").assertDoesNotExist()
    }

    @Test fun listsHideWhileSearching() {
        val vm = show()
        vm.onEvent(LauncherEvent.OpenDrawer)
        vm.onEvent(LauncherEvent.Query("ma"))
        rule.onNodeWithTag("list_most").assertDoesNotExist()
        rule.onNodeWithTag("app_Maps", useUnmergedTree = true).assertIsDisplayed()
    }
}
