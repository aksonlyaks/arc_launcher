package com.arc.launcher

import androidx.compose.ui.graphics.ImageBitmap
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.AppSource
import com.arc.launcher.data.DrawerPrefs
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.IconProvider
import com.arc.launcher.data.LayoutStore

fun fakeApp(label: String) = AppInfo(label, "pkg.${label.lowercase().replace(" ", "")}", "Main")

class FakeAppSource(var apps: List<AppInfo>, var dock: List<String> = emptyList()) : AppSource {
    override fun loadApps() = apps
    override fun defaultDock(apps: List<AppInfo>) = dock
}

class InMemoryLayoutStore(
    var saved: HomeLayout? = null,
    var prefs: DrawerPrefs = NO_LISTS,
) : LayoutStore {
    var saves = 0
    override fun load() = saved
    override fun save(layout: HomeLayout) { saved = layout; saves++ }
    override fun loadPrefs() = prefs
    override fun savePrefs(prefs: DrawerPrefs) { this.prefs = prefs }
}

object NoIcons : IconProvider {
    override suspend fun icon(app: AppInfo, shaped: Boolean): ImageBitmap? = null
}

/** Drawer prefs without the v0.20 usage lists, for tests written before them. */
val NO_LISTS = DrawerPrefs(showMostUsed = false, showLeastUsed = false, showNotified = false, usageTint = false)
