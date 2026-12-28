package com.arc.launcher

import android.app.Notification
import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BlockAction
import com.arc.launcher.data.BlockRule
import com.arc.launcher.data.CallBlock
import com.arc.launcher.data.CallRules
import com.arc.launcher.data.EqBus
import com.arc.launcher.data.EqMath
import com.arc.launcher.data.EqOutput
import com.arc.launcher.data.EqPresets
import com.arc.launcher.data.EqProfile
import com.arc.launcher.data.EqSettings
import com.arc.launcher.data.RecentCall
import com.arc.launcher.system.CallBlockStore
import com.arc.launcher.system.CallNotificationGuard
import com.arc.launcher.system.CallScreening
import com.arc.launcher.ui.CallBlockScreen
import com.arc.launcher.ui.EqualizerScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** v0.40: spam-labelled numbers in recent calls, notification backup for labels, learning numbers, equaliser. */
@RunWith(AndroidJUnit4::class)
class V040Test {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun clean() { CallScreening.lastVerdictAt = 0; EqBus.load(EqSettings()); EqBus.save = {} }
    @After fun reset() { EqBus.load(EqSettings()) }

    // ---------- Call blocker ----------

    private val airtel = "Likely: Airtel Warning: SPAM"

    @Test fun labelledNumberIsSuggestedFirstAndNotTakenForContact() {
        val calls = listOf(
            RecentCall("+919000000001", 3, contact = false), RecentCall("+919000000001", 4, contact = false),
            RecentCall("+919136001215", 5, contact = false, name = airtel),
            RecentCall("+919999999999", 6, contact = true, name = "Mom"),
        )
        val tips = CallRules.suggest(calls, CallBlock(enabled = true))
        assertEquals(BlockRule.Single("919136001215"), tips.first().rule)
        assertEquals(airtel, tips.first().label)
        assertNull(tips[1].label)
        assertTrue(tips.none { it.numbers.contains("919999999999") })
        assertEquals("Airtel Warning: SPAM", CallRules.cleanName(airtel))
    }

