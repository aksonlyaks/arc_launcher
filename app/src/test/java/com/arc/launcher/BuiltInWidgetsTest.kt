package com.arc.launcher

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BatteryInfo
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.CalendarEvent
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.Notes
import com.arc.launcher.data.StorageInfo
import com.arc.launcher.data.SystemUsage
import com.arc.launcher.data.UsageSource
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.WidgetText
import com.arc.launcher.data.Widgets
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalWidgetClock
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar
import java.util.Locale

/** v0.16: widgets Arc draws itself. */
@RunWith(AndroidJUnit4::class)
// Default Robolectric screen: at w360dp-h760dp a text field in a dialog never lets Robolectric go idle
// (the existing folder-rename dialog does the same there), so the note editor can't be tested at that size.
class BuiltInWidgetsTest {
    @get:Rule val rule = createComposeRule()

    private val apps = listOf("Chrome", "Maps", "YouTube").map(::fakeApp)
    /** Mon 14 Dec 2026, 10:00 local. */
    private val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 14, 10, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private val hour = 3_600_000L

    private class FakeDevice(var calendar: Boolean = true, val events: List<CalendarEvent> = emptyList()) : DeviceInfo {
        override fun battery() = BatteryInfo(76, charging = true)
        override fun storage() = StorageInfo(freeBytes = 32L shl 30, totalBytes = 128L shl 30)
        override fun hasCalendarAccess() = calendar
        override fun upcomingEvents(now: Long, limit: Int) = events.take(limit)
    }

    private class FakeUsage(val access: Boolean) : UsageSource {
        override fun hasAccess() = access
        override fun load(packages: Collection<String>) = mapOf(
            "pkg.youtube" to SystemUsage(todayMs = 95 * 60_000L),
            "pkg.chrome" to SystemUsage(todayMs = 20 * 60_000L),
            "pkg.maps" to SystemUsage(todayMs = 30_000L),
        ).filterKeys { it in packages }
    }

    private val events = mutableListOf<LauncherEvent>()

