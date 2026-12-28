package com.arc.launcher

import android.content.ClipboardManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.ClipBus
import com.arc.launcher.data.ClipHistory
import com.arc.launcher.data.ClipItem
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.DockContext
import com.arc.launcher.data.DockRule
import com.arc.launcher.data.DockSignals
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.OtpCode
import com.arc.launcher.data.OtpParser
import com.arc.launcher.data.Parcel
import com.arc.launcher.data.ParcelBoard
import com.arc.launcher.data.ParcelParser
import com.arc.launcher.data.ParcelStatus
import com.arc.launcher.data.SmartCardsBus
import com.arc.launcher.data.SmartDock
import com.arc.launcher.data.SmartDockConfig
import com.arc.launcher.data.Standby
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LocalDeviceInfo
import com.arc.launcher.ui.LocalWidgetClock
import com.arc.launcher.ui.SmartDockDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Calendar

/** v0.39: smart dock, clipboard widget, codes & deliveries, standby. */
@RunWith(AndroidJUnit4::class)
class V039Test {
    @get:Rule val rule = createComposeRule()

    @After fun reset() {
        ClipBus.load(emptyList()); ClipBus.save = {}
        SmartCardsBus.putOtp(null); SmartCardsBus.loadParcels(emptyList()); SmartCardsBus.saveParcels = {}
    }

    // ---------- Smart dock logic ----------

    private val teams = fakeApp("Teams").key
    private val maps = fakeApp("Maps").key
    private val music = fakeApp("Music").key

    private fun config(vararg rules: DockRule) = rules.fold(SmartDockConfig()) { c, r -> c.update(r) }

    @Test fun smartDockPicksFirstMatchingRuleInOrder() {
        val c = config(
            DockRule(DockContext.WORK, true, listOf(teams), days = setOf(1), start = 9 * 60, end = 18 * 60),
            DockRule(DockContext.HEADPHONES, true, listOf(music)),
        )
        val mondayNoonHeadphones = DockSignals(12 * 60, 1, setOf("Buds"), headphones = true)
        assertEquals(DockContext.WORK, SmartDock.active(c, mondayNoonHeadphones)?.context)
        assertEquals(DockContext.HEADPHONES, SmartDock.active(c.move(DockContext.HEADPHONES, -3), mondayNoonHeadphones)?.context)
        assertEquals(DockContext.HEADPHONES, SmartDock.active(c, mondayNoonHeadphones.copy(minute = 19 * 60))?.context)
        assertNull(SmartDock.active(c, DockSignals(19 * 60, 1)))
        // Dismissing work falls through to the next match.
        assertEquals(DockContext.HEADPHONES, SmartDock.active(c, mondayNoonHeadphones, dismissed = DockContext.WORK)?.context)
        // A rule with no apps never applies.
        assertNull(SmartDock.active(config(DockRule(DockContext.HEADPHONES, true)), mondayNoonHeadphones))
    }

    @Test fun carBeatsHeadphonesAndNightWrapsMidnight() {
        val c = config(
            DockRule(DockContext.HEADPHONES, true, listOf(music)),
            DockRule(DockContext.CAR, true, listOf(maps), device = "Nexon"),
            DockRule(DockContext.NIGHT, true, listOf(music)),
        )
        // The car's Bluetooth alone is not "headphones".
        assertEquals(DockContext.CAR, SmartDock.active(c, DockSignals(600, 2, setOf("NEXON"), headphones = true))?.context)
        assertEquals(DockContext.HEADPHONES, SmartDock.active(c, DockSignals(600, 2, setOf("Buds"), headphones = true))?.context)
        assertEquals(DockContext.NIGHT, SmartDock.active(c, DockSignals(23 * 60, 2, charging = true))?.context)
        assertEquals(DockContext.NIGHT, SmartDock.active(c, DockSignals(5 * 60, 2, charging = true))?.context)
        assertNull(SmartDock.active(c, DockSignals(7 * 60, 2, charging = true)))
    }

