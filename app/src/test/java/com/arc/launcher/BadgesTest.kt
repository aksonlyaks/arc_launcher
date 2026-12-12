package com.arc.launcher

import android.app.Notification
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.BadgeStyle
import com.arc.launcher.data.Folder
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.NotificationBadges
import com.arc.launcher.data.NotificationSummary
import com.arc.launcher.data.SharedPrefsLayoutStore
import com.arc.launcher.system.ArcNotificationListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class BadgesTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()

    @After fun reset() = NotificationBadges.clear()

    @Test fun countsSkipGroupSummariesAndOngoing() {
        val counts = NotificationBadges.count(
            listOf(
                NotificationSummary("chat"), NotificationSummary("chat"),
                NotificationSummary("chat", isGroupSummary = true),
                NotificationSummary("music", isOngoing = true),
                NotificationSummary("mail"),
            )
        )
        assertEquals(mapOf("chat" to 2, "mail" to 1), counts)
    }

    @Test fun folderTotalUsesDistinctPackagesAndLabelCaps() {
        val counts = mapOf("a" to 2, "b" to 3)
        assertEquals(5, NotificationBadges.total(counts, listOf("a", "a", "b", "z")))
        assertEquals("7", NotificationBadges.label(7))
        assertEquals("99+", NotificationBadges.label(150))
    }

    @Test fun badgeStylePersists() {
        val a = Appearance(badgeStyle = BadgeStyle.DOT)
        assertEquals(a, Appearance.decode(a.encode()))
        assertEquals(BadgeStyle.COUNT, Appearance.decode(mapOf("badges" to "weird")).badgeStyle)
        val store = SharedPrefsLayoutStore(ctx)
        store.saveAppearance(a)
        assertEquals(a, SharedPrefsLayoutStore(ctx).loadAppearance())
    }

    @Test fun viewModelExposesBadgesAndFolderSums() {
        val apps = listOf("Chat", "Mail", "Maps").map(::fakeApp)
        val flow = MutableStateFlow(mapOf(apps[0].packageName to 2))
        val layout = HomeLayout(home = listOf("folder:f"), folders = listOf(Folder("f", "F", listOf(apps[0].key, apps[1].key))))
        val vm = LauncherViewModel(FakeAppSource(apps), InMemoryLayoutStore(layout), Dispatchers.Unconfined, badges = flow)
        vm.refresh()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(2, vm.state.value.badgeFor(apps[0]))
        flow.value = mapOf(apps[0].packageName to 2, apps[1].packageName to 4)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val folder = vm.state.value.homeItems.single() as HomeItem.FolderItem
        assertEquals(6, vm.state.value.badgeFor(folder.apps))
        assertEquals(0, vm.state.value.badgeFor(apps[2]))
    }

    @Test fun listenerPublishesActiveCounts() {
        val controller = Robolectric.buildService(ArcNotificationListener::class.java).create()
        val svc = controller.get()
        val shadow = shadowOf(svc)
        val plain = Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.ic_dialog_info).build()
        val summary = Notification.Builder(ctx, "c").setSmallIcon(android.R.drawable.ic_dialog_info).setGroup("g").setGroupSummary(true).build()
        shadow.addActiveNotification("com.chat", 1, plain)
        shadow.addActiveNotification("com.chat", 2, plain)
        shadow.addActiveNotification("com.chat", 3, summary)
        shadow.addActiveNotification("com.mail", 4, plain)
        svc.onListenerConnected()
        assertEquals(mapOf("com.chat" to 2, "com.mail" to 1), NotificationBadges.counts.value)
        svc.onListenerDisconnected()
        assertTrue(NotificationBadges.counts.value.isEmpty())
    }

    @Test fun manifestDeclaresListenerAndAccessCheckWorks() {
        val intent = Intent("android.service.notification.NotificationListenerService").setPackage(ctx.packageName)
        val svc = ctx.packageManager.queryIntentServices(intent, 0).single().serviceInfo
        assertEquals(ArcNotificationListener::class.java.name, svc.name)
        assertEquals(android.Manifest.permission.BIND_NOTIFICATION_LISTENER_SERVICE, svc.permission)

        assertFalse(ArcNotificationListener.isEnabled(ctx))
        Settings.Secure.putString(
            ctx.contentResolver, "enabled_notification_listeners",
            ArcNotificationListener.component(ctx).flattenToString(),
        )
        assertTrue(ArcNotificationListener.isEnabled(ctx))
    }
}
