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

/** One headed group in the drawer: [title] over the apps, [short] on the side bar. */
data class DrawerSection(val key: String, val title: String, val short: String, val apps: List<AppInfo>)

/** Splits the drawer into headed sections that match the sort: letters, or time and use bands. Pure. */
object DrawerSections {
    private const val DAY = 86_400_000L
    /** A week's screen time that counts as "daily" use: about 5 minutes a day. */
    const val DAILY_WEEK_MS = 35 * 60_000L
    /** Opens from Arc that count as "daily" when there's no usage access. */
    const val DAILY_OPENS = 7

    fun of(
        sort: DrawerSort,
        apps: List<AppInfo>,
        launches: Map<String, LaunchStat>,
        system: Map<String, SystemUsage>,
        usageAccess: Boolean,
        now: Long,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault(),
    ): List<DrawerSection> {
        if (sort == DrawerSort.NAME) return AppFilter.group(apps).map { (c, list) -> DrawerSection("$c", "$c", "$c", list) }
        val sorted = UsageInfo.sort(apps, sort, launches, system)
        val bands: List<Pair<String, String>>
        val band: (AppInfo) -> Int
        when (sort) {
            DrawerSort.INSTALLED -> {
                bands = listOf("This week" to "Wk", "This month" to "Mo", "This year" to "Yr", "Older" to "Old")
                band = { a -> age(system[a.packageName]?.installed ?: 0L, now, never = 3) }
            }
            DrawerSort.RECENT -> {
                bands = listOf("Today" to "Td", "This week" to "Wk", "This month" to "Mo", "Older" to "Old", "Never used" to "–")
                val midnight = startOfDay(now, zone)
                band = { a ->
                    val t = UsageInfo.lastUsed(a.key, a.packageName, launches, system)
                    when {
                        t <= 0L -> 4
                        t >= midnight -> 0
                        now - t < 7 * DAY -> 1
                        now - t < 30 * DAY -> 2
                        else -> 3
                    }
                }
            }
            else -> {
                bands = listOf("Daily" to "D", "Weekly" to "W", "Rarely" to "R")
                band = { a ->
                    val opens = launches[a.key]?.count ?: 0
                    val week = system[a.packageName]?.weekMs ?: 0L
                    when {
                        (usageAccess && week >= DAILY_WEEK_MS) || opens >= DAILY_OPENS -> 0
                        week > 0L || opens > 0 -> 1
                        else -> 2
                    }
                }
            }
        }
        // Stable: within a band the sort's own order stays.
        val byBand = sorted.groupBy(band)
        return bands.indices.mapNotNull { i ->
            byBand[i]?.takeIf { it.isNotEmpty() }?.let { DrawerSection(bands[i].first.lowercase().replace(' ', '_'), bands[i].first, bands[i].second, it) }
        }
    }

    /** 0 this week, 1 this month, 2 this year, 3 older; [never] when the time is unknown. */
    private fun age(t: Long, now: Long, never: Int): Int = when {
        t <= 0L -> never
        now - t < 7 * DAY -> 0
        now - t < 30 * DAY -> 1
        now - t < 365 * DAY -> 2
        else -> 3
    }

    private fun startOfDay(now: Long, zone: java.util.TimeZone): Long = java.util.Calendar.getInstance(zone).run {
        timeInMillis = now
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        timeInMillis
    }
}
