package com.arc.launcher.data

import android.graphics.Bitmap

/** One of an app's own long-press shortcuts (WhatsApp "New chat", Camera "Selfie"…). */
data class AppShortcut(val pkg: String, val id: String, val label: String) {
    val key get() = "$pkg|$id"
}

/** Where shortcuts come from: the system, or a fake in tests. */
interface ShortcutSource {
    fun forPackage(pkg: String): List<AppShortcut>
    fun all(): List<AppShortcut>
    fun launch(s: AppShortcut): Boolean
    fun icon(s: AppShortcut): Bitmap?
}

object Shortcuts {
    @Volatile var source: ShortcutSource? = null
    /** Most shortcuts shown in a long-press menu, and kept in one widget. */
    const val MENU = 5
    const val WIDGET = 8
    private const val MARK = "\u200B"

    fun forPackage(pkg: String) = runCatching { source?.forPackage(pkg) }.getOrNull().orEmpty().take(MENU)

    /** Menu titles carry the shortcut so the menu can draw its icon. */
    fun menuTitle(s: AppShortcut) = MARK + encodeOne(s)
    fun fromMenuTitle(title: String): AppShortcut? = if (title.startsWith(MARK)) decodeOne(title.substring(1)) else null

    private fun clean(t: String) = t.replace('\t', ' ').replace('\n', ' ')
    private fun encodeOne(s: AppShortcut) = listOf(s.pkg, s.id, s.label).joinToString("\t") { clean(it) }
    private fun decodeOne(line: String): AppShortcut? = line.split('\t').takeIf { it.size >= 3 && it[0].isNotBlank() }?.let { AppShortcut(it[0], it[1], it[2]) }

    fun encode(list: List<AppShortcut>) = list.joinToString("\n") { encodeOne(it) }
    fun decode(raw: String?): List<AppShortcut> = raw.orEmpty().lines().mapNotNull { decodeOne(it) }

    /** Picks or un-picks [s] for a widget, keeping at most [WIDGET]. */
    fun toggle(list: List<AppShortcut>, s: AppShortcut): List<AppShortcut> = when {
        list.any { it.key == s.key } -> list.filterNot { it.key == s.key }
        list.size >= WIDGET -> list
        else -> list + s
    }
}