    @Test fun smartDockConfigRoundTrips() {
        val c = config(DockRule(DockContext.CAR, true, listOf(maps, music), device = "My Car", start = 30, end = 90, days = setOf(6, 7)))
            .move(DockContext.CAR, -1)
        val back = SmartDockConfig.decode(c.encode())
        assertEquals(c, back)
        assertEquals(c, Appearance.decode(Appearance(smartDock = c).encode()).smartDock)
        assertEquals(DockContext.entries.size, SmartDockConfig.decode("junk\nWORK\ttrue").rules.size)
    }

    // ---------- Smart dock on Home ----------

    private class DockDevice(val s: DockSignals) : DeviceInfo { override fun dockSignals() = s }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun dockSwapsAppsAndLabelGoesBackToUsual() {
        val apps = listOf(fakeApp("Phone"), fakeApp("Teams"), fakeApp("Maps"))
        val store = WidgetStore().apply {
            saved = HomeLayout(dock = listOf(fakeApp("Phone").key))
            appearance = Appearance(smartDock = config(DockRule(DockContext.WORK, true, listOf(teams), days = (1..7).toSet(), start = 0, end = 1440)))
        }
        val vm = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined, widgetSource = FakeWidgets()).also { it.refresh() }
        val device = DockDevice(DockSignals(600, 3))
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalDeviceInfo provides device) { LauncherScreen(s, NoIcons, true, vm::onEvent, showClock = false) }
        }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("smart_dock_label")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("app_Teams", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("app_Phone", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("smart_dock_label").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("app_Phone", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("smart_dock_label").assertDoesNotExist()
    }

    @Test fun dialogTurnsRuleOnAndPicksApps() {
        val state = LauncherState(apps = listOf(fakeApp("Teams"), fakeApp("Maps")), loaded = true)
        var saved: SmartDockConfig? = null
        rule.setContent { SmartDockDialog(state, onSave = { saved = it }) {} }
        rule.onNodeWithTag("sd_on_WORK").tap()
        rule.onNodeWithTag("sd_app_WORK_Teams").tap()
        rule.onNodeWithTag("sd_start_plus").tap()
        rule.onNodeWithTag("sd_start").assertTextEquals("09:30")
        rule.onNodeWithTag("sd_down_WORK").tap()
        rule.onNodeWithTag("sd_save").tap()
        val c = saved!!
        val work = c.rule(DockContext.WORK)
        assertTrue(work.on); assertEquals(listOf(teams), work.apps); assertEquals(9 * 60 + 30, work.start)
        assertEquals(DockContext.WORK, c.rules[1].context)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.tap() =
        performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

    // ---------- Clipboard ----------

    @Test fun clipHistoryKeepsTenNewestAndPinned() {
        var l = emptyList<ClipItem>()
        (1..12).forEach { l = ClipHistory.add(l, "t$it", it.toLong()) }
        assertEquals(10, l.size); assertEquals("t12", l.first().text)
        l = ClipHistory.togglePin(l, "t3")
        (13..25).forEach { l = ClipHistory.add(l, "t$it", it.toLong()) }
        assertEquals(10, l.size); assertTrue(l.any { it.text == "t3" && it.pinned })
        l = ClipHistory.add(l, "t20", 99)  // copied again: moves to the top
        assertEquals("t20", l.first().text); assertEquals(1, l.count { it.text == "t20" })
        assertEquals(listOf("t3"), ClipHistory.clear(l).map { it.text })
        assertEquals(l, ClipHistory.decode(ClipHistory.encode(l)))
        assertEquals(l, ClipHistory.add(l, "   ", 5))
    }

    private fun widget(kind: BuiltInWidget, onEvent: (LauncherEvent) -> Unit = {}) {
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), WidgetStore(), Dispatchers.Unconfined, widgetSource = FakeWidgets())
            .also { it.refresh() }
        vm.onEvent(LauncherEvent.OpenWidgetPicker)
        vm.onEvent(LauncherEvent.PickWidget(vm.state.value.widgetOptions!!.first { it.provider == kind.provider }))
        val clock = flowOf(System.currentTimeMillis())
        rule.setContent {
            val s by vm.state.collectAsState()
            CompositionLocalProvider(LocalWidgetClock provides clock) {
                LauncherScreen(s, NoIcons, true, { e -> onEvent(e); vm.onEvent(e) }, showClock = false)
            }
        }
        rule.onNodeWithTag("builtin_${kind.name.lowercase()}", useUnmergedTree = true).assertIsDisplayed()
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun clipboardWidgetCopiesAndPins() {
        val now = System.currentTimeMillis()
        ClipBus.load(listOf(ClipItem("hello world", now), ClipItem("tracking 123", now - 3_600_000)))
        widget(BuiltInWidget.CLIPBOARD)
        rule.onNodeWithTag("clip_item_1", useUnmergedTree = true).performClick()
        val cm = ApplicationProvider.getApplicationContext<android.content.Context>().getSystemService(ClipboardManager::class.java)
        assertEquals("tracking 123", cm.primaryClip?.getItemAt(0)?.text.toString())
        rule.onNodeWithTag("clip_item_0", useUnmergedTree = true).performTouchInput { longClick() }
        rule.waitForIdle()
        assertTrue(ClipBus.items.value.first { it.text == "hello world" }.pinned)
        rule.onNodeWithTag("clip_clear", useUnmergedTree = true).performClick()
        assertEquals(listOf("hello world"), ClipBus.items.value.map { it.text })
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun clipboardWidgetEmpty() {
        widget(BuiltInWidget.CLIPBOARD)
        rule.onNodeWithTag("clip_empty", useUnmergedTree = true).assertIsDisplayed()
    }

    // ---------- Codes & deliveries ----------

    @Test fun otpParserFindsCodesAndSkipsMoney() {
        assertEquals("482913", OtpParser.find("482913 is your OTP for login. Do not share"))
        assertEquals("7731", OtpParser.find("Your verification code is 7731"))
        assertEquals("123456", OtpParser.find("Use code 123-456 to sign in"))
        assertEquals("905112", OtpParser.find("Rs. 5000 debited. OTP 905112 valid for 5 mins"))
        assertNull(OtpParser.find("Your order of Rs 1299 is confirmed"))
        assertNull(OtpParser.find("Meeting at 1530 today"))
        assertNull(OtpParser.find("Your code review is ready"))
        assertTrue(OtpCode("1", "x", "p", 0).expired(OtpParser.LIFETIME + 1))
    }

    @Test fun parcelParserReadsStatusAndItem() {
        val amazon = "in.amazon.mShop.android.shopping"
        val p = ParcelParser.parse(amazon, "Shipped", "Your package with Boat Earbuds has been shipped", 1)!!
        assertEquals(ParcelStatus.SHIPPED, p.status); assertEquals("Boat Earbuds", p.item)
        assertEquals(ParcelStatus.OUT_FOR_DELIVERY, ParcelParser.parse(amazon, "Out for delivery", "Boat Earbuds is out for delivery", 2)?.status)
        assertEquals(ParcelStatus.DELIVERED, ParcelParser.status("Your package was delivered. Hope you love it"))
        assertEquals(ParcelStatus.SHIPPED, ParcelParser.status("Shipped! It will be delivered by Friday"))
        assertNull(ParcelParser.parse("com.whatsapp", "Mom", "Your order is shipped", 1))
        assertEquals(ParcelStatus.OUT_FOR_DELIVERY, ParcelParser.parse("com.google.android.apps.messaging", "VM-DLVERY", "Delhivery: your shipment AWB 12345678 is out for delivery", 1, isMessages = true)?.status)
        assertNull(ParcelParser.parse("com.flipkart.android", "Big sale!", "Up to 80% off", 1))
    }

    @Test fun parcelBoardMergesAndPrunes() {
        val a = Parcel("k", "p", "Shoes", ParcelStatus.OUT_FOR_DELIVERY, 10)
        var l = ParcelBoard.update(emptyList(), a)
        l = ParcelBoard.update(l, a.copy(status = ParcelStatus.SHIPPED, at = 20))  // late, older step: keeps the later step
        assertEquals(ParcelStatus.OUT_FOR_DELIVERY, l.single().status)
        l = ParcelBoard.update(l, a.copy(status = ParcelStatus.DELIVERED, at = 30))
        assertEquals(ParcelStatus.DELIVERED, l.single().status)
        assertEquals(1, ParcelBoard.prune(l, 30 + ParcelBoard.DELIVERED_KEEP).size)
        assertTrue(ParcelBoard.prune(l, 31 + ParcelBoard.DELIVERED_KEEP).isEmpty())
        assertEquals(l, ParcelBoard.decode(ParcelBoard.encode(l)))
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun codesWidgetHidesCodeUntilTappedAndOpensDeliveries() {
        val now = System.currentTimeMillis()
        SmartCardsBus.putOtp(OtpCode("482913", "HDFC Bank", "com.bank", now))
        SmartCardsBus.loadParcels(listOf(Parcel("a", "com.flipkart.android", "Running shoes", ParcelStatus.SHIPPED, now)))
        val events = mutableListOf<LauncherEvent>()
        widget(BuiltInWidget.CODES) { events += it }
        rule.onNodeWithTag("otp_code", useUnmergedTree = true).assertTextEquals("••••••")
        rule.onNodeWithTag("otp_code", useUnmergedTree = true).performClick()
        rule.onNodeWithTag("otp_code", useUnmergedTree = true).assertTextEquals("482913")
        rule.onNodeWithTag("otp_copy", useUnmergedTree = true).performClick()
        val cm = ApplicationProvider.getApplicationContext<android.content.Context>().getSystemService(ClipboardManager::class.java)
        assertEquals("482913", cm.primaryClip?.getItemAt(0)?.text.toString())
        rule.onNodeWithTag("parcel_status_0", useUnmergedTree = true).assertTextEquals("Shipped")
        rule.onNodeWithTag("parcel_0", useUnmergedTree = true).performClick()
        assertTrue(events.any { it == LauncherEvent.OpenPackage("com.flipkart.android") })
        rule.onNodeWithTag("parcel_dismiss_0", useUnmergedTree = true).performClick()
        assertTrue(SmartCardsBus.parcels.value.isEmpty())
    }

    @Config(qualifiers = "w411dp-h891dp")
    @Test fun codesWidgetHidesExpiredCode() {
        SmartCardsBus.putOtp(OtpCode("111222", "Bank", "b", System.currentTimeMillis() - OtpParser.LIFETIME - 1_000))
        widget(BuiltInWidget.CODES)
        rule.onNodeWithTag("codes_empty", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("otp_code", useUnmergedTree = true).assertDoesNotExist()
    }

    // ---------- Standby ----------

    private fun at(h: Int, m: Int = 0) = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m) }.timeInMillis

    @Test fun standbyRules() {
        assertTrue(Standby.isNight(23 * 60)); assertTrue(Standby.isNight(6 * 60)); assertFalse(Standby.isNight(12 * 60))
        assertTrue(Standby.shouldShow(enabled = true, charging = true, locked = true))
        assertFalse(Standby.shouldShow(enabled = true, charging = false, locked = true))
        assertFalse(Standby.shouldShow(enabled = false, charging = true, locked = true))
        assertTrue((0L..20L).map { Standby.drift(it) }.toSet().size > 3)
    }

    @Test fun standbyShowsClockWeatherAlarmAndExitsOnTap() {
        var closed = false
        val now = at(14, 5)
        rule.setContent {
            StandbyScreen(
                now, true, com.arc.launcher.cover.StandbyData(WeatherInfo(24, 0), now + 3_600_000, notified = listOf("pkg.a", "pkg.b")),
                com.arc.launcher.data.StandbyConfig(), com.arc.launcher.data.StandbyState(right = com.arc.launcher.data.StandbyRight.ALARM),
                redAtNight = true, onState = {}, animate = false,
            ) { closed = true }
        }
        rule.onNodeWithTag("standby").assertIsDisplayed()
        rule.onNodeWithTag("standby_time", useUnmergedTree = true).assertTextEquals("14")
        rule.onNodeWithTag("standby_alarm", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby_icons", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("standby").performClick()
        assertTrue(closed)
    }

    @Test fun standbyTurnsRedAtNight() {
        rule.setContent {
            StandbyScreen(at(23, 30), true, com.arc.launcher.cover.StandbyData(), com.arc.launcher.data.StandbyConfig(), com.arc.launcher.data.StandbyState(), redAtNight = true, onState = {}, animate = false) {}
        }
        rule.onNodeWithTag("standby_night").assertIsDisplayed()
    }
}
