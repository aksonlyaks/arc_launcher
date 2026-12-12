package com.arc.launcher.data

import java.util.concurrent.TimeUnit

/** How often (and when last) the user opened an app from this launcher. */
data class LaunchStat(val count: Int = 0, val lastUsed: Long = 0L)

object LaunchStats {
    fun record(stats: Map<String, LaunchStat>, key: String, now: Long): Map<String, LaunchStat> {
        val old = stats[key] ?: LaunchStat()
        return stats + (key to LaunchStat(old.count + 1, now))
    }

    /** "key\tcount\tlastUsed" per line. */
    fun encode(stats: Map<String, LaunchStat>) = stats.entries.joinToString("\n") { (k, v) -> "$k\t${v.count}\t${v.lastUsed}" }

    fun decode(raw: String?): Map<String, LaunchStat> = raw.orEmpty().lines().mapNotNull { line ->
        val bits = line.split("\t")
        if (bits.size < 3 || bits[0].isBlank()) return@mapNotNull null
        val count = bits[1].toIntOrNull() ?: return@mapNotNull null
        val last = bits[2].toLongOrNull() ?: return@mapNotNull null
        bits[0] to LaunchStat(count, last)
    }.toMap()
}

/** What Android reports about an app. Screen time and size need Usage access; [installed] doesn't. */
data class SystemUsage(
    val installed: Long = 0L,
    val lastUsed: Long = 0L,
    val todayMs: Long = 0L,
    val weekMs: Long = 0L,
    val sizeBytes: Long? = null,
)

interface UsageSource {
    /** True when the user granted Usage access. */
    fun hasAccess(): Boolean = false
    /** Per package name. */
    fun load(packages: Collection<String>): Map<String, SystemUsage> = emptyMap()
}

object NoUsage : UsageSource

/** Sorting and the text shown in the drawer's Details view. Pure. */
object UsageInfo {
    fun lastUsed(key: String, pkg: String, launches: Map<String, LaunchStat>, system: Map<String, SystemUsage>): Long =
        maxOf(launches[key]?.lastUsed ?: 0L, system[pkg]?.lastUsed ?: 0L)

    fun sort(apps: List<AppInfo>, sort: DrawerSort, launches: Map<String, LaunchStat>, system: Map<String, SystemUsage>): List<AppInfo> =
        when (sort) {
            DrawerSort.NAME -> apps
            // apps is already A–Z, and sortedBy is stable, so ties stay alphabetical.
            DrawerSort.MOST_USED -> apps.sortedWith(
                compareByDescending<AppInfo> { launches[it.key]?.count ?: 0 }.thenByDescending { system[it.packageName]?.weekMs ?: 0L }
            )
            DrawerSort.RECENT -> apps.sortedByDescending { lastUsed(it.key, it.packageName, launches, system) }
            DrawerSort.INSTALLED -> apps.sortedByDescending { system[it.packageName]?.installed ?: 0L }
        }

    fun ago(then: Long, now: Long): String {
        if (then <= 0L) return "never"
        val d = (now - then).coerceAtLeast(0L)
        return when {
            d < TimeUnit.MINUTES.toMillis(1) -> "just now"
            d < TimeUnit.HOURS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toMinutes(d)} min ago"
            d < TimeUnit.DAYS.toMillis(1) -> "${TimeUnit.MILLISECONDS.toHours(d)} h ago"
            d < TimeUnit.DAYS.toMillis(30) -> TimeUnit.MILLISECONDS.toDays(d).let { if (it == 1L) "yesterday" else "$it days ago" }
            else -> "over a month ago"
        }
    }

    fun duration(ms: Long): String {
        val m = TimeUnit.MILLISECONDS.toMinutes(ms)
        return when {
            m < 1 -> "0m"
            m < 60 -> "${m}m"
            else -> "${m / 60}h ${m % 60}m"
        }
    }

    fun size(bytes: Long): String = when {
        bytes >= 1L shl 30 -> String.format(java.util.Locale.ROOT, "%.1f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "${bytes shr 20} MB"
        else -> "${(bytes shr 10).coerceAtLeast(1)} KB"
    }

    /** Lines for an app's row in the Details view. */
    fun lines(app: AppInfo, launches: Map<String, LaunchStat>, system: Map<String, SystemUsage>, access: Boolean, now: Long): List<String> {
        val first = "Last used ${ago(lastUsed(app.key, app.packageName, launches, system), now)}"
        if (!access) return listOf(first)
        val s = system[app.packageName] ?: SystemUsage()
        val second = buildString {
            append("Screen time ${duration(s.todayMs)} today · ${duration(s.weekMs)} this week")
            s.sizeBytes?.let { append(" · ${size(it)}") }
        }
        return listOf(first, second)
    }
}