    @Test fun recentCallsShowSpamLabel() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91"))
        rule.setContent { CallBlockScreen(store, recentCalls = { listOf(RecentCall("+919136001215", 5, name = airtel)) }) {} }
        rule.onNodeWithTag("call_recent_label_0").performScrollTo().assertTextContains("Airtel Warning: SPAM", substring = true)
        rule.onNodeWithTag("call_recent_block_0").performClick()
        rule.waitForIdle()
        assertTrue(store.load().rules.any { it.matches("919136001215") })
    }

    @Test fun learnAddsOnceAndRespectsAllowAndProtected() {
        val cfg = CallBlock(enabled = true, allow = setOf("919111111111"))
        val a = CallRules.learn(cfg, "919136001215", BlockAction.SILENCE)
        assertEquals(listOf(BlockRule.Single("919136001215", BlockAction.SILENCE)), a.rules)
        assertEquals(a, CallRules.learn(a, "919136001215", BlockAction.REJECT))
        assertEquals(cfg, CallRules.learn(cfg, "919111111111", BlockAction.REJECT))
        assertEquals(cfg, CallRules.learn(cfg, "911600123456", BlockAction.REJECT))
    }

    @Test fun screeningLearnsLabelledNumber() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91", labelBlock = true, labelAction = BlockAction.REJECT))
        val v = CallScreening.screen(context, "+919136001215", hidden = false, name = "Airtel Warning: SPAM")
        assertEquals(BlockAction.REJECT, v?.action)
        assertTrue(store.load().rules.contains(BlockRule.Single("919136001215", BlockAction.REJECT)))
        // Next time it's stopped by the number alone.
        assertEquals(BlockAction.REJECT, CallScreening.screen(context, "+919136001215", hidden = false, name = null)?.action)
    }

    @Test fun notificationBackupDeclinesAndRemembers() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91", labelBlock = true, labelAction = BlockAction.REJECT))
        var declined = 0
        CallNotificationGuard.onIncoming(context, "k1", airtel, "Incoming call", "+91 91360 01215") { declined++ }
        CallNotificationGuard.onIncoming(context, "k1", airtel, "Incoming call", "+91 91360 01215") { declined++ }  // same call: once
        assertEquals(1, declined)
        assertEquals(1, store.log().size)
        assertTrue(store.load().rules.any { it.matches("919136001215") })
        // A normal caller is left alone.
        CallNotificationGuard.onIncoming(context, "k2", "Ravi", "Incoming call", "+919000000002") { declined++ }
        assertEquals(1, declined)
    }

    @Test fun notificationBackupSilencesAndSkipsWhatScreeningHandled() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91", labelBlock = true, labelAction = BlockAction.SILENCE, labelLearn = false))
        val am = context.getSystemService(AudioManager::class.java)
        var declined = 0
        CallNotificationGuard.onIncoming(context, "s1", "Suspected Spam", "", null) { declined++ }
        assertEquals(0, declined)
        assertTrue(am.isStreamMute(AudioManager.STREAM_RING))
        CallNotificationGuard.onRemoved(context, "s1")
        assertFalse(am.isStreamMute(AudioManager.STREAM_RING))
        assertTrue(store.load().rules.isEmpty())
        CallScreening.lastVerdictAt = System.currentTimeMillis()
        CallNotificationGuard.onIncoming(context, "s2", "Suspected Spam", "", null) { declined++ }
        assertEquals(1, store.log().size)
    }

    @Test fun numberFromCallNotification() {
        val n = Notification.Builder(context, "c").setContentTitle(airtel).setContentText("Incoming call").build()
        n.extras.putStringArray(Notification.EXTRA_PEOPLE, arrayOf("tel:+919136001215"))
        assertEquals("+919136001215", CallNotificationGuard.number(n))
        val m = Notification.Builder(context, "c").setContentTitle(airtel).setContentText("+91 91360 01215 · Mobile").build()
        assertEquals("+91 91360 01215", CallNotificationGuard.number(m))
    }

    // ---------- Equaliser logic ----------

    @Test fun eqMath() {
        val cut = EqMath.cutoffs()
        assertEquals(EqMath.BANDS.size, cut.size)
        assertTrue(cut.zipWithNext().all { (a, b) -> a < b })
        assertTrue(cut.indices.all { i -> cut[i] > EqMath.BANDS[i] })
        val g = EqPresets.IPHONE.gains
        assertEquals(g[0], EqMath.gainAt(g, 20f), 0.001f)
        assertEquals(g[5], EqMath.gainAt(g, 1000f), 0.001f)
        val mid = EqMath.gainAt(g, kotlin.math.sqrt(1000f * 2000f))
        assertEquals((g[5] + g[6]) / 2, mid, 0.01f)
        assertEquals(-1.5f, EqMath.headroom(g), 0.001f)
        assertEquals(0f to 0f, EqMath.balanceDb(0))
        val (l, r) = EqMath.balanceDb(50)
        assertTrue(l < -5f && r == 0f)
    }

    @Test fun eqSettingsEditPickSaveCycleAndRoundTrip() {
        var s = EqSettings()
        assertEquals("iPhone-like", s.profileFor(EqOutput.SPEAKER).name)
        s = s.set(EqOutput.WIRED, EqPresets.FLAT.copy(balance = 20))
        s = s.pick(EqOutput.WIRED, EqPresets.BASS)
        assertEquals("Bass Booster", s.profileFor(EqOutput.WIRED).name); assertEquals(20, s.profileFor(EqOutput.WIRED).balance)
        s = s.edit(EqOutput.WIRED) { it.copy(gains = it.gains.toMutableList().also { g -> g[9] = 4f }) }
        assertEquals("Custom", s.profileFor(EqOutput.WIRED).name)
        s = s.edit(EqOutput.WIRED) { it.copy(gains = EqPresets.BASS.gains) }
        assertEquals("Bass Booster", s.profileFor(EqOutput.WIRED).name)
        s = s.edit(EqOutput.WIRED) { it.copy(bass = 900) }.savePreset(EqOutput.WIRED, "Gym")
        assertEquals("Gym", s.profileFor(EqOutput.WIRED).name)
        assertEquals(1, s.user.size); assertEquals(0, s.user.first().balance)
        val bt = EqOutput.bt("Buds Air")
        assertEquals(EqPresets.FLAT.name, s.cycle(bt).profileFor(bt).name)
        assertEquals(EqPresets.IPHONE.name, s.pick(bt, EqPresets.ALL.last()).cycle(bt).let { it.pick(bt, s.presets.last()).cycle(bt) }.profileFor(bt).name)
        s = s.copy(on = true, global = true)
        assertEquals(s, EqSettings.decode(s.encode()))
        assertEquals(EqSettings(), EqSettings.decode("garbage"))
        assertNull(EqProfile.decode("x;1,2;0;0;0;false;0"))
    }

    // ---------- Equaliser screen ----------

    private fun tap(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)

    @Test fun screenPicksPresetPerOutputAndTurnsOn() {
        var s by mutableStateOf(EqSettings(outputs = listOf(EqOutput.SPEAKER, EqOutput.WIRED)))
        rule.setContent { EqualizerScreen(s, EqOutput.SPEAKER, listOf("Spotify"), { f -> s = f(s) }) {} }
        tap("eq_on")
        assertTrue(s.on)
        rule.onNodeWithTag("eq_active").assertTextContains("Spotify", substring = true)
        tap("eq_preset_Vocal Booster")
        assertEquals("Vocal Booster", s.profileFor(EqOutput.SPEAKER).name)
        rule.onNodeWithTag("eq_band_val_5").performScrollTo().assertTextEquals("+3.5 dB")
        tap("eq_output_wired")
        tap("eq_preset_Late Night")
        assertEquals("Late Night", s.profileFor(EqOutput.WIRED).name)
        assertEquals("Vocal Booster", s.profileFor(EqOutput.SPEAKER).name)
        tap("eq_compress")
        assertEquals("Custom", s.profileFor(EqOutput.WIRED).name)
        tap("eq_global")
        assertTrue(s.global)
    }

    @Test fun screenSavesPreset() {
        var s by mutableStateOf(EqSettings())
        rule.setContent { EqualizerScreen(s, EqOutput.SPEAKER, emptyList(), { f -> s = f(s) }) {} }
        tap("eq_save")
        rule.onNodeWithTag("eq_save_name").performTextInput("Car")
        rule.onNodeWithTag("eq_save_ok").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf("Car"), s.user.map { it.name })
        rule.onNodeWithTag("eq_preset_Car").performScrollTo()
        tap("eq_delete")
        assertTrue(s.user.isEmpty())
        assertNotEquals("", s.profileFor(EqOutput.SPEAKER).name)
    }
}
