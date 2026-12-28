package com.arc.launcher

import org.robolectric.annotation.Config
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.IconShape
import com.arc.launcher.data.WidgetOption
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V09ScreenTest {
    @get:Rule val rule = createComposeRule()

    private val events = mutableListOf<LauncherEvent>()
    private val apps = listOf("Calculator", "Camera", "Chrome", "Gmail", "Maps", "Phone").map(::fakeApp)

    private fun show(store: WidgetStore = WidgetStore(), widgets: FakeWidgets = FakeWidgets()): LauncherViewModel {
        val vm = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = widgets)
        vm.refresh()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false)
        }
        return vm
    }

    // Section headers push Maps below a 470dp-tall test screen.
    @Config(qualifiers = "w411dp-h891dp")
    @Test fun recentRowShowsLaunchedAppsAndHidesWhileSearching() {
        val vm = show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("recent_row").assertDoesNotExist()
        rule.onNodeWithTag("app_Maps").performClick()
        rule.onNodeWithTag("recent_row").assertIsDisplayed()
        rule.onNodeWithTag("recent_Maps").assertIsDisplayed()
        rule.onNodeWithTag("recent_Maps").performClick()
        assertEquals("Maps", vm.state.value.recentApps.single().label)
        rule.onNodeWithTag("search_field").performTextReplacement("ca")
        rule.onNodeWithTag("recent_row").assertDoesNotExist()
    }

    @Test fun widgetPickerFromDrawerMenuAddsWidget() {
        val opt = WidgetOption("pkg.clock/.W", "Big clock", "Clock", 2)
        val vm = show(widgets = FakeWidgets(listOf(opt)))
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("drawer_menu").performClick()
        rule.onNodeWithTag("menu_widgets").performClick()
        rule.onNodeWithTag("widget_list").performScrollToNode(androidx.compose.ui.test.hasTestTag("widget_option_Big clock"))
        rule.onNodeWithTag("widget_option_Big clock").assertIsDisplayed()
        rule.onNodeWithTag("widget_option_Big clock").performClick()
        rule.onNodeWithTag("widget_list").assertDoesNotExist()
        // The Activity binds the widget and reports back with AddWidget.
        vm.onEvent(LauncherEvent.AddWidget(42, opt.rows))
        rule.onNodeWithTag("widget_42").assertIsDisplayed()
    }

    @Test fun emptyWidgetPicker() {
        show()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("drawer_menu").performClick()
        rule.onNodeWithTag("menu_widgets").performClick()
        // No app offers widgets, but Arc's own are always there.
        rule.onNodeWithTag("widget_option_Clock & date").assertIsDisplayed()
        rule.onNodeWithTag("close_widgets").performClick()
        rule.onNodeWithTag("widget_list").assertDoesNotExist()
    }

    @Test fun widgetMenuOffersEditAndRemove() {
        val store = WidgetStore(widgets = listOf(WidgetSpot(1, 1), WidgetSpot(2, 1)))
        val vm = show(store)
        rule.onNodeWithText("Widget 2").performTouchInput { longClick() }
        rule.onNodeWithTag("widget_edit").performClick()
        assertTrue(vm.state.value.editMode)
        rule.onNodeWithTag("resize_2").assertExists()
        vm.onEvent(LauncherEvent.ExitEditMode)
        rule.onNodeWithText("Widget 1").performTouchInput { longClick() }
        rule.onNodeWithTag("widget_remove").performClick()
        rule.onNodeWithTag("widget_1").assertDoesNotExist()
        assertEquals(listOf(2), vm.state.value.widgets.map { it.id })
        assertEquals(listOf(2), store.widgets.map { it.id })
    }

    @Test fun longPressEmptyHomeEntersEditModeAndOpensWidgets() {
        val opt = WidgetOption("pkg.w/.W", "Weather", "Weather", 1)
        val vm = show(widgets = FakeWidgets(listOf(opt)))
        rule.onNodeWithTag("home").performTouchInput { longClick(Offset(centerX, height * 0.45f)) }
        rule.onNodeWithTag("edit_bar").assertIsDisplayed()
        rule.onNodeWithTag("open_drawer").assertDoesNotExist()
        rule.onNodeWithTag("edit_widgets").performClick()
        assertEquals(listOf(opt), vm.state.value.widgetOptions!!.filter { it.appLabel != "Arc" })
    }

    @Test fun longPressOnIconDoesNotOpenHomeMenu() {
        val store = WidgetStore()
        store.saved = com.arc.launcher.data.HomeLayout(home = listOf(apps[1].key))
        show(store)
        rule.onNodeWithTag("app_Camera").performTouchInput { longClick() }
        rule.onNodeWithText("Remove from Home").assertIsDisplayed()
        rule.onNodeWithTag("edit_bar").assertDoesNotExist()
    }

    @Test fun iconShapeSettingCycles() {
        val vm = show()
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("look_shape").performScrollTo().assertTextContains("System default", substring = true)
        rule.onNodeWithTag("look_shape").performClick()
        rule.onNodeWithTag("look_shape_CIRCLE").performClick()
        assertEquals(IconShape.CIRCLE, vm.state.value.appearance.iconShape)
        rule.onNodeWithTag("look_shape").assertTextContains("Circle", substring = true)
        rule.onNodeWithTag("look_widgets").performScrollTo().performClick()
        rule.onNodeWithTag("widget_list").assertIsDisplayed()
    }

    @Test fun settingsCanCopyWidgetLog() {
        val vm = show()
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.onNodeWithTag("copy_widget_log").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(LauncherEvent.CopyWidgetLog, events.last())
    }

    @Test fun widgetLogKeepsOnlyWidgetLines() {
        val lines = listOf("I ArcWidget: placed 5", "D Choreographer: skipped", "W AppWidgetHostView: error", "E RemoteViews: bad", "I Foo: bar")
        assertEquals(listOf(lines[0], lines[2], lines[3]), com.arc.launcher.system.WidgetLog.filter(lines))
    }

    @Test fun shapedIconsStillRenderAppsAndFolders() {
        val vm = show()
        vm.onEvent(LauncherEvent.SetAppearance(vm.state.value.appearance.copy(iconShape = IconShape.TEARDROP)))
        vm.onEvent(LauncherEvent.AddToFolder(apps[0], null))
        rule.onNodeWithTag("folder_Folder 1").assertIsDisplayed()
        rule.onNodeWithTag("open_drawer").performClick()
        rule.onNodeWithTag("app_Gmail").assertIsDisplayed()
    }
}
