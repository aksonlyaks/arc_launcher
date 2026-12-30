package com.arc.launcher

import com.arc.launcher.data.Gesture
import com.arc.launcher.data.GestureAction
import com.arc.launcher.data.GestureConfig
import com.arc.launcher.ui.classifyPinch
import com.arc.launcher.ui.classifySwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureConfigTest {
    @Test fun defaults() {
        val c = GestureConfig()
        assertEquals(GestureAction.OpenDrawer, c[Gesture.SWIPE_UP])
        assertEquals(GestureAction.Notifications, c[Gesture.SWIPE_DOWN])
        assertEquals(GestureAction.None, c[Gesture.DOUBLE_TAP])
        assertEquals(GestureAction.LauncherSettings, c[Gesture.PINCH_IN])
    }

    @Test fun encodeDecodeRoundTripIncludingApp() {
        val c = GestureConfig()
            .with(Gesture.SWIPE_DOWN, GestureAction.QuickSettings)
            .with(Gesture.DOUBLE_TAP, GestureAction.LaunchApp("com.whatsapp/com.whatsapp.Main"))
        assertEquals(c, GestureConfig.decode(c.encode()))
        assertEquals("app:com.whatsapp/com.whatsapp.Main", c.encode()["DOUBLE_TAP"])
    }

    @Test fun corruptOrMissingValuesFallBackToDefaults() {
        val c = GestureConfig.decode(mapOf("SWIPE_UP" to "bogus", "DOUBLE_TAP" to "app:", "PINCH_IN" to null))
        assertEquals(GestureConfig(), c)
    }

    @Test fun pruneResetsUninstalledApps() {
        val c = GestureConfig().with(Gesture.DOUBLE_TAP, GestureAction.LaunchApp("gone/Main"))
            .with(Gesture.SWIPE_DOWN, GestureAction.LaunchApp("kept/Main"))
        val p = c.prune(setOf("kept/Main"))
        assertEquals(GestureAction.None, p[Gesture.DOUBLE_TAP])
        assertEquals(GestureAction.LaunchApp("kept/Main"), p[Gesture.SWIPE_DOWN])
    }

    @Test fun actionFlags() {
        assertTrue(GestureAction.Notifications.isSystem)
        // Saved "lock" / "recents" bindings from older versions fall back to the defaults.
        assertEquals(GestureConfig(), GestureConfig.decode(mapOf("DOUBLE_TAP" to "lock", "PINCH_IN" to "recents")))
        assertFalse(GestureAction.OpenDrawer.isSystem)
        assertTrue(GestureAction.LaunchApp("a/b").isSystem)
    }

    @Test fun swipeClassification() {
        assertEquals(Gesture.SWIPE_UP, classifySwipe(dx = 10f, dy = -300f, minDistancePx = 150f))
        assertEquals(Gesture.SWIPE_DOWN, classifySwipe(dx = -20f, dy = 200f, minDistancePx = 150f))
        assertNull(classifySwipe(dx = 0f, dy = -100f, minDistancePx = 150f)) // too short
        assertNull(classifySwipe(dx = 300f, dy = -250f, minDistancePx = 150f)) // too diagonal
    }

    @Test fun pinchClassification() {
        assertEquals(Gesture.PINCH_IN, classifyPinch(400f, 200f))
        assertNull(classifyPinch(400f, 350f))
        assertNull(classifyPinch(200f, 400f)) // pinch out
        assertNull(classifyPinch(0f, 0f))
    }
}
