package com.arc.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.PackageManagerAppSource
import com.arc.launcher.data.SharedPrefsLayoutStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class AndroidIntegrationTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun resolveInfo(pkg: String, cls: String, label: String) = ResolveInfo().apply {
        activityInfo = ActivityInfo().apply {
            packageName = pkg; name = cls; nonLocalizedLabel = label
            applicationInfo = ApplicationInfo().apply { packageName = pkg }
        }
        nonLocalizedLabel = label
    }

    @Test fun manifestDeclaresHomeActivity() {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(ctx.packageName)
        val matches = ctx.packageManager.queryIntentActivities(home, 0)
        assertTrue(matches.any { it.activityInfo.name == MainActivity::class.java.name })
    }

    @Test fun appSourceListsLauncherAppsExceptItself() {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val spm = shadowOf(ctx.packageManager)
        spm.addResolveInfoForIntent(launcher, resolveInfo("com.example.chat", "com.example.chat.Main", "Chat"))
        spm.addResolveInfoForIntent(launcher, resolveInfo(ctx.packageName, MainActivity::class.java.name, "Arc"))
        val apps = PackageManagerAppSource(ctx).loadApps()
        assertEquals(listOf("Chat"), apps.map { it.label })
        assertEquals("com.example.chat/com.example.chat.Main", apps.single().key)
    }

    @Test fun layoutStoreRoundTrips() {
        val store = SharedPrefsLayoutStore(ctx)
        assertNull(store.load())
        val layout = HomeLayout(
            home = listOf("a/A", "b/B"), dock = listOf("c/C"),
            cells = mapOf("a/A" to com.arc.launcher.data.GridRect(2, 3), "b/B" to com.arc.launcher.data.GridRect(0, 5)),
        )
        store.save(layout)
        assertEquals(layout, SharedPrefsLayoutStore(ctx).load())
        store.save(HomeLayout())
        assertEquals(HomeLayout(), store.load())
    }

    @Test fun foldersAndDrawerPrefsRoundTrip() {
        val store = SharedPrefsLayoutStore(ctx)
        val layout = HomeLayout(
            home = listOf("folder:f1", "x/X"),
            dock = listOf("y/Y"),
            folders = listOf(com.arc.launcher.data.Folder("f1", "Work \"stuff\"", listOf("a/A", "b/B"))),
        )
        store.save(layout)
        assertEquals(layout, SharedPrefsLayoutStore(ctx).load())

        val prefs = com.arc.launcher.data.DrawerPrefs(hidden = setOf("a/A", "c/C"), listView = true)
        store.savePrefs(prefs)
        assertEquals(prefs, SharedPrefsLayoutStore(ctx).loadPrefs())
    }

    @Test fun gestureBindingsRoundTrip() {
        val store = SharedPrefsLayoutStore(ctx)
        assertEquals(com.arc.launcher.data.GestureConfig(), store.loadGestures())
        val cfg = com.arc.launcher.data.GestureConfig()
            .with(com.arc.launcher.data.Gesture.PINCH_IN, com.arc.launcher.data.GestureAction.RecentApps)
            .with(com.arc.launcher.data.Gesture.SWIPE_DOWN, com.arc.launcher.data.GestureAction.LaunchApp("a.b/a.b.Main"))
        store.saveGestures(cfg)
        assertEquals(cfg, SharedPrefsLayoutStore(ctx).loadGestures())
    }

    @Test fun manifestDeclaresAccessibilityService() {
        val intent = Intent("android.accessibilityservice.AccessibilityService").setPackage(ctx.packageName)
        val services = ctx.packageManager.queryIntentServices(intent, android.content.pm.PackageManager.GET_META_DATA)
        val svc = services.single().serviceInfo
        assertEquals(com.arc.launcher.system.ArcAccessibilityService::class.java.name, svc.name)
        assertEquals(android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE, svc.permission)
    }

    @Test fun lockNeedsAccessibilityWhenServiceOff() {
        assertTrue(!com.arc.launcher.system.ArcAccessibilityService.isEnabled(ctx))
        assertEquals(com.arc.launcher.system.ActionResult.NEEDS_ACCESSIBILITY, com.arc.launcher.system.SystemActions.lockScreen())
        assertEquals(com.arc.launcher.system.ActionResult.NEEDS_ACCESSIBILITY, com.arc.launcher.system.SystemActions.recents())
    }

    @Test fun mainActivityStartsAndSurvivesHomePress() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setComponent(ComponentName(activity, MainActivity::class.java))
                activity.startActivity(home)
            }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }
}
