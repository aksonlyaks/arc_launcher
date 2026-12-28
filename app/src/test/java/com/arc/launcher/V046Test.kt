package com.arc.launcher

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.ui.StandbyButtonWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.IconProvider
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers

/** v0.46: StandBy button widget. */
@RunWith(AndroidJUnit4::class)
class V046Test {
    @get:Rule val rule = createComposeRule()

    @Test fun buttonIsAPickableOneByOneWidget() {
        val w = BuiltInWidget.STANDBY
        assertEquals(1, w.cols); assertEquals(1, w.rows)
        assertTrue(BuiltInWidget.options().any { it.label == "StandBy button" })
    }

    @Test fun tapOpensStandby() {
        var opened = false
        rule.setContent { StandbyButtonWidget(Modifier.size(130.dp)) { opened = true } }
        rule.onNodeWithTag("standby_button_label", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription("Open StandBy", useUnmergedTree = true).performClick()
        assertTrue(opened)
    }

    @Test fun smallButtonHidesLabel() {
        rule.setContent { StandbyButtonWidget(Modifier.size(56.dp)) {} }
        rule.onNodeWithTag("standby_button_label", useUnmergedTree = true).assertDoesNotExist()
    }

    /** A dock slot that switches app must load the new app's icon, not keep the old one (Phone showed Camera's icon). */
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun dockSlotReloadsIconWhenAppChanges() {
        val asked = mutableListOf<String>()
        val icons = object : IconProvider {
            override suspend fun icon(app: AppInfo, shaped: Boolean): ImageBitmap? { asked += app.label; return ImageBitmap(2, 2) }
        }
        val camera = fakeApp("Camera"); val phone = fakeApp("Phone")
        val vm = LauncherViewModel(FakeAppSource(listOf(camera, phone)), InMemoryLayoutStore(HomeLayout(dock = listOf(camera.key))), Dispatchers.Unconfined)
        vm.refresh()
        rule.setContent { val s by vm.state.collectAsState(); LauncherScreen(s, icons, true, vm::onEvent, showClock = false) }
        rule.waitForIdle()
        assertTrue("Camera" in asked)
        rule.runOnIdle { vm.onEvent(LauncherEvent.UnpinDock(camera)); vm.onEvent(LauncherEvent.PinDock(phone)) }
        rule.waitForIdle()
        assertTrue("Phone" in asked)
    }
}
