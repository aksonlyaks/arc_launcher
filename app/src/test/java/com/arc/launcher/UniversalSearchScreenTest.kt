package com.arc.launcher

import android.Manifest
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.AndroidContactSource
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class UniversalSearchScreenTest {
    @get:Rule val rule = createComposeRule()
    private val events = mutableListOf<LauncherEvent>()

    private fun show(contacts: FakeContacts = FakeContacts(true, listOf("Anita Rao", "Ravi"))): LauncherViewModel {
        val vm = LauncherViewModel(
            FakeAppSource(listOf("Chrome", "Calculator").map(::fakeApp)),
            InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined, contactSource = contacts,
        )
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenDrawer)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false)
        }
        return vm
    }

    private fun type(text: String) = rule.onNodeWithTag("search_field").performTextInput(text)
    private fun scrollTo(tag: String) = rule.onNodeWithTag("drawer_grid").performScrollToNode(hasTestTag(tag))

    @Test fun calculatorCardShowsResult() {
        show()
        type("12*12+1")
        rule.onNodeWithTag("calc_result").assertIsDisplayed().assertTextContains("145", substring = true)
    }

    @Test fun contactResultOpensContact() {
        show()
        type("anita")
        scrollTo("contact_Anita Rao")
        rule.onNodeWithTag("contact_Anita Rao").performClick()
        val e = events.last() as LauncherEvent.OpenContact
        assertEquals("Anita Rao", e.contact.name)
    }

    @Test fun allowContactsRowWhenNoPermission() {
        show(FakeContacts(false, listOf("Anita")))
        type("an")
        scrollTo("allow_contacts")
        rule.onNodeWithTag("allow_contacts").performClick()
        assertEquals(LauncherEvent.AllowContacts, events.last())
    }

    @Test fun settingsShortcutResult() {
        show()
        type("bluetooth")
        scrollTo("setting_Bluetooth")
        rule.onNodeWithTag("setting_Bluetooth").performClick()
        assertEquals("Bluetooth", (events.last() as LauncherEvent.OpenSetting).shortcut.title)
    }

    @Test fun webSearchRowAndEnterWithNoAppMatch() {
        show()
        type("weather bangalore")
        rule.onNodeWithTag("no_results").assertIsDisplayed()
        scrollTo("web_search")
        rule.onNodeWithTag("web_search").assertTextContains("weather bangalore", substring = true)
        rule.onNodeWithTag("search_field").performImeAction()
        assertEquals(LauncherEvent.WebSearch("weather bangalore"), events.last())
    }

    @Test fun enterLaunchesTopAppWhenThereIsOne() {
        show()
        type("chr")
        rule.onNodeWithTag("search_field").performImeAction()
        assertEquals(LauncherEvent.Launch(fakeApp("Chrome")), events.last())
    }

    @Test fun realContactSourceRespectsPermission() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val src = AndroidContactSource(app)
        assertTrue(!src.hasPermission())
        assertTrue(src.search("a").isEmpty())
        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        assertTrue(src.hasPermission())
        src.search("a") // must not crash on an empty provider
    }
}
