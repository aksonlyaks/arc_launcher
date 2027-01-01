package com.arc.launcher

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Disclosure
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.ui.LauncherScreen
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** v0.53: no Android backup, privacy policy link in Settings. */
@RunWith(AndroidJUnit4::class)
class V053Test {
    @get:Rule val rule = createComposeRule()

    @Test fun backupIsOff() {
        val info = ApplicationProvider.getApplicationContext<Context>().applicationInfo
        assertEquals(0, info.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test fun settingsLinksToPrivacyPolicy() {
        val events = mutableListOf<LauncherEvent>()
        val vm = LauncherViewModel(FakeAppSource(listOf(fakeApp("Maps"))), InMemoryLayoutStore(HomeLayout()), Dispatchers.Unconfined)
        vm.refresh()
        vm.onEvent(LauncherEvent.OpenSettings)
        rule.setContent {
            val s by vm.state.collectAsState()
            LauncherScreen(s, NoIcons, true, { events += it; vm.onEvent(it) }, showClock = false)
        }
        rule.onNodeWithTag("privacy_policy").performScrollTo().performClick()
        assertEquals(LauncherEvent.OpenPrivacyPolicy, events.last())
        assertTrue(Disclosure.POLICY_URL.startsWith("https://") && Disclosure.POLICY_URL.endsWith("privacy.html"))
    }
}
