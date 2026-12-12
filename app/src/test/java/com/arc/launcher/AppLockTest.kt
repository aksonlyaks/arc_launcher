package com.arc.launcher

import android.content.Intent
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.AppLockSession
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.SharedPrefsLayoutStore
import com.arc.launcher.system.AppAuthenticator
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class AppLockTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun sessionUnlockLastsOneMinuteOrUntilScreenOff() {
        var now = 1_000L
        val s = AppLockSession(clock = { now })
        val locked = setOf("a/A")
        assertFalse(s.needsAuth("b/B", locked))
        assertTrue(s.needsAuth("a/A", locked))
        s.markUnlocked("a/A")
        assertFalse(s.needsAuth("a/A", locked))
        now += 59_999
        assertFalse(s.needsAuth("a/A", locked))
        now += 1
        assertTrue(s.needsAuth("a/A", locked))
        s.markUnlocked("a/A")
        s.lockAll()
        assertTrue(s.needsAuth("a/A", locked))
    }

    @Test fun unlockIsPerApp() {
        val s = AppLockSession(clock = { 0L })
        s.markUnlocked("a/A")
        assertTrue(s.needsAuth("b/B", setOf("a/A", "b/B")))
    }

    @Test fun viewModelLocksAndPersists() {
        val apps = listOf("Bank", "Chat").map(::fakeApp)
        val store = object : com.arc.launcher.data.LayoutStore {
            var locks: Set<String> = setOf("gone/Gone")
            override fun load(): HomeLayout? = null
            override fun save(layout: HomeLayout) {}
            override fun loadLocked() = locks
            override fun saveLocked(locked: Set<String>) { locks = locked }
        }
        val vm = LauncherViewModel(FakeAppSource(apps), store, Dispatchers.Unconfined)
        vm.refresh()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(vm.state.value.lockedApps.isEmpty()) // lock of an uninstalled app isn't listed…
        vm.onEvent(LauncherEvent.SetLocked(apps[0], true))
        assertEquals(listOf("Bank"), vm.state.value.lockedApps.map { it.label })
        assertEquals(setOf("gone/Gone", apps[0].key), store.locks) // …but is kept
        vm.onEvent(LauncherEvent.SetLocked(apps[0], false))
        assertEquals(setOf("gone/Gone"), store.locks)
    }

    @Test fun lockedSetRoundTrips() {
        val store = SharedPrefsLayoutStore(ctx)
        assertTrue(store.loadLocked().isEmpty())
        store.saveLocked(setOf("a/A", "b/B"))
        assertEquals(setOf("a/A", "b/B"), SharedPrefsLayoutStore(ctx).loadLocked())
    }

    private class FakeAuth(var available: Boolean = true) : AppAuthenticator {
        val titles = mutableListOf<String>()
        var pending: (() -> Unit)? = null
        override fun isAvailable() = available
        override fun authenticate(title: String, onSuccess: () -> Unit) { titles += title; pending = onSuccess }
        fun succeed() { pending!!.invoke(); pending = null }
    }

    private fun withActivity(block: (MainActivity, FakeAuth) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val auth = FakeAuth()
                activity.authenticator = auth
                block(activity, auth)
            }
        }
    }

    private fun MainActivity.nextStarted() = shadowOf(this).nextStartedActivity

    @Test fun lockedAppNeedsAuthThenStaysOpenUntilScreenOff() = withActivity { activity, auth ->
        val bank = fakeApp("Bank")
        activity.handle(LauncherEvent.SetLocked(bank, true))
        activity.handle(LauncherEvent.Launch(bank))
        assertEquals(listOf("Open Bank"), auth.titles)
        assertNull(activity.nextStarted())

        auth.succeed()
        assertEquals(bank.packageName, activity.nextStarted()?.component?.packageName)

        activity.handle(LauncherEvent.Launch(bank)) // within a minute: no prompt
        assertEquals(1, auth.titles.size)
        assertEquals(bank.packageName, activity.nextStarted()?.component?.packageName)

        ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        activity.handle(LauncherEvent.Launch(bank))
        assertEquals(2, auth.titles.size)
        assertNull(activity.nextStarted())
    }

    @Test fun unlockedAppsLaunchWithoutPrompt() = withActivity { activity, auth ->
        activity.handle(LauncherEvent.Launch(fakeApp("Chat")))
        assertTrue(auth.titles.isEmpty())
        assertEquals("pkg.chat", activity.nextStarted()?.component?.packageName)
    }

    @Test fun removingALockNeedsAuth() = withActivity { activity, auth ->
        val bank = fakeApp("Bank")
        activity.handle(LauncherEvent.SetLocked(bank, true))
        activity.handle(LauncherEvent.SetLocked(bank, false))
        assertEquals(listOf("Unlock Bank"), auth.titles)
        assertTrue(activityLocked(activity, bank))
        auth.succeed()
        assertFalse(activityLocked(activity, bank))
    }

    @Test fun withoutScreenLockLockedAppsStillOpen() = withActivity { activity, auth ->
        auth.available = false
        val bank = fakeApp("Bank")
        activity.handle(LauncherEvent.SetLocked(bank, true))
        activity.handle(LauncherEvent.Launch(bank))
        assertTrue(auth.titles.isEmpty())
        assertEquals(bank.packageName, activity.nextStarted()?.component?.packageName)
    }

    private fun activityLocked(activity: MainActivity, app: com.arc.launcher.data.AppInfo) =
        androidx.lifecycle.ViewModelProvider(activity)[LauncherViewModel::class.java].state.value.locked.contains(app.key)
}
