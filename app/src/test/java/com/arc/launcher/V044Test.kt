package com.arc.launcher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.NavInfo
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar

/** v0.44: maps split view in StandBy. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
class V044Test {
    @get:Rule val rule = createComposeRule()
    private val now = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 18); set(Calendar.MINUTE, 20) }.timeInMillis

    @Test fun navigationShowsSplitWithMusic() {
        var opened = false
        val data = StandbyData(
            nav = NavInfo("k", "com.google.android.apps.maps", "200 m", "Turn left onto MG Road", "12 min · 4.1 km"),
            media = MediaInfo("Chaleya", "T-Series", true, "p"), onOpenNav = { opened = true },
        )
        rule.setContent { StandbyScreen(now, true, data, StandbyConfig(), StandbyState(), false, {}, animate = false) {} }
        rule.onNodeWithTag("standby_nav_split", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_nav_distance", useUnmergedTree = true).assertTextEquals("200 m")
        rule.onNodeWithTag("standby_nav_step", useUnmergedTree = true).assertTextEquals("Turn left onto MG Road")
        rule.onNodeWithTag("standby_music", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_now_playing", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("standby_nav", useUnmergedTree = true).performClick()
        assertTrue(opened)
    }

    @Test fun navigationWithoutMusicShowsClock() {
        rule.setContent {
            StandbyScreen(now, true, StandbyData(nav = NavInfo("k", "p", "1.2 km", "Continue on NH44", "")), StandbyConfig(), StandbyState(), false, {}, animate = false) {}
        }
        rule.onNodeWithTag("standby_nav_time", useUnmergedTree = true).assertTextEquals("18:20")
    }
}
