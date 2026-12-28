package com.arc.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.BlockAction
import com.arc.launcher.data.BlockRule
import com.arc.launcher.data.BlockedCall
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class V027Test {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun numbersNormalizeEveryWay() {
        listOf("+91 98765 43210", "09876543210", "98765-43210", "919876543210", "0091 9876543210").forEach {
            assertEquals(it, "919876543210", CallRules.normalize(it, "91"))
        }
        assertEquals("442079460000", CallRules.normalize("+44 20 7946 0000", "91"))
        assertNull(CallRules.normalize("", "91"))
    }

    @Test fun parsesTypedRules() {
        assertEquals(BlockRule.Prefix("91140"), CallRules.parse("140", "91"))
        assertEquals(BlockRule.Prefix("9122"), CallRules.parse("+91 22", "91"))
        assertEquals(BlockRule.Single("919876543210"), CallRules.parse("98765 43210", "91"))
        assertEquals(BlockRule.Pattern("9198765XXXXX"), CallRules.parse("98765 XXXXX", "91"))
        assertEquals(BlockRule.Pattern("919876540XXX"), CallRules.parse("9876540***", "91"))
        assertEquals(BlockRule.Range("919876540000", "919876549999"), CallRules.parse("98765 49999 - 98765 40000", "91"))
        assertNull(CallRules.parse("hello", "91"))
        assertNull(CallRules.parse("98765 4000 - 98765 49999", "91"))
        // Rules survive saving.
        val all = listOf(
            BlockRule.Single("919876543210"), BlockRule.Prefix("91140", BlockAction.SILENCE), BlockRule.Pattern("9198765XXXXX"),
            BlockRule.Range("919876540000", "919876549999"), BlockRule.Country("92"),
        )
        assertEquals(all, CallRules.decodeRules(CallRules.encodeRules(all)))
    }

    @Test fun judgesCalls() {
        val cfg = CallBlock(
            enabled = true, home = "91",
            rules = listOf(
                BlockRule.Prefix("91140"), BlockRule.Pattern("9198765XXXXX", BlockAction.SILENCE),
                BlockRule.Range("917000000000", "917000000099"), BlockRule.Country("92"),
            ),
        )
        assertEquals(BlockAction.REJECT, CallRules.judge(cfg, "1401234567", false, false)?.action)
        assertEquals(BlockAction.SILENCE, CallRules.judge(cfg, "+91 98765 11111", false, false)?.action)
        assertEquals(BlockAction.REJECT, CallRules.judge(cfg, "7000000042", false, false)?.action)
        assertNull(CallRules.judge(cfg, "7000000142", false, false))
        assertTrue(CallRules.judge(cfg, "+92 300 1234567", false, false)!!.reason.contains("Pakistan"))
        assertNull(CallRules.judge(cfg, "+44 20 7946 0000", false, false))
        assertNull("contacts pass", CallRules.judge(cfg, "1401234567", false, true))
        assertNull("blocker off", CallRules.judge(cfg.copy(enabled = false), "1401234567", false, false))
        assertNull(CallRules.judge(cfg, null, true, false))
        assertEquals("Hidden number", CallRules.judge(cfg.copy(blockHidden = true), null, true, false)?.reason)
        val intl = cfg.copy(blockInternational = true)
        assertTrue(CallRules.judge(intl, "+44 20 7946 0000", false, false)!!.reason.contains("United Kingdom"))
        assertNull(CallRules.judge(intl, "9123456789", false, false))
        val strangers = cfg.copy(blockStrangers = true, rules = emptyList())
        assertEquals("Not in contacts", CallRules.judge(strangers, "9123456789", false, false)?.reason)
        assertNull(CallRules.judge(strangers, "9123456789", false, true))
    }

    @Test fun screeningLogsBlockedCallsAndServiceIsDeclared() {
        val store = CallBlockStore(context)
        store.save(CallBlock(enabled = true, home = "91", rules = listOf(BlockRule.Prefix("91140"))))
        assertEquals(BlockAction.REJECT, CallScreening.screen(context, "1409998887", hidden = false, now = 1000L)?.action)
        assertNull(CallScreening.screen(context, "9123456789", hidden = false))
        assertEquals(listOf(BlockedCall("+911409998887", "Numbers starting with this: +91140…", 1000L, BlockAction.REJECT)), store.log())
        store.clearLog()
        assertTrue(store.log().isEmpty())

        val found = context.packageManager.queryIntentServices(
            Intent("android.telecom.CallScreeningService").setPackage(context.packageName), 0,
        )
        assertEquals(ComponentName(context, "com.arc.launcher.system.ArcCallScreener").className, found.single().serviceInfo.name)
        assertEquals("android.permission.BIND_SCREENING_SERVICE", found.single().serviceInfo.permission)
    }

    @Test fun screenAddsRulesAndChecksNumbers() {
        val store = CallBlockStore(context)
        store.save(CallBlock(home = "91"))
        rule.setContent { CallBlockScreen(store) {} }
        rule.onNodeWithTag("call_role").assertExists()
        rule.onNodeWithTag("call_block_on").performClick()
        rule.onNodeWithTag("call_block_on").assertIsOn()

        rule.onNodeWithTag("call_preset_140_go").performScrollTo().performClick()
        rule.onNodeWithTag("call_rule_0").performScrollTo()
        rule.onNodeWithText("+91140…").assertExists()

        rule.onNodeWithTag("call_add_SERIES").performScrollTo().performClick()
        rule.onNodeWithTag("add_input").performTextInput("98765 4XXXX")
        rule.onNodeWithTag("add_preview").assertTextContains("Blocks +9198765", substring = true)
        rule.onNodeWithTag("add_action_SILENCE").performClick()
        rule.onNodeWithTag("add_confirm").performClick()
        rule.onNodeWithTag("call_rule_action_1").performScrollTo().assertTextContains("Silence")

        rule.onNodeWithTag("call_add_COUNTRY").performScrollTo().performClick()
        rule.onNodeWithTag("add_country_search").performTextInput("pak")
        rule.onNodeWithTag("add_country_92").performClick()
        rule.onNodeWithTag("call_rule_2").performScrollTo()
        rule.onNodeWithText("Pakistan (+92)").assertExists()

        rule.onNodeWithTag("call_check").performScrollTo().performTextInput("+92 300 1234567")
        rule.onNodeWithTag("call_check_result").assertTextContains("Would be rejected", substring = true)

        rule.onNodeWithTag("call_rule_delete_0").performScrollTo().performClick()
        val saved = store.load()
        assertTrue(saved.enabled)
        assertEquals(listOf(BlockRule.Pattern("91987654XXXX", BlockAction.SILENCE), BlockRule.Country("92")), saved.rules)
    }
}
