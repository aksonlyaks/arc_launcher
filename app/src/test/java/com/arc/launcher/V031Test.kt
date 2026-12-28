package com.arc.launcher

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.DrawerSections
import com.arc.launcher.data.DrawerSort
import com.arc.launcher.data.LaunchStat
import com.arc.launcher.data.SystemUsage
import com.arc.launcher.data.UsageSource
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.TimeZone

/** v0.31: drawer section headers that follow the sort (letters, install age, last use, how much used). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class V031Test {
    @get:Rule val rule = createComposeRule()

    private val day = 86_400_000L
    private val now = 1_766_491_200_000L // 23 Dec 2025 12:00 UTC
    private val utc = TimeZone.getTimeZone("UTC")
    private val apps = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo").map(::fakeApp)
    private fun key(i: Int) = apps[i].key
    private fun pkg(i: Int) = apps[i].packageName

    private fun titles(sort: DrawerSort, launches: Map<String, LaunchStat> = emptyMap(), system: Map<String, SystemUsage> = emptyMap(), access: Boolean = true) =
        DrawerSections.of(sort, apps, launches, system, access, now, utc).map { s -> s.title to s.apps.map { it.label } }

    @Test fun azIsOneHeaderPerLetter() {
        assertEquals(listOf("A", "B", "C", "D", "E"), titles(DrawerSort.NAME).map { it.first })
    }

    @Test fun installedIsBandedByAge() {
        val system = mapOf(
            pkg(0) to SystemUsage(installed = now - 2 * day),
            pkg(1) to SystemUsage(installed = now - 20 * day),
            pkg(2) to SystemUsage(installed = now - 200 * day),
            pkg(3) to SystemUsage(installed = now - 900 * day),
            pkg(4) to SystemUsage(installed = now - 1 * day),
        )
        assertEquals(
            listOf("This week" to listOf("Echo", "Alpha"), "This month" to listOf("Bravo"), "This year" to listOf("Charlie"), "Older" to listOf("Delta")),
            titles(DrawerSort.INSTALLED, system = system),
        )
    }

    @Test fun recentIsBandedFromMidnight() {
        val launches = mapOf(
            key(0) to LaunchStat(1, now - 3_600_000L),         // this morning
            key(1) to LaunchStat(1, now - 13 * 3_600_000L),    // last night: not today
            key(2) to LaunchStat(1, now - 12 * day),
            key(3) to LaunchStat(1, now - 90 * day),
        )
        assertEquals(
            listOf("Today" to listOf("Alpha"), "This week" to listOf("Bravo"), "This month" to listOf("Charlie"), "Older" to listOf("Delta"), "Never used" to listOf("Echo")),
            titles(DrawerSort.RECENT, launches),
        )
    }

    @Test fun mostUsedIsBandedByUse() {
        val system = mapOf(pkg(1) to SystemUsage(weekMs = 2 * 3_600_000L), pkg(2) to SystemUsage(weekMs = 5 * 60_000L))
        val launches = mapOf(key(0) to LaunchStat(9, now), key(3) to LaunchStat(2, now))
        assertEquals(
            listOf("Daily" to listOf("Alpha", "Bravo"), "Weekly" to listOf("Delta", "Charlie"), "Rarely" to listOf("Echo")),
            titles(DrawerSort.MOST_USED, launches, system),
        )
        // Without usage access only opens from Arc count as daily.
        assertEquals(listOf("Alpha"), titles(DrawerSort.MOST_USED, launches, system, access = false).first().second)
    }

    @Test fun drawerShowsHeadersAndTheBarJumpsToThem() {
        val names = ('A'..'Z').flatMap { c -> listOf("${c}alpha", "${c}beta") }.map(::fakeApp)
        val usage = object : UsageSource {
            override fun hasAccess() = true
            override fun load(packages: Collection<String>) = names.withIndex().associate { (i, a) ->
                a.packageName to SystemUsage(installed = if (i < 3) now - day else now - 400 * day)
            }
        }
        val vm = LauncherViewModel(FakeAppSource(names), WidgetStore(), Dispatchers.Unconfined, usageSource = usage, now = { now })
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false)
        }
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.waitForIdle()
        rule.onNodeWithTag("header_A", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("az_scrubber").assertIsDisplayed()

        vm.onEvent(LauncherEvent.SetDrawerSort(DrawerSort.INSTALLED))
        rule.waitForIdle()
        rule.onNodeWithTag("header_this_week", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("header_A", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("az_Wk").assertExists()
        rule.onNodeWithTag("az_Old").performTouchInput { down(center) }
        rule.onNodeWithTag("az_Old").performTouchInput { up() }
        rule.waitForIdle()
        rule.onNodeWithTag("header_older", useUnmergedTree = true).assertIsDisplayed()
        val headerTop = rule.onNodeWithTag("header_older", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assertTrue("jumped so the header is near the top: $headerTop", headerTop < 400f)
    }
}
