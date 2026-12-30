package com.arc.launcher

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Disclosure
import com.arc.launcher.data.Imd
import com.arc.launcher.system.CallBlockStore
import com.arc.launcher.ui.CallBlockScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlertDialog

/** v0.52: Play readiness — no accessibility service, target SDK 36, permission disclosures, IMD credit. */
@RunWith(AndroidJUnit4::class)
class V052Test {
    @get:Rule val rule = createComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<Context>()

    @Test fun targetsAndroid16WithoutAccessibilityService() {
        assertEquals(36, ctx.applicationInfo.targetSdkVersion)
        val services = ctx.packageManager.queryIntentServices(
            Intent("android.accessibilityservice.AccessibilityService").setPackage(ctx.packageName), 0,
        )
        assertTrue(services.isEmpty())
        val perms = ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SERVICES)
            .services.orEmpty().map { it.permission }
        assertFalse(android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE in perms)
    }

    @Test fun everyDisclosureSaysWhatAndWhere() {
        Disclosure.entries.forEach { d ->
            assertTrue(d.name, d.title.endsWith("?") && d.body.length > 80)
            assertTrue(d.name, d.body.contains("Arc"))
        }
        assertTrue(Disclosure.LOCATION.body.contains("Open-Meteo"))
        assertTrue(Disclosure.NOTIFICATIONS.body.contains("badges"))
        assertTrue(Disclosure.CALL_LOG.body.contains("doesn't copy, upload or share"))
    }

    @Test fun mainScreenExplainsBeforeAsking() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { a ->
                var ran = 0
                a.disclose(Disclosure.CONTACTS) { ran++ }
                val d = ShadowAlertDialog.getLatestAlertDialog() as AlertDialog
                assertEquals(Disclosure.CONTACTS.title, shadowOf(d).title.toString())
                assertEquals(Disclosure.CONTACTS.body, shadowOf(d).message.toString())
                assertEquals(0, ran) // nothing asked until the user continues
                d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
                shadowOf(android.os.Looper.getMainLooper()).idle()
                assertEquals(1, ran)

                a.disclose(Disclosure.USAGE) { ran++ }
                (ShadowAlertDialog.getLatestAlertDialog() as AlertDialog).getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
                shadowOf(android.os.Looper.getMainLooper()).idle()
                assertEquals(1, ran)
            }
        }
    }

    @Test fun callBlockerExplainsCallHistoryFirst() {
        val store = CallBlockStore(ctx)
        rule.setContent { CallBlockScreen(store, recentCalls = { null }) {} }
        rule.onNodeWithTag("call_recent_ask_go", useUnmergedTree = true).performScrollTo().performClick()
        rule.onNodeWithTag("disclosure_CALL_LOG").assertExists()
        rule.onNodeWithTag("disclosure_not_now").performClick()
        rule.onNodeWithTag("disclosure_CALL_LOG").assertDoesNotExist()
    }

    @Test fun imdIsCredited() {
        assertTrue(Imd.CREDIT.startsWith("Source: IMD"))
        assertTrue(Imd.CREDIT_FULL.contains("India Meteorological Department"))
    }
}
