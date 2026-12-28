package com.arc.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyLeft
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyScale
import com.arc.launcher.data.StandbyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v0.50: resizable left clock in StandBy. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V050Test {
    @get:Rule val rule = createComposeRule()
    private var scale by mutableFloatStateOf(1f)
    private var saved = -1f

    private fun show() = rule.setContent {
        StandbyScreen(System.currentTimeMillis(), true, StandbyData(), StandbyConfig(),
            StandbyState(StandbyPage.WIDGETS, left = StandbyLeft.DIGITAL, right = StandbyRight.MONTH), false, {}, animate = false,
            leftScale = scale, onLeftScale = { saved = it }) {}
    }
    private fun width(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot().width.value

    @Test fun scaleMath() {
        assertEquals(0.5f, StandbyScale.clamp(0.1f)); assertEquals(1.5f, StandbyScale.clamp(9f))
        assertEquals(0.7f, StandbyScale.text(0.7f)); assertEquals(1f, StandbyScale.text(1.3f))
        assertEquals(1.3f, StandbyScale.weight(1.3f)); assertEquals(1f, StandbyScale.weight(0.7f))
        assertEquals(150, StandbyScale.percent(1.5f))
    }

    @Test fun smallerScaleShrinksTextAndBiggerWidensCard() {
        show()
        val full = width("standby_time_row"); val card = width("standby_left_card")
        scale = 0.5f; rule.waitForIdle()
        assertTrue(width("standby_time_row") < full * 0.6f)
        scale = 1.5f; rule.waitForIdle()
        assertTrue(width("standby_left_card") > card * 1.15f)
    }

    @Test fun pinchOutSavesBiggerScale() {
        show()
        rule.onNodeWithTag("standby_left_card", useUnmergedTree = true).performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(150f, 0f), center + Offset(20f, 0f), center + Offset(150f, 0f))
        }
        rule.waitForIdle()
        assertTrue("saved $saved", saved > 1f)
    }
}
