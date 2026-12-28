package com.arc.launcher.system

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Process
import com.arc.launcher.data.AppShortcut
import com.arc.launcher.data.ShortcutSource

/** Reads apps' long-press shortcuts. Android only gives them to the default Home app. */
class LauncherShortcuts(context: Context) : ShortcutSource {
    private val apps = context.getSystemService(LauncherApps::class.java)
    private val density = context.resources.displayMetrics.densityDpi
    private val icons = HashMap<String, Bitmap?>()

    private fun query(pkg: String?): List<ShortcutInfo> = runCatching {
        if (!apps.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery().setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
        )
        if (pkg != null) q.setPackage(pkg)
        apps.getShortcuts(q, Process.myUserHandle()).orEmpty().filter { it.isEnabled }
            .sortedWith(compareBy({ if (it.isDeclaredInManifest) 0 else 1 }, { it.rank }))
            .distinctBy { it.`package` + "|" + it.id }
    }.getOrDefault(emptyList())

    private fun ShortcutInfo.toApp() = AppShortcut(`package`, id, (shortLabel ?: longLabel ?: id).toString())

    override fun forPackage(pkg: String) = query(pkg).map { it.toApp() }
    override fun all() = query(null).map { it.toApp() }

    override fun launch(s: AppShortcut) = runCatching { apps.startShortcut(s.pkg, s.id, null, null, Process.myUserHandle()); true }.getOrDefault(false)

    override fun icon(s: AppShortcut): Bitmap? = icons.getOrPut(s.key) {
        runCatching {
            val info = query(s.pkg).firstOrNull { it.id == s.id } ?: return@runCatching null
            val d = apps.getShortcutIconDrawable(info, density) ?: return@runCatching null
            val px = 96
            Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, px, px); d.draw(Canvas(b)) }
        }.getOrNull()
    }
}
