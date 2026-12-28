package com.arc.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One copied text. */
data class ClipItem(val text: String, val at: Long, val pinned: Boolean = false)

/** Recent copied texts: newest first, pinned ones kept. Stored on the phone only. */
object ClipHistory {
    const val MAX = 10
    const val MAX_CHARS = 2_000

    fun add(list: List<ClipItem>, text: String, now: Long): List<ClipItem> {
        val t = text.trim().take(MAX_CHARS)
        if (t.isEmpty()) return list
        if (list.firstOrNull()?.text == t) return list
        val old = list.firstOrNull { it.text == t }
        val rest = list.filterNot { it.text == t }
        val fresh = listOf(ClipItem(t, now, old?.pinned == true)) + rest
        val pinned = fresh.filter { it.pinned }
        val loose = fresh.filterNot { it.pinned }.take((MAX - pinned.size).coerceAtLeast(0))
        return fresh.filter { it in pinned || it in loose }
    }

    fun togglePin(list: List<ClipItem>, text: String) = list.map { if (it.text == text) it.copy(pinned = !it.pinned) else it }
    fun remove(list: List<ClipItem>, text: String) = list.filterNot { it.text == text }
    /** Clear keeps pinned items. */
    fun clear(list: List<ClipItem>) = list.filter { it.pinned }

    fun encode(list: List<ClipItem>): String = list.joinToString("\u001E") { "${it.at}\u001F${it.pinned}\u001F${it.text}" }
    fun decode(raw: String?): List<ClipItem> = raw.orEmpty().split('\u001E').mapNotNull { e ->
        val p = e.split('\u001F', limit = 3)
        if (p.size < 3 || p[2].isEmpty()) null else ClipItem(p[2], p[0].toLongOrNull() ?: 0, p[1] == "true")
    }

    /** "now", "5m", "3h", "2d". */
    fun age(at: Long, now: Long): String {
        val m = ((now - at) / 60_000).coerceAtLeast(0)
        return when { m < 1 -> "now"; m < 60 -> "${m}m"; m < 1440 -> "${m / 60}h"; else -> "${m / 1440}d" }
    }
}

/** Live clipboard history shared by the widget and the capture in MainActivity. [save] persists changes. */
object ClipBus {
    private val _items = MutableStateFlow<List<ClipItem>>(emptyList())
    val items: StateFlow<List<ClipItem>> = _items
    var save: (List<ClipItem>) -> Unit = {}

    fun load(list: List<ClipItem>) { _items.value = list }
    fun update(f: (List<ClipItem>) -> List<ClipItem>) {
        val n = f(_items.value)
        if (n != _items.value) { _items.value = n; save(n) }
    }
}
