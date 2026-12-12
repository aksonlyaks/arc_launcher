package com.arc.launcher

import android.provider.Settings
import com.arc.launcher.data.Calculator
import com.arc.launcher.data.Contact
import com.arc.launcher.data.ContactSource
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.SettingsShortcuts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeContacts(var allowed: Boolean, private val people: List<String>) : ContactSource {
    var queries = 0
    override fun hasPermission() = allowed
    override fun search(query: String, limit: Int): List<Contact> {
        queries++
        return people.filter { it.contains(query, ignoreCase = true) }
            .mapIndexed { i, n -> Contact(i.toLong(), "k$i", n) }.take(limit)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UniversalSearchTest {
    private val dispatcher = UnconfinedTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun calculatorEvaluatesExpressions() {
        assertEquals("4", Calculator.evaluate("2+2"))
        assertEquals("14", Calculator.evaluate("2 + 3 * 4"))
        assertEquals("20", Calculator.evaluate("(2+3)*4"))
        assertEquals("2.5", Calculator.evaluate("5/2"))
        assertEquals("1024", Calculator.evaluate("2^10"))
        assertEquals("-3", Calculator.evaluate("-5+2"))
        assertEquals("1", Calculator.evaluate("10 % 3"))
        assertEquals("12", Calculator.evaluate("3×4"))
        assertEquals("0.3", Calculator.evaluate("0.1+0.2")) // no floating-point noise
    }

    @Test fun calculatorIgnoresNonCalculations() {
        assertNull(Calculator.evaluate("chrome"))
        assertNull(Calculator.evaluate("42"))          // plain number
        assertNull(Calculator.evaluate("2+"))          // incomplete
        assertNull(Calculator.evaluate("1/0"))         // division by zero
        assertNull(Calculator.evaluate("(1+2"))        // unbalanced
        assertNull(Calculator.evaluate("wi-fi"))       // text with a dash
        assertNull(Calculator.evaluate(""))
    }

    @Test fun settingsSearchByTitleAndKeyword() {
        assertEquals("Wi-Fi", SettingsShortcuts.search("wi").first().title)
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, SettingsShortcuts.search("bluet").single().action)
        assertTrue(SettingsShortcuts.search("brightness").any { it.title == "Display" })
        assertTrue(SettingsShortcuts.search("hotspot").any { it.title == "Hotspot & tethering" })
        assertTrue(SettingsShortcuts.search("b").isEmpty()) // too short
        assertTrue(SettingsShortcuts.search("zzzz").isEmpty())
        assertTrue(SettingsShortcuts.search("s").size <= 4 && SettingsShortcuts.search("se").size <= 4)
    }

    private fun vm(contacts: ContactSource) =
        LauncherViewModel(FakeAppSource(listOf(fakeApp("Chrome"))), InMemoryLayoutStore(HomeLayout()), dispatcher, contactSource = contacts)
            .also { it.refresh() }

    @Test fun queryFindsContactsWhenAllowed() {
        val vm = vm(FakeContacts(true, listOf("Anita Rao", "Ravi Kumar", "Bob")))
        vm.onEvent(LauncherEvent.Query("ra"))
        assertEquals(listOf("Anita Rao", "Ravi Kumar"), vm.state.value.contacts.map { it.name })
        assertTrue(vm.state.value.contactsAllowed)
        vm.onEvent(LauncherEvent.Query(""))
        assertTrue(vm.state.value.contacts.isEmpty())
    }

    @Test fun noContactLookupWithoutPermissionThenGrant() {
        val src = FakeContacts(false, listOf("Anita"))
        val vm = vm(src)
        vm.onEvent(LauncherEvent.Query("ani"))
        assertFalse(vm.state.value.contactsAllowed)
        assertEquals(0, src.queries)
        src.allowed = true
        vm.onEvent(LauncherEvent.ContactsPermissionChanged)
        assertEquals(listOf("Anita"), vm.state.value.contacts.map { it.name })
    }

    @Test fun derivedResults() {
        val vm = vm(FakeContacts(false, emptyList()))
        vm.onEvent(LauncherEvent.Query("12*12"))
        assertEquals("144", vm.state.value.calcResult)
        vm.onEvent(LauncherEvent.Query("wifi"))
        assertEquals("Wi-Fi", vm.state.value.settingsResults.first().title)
        vm.closeDrawer()
        assertTrue(vm.state.value.contacts.isEmpty() && vm.state.value.query.isEmpty())
    }
}
