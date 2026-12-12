package com.arc.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The parts of an active notification that matter for badge counts. */
data class NotificationSummary(
    val packageName: String,
    val isGroupSummary: Boolean = false,
    val isOngoing: Boolean = false,
)

/** Live notification counts per package, fed by the (opt-in) notification listener. */
object NotificationBadges {
    private val _counts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val counts: StateFlow<Map<String, Int>> = _counts.asStateFlow()

    fun publish(active: List<NotificationSummary>) { _counts.value = count(active) }
    fun clear() { _counts.value = emptyMap() }

    /**
     * Counts notifications per package. Group summaries (the "3 new messages" header) and ongoing
     * notifications (music, downloads, foreground services) don't count.
     */
    fun count(active: List<NotificationSummary>): Map<String, Int> = active
        .filterNot { it.isGroupSummary || it.isOngoing }
        .groupingBy { it.packageName }
        .eachCount()

    /** Badge for a set of apps (e.g. a folder): sum over distinct packages. */
    fun total(counts: Map<String, Int>, packages: Collection<String>): Int =
        packages.toSet().sumOf { counts[it] ?: 0 }

    /** Text for a count badge: 1–99, then "99+". */
    fun label(count: Int): String = if (count > 99) "99+" else count.toString()
}
