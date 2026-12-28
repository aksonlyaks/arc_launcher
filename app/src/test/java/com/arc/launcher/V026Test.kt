package com.arc.launcher

import android.content.Context
import android.os.Looper
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.NotchBus
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.data.PaymentApps
import com.arc.launcher.system.FrontApp
import com.arc.launcher.system.OverlayHost
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.hidesOver
import com.arc.launcher.ui.withHidden
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowWindowManagerImpl

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class V026Test {
    @get:Rule val rule = createComposeRule()
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Test fun paymentAppsAreRecognised() {
        listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp",
            "com.example.bank", "com.mybank.upi", "in.some.pay.app", "com.foo.wallet").forEach { assertTrue(it, PaymentApps.likely(it)) }
        listOf("com.whatsapp", "com.spotify.music", "com.google.android.youtube", "com.example.payroll.reader", "com.bankrupt.game")
            .forEach { assertFalse(it, PaymentApps.likely(it)) }
        assertFalse(PaymentApps.hidden("com.phonepe.app", emptySet(), setOf("com.phonepe.app")))
        assertTrue(PaymentApps.hidden("com.zomato", setOf("com.zomato"), emptySet()))
    }

    @Test fun choicesAreSavedCompactly() {
        var a = Appearance()
        a = a.withHidden("com.zomato", true).withHidden("com.phonepe.app", false)
        assertEquals(setOf("com.zomato"), a.hideAdded); assertEquals(setOf("com.phonepe.app"), a.hideRemoved)
        assertTrue(a.hidesOver("com.zomato")); assertFalse(a.hidesOver("com.phonepe.app"))
        assertEquals(a, Appearance.decode(a.encode()))
        a = a.withHidden("com.zomato", false).withHidden("com.phonepe.app", true)
        assertEquals(Appearance(), a)
    }

    private val wm get() = ctx.getSystemService(WindowManager::class.java)
    private val shadow get() = shadowOf(wm) as ShadowWindowManagerImpl
    private fun idle() { repeat(3) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) } }
    private fun notch() = shadow.views.filter { (it.layoutParams as WindowManager.LayoutParams).title == "Arc dynamic notch" }
    private fun glow() = shadow.views.filter { it is com.arc.launcher.system.EdgeGlowView }
    private fun save(a: Appearance) {
        val e = ctx.getSharedPreferences("home_layout", Context.MODE_PRIVATE).edit()
        a.encode().forEach { (k, v) -> e.putString("look_$k", v) }
        e.commit()
    }

    @Test fun overlaysRunWithoutAccessibilityAndStepAsideForPaymentApps() {
        NotchBus.clear(); FrontApp.set(null)
        NotchBus.put(com.arc.launcher.data.MusicItem("m", "music", "Song", "Band", playing = true))
        save(Appearance(edge = EdgeLight(enabled = true, mode = com.arc.launcher.data.EdgeMode.ALWAYS), notch = NotchSettings(enabled = true, idle = true)))
        val host = OverlayHost(ctx).apply { start() }
        idle()
        assertEquals(1, notch().size)
        val np = notch().first().layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, np.type)

        FrontApp.set("com.whatsapp"); idle()
        assertEquals(1, glow().size)
        val gp = glow().first().layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, gp.type)
        assertEquals(OverlayHost.PASS_THROUGH_ALPHA, gp.alpha, 1e-3f)

        FrontApp.set("com.phonepe.app"); idle()
        assertEquals(0, notch().size)
        Thread.sleep(300); idle()
        assertEquals(0, glow().size)

        FrontApp.set("com.whatsapp"); idle()
        assertEquals(1, notch().size)
        // Turned back on for PhonePe by the user: stays.
        save(Appearance(edge = EdgeLight(enabled = true, mode = com.arc.launcher.data.EdgeMode.ALWAYS), notch = NotchSettings(enabled = true, idle = true), hideRemoved = setOf("com.phonepe.app")))
        FrontApp.set("com.phonepe.app"); idle()
        assertEquals(1, notch().size)
        host.destroy(); idle()
        assertEquals(0, notch().size)
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun paymentAppsInSettings() {
        val apps = listOf(
            AppInfo("PhonePe", "com.phonepe.app", "com.phonepe.app.Main"),
            AppInfo("Maps", "pkg.maps", "pkg.maps.Main"),
        )
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.SetAppearance(Appearance(notch = NotchSettings(enabled = true))))
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { vm.onEvent(it) }, showClock = false, accessibilityEnabled = false, notificationAccess = true)
        }
        rule.onNodeWithTag("notch_needs").performScrollTo() // display over other apps still missing
        rule.onNodeWithTag("payment_apps").performScrollTo().performClick()
        rule.onNodeWithTag("payment_PhonePe").assertIsOn()
        rule.onNodeWithTag("payment_Maps").assertIsOff().performClick()
        rule.onNodeWithTag("payment_PhonePe").performClick()
        rule.onNodeWithTag("payment_done").performClick()
        rule.waitForIdle()
        val a = vm.state.value.appearance
        assertEquals(setOf("pkg.maps"), a.hideAdded); assertEquals(setOf("com.phonepe.app"), a.hideRemoved)
    }
}
