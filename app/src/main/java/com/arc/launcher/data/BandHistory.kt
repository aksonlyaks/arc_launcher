package com.arc.launcher.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BandEventKind(val code: String, val title: String) {
    TOWER("t", "Tower change"), BAND("b", "Band change"), NR_ADD("a", "5G added"), NR_DROP("d", "5G dropped"), NETWORK("n", "Network change");

    companion object { fun of(c: String) = entries.firstOrNull { it.code == c } }
}

/** One switch: what changed, from what to what, and the signal just before (dBm). */
data class BandEvent(val at: Long, val kind: BandEventKind, val from: String, val to: String, val signal: Int? = null) {
    fun encode() = listOf(at.toString(), kind.code, from.clean(), to.clean(), signal?.toString().orEmpty()).joinToString("|")

    companion object {
        private fun String.clean() = replace("|", "/").replace("\n", " ")
        fun decode(line: String): BandEvent? {
            val f = line.split('|')
            if (f.size < 4) return null
            return BandEvent(f[0].toLongOrNull() ?: return null, BandEventKind.of(f[1]) ?: return null, f[2], f[3], f.getOrNull(4)?.toIntOrNull())
        }
    }
}

/** What the history compares between readings. Nulls mean "not reported this time" and never count as a change. */
data class NetSnapshot(
    val network: String,
    val wifi: Boolean,
    val band: String? = null,
    val nr: String? = null,
    val cellId: Long? = null,
    val ssid: String? = null,
    val signal: Int? = null,
) {
    companion object {
        fun of(d: NetDetails): NetSnapshot? = when {
            d.type == NetType.WIFI && d.wifi != null -> NetSnapshot("Wi-Fi", true, d.wifi.band, ssid = d.wifi.ssid, signal = d.wifi.rssi)
            d.cell != null -> {
                val c = d.cell
                val sa = c.tech == "5G SA"
                val nr = c.bands.firstOrNull { it.name.startsWith("n") }?.name
                val lte = c.bands.firstOrNull { it.name.startsWith("B") }?.name
                NetSnapshot(
                    if (c.tech.startsWith("5G")) "5G" else c.tech, false,
                    band = if (sa) nr else lte, nr = if (sa) null else nr,
                    cellId = c.cellId, signal = c.rsrp ?: c.dbm,
                )
            }
            else -> null
        }
    }
}

object BandHistory {
    const val MAX = 200

    /** The switches between two readings. */
    fun diff(prev: NetSnapshot?, cur: NetSnapshot, at: Long): List<BandEvent> {
        prev ?: return emptyList()
        val sig = prev.signal
        if (prev.wifi != cur.wifi) return listOf(BandEvent(at, BandEventKind.NETWORK, prev.network, cur.network, sig))
        val out = mutableListOf<BandEvent>()
        if (cur.wifi) {
            if (prev.ssid != null && cur.ssid != null && prev.ssid != cur.ssid) out += BandEvent(at, BandEventKind.NETWORK, prev.ssid, cur.ssid, sig)
            else if (prev.band != null && cur.band != null && prev.band != cur.band) out += BandEvent(at, BandEventKind.BAND, prev.band, cur.band, sig)
            return out
        }
        // 5G NSA leg coming and going (only when the anchor is still reported, so a blank reading isn't a drop).
        val nrComparable = prev.band != null && cur.band != null
        when {
            prev.nr == null && cur.nr != null && (nrComparable || prev.network != "5G") -> out += BandEvent(at, BandEventKind.NR_ADD, prev.band ?: prev.network, cur.nr, sig)
            prev.nr != null && cur.nr == null && nrComparable -> out += BandEvent(at, BandEventKind.NR_DROP, prev.nr, cur.band ?: cur.network, sig)
            prev.nr != null && cur.nr != null && prev.nr != cur.nr -> out += BandEvent(at, BandEventKind.BAND, prev.nr, cur.nr, sig)
        }
        if (prev.cellId != null && cur.cellId != null && prev.cellId != cur.cellId) {
            out += BandEvent(at, BandEventKind.TOWER, "${prev.cellId}" + (prev.band?.let { " ($it)" } ?: ""), "${cur.cellId}" + (cur.band?.let { " ($it)" } ?: ""), sig)
        } else if (prev.band != null && cur.band != null && prev.band != cur.band) {
            out += BandEvent(at, BandEventKind.BAND, prev.band, cur.band, sig)
        }
        val explained = out.any { it.kind == BandEventKind.NR_ADD || it.kind == BandEventKind.NR_DROP }
        if (prev.network != cur.network && !explained) out.add(0, BandEvent(at, BandEventKind.NETWORK, prev.network, cur.network, sig))
        return out
    }

    /** Newest first, capped. */
    fun add(history: List<BandEvent>, events: List<BandEvent>): List<BandEvent> = (events.reversed() + history).take(MAX)

    fun encode(history: List<BandEvent>) = history.joinToString("\n") { it.encode() }
    fun decode(raw: String?): List<BandEvent> = raw.orEmpty().lines().mapNotNull { BandEvent.decode(it) }

    /** "14 switches in the last hour · most: 5G dropped"; "No switches in the last hour". */
    fun summary(history: List<BandEvent>, now: Long): String {
        val hour = history.filter { now - it.at in 0..3_600_000L }
        if (hour.isEmpty()) return "No switches in the last hour"
        val top = hour.groupingBy { it.kind }.eachCount().maxByOrNull { it.value }!!.key
        return "${hour.size} switch" + (if (hour.size == 1) "" else "es") + " in the last hour · most: ${top.title.lowercase().replaceFirstChar { it.uppercase() }}"
    }

    fun time(at: Long, is24h: Boolean, locale: Locale = Locale.getDefault()): String =
        SimpleDateFormat(if (is24h) "HH:mm:ss" else "h:mm:ss a", locale).format(Date(at))
}

/** Keeps the history between readings; [load]/[save] hold it across restarts. */
class BandRecorder(private val load: () -> String?, private val save: (String) -> Unit) {
    private var last: NetSnapshot? = null
    private var cache: List<BandEvent>? = null

    @Synchronized fun history(): List<BandEvent> = cache ?: BandHistory.decode(load()).also { cache = it }

    @Synchronized fun record(d: NetDetails, now: Long): List<BandEvent> {
        val cur = NetSnapshot.of(d) ?: return emptyList()
        val events = BandHistory.diff(last, cur, now)
        // Keep values a reading left blank, so a gap doesn't hide the next real change.
        last = last?.let { p ->
            if (p.wifi != cur.wifi) cur
            else cur.copy(band = cur.band ?: p.band, cellId = cur.cellId ?: p.cellId, ssid = cur.ssid ?: p.ssid, nr = if (cur.band == null) p.nr else cur.nr)
        } ?: cur
        if (events.isNotEmpty()) { val h = BandHistory.add(history(), events); cache = h; save(BandHistory.encode(h)) }
        return events
    }

    @Synchronized fun clear() { cache = emptyList(); save("") }
}
