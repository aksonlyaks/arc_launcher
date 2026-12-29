package com.arc.launcher

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.cover.StandbyData
import com.arc.launcher.cover.StandbyScreen
import com.arc.launcher.data.Imd
import com.arc.launcher.data.ImdPrefs
import com.arc.launcher.data.ImdSat
import com.arc.launcher.data.ImdView
import com.arc.launcher.data.NoticeCard
import com.arc.launcher.data.NoticeRaw
import com.arc.launcher.data.Notices
import com.arc.launcher.data.StandbyConfig
import com.arc.launcher.data.StandbyLeft
import com.arc.launcher.data.StandbyPage
import com.arc.launcher.data.StandbyRight
import com.arc.launcher.data.StandbyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** v0.51: StandBy notification cards and the IMD weather widget. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w891dp-h411dp-land")
class V051Test {
    @get:Rule val rule = createComposeRule()

    private fun raw(key: String, t: Long, ongoing: Boolean = false, summary: Boolean = false, pkg: String = "com.whatsapp", title: String? = "Ravi", text: String? = "Hi") =
        NoticeRaw(key, pkg, "WhatsApp", title, text, t, ongoing, summary, clearable = !ongoing)

    @Test fun cardsSkipOngoingSummariesAndSelf() {
        val c = Notices.cards(listOf(raw("a", 1), raw("b", 3), raw("c", 2, ongoing = true), raw("d", 4, summary = true),
            raw("e", 5, pkg = "com.arc.launcher"), raw("f", 6, title = " ", text = null)))
        assertEquals(listOf("b", "a"), c.map { it.key })
    }

    @Test fun lockedHidesTextUnlessAllowed() {
        val c = NoticeCard("k", "p", "WhatsApp", "Ravi", "See you at 6", 0)
        assertEquals("WhatsApp" to "New notification", Notices.shown(c, locked = true, textWhenLocked = false))
        assertEquals("Ravi" to "See you at 6", Notices.shown(c, locked = true, textWhenLocked = true))
        assertEquals("Ravi" to "See you at 6", Notices.shown(c, locked = false, textWhenLocked = false))
        assertNull(Notices.fresh(listOf(c), since = 5))
    }

    @Test fun standbyShowsNotificationCards() {
        val now = System.currentTimeMillis()
        var opened = ""
        val cards = listOf(NoticeCard("k1", "com.whatsapp", "WhatsApp", "Ravi", "See you at 6", now - 120_000))
        rule.setContent {
            StandbyScreen(now, true, StandbyData(notices = cards, locked = false, onNotice = { opened = it }), StandbyConfig(),
                StandbyState(StandbyPage.WIDGETS, left = StandbyLeft.DIGITAL, right = StandbyRight.NOTIFICATIONS), false, {}, animate = false) {}
        }
        rule.onNodeWithTag("standby_notice_title_0", useUnmergedTree = true).assertTextEquals("Ravi")
        rule.onNodeWithTag("standby_notice_text_0", useUnmergedTree = true).assertTextEquals("See you at 6")
        rule.onNodeWithTag("standby_notice_0", useUnmergedTree = true).performClick()
        assertEquals("k1", opened)
    }

    @Test fun lockedStandbyHidesText() {
        val cards = listOf(NoticeCard("k1", "com.whatsapp", "WhatsApp", "Ravi", "Secret", 0))
        rule.setContent {
            StandbyScreen(System.currentTimeMillis(), true, StandbyData(notices = cards, locked = true), StandbyConfig(),
                StandbyState(StandbyPage.WIDGETS, right = StandbyRight.NOTIFICATIONS), false, {}, animate = false) {}
        }
        rule.onNodeWithTag("standby_notice_title_0", useUnmergedTree = true).assertTextEquals("WhatsApp")
        rule.onNodeWithTag("standby_notice_text_0", useUnmergedTree = true).assertTextEquals("New notification")
    }

    @Test fun imdPrefsAndNearestStation() {
        val p = ImdPrefs(ImdView.RADAR, ImdSat.COLOUR, "Jaipur")
        assertEquals(p, ImdPrefs.decode(p.encode()))
        assertEquals(ImdPrefs(), ImdPrefs.decode(null))
        assertEquals("Delhi", Imd.nearest(28.6, 77.2).id)
        assertEquals("Jaipur", Imd.station(p, null).id)
        assertEquals("Bhopal", Imd.station(ImdPrefs(), 23.0 to 77.5).id)
    }

    @Test fun imdPageParsing() {
        val radar = """<img src="../images/logo.png"><img src='/Radar/caz_del.gif'><a href="Radar/ppi_del.gif">x</a>"""
        val urls = Imd.images(radar, "https://mausam.imd.gov.in/responsive/radar.php?id=Delhi")
        assertEquals("https://mausam.imd.gov.in/Radar/caz_del.gif", Imd.pickRadar(urls))
        val sat = """<a href="imgr/3RIMG_ASIA_L1C_IR1.jpg">IR</a><a href="imgr/3RIMG_ASIA_L1C_RGB.jpg">C</a><img src="images/imd_logo.png">"""
        val s = Imd.images(sat, Imd.SATELLITE_PAGE)
        assertEquals("https://satellite.imd.gov.in/imgr/3RIMG_ASIA_L1C_IR1.jpg", Imd.pickSatellite(s, ImdSat.IR))
        assertEquals("https://satellite.imd.gov.in/imgr/3RIMG_ASIA_L1C_RGB.jpg", Imd.pickSatellite(s, ImdSat.COLOUR))
    }
}
