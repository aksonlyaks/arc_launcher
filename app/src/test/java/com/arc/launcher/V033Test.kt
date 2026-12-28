package com.arc.launcher

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.assertIsOn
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
import com.arc.launcher.system.CallBlockStore
import com.arc.launcher.system.CallScreening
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

/** v0.33: the caller name the network sends (CNAP) can block or silence calls it labels as spam. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class V033Test {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun spamLabelsAreReadAsWholeWords() {
        listOf("Suspected Spam", "SPAM", "Likely spam - Telemarketer", "Spam/Fraud", "Fraud", "Scam alert").forEach {
            assertTrue(it, CallRules.spamLabel(it) != null)
        }
        assertEquals("suspected spam", CallRules.spamLabel("Suspected Spam"))
        listOf("Rahul Sharma", "Spammer Industries Ltd".replace("Spammer", "Spamley"), "Scampi Foods", "", null).forEach {
            assertNull(it, CallRules.spamLabel(it))
        }
        assertEquals("Loan", CallRules.spamLabel("Instant Loan Services", listOf("Loan", " ")))
    }

    @Test fun judgingUsesTheNetworkName() {
        val cfg = CallBlock(enabled = true, home = "91", labelBlock = true)
        val v = CallRules.judge(cfg, "+91 99887 76655", false, false, name = "Suspected Spam")
        assertEquals(BlockAction.SILENCE, v?.action)
        assertEquals("Network label: Suspected Spam", v?.reason)
        assertNull("off by default", CallRules.judge(cfg.copy(labelBlock = false), "+91 99887 76655", false, false, "Suspected Spam"))
        assertNull("ordinary names ring", CallRules.judge(cfg, "+91 99887 76655", false, false, "Priya Nair"))
        assertNull("contacts ring", CallRules.judge(cfg, "+91 99887 76655", false, true, "Spam"))
        assertNull("1600 rings", CallRules.judge(cfg, "1600123456", false, false, "Spam"))
        assertNull("unblocked rings", CallRules.judge(cfg.copy(allow = setOf("919988776655")), "+91 99887 76655", false, false, "Spam"))
        assertEquals(BlockAction.REJECT, CallRules.judge(cfg.copy(labelAction = BlockAction.REJECT), "+91 99887 76655", false, false, "Fraud")?.action)
        // The user's own rule wins over the label.
        val ruled = cfg.copy(rules = listOf(BlockRule.Single("919988776655", BlockAction.REJECT)))
        assertEquals(BlockAction.REJECT, CallRules.judge(ruled, "+91 99887 76655", false, false, "Spam")?.action)
    }

    @Test fun screeningRemembersNamesAndNotifiesWithTheLabel() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91", labelBlock = true, labelWords = listOf("Loan")))
        assertEquals(listOf("Loan"), store.load().labelWords)
        assertEquals(BlockAction.SILENCE, store.load().labelAction)
        assertNull(CallScreening.screen(context, "+919000000001", false, now = 1L, name = "Asha Rao"))
        assertEquals(BlockAction.SILENCE, CallScreening.screen(context, "+919000000002", false, now = 2L, name = "Quick Loan")?.action)
        assertNull(CallScreening.screen(context, "+919000000003", false, now = 3L, name = null))
        assertEquals(listOf("Quick Loan", "Asha Rao"), store.names().map { it.name })
        assertEquals("+919000000002", store.names().first().number)
        val n = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.single()
        assertEquals("Silenced call from +919000000002", n.extras.getString("android.title"))
        assertEquals("Network label: Quick Loan", n.extras.getString("android.text"))
        repeat(25) { CallScreening.screen(context, "+9190000001$it", false, name = "Caller $it") }
        assertEquals(CallBlockStore.MAX_NAMES, store.names().size)
    }

    @Test fun screenTurnsItOnAndListsNames() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91"))
        store.recordName(com.arc.launcher.data.SeenName("+919811111111", "Suspected Spam", 5L))
        store.recordName(com.arc.launcher.data.SeenName("+919822222222", "Meera Iyer", 6L))
        rule.setContent { CallBlockScreen(store, recentCalls = { null }) {} }
        rule.onNodeWithTag("call_label").performScrollTo().performClick()
        rule.onNodeWithTag("call_label").assertIsOn()
        rule.onNodeWithTag("call_label_action_REJECT").performScrollTo().performClick()
        rule.onNodeWithTag("call_label_words").performScrollTo().performTextInput("Loan, Insurance")
        rule.waitForIdle()
        val cfg = store.load()
        assertTrue(cfg.labelBlock)
        assertEquals(BlockAction.REJECT, cfg.labelAction)
        assertEquals(listOf("Loan", "Insurance"), cfg.labelWords)

        rule.onNodeWithTag("call_name_1").performScrollTo()
        assertTrue(rule.onAllNodes(hasAnyAncestor(hasTestTag("call_name_1")) and hasText("spam label", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodes(hasAnyAncestor(hasTestTag("call_name_0")) and hasText("spam label", substring = true)).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("call_names_clear").performScrollTo().performClick()
        rule.onNodeWithTag("call_names_empty").assertExists()
        assertTrue(store.names().isEmpty())
    }
}
