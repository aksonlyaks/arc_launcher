package com.arc.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Notifications each app sent, per day, kept for a week. Android keeps no such history, so Arc counts from the
 * moment it can see notifications. Only package names and numbers are kept, never content.
 */
/** Day (epoch day) → package → notifications. */
typealias NotificationLog = Map<Long, Map<String, Int>>

object NotificationTally {
    const val DAYS = 7


    fun record(log: NotificationLog, pkg: String, day: Long): NotificationLog {
        val kept = log.filterKeys { it > day - DAYS }
        val today = kept[day].orEmpty()
        return kept + (day to (today + (pkg to (today[pkg] ?: 0) + 1)))
    }

    fun week(log: NotificationLog, day: Long): Map<String, Int> = log.filterKeys { it in (day - DAYS + 1)..day }.values
        .flatMap { it.entries }.groupingBy { it.key }.fold(0) { acc, e -> acc + e.value }

    fun encode(log: NotificationLog) = log.entries.flatMap { (d, m) -> m.map { (p, c) -> "$d\t$p\t$c" } }.joinToString("\n")

    fun decode(raw: String?): NotificationLog = raw.orEmpty().lines().mapNotNull { line ->
        val b = line.split('\t')
        if (b.size != 3) return@mapNotNull null
        Triple(b[0].toLongOrNull() ?: return@mapNotNull null, b[1], b[2].toIntOrNull() ?: return@mapNotNull null)
    }.groupBy({ it.first }, { it.second to it.third }).mapValues { (_, v) -> v.toMap() }

    private val _week = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** This week's totals by package, published by the notification listener. */
    val counts: StateFlow<Map<String, Int>> = _week.asStateFlow()
    fun publish(week: Map<String, Int>) { _week.value = week }
}

/** The drawer's "Most used", "Least used" and "Most notifications" lists, and the usage tint. */
object UsageLists {
    const val SIZE = 5

    /** One app per package (Amazon and Amazon Pay share one package, so one set of figures). */
    private fun distinct(apps: List<AppInfo>) = apps.distinctBy { it.packageName }

    /** Screen time this week when Usage access is on, otherwise how often Arc opened it. */
    fun score(app: AppInfo, system: Map<String, SystemUsage>, launches: Map<String, LaunchStat>, access: Boolean): Long =
        if (access) system[app.packageName]?.weekMs ?: 0L else (launches[app.key]?.count ?: 0).toLong()

    fun mostUsed(apps: List<AppInfo>, system: Map<String, SystemUsage>, launches: Map<String, LaunchStat>, access: Boolean): List<AppInfo> =
        distinct(apps).map { it to score(it, system, launches, access) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.take(SIZE).map { it.first }

    /** Rarely used apps: never-opened first, then the least screen time, then the longest since last use. */
    fun leastUsed(
        apps: List<AppInfo>, system: Map<String, SystemUsage>, launches: Map<String, LaunchStat>, access: Boolean,
        exclude: Collection<AppInfo> = emptyList(),
    ): List<AppInfo> {
        val skip = exclude.map { it.packageName }.toSet()
        return distinct(apps).filter { it.packageName !in skip }
            .sortedWith(
                compareBy<AppInfo> { score(it, system, launches, access) }
                    .thenBy { UsageInfo.lastUsed(it.key, it.packageName, launches, system) }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label },
            ).take(SIZE)
    }

    fun mostNotifying(apps: List<AppInfo>, counts: Map<String, Int>): List<AppInfo> =
        distinct(apps).filter { (counts[it.packageName] ?: 0) > 0 }
            .sortedByDescending { counts[it.packageName] ?: 0 }.take(SIZE)

    /** 0..1: this app's use compared with the most-used app. */
    fun tints(apps: List<AppInfo>, system: Map<String, SystemUsage>, launches: Map<String, LaunchStat>, access: Boolean): Map<String, Float> {
        val scores = apps.associate { it.packageName to score(it, system, launches, access) }
        val top = scores.values.maxOrNull() ?: 0L
        if (top <= 0L) return emptyMap()
        return scores.filterValues { it > 0 }.mapValues { (_, v) -> (v.toFloat() / top).coerceIn(0.06f, 1f) }
    }
}
