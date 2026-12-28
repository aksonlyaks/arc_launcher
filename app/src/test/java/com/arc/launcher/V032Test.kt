package com.arc.launcher

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BlockAction
import com.arc.launcher.data.BlockRule
import com.arc.launcher.data.CallBlock
import com.arc.launcher.data.CallRules
import com.arc.launcher.data.RecentCall
import com.arc.launcher.system.BlockNotifier
import com.arc.launcher.system.CallBlockStore
import com.arc.launcher.system.CallScreening
import com.arc.launcher.system.UnblockReceiver
import com.arc.launcher.ui.CallBlockScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v0.32: a notification per blocked call, one-tap blocking from recent calls, pasting lists, and 1600 always rings. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class V032Test {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    // The calls in the user's screenshot, plus a contact, a bank's 1600 number and one already blocked.
    private val calls = listOf(
        RecentCall("+91 70759 17158", 5_000),
        RecentCall("+91 22 3551 0057", 4_000),
        RecentCall("+91 70759 17140", 3_000),
        RecentCall("+91 70759 17140", 2_900),
        RecentCall("+91 22 3551 0014", 1_000),
        RecentCall("+91 98450 12345", 900),
        RecentCall("+91 98450 12345", 800, contact = true),
        RecentCall("1600 123 456", 700),
        RecentCall("+91 1401234567", 600),
        RecentCall("+91 99000 11111", 500),
    )

    @Test fun seriesAreSpottedFromRecentCalls() {
        val cfg = CallBlock(enabled = true, home = "91", rules = listOf(BlockRule.Prefix("91140")))
        val tips = CallRules.suggest(calls, cfg)
        assertEquals(BlockRule.Pattern("9170759171XX"), tips[0].rule)
        assertEquals(3, tips[0].calls)
        assertEquals(listOf("917075917140", "917075917158"), tips[0].numbers)
        assertEquals(BlockRule.Pattern("9122355100XX"), tips[1].rule)
        assertEquals(2, tips[1].numbers.size)
        // Then single numbers; the contact, the 1600 bank line and the already-blocked 140 number never show.
        val singles = tips.drop(2).map { it.rule }
        assertTrue(BlockRule.Single("919845012345") in singles)
        assertTrue(BlockRule.Single("919900011111") in singles)
        assertTrue(tips.none { t -> t.numbers.any { it.startsWith("911600") || it.startsWith("91140") } })
        // Once blocked, a series stops being suggested.
        assertTrue(CallRules.suggest(calls, cfg.copy(rules = cfg.rules + tips[0].rule)).none { it.rule == tips[0].rule })
    }

    @Test fun bankSeriesAndAllowedNumbersAlwaysRing() {
        val cfg = CallBlock(enabled = true, home = "91", blockStrangers = true, rules = listOf(BlockRule.Prefix("911")))
        assertNull(CallRules.judge(cfg, "1600123456", false, false))
        assertNull(CallRules.judge(cfg, "+91 1601 999 888", false, false))
        assertEquals(BlockAction.REJECT, CallRules.judge(cfg, "1409998887", false, false)?.action)
        val allowed = cfg.copy(rules = listOf(BlockRule.Pattern("9170759171XX")), blockStrangers = false, allow = setOf("917075917158"))
        assertNull(CallRules.judge(allowed, "+91 70759 17158", false, false))
        assertEquals(BlockAction.REJECT, CallRules.judge(allowed, "+91 70759 17140", false, false)?.action)
        // Elsewhere 1600 is an ordinary number.
        assertEquals(BlockAction.REJECT, CallRules.judge(cfg.copy(home = "44", rules = listOf(BlockRule.Prefix("441600"))), "+44 1600 123456", false, false)?.action)
    }

    @Test fun pastedListsBecomeRules() {
        val rules = CallRules.parseMany("+91 70759 171XX\n22 3551 00XX, 98765 43210; nonsense\n\n+91 70759 171XX", "91")
        assertEquals(
            listOf(BlockRule.Pattern("9170759171XX"), BlockRule.Pattern("9122355100XX"), BlockRule.Single("919876543210")),
            rules,
        )
    }

    @Test fun blockedCallPostsANotificationAndUnblockLetsItRing() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91", rules = listOf(BlockRule.Pattern("9170759171XX"))))
        assertTrue(store.load().notify)
        assertEquals(BlockAction.REJECT, CallScreening.screen(context, "+917075917158", hidden = false, now = 10L)?.action)

        val nm = context.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications.single()
        assertEquals("Blocked call from +917075917158", posted.extras.getString("android.title"))
        assertTrue(posted.extras.getString("android.text")!!.contains("70759171XX"))
        assertEquals(listOf("Unblock", "Call back"), posted.actions.map { it.title.toString() })
        assertEquals(BlockNotifier.CHANNEL, posted.channelId)

        // "Unblock": that number rings from now on, the series stays blocked, the notification goes.
        val id = BlockNotifier.idFor("917075917158")
        UnblockReceiver().onReceive(
            context,
            Intent(BlockNotifier.ACTION_UNBLOCK).putExtra(BlockNotifier.EXTRA_NUMBER, "917075917158").putExtra(BlockNotifier.EXTRA_ID, id),
        )
        assertEquals(setOf("917075917158"), store.load().allow)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
        assertNull(CallScreening.screen(context, "+917075917158", hidden = false))
        assertEquals(BlockAction.REJECT, CallScreening.screen(context, "+917075917140", hidden = false)?.action)

        // Notifications can be switched off; the call is still blocked and logged.
        store.save(store.load().copy(notify = false))
        nm.cancelAll()
        assertEquals(BlockAction.REJECT, CallScreening.screen(context, "+917075917199", hidden = false)?.action)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
        assertEquals(3, store.log().size)
    }

    @Test fun screenBlocksFromRecentCallsAndPastedLists() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91"))
        rule.setContent { CallBlockScreen(store, recentCalls = { calls }) {} }
        rule.onNodeWithTag("call_notify").assertExists()
        rule.onNodeWithTag("call_recent_0").performScrollTo()
        rowSays(0, "Series")
        rowSays(0, "3 calls from 2 numbers")
        rule.onNodeWithTag("call_recent_block_0").performClick()
        rule.waitForIdle()
        assertEquals(listOf(BlockRule.Pattern("9170759171XX")), store.load().rules)
        // The blocked series drops off the suggestions; the 22 series moves up.
        rule.onNodeWithTag("call_recent_0").performScrollTo()
        rowSays(0, "2235510")

        rule.onNodeWithTag("call_protected").performScrollTo()
        rule.onNodeWithTag("call_add_PASTE").performScrollTo().performClick()
        rule.onNodeWithTag("paste_input").performTextInput("99000 11111\n98450 1XXXX")
        rule.onNodeWithTag("paste_confirm").assertTextContains("Block 2")
        rule.onNodeWithTag("paste_confirm").performClick()
        rule.waitForIdle()
        assertEquals(
            listOf(BlockRule.Pattern("9170759171XX"), BlockRule.Single("919900011111"), BlockRule.Pattern("9198450 1XXXX".replace(" ", ""))),
            store.load().rules,
        )
    }

    private fun rowSays(i: Int, text: String) {
        rule.onAllNodes(hasAnyAncestor(hasTestTag("call_recent_$i")) and hasText(text, substring = true))
            .fetchSemanticsNodes().let { assertTrue("row $i says $text", it.isNotEmpty()) }
    }

    @Test fun withoutCallLogAccessItAsks() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91"))
        rule.setContent { CallBlockScreen(store, recentCalls = { null }) {} }
        rule.onNodeWithTag("call_recent_ask").performScrollTo()
        rule.onNodeWithTag("call_recent_ask_go").assertExists()
    }
}
