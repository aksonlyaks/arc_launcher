package com.arc.launcher

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.printToLog
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.AlertItem
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.CallItem
import com.arc.launcher.data.ChargingItem
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.MusicItem
import com.arc.launcher.data.NotchPick
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.data.TimerItem
import com.arc.launcher.system.NotchParser
import com.arc.launcher.ui.DynamicNotch
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V025Test {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    // ---- Settings ---------------------------------------------------------------------------------------

    @Test fun notchSettingsAreSaved() {
        val n = NotchSettings(enabled = true, idle = true, music = false, offsetX = 12, offsetY = -6, size = 120, excluded = setOf("a.b", "c.d"))
        assertEquals(n, NotchSettings.decode(n.encode()))
        assertEquals(Appearance(notch = n), Appearance.decode(Appearance(notch = n).encode()))
        assertEquals(NotchSettings(), NotchSettings.decode(emptyMap()))
        val wild = NotchSettings.decode(mapOf("notch_x" to "999", "notch_y" to "-999", "notch_size" to "5"))
        assertEquals(NotchSettings.MAX_X, wild.offsetX); assertEquals(NotchSettings.MIN_Y, wild.offsetY); assertEquals(NotchSettings.MIN_SIZE, wild.size)
    }

    // ---- What shows -------------------------------------------------------------------------------------

    private val ringing = CallItem("r", "dialer", "Daisy", incoming = true)
    private val onCall = CallItem("c", "dialer", "Daisy", incoming = false, startedAt = 1)
    private val song = MusicItem("m", "music", "Song", "Band", playing = true)
    private val paused = song.copy(key = "p", playing = false)
    private val timer = TimerItem("t", "clock", "Pasta", 10_000, countDown = true)
    private val alert = AlertItem("a", "chat", "Alex")

    @Test fun mostImportantThingShows() {
        val s = NotchSettings(enabled = true)
        assertEquals(ringing, NotchPick.pick(listOf(song, timer, onCall, ringing), alert, s))
        assertEquals(alert, NotchPick.pick(listOf(song, onCall), alert, s)) // a notification pops over a call for a moment
        assertEquals(onCall, NotchPick.pick(listOf(song, timer, onCall), null, s))
        assertEquals(timer, NotchPick.pick(listOf(song, timer), null, s))
        assertEquals(song, NotchPick.pick(listOf(song), null, s))
        assertNull(NotchPick.pick(listOf(paused), null, s)) // paused music: just the pill
        assertNull(NotchPick.pick(emptyList(), null, s))
        // Turned-off kinds and apps don't show.
        assertEquals(song, NotchPick.pick(listOf(song, timer), null, s.copy(timers = false)))
        assertEquals(song, NotchPick.pick(listOf(song), alert, s.copy(excluded = setOf("chat"))))
        assertEquals(song, NotchPick.pick(listOf(song), ChargingItem(50), s.copy(charging = false)))
        assertNull(NotchPick.pick(listOf(ringing, onCall), null, s.copy(calls = false)))
    }

    @Test fun clockText() {
        assertEquals("00:00", NotchPick.clock(-5))
        assertEquals("00:07", NotchPick.clock(7_400))
        assertEquals("12:34", NotchPick.clock((12 * 60 + 34) * 1000L))
        assertEquals("1:02:03", NotchPick.clock((3600 + 120 + 3) * 1000L))
        assertEquals("04:00", NotchPick.timerText(TimerItem("t", "p", "x", 240_000, true), 0))
        assertEquals("00:05", NotchPick.timerText(TimerItem("t", "p", "x", 1_000, false), 6_000))
    }

    // ---- Reading notifications --------------------------------------------------------------------------

    private fun pi(code: Int) = PendingIntent.getBroadcast(ctx, code, Intent("x$code"), PendingIntent.FLAG_IMMUTABLE)
    private fun builder() = Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.sym_def_app_icon)

    @Config(sdk = [34])
    @Test fun callStyleNotifications() {
        val daisy = Person.Builder().setName("Daisy Williams").build()
        val incoming = builder().setStyle(Notification.CallStyle.forIncomingCall(daisy, pi(1), pi(2))).build()
        val c = NotchParser.call(ctx, "k", "dialer", incoming, 0)!!
        assertTrue(c.incoming); assertEquals("Daisy Williams", c.name)
        assertNotNull(c.answer); assertNotNull(c.decline)

        val ongoing = builder().setStyle(Notification.CallStyle.forOngoingCall(daisy, pi(3)))
            .setWhen(5_000).setUsesChronometer(true).build()
        val o = NotchParser.call(ctx, "k", "dialer", ongoing, 9_000)!!
        assertFalse(o.incoming); assertEquals(5_000, o.startedAt); assertNotNull(o.hangUp)
    }

    @Test fun olderDialersAreReadFromTheirButtons() {
        val ring = builder().setCategory(Notification.CATEGORY_CALL).setContentTitle("Mum")
            .addAction(Notification.Action.Builder(null, "Decline", pi(4)).build())
            .addAction(Notification.Action.Builder(null, "Answer", pi(5)).build()).build()
        val r = NotchParser.call(ctx, "k", "dialer", ring, 0)!!
        assertTrue(r.incoming); assertEquals("Mum", r.name); assertNotNull(r.answer); assertNotNull(r.decline)

        val talk = builder().setCategory(Notification.CATEGORY_CALL).setContentTitle("Mum")
            .addAction(Notification.Action.Builder(null, "Speaker", pi(6)).build())
            .addAction(Notification.Action.Builder(null, "Hang up", pi(7)).build()).build()
        val t = NotchParser.call(ctx, "k", "dialer", talk, 4_000)!!
        assertFalse(t.incoming); assertEquals(4_000, t.startedAt); assertNotNull(t.hangUp); assertNotNull(t.speaker)

        assertNull(NotchParser.call(ctx, "k", "chat", builder().setContentTitle("Hi").build(), 0))
    }

    @Test fun timersAndPopOuts() {
        val n = builder().setContentTitle("Pasta").setWhen(60_000).setUsesChronometer(true).setChronometerCountDown(true).build()
        val t = NotchParser.timer("k", "clock", n, "Clock")!!
        assertEquals("Pasta", t.label); assertTrue(t.countDown); assertEquals(60_000, t.base)
        assertNull(NotchParser.timer("k", "chat", builder().setContentTitle("Hi").build(), "Chat"))

        val msg = builder().setContentTitle("Alex").setContentText("Lunch?").build()
        val a = NotchParser.alert(ctx, "k", "chat", msg, ongoing = false)!!
        assertEquals("Alex", a.title); assertEquals("chat", a.pkg)
        assertNull(NotchParser.alert(ctx, "k", "chat", msg, ongoing = true))
        assertNull(NotchParser.alert(ctx, "k", ctx.packageName, msg, ongoing = false))
        assertNull(NotchParser.alert(ctx, "k", "chat", builder().setContentTitle("x").setGroup("g").setGroupSummary(true).build(), false))
        assertNull(NotchParser.alert(ctx, "k", "chat", builder().build(), false))
    }

    // ---- The pill ---------------------------------------------------------------------------------------

    @Test fun incomingCallOpensWithAnswerAndDecline() {
        var answered = false; var declined = false
        rule.setContent { DynamicNotch(CallItem("k", "d", "Daisy Williams", incoming = true, answer = { answered = true }, decline = { declined = true }), idle = false) }
        rule.onNodeWithTag("notch_call_incoming", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("notch_call_name", useUnmergedTree = true).assertTextEquals("Daisy Williams")
        rule.onNodeWithTag("notch_answer", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("notch_decline", useUnmergedTree = true).performClick()
        assertTrue(answered); assertTrue(declined)
    }

    private fun dump(n: androidx.compose.ui.semantics.SemanticsNode, d: Int = 0): String =
        "  ".repeat(d) + n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null } + " " + n.boundsInRoot + "\n" +
            n.children.joinToString("") { dump(it, d + 1) }

    @Test fun ongoingCallIsSmallUntilTapped() {
        var hung = false
        rule.setContent { DynamicNotch(CallItem("k", "d", "Daisy", incoming = false, startedAt = 1_000, hangUp = { hung = true }), idle = false, now = { 7_000 }) }
        rule.onNodeWithTag("notch_call_compact", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("notch_call_time", useUnmergedTree = true).assertTextEquals("00:06")
        rule.onNodeWithTag("notch_wave", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("notch_hangup", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("notch_pill", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("notch_hangup", useUnmergedTree = true).performClick()
        assertTrue(hung)
        rule.onNodeWithTag("notch_speaker", useUnmergedTree = true).assertDoesNotExist() // the dialer offered none
    }

    @Test fun musicControls() {
        var played = 0; var skipped = 0
        rule.setContent { DynamicNotch(MusicItem("k", "m", "Midnight drive", "Arc", playing = true, playPause = { played++ }, next = { skipped++ }), idle = false) }
        rule.onNodeWithTag("notch_music_compact", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("notch_pill", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("notch_music_title", useUnmergedTree = true).assertTextEquals("Midnight drive")
        rule.onNodeWithTag("notch_play", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("notch_next", useUnmergedTree = true).performClick()
        assertEquals(1, played); assertEquals(1, skipped)
    }

    @Test fun chargingTimerAlertAndIdle() {
        var item by androidx.compose.runtime.mutableStateOf<com.arc.launcher.data.NotchItem?>(ChargingItem(82))
        var opened = false
        rule.setContent { DynamicNotch(item, idle = true, now = { 0 }) }
        rule.onNodeWithTag("notch_charging_level", useUnmergedTree = true).assertTextEquals("82%")
        item = TimerItem("t", "clock", "Pasta", 240_000, countDown = true)
        rule.onNodeWithTag("notch_timer_text", useUnmergedTree = true).assertTextEquals("04:00")
        item = AlertItem("a", "chat", "Alex", open = { opened = true })
        rule.onNodeWithTag("notch_alert_title", useUnmergedTree = true).assertTextEquals("Alex")
        rule.onNodeWithTag("notch_pill", useUnmergedTree = true).performClick()
        assertTrue(opened)
        item = null
        rule.onNodeWithTag("notch_idle", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun nothingAtAllWhenIdlePillIsOff() {
        rule.setContent { DynamicNotch(null, idle = false) }
        rule.onNodeWithTag("notch_pill", useUnmergedTree = true).assertDoesNotExist()
    }

    @Config(qualifiers = "w891dp-h411dp-land")
    @Test fun landscapeShowsOnlyARingingPhone() {
        var item by androidx.compose.runtime.mutableStateOf<com.arc.launcher.data.NotchItem?>(MusicItem("k", "m", "Song", "", playing = true))
        rule.setContent { DynamicNotch(item, idle = true) }
        rule.onNodeWithTag("notch_pill", useUnmergedTree = true).assertDoesNotExist()
        item = CallItem("r", "d", "Daisy", incoming = true)
        rule.onNodeWithTag("notch_call_incoming", useUnmergedTree = true).assertIsDisplayed()
    }

    // ---- The overlay window ----------------------------------------------------------------------------

    @Test fun overlayWindowComesAndGoes() {
        val wm = ctx.getSystemService(android.view.WindowManager::class.java)
        val shadow = org.robolectric.Shadows.shadowOf(wm) as org.robolectric.shadows.ShadowWindowManagerImpl
        fun idle() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        fun mine() = shadow.views.filter { (it.layoutParams as? android.view.WindowManager.LayoutParams)?.title == "Arc dynamic notch" }
        fun views() = mine().size
        com.arc.launcher.data.NotchBus.clear()
        val overlay = com.arc.launcher.system.NotchOverlay(ctx)
        overlay.update(NotchSettings(enabled = true))
        idle(); assertEquals(0, views()) // nothing happening, idle pill off
        com.arc.launcher.data.NotchBus.put(song)
        idle(); assertEquals(1, views())
        val p = mine().first().layoutParams as android.view.WindowManager.LayoutParams
        assertEquals(0, p.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) // can be tapped
        com.arc.launcher.data.NotchBus.remove(song.key)
        idle(); assertEquals(0, views())
        overlay.update(NotchSettings(enabled = true, idle = true))
        idle(); assertEquals(0, views()) // nothing to show: no pill at all
        overlay.update(NotchSettings(enabled = false))
        idle(); assertEquals(0, views())
        overlay.destroy()
    }

    // ---- Settings screen --------------------------------------------------------------------------------

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun turnOnAndTryItInSettings() {
        val vm = LauncherViewModel(FakeAppSource(listOf("Maps", "Chat").map(::fakeApp)), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenSettings)
        val asked = mutableListOf<LauncherEvent>()
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { asked += it; vm.onEvent(it) }, showClock = false, accessibilityEnabled = true, notificationAccess = false)
        }
        rule.onNodeWithTag("notch_on", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.state.value.appearance.notch.enabled)
        assertTrue(LauncherEvent.EnableNotificationAccess in asked)

        rule.onNodeWithTag("notch_preview", useUnmergedTree = true).performScrollTo()
        rule.onNodeWithTag("notch_call_incoming", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("notch_calls", useUnmergedTree = true).performScrollTo() // brings the chips on screen too
        rule.onNodeWithTag("notch_demo_CHARGING", useUnmergedTree = true).performScrollTo().performClick()
        rule.onNodeWithTag("notch_demo_CHARGING", useUnmergedTree = true).assertIsSelected()
        rule.onNodeWithTag("notch_charging_level", useUnmergedTree = true).assertTextEquals("82%")

        rule.onNodeWithTag("notch_music", useUnmergedTree = true).performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(vm.state.value.appearance.notch.music)
        rule.onNodeWithTag("notch_size_label", useUnmergedTree = true).performScrollTo().assertTextEquals("Size · 100%")

        rule.onNodeWithTag("notch_apps", useUnmergedTree = true).performScrollTo().performClick()
        rule.onNodeWithTag("notch_skip_Chat", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("notch_apps_done", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(1, vm.state.value.appearance.notch.excluded.size)
    }
}
