package com.arc.launcher.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Pure sorting / searching / sectioning logic for the app drawer. */
object AppFilter {

    private val wordSplit = Regex("[^\\p{L}\\p{N}]+")
    private val marks = Regex("\\p{M}+")
    private val camel = Regex("(?<=\\p{Ll})(?=\\p{Lu})")

    fun sort(apps: List<AppInfo>): List<AppInfo> {
        val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
        return apps.sortedWith { a, b ->
            val c = collator.compare(a.label, b.label)
            if (c != 0) c else a.key.compareTo(b.key)
        }
    }

    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT).trim()

    /** Words of a label, also splitting camelCase ("WhatsApp" -> whats, app). */
    private fun words(label: String): List<String> =
        label.split(wordSplit).flatMap { it.split(camel) }.map { normalize(it) }.filter { it.isNotEmpty() }

    fun initials(label: String): String = words(label).joinToString("") { it.take(1) }

    /** Lower score = better match; null = no match. */
    fun score(app: AppInfo, normalizedQuery: String): Int? {
        val q = normalizedQuery
        val label = normalize(app.label)
        return when {
            label.startsWith(q) -> 0
            words(app.label).any { it.startsWith(q) } -> 1
            q.length >= 2 && initials(app.label).startsWith(q) -> 2
            label.contains(q) -> 3
            q.length >= 3 && app.packageName.lowercase(Locale.ROOT).contains(q) -> 4
            else -> null
        }
    }

    /** Filters [apps] (assumed already sorted) by [query], best matches first, stable within a rank. */
    fun filter(apps: List<AppInfo>, query: String): List<AppInfo> {
        val q = normalize(query)
        if (q.isEmpty()) return apps
        return apps.mapNotNull { a -> score(a, q)?.let { a to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    fun sectionOf(label: String): Char {
        val c = normalize(label).firstOrNull() ?: return '#'
        return if (c.isLetter()) c.uppercaseChar() else '#'
    }

    /** Groups a sorted list into A–Z sections, with '#' (digits/symbols) last. */
    fun group(sorted: List<AppInfo>): List<Pair<Char, List<AppInfo>>> {
        val grouped = sorted.groupBy { sectionOf(it.label) }
        val letters = grouped.entries.filter { it.key != '#' }.map { it.key to it.value }
        val other = grouped['#']?.let { listOf('#' to it) } ?: emptyList()
        return letters + other
    }
}
