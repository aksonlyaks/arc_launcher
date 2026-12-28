package com.arc.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.EqBus
import com.arc.launcher.data.EqOutput
import com.arc.launcher.data.EqSettings
import com.arc.launcher.ui.EqualizerScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** v0.47: the equaliser leaves apps alone when off, and can ignore chosen apps. */
@RunWith(AndroidJUnit4::class)
class V047Test {
    @get:Rule val rule = createComposeRule()
    private val known = mapOf(11 to "com.encore.music", 12 to "com.spotify.music")

    @Test fun offConnectsToNothing() {
        assertEquals(emptySet<Int>(), EqSettings(on = false, global = true).sessionsToConnect(known))
    }

    @Test fun onSkipsIgnoredApps() {
        val s = EqSettings(on = true).toggleIgnore("com.encore.music")
        assertEquals(setOf(12), s.sessionsToConnect(known))
        assertEquals(setOf(0, 12), s.copy(global = true).sessionsToConnect(known))
        assertFalse(s.wants("com.encore.music"))
        assertTrue(s.toggleIgnore("com.encore.music").wants("com.encore.music"))
    }

    @Test fun ignoredListIsSaved() {
        val s = EqSettings(on = true, ignored = setOf("com.encore.music", "a.b"))
        assertEquals(s.ignored, EqSettings.decode(s.encode()).ignored)
        assertEquals(emptySet<String>(), EqSettings.decode(EqSettings().encode()).ignored)
    }

    @Test fun screenListsSeenAppsWithIgnoreSwitch() {
        EqBus.saw("com.encore.music")
        var s by mutableStateOf(EqSettings(on = true))
        rule.setContent { EqualizerScreen(s, EqOutput.SPEAKER, emptyList(), { f -> s = f(s) }) {} }
        rule.onNodeWithTag("eq_ignore_com.encore.music").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertTrue("com.encore.music" in s.ignored)
    }
}