    private fun show(store: WidgetStore, device: DeviceInfo = FakeDevice(), usage: Boolean = false): LauncherViewModel {
        val vm = LauncherViewModel(
            FakeAppSource(apps), store, Dispatchers.Unconfined,
            widgetSource = FakeWidgets(gone = setOf(-1001, -2001, -3001, -4001, -5001)), // the system knows nothing of Arc's own
            usageSource = FakeUsage(usage), now = { now },
        ).also { it.refresh() }
        val ticks = kotlinx.coroutines.flow.flowOf(now)
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device, LocalWidgetClock provides ticks) {
                LauncherScreen(s, NoIcons, true, { e -> events += e; vm.onEvent(e) }, showClock = false)
            }
        }
        return vm
    }

    private fun pick(vm: LauncherViewModel, kind: BuiltInWidget) {
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == kind.provider }))
    }

    @Test fun idsAndOptions() {
        assertEquals(BuiltInWidget.CALENDAR, BuiltInWidget.of(-2001))
        assertNull(BuiltInWidget.of(42))
        assertEquals(-1002, BuiltInWidget.newId(BuiltInWidget.CLOCK, listOf(-1001, 7)))
        assertEquals(BuiltInWidget.entries.size, BuiltInWidget.options().size)
        assertTrue(BuiltInWidget.options().all { it.appLabel == "Arc" })
        // Negative ids survive the widget list encoding.
        val spot = WidgetSpot(-5001, 2, x = 1, y = 3, cols = 2, page = 1)
        assertEquals(listOf(spot), Widgets.decode(Widgets.encode(listOf(spot))))
    }

    @Test fun notesEncodeWithLineBreaksAndCommas() {
        val notes = mapOf(-5001 to "milk, eggs\nbread", -5002 to "call: mum")
        assertEquals(notes, Notes.decode(Notes.encode(notes)))
        assertEquals(emptyMap<Int, String>(), Notes.decode(null))
    }

    @Test fun widgetTexts() {
        assertEquals("76% · Charging", WidgetText.battery(BatteryInfo(76, true)))
        assertEquals("32.0 GB free · 75% used", WidgetText.storage(StorageInfo(32L shl 30, 128L shl 30)))
        val e = CalendarEvent(1, "Standup", now + 5 * hour, now + 6 * hour, false)
        assertEquals("Today 3:00 PM", WidgetText.eventWhen(e, now, Locale.US))
        assertEquals("Tomorrow 15:00", WidgetText.eventWhen(e.copy(begin = e.begin + 24 * hour, end = e.end + 24 * hour), now, Locale.US, is24h = true))
        assertEquals("Now", WidgetText.eventWhen(e.copy(begin = now - hour), now, Locale.US))
        assertEquals("Today · All day", WidgetText.eventWhen(e.copy(allDay = true), now, Locale.US))
        val top = WidgetText.topScreenTime(apps, FakeUsage(true).load(apps.map { it.packageName }))
        assertEquals(listOf("YouTube", "Chrome"), top.map { it.first.label }) // Maps used under a minute
    }

    @Test fun pickerListsArcWidgetsFirstAndAddingOneSkipsTheSystem() {
        val store = WidgetStore()
        val vm = show(store)
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        rule.onNodeWithText("Arc").assertIsDisplayed()
        rule.onNodeWithTag("widget_list").performScrollToNode(androidx.compose.ui.test.hasTestTag("widget_option_Sticky note"))
        rule.onNodeWithTag("widget_option_Sticky note").performClick()
        assertTrue(events.last() is LauncherEvent.PickWidget)
        val w = store.widgets.single()
        assertEquals(-5001, w.id)
        assertTrue(w.placed)
        rule.onNodeWithTag("builtin_note", useUnmergedTree = true).assertIsDisplayed()
        // Still there after a restart, though the system has never heard of it.
        val again = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = FakeWidgets(gone = setOf(-5001)))
        again.refresh()
        assertEquals(listOf(-5001), again.state.value.widgets.map { it.id })
    }

    @Test fun noteEditsAreSavedAndRemovedWithTheWidget() {
        val store = WidgetStore()
        val vm = show(store)
        pick(vm, BuiltInWidget.NOTE)
        rule.onNodeWithTag("note_text", useUnmergedTree = true).assertTextContains("Tap to write a note")
        rule.onNodeWithTag("note_text", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("note_field").performTextReplacement("Buy milk")
        rule.onNodeWithTag("note_save").performClick()
        rule.onNodeWithTag("note_text", useUnmergedTree = true).assertTextContains("Buy milk")
        assertEquals(mapOf(-5001 to "Buy milk"), vm.state.value.notes)
        vm.onEvent(LauncherEvent.RemoveWidget(-5001))
        assertTrue(vm.state.value.notes.isEmpty())
    }

    @Test fun clockAndBatteryShow() {
        val vm = show(WidgetStore())
        pick(vm, BuiltInWidget.CLOCK)
        pick(vm, BuiltInWidget.BATTERY)
        rule.onNodeWithText("Monday, 14 December", substring = true, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("battery_text", useUnmergedTree = true).assertTextContains("76% · Charging")
        rule.onNodeWithTag("builtin_clock", useUnmergedTree = true).performClick()
        assertEquals(LauncherEvent.WidgetTap(BuiltInWidget.CLOCK), events.last())
    }

    @Test fun calendarAsksForAccessThenListsEvents() {
        val noAccess = show(WidgetStore(), FakeDevice(calendar = false))
        pick(noAccess, BuiltInWidget.CALENDAR)
        rule.onNodeWithTag("calendar_allow", useUnmergedTree = true).performClick()
        assertEquals(LauncherEvent.RequestCalendarAccess, events.last())
    }

    @Test fun calendarListsEventsAndOpensOne() {
        val device = FakeDevice(events = listOf(CalendarEvent(9, "Dentist", now + 2 * hour, now + 3 * hour, false)))
        val vm = show(WidgetStore(), device)
        pick(vm, BuiltInWidget.CALENDAR)
        rule.onNodeWithTag("event_Dentist", useUnmergedTree = true).assertIsDisplayed().performClick()
        assertEquals(LauncherEvent.WidgetTap(BuiltInWidget.CALENDAR, 9), events.last())
    }

    @Test fun screenTimeShowsTopApps() {
        val vm = show(WidgetStore(), usage = true)
        vm.onEvent(LauncherEvent.RefreshUsage)
        pick(vm, BuiltInWidget.SCREEN_TIME)
        rule.onNodeWithTag("screen_total", useUnmergedTree = true).assertTextContains("1h 55m")
        rule.onNodeWithTag("screen_app_YouTube", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("screen_app_Maps", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun screenTimeWithoutAccessAsks() {
        val vm = show(WidgetStore())
        pick(vm, BuiltInWidget.SCREEN_TIME)
        rule.onNodeWithTag("screen_allow", useUnmergedTree = true).performClick()
        assertEquals(LauncherEvent.RequestUsageAccess, events.last())
    }
}
