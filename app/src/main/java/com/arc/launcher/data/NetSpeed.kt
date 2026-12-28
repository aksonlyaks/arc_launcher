package com.arc.launcher.data

import java.util.Locale

/** Bytes the phone has received and sent since boot, read at [at] (ms). */
data class Traffic(val rx: Long, val tx: Long, val at: Long)

/** Live speed in bytes per second. */
data class Rate(val down: Long, val up: Long) {
    val total get() = down + up
}

enum class SpeedUnit(val code: String) {
    MB_S("mbs"), MBPS("mbps");

    companion object { fun of(raw: String?) = entries.firstOrNull { it.code == raw } ?: MB_S }
}

/** How the phone is online right now. */
enum class NetType(val label: String) { WIFI("Wi-Fi"), MOBILE("Mobile data"), ETHERNET("Ethernet"), OTHER("Online"), OFFLINE("Offline") }

data class SpeedTestResult(val downMbps: Double, val upMbps: Double?, val pingMs: Long?)

/** Where a speed test is. [mbps] is the speed so far for the running stage. */
sealed interface SpeedTestStage {
    data object Ping : SpeedTestStage
    data class Download(val mbps: Double) : SpeedTestStage
    data class Upload(val mbps: Double) : SpeedTestStage
}

object NetSpeed {
    /** Moving less than this doesn't wake the notch (about 30 KB/s: background chatter). */
    const val NOTCH_MIN = 30_000L
    /** How many seconds the card's graph keeps. */
    const val HISTORY = 30

    /** Speed between two readings. A counter that went down (reboot, reset) gives 0. */
    fun rate(a: Traffic, b: Traffic): Rate {
        val ms = b.at - a.at
        if (ms <= 0) return Rate(0, 0)
        fun per(x: Long, y: Long) = if (y < x) 0L else (y - x) * 1000 / ms
        return Rate(per(a.rx, b.rx), per(a.tx, b.tx))
    }

    /** "1.2 MB/s", "340 KB/s", "0 KB/s"; or "9.6 Mbps", "850 kbps". */
    fun format(bytesPerSec: Long, unit: SpeedUnit): String {
        val b = bytesPerSec.coerceAtLeast(0)
        return when (unit) {
            SpeedUnit.MB_S -> when {
                b >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1f GB/s", b / 1e9)
                b >= 1_000_000 -> String.format(Locale.ROOT, if (b >= 100_000_000) "%.0f MB/s" else "%.1f MB/s", b / 1e6)
                else -> "${b / 1000} KB/s"
            }
            SpeedUnit.MBPS -> {
                val bits = b * 8
                when {
                    bits >= 1_000_000_000 -> String.format(Locale.ROOT, "%.2f Gbps", bits / 1e9)
                    bits >= 1_000_000 -> String.format(Locale.ROOT, if (bits >= 100_000_000) "%.0f Mbps" else "%.1f Mbps", bits / 1e6)
                    else -> "${bits / 1000} kbps"
                }
            }
        }
    }

    /** Short form for the notch: "2.4M", "340K". */
    fun short(bytesPerSec: Long): String {
        val b = bytesPerSec.coerceAtLeast(0)
        return when {
            b >= 10_000_000 -> "${b / 1_000_000}M"
            b >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", b / 1e6)
            else -> "${b / 1000}K"
        }
    }

    /** Megabits per second for [bytes] moved in [ms]. */
    fun mbps(bytes: Long, ms: Long): Double = if (ms <= 0) 0.0 else bytes * 8.0 / ms / 1000.0

    fun mbpsText(mbps: Double): String =
        if (mbps >= 100) String.format(Locale.ROOT, "%.0f", mbps) else String.format(Locale.ROOT, "%.1f", mbps)

    /** Whether the notch shows the speed pill now. Never with the screen off. */
    fun showPill(mode: SpeedPillMode, rate: Rate?, type: NetType, screenOn: Boolean): Boolean {
        if (!screenOn) return false
        val moving = rate != null && rate.total >= NOTCH_MIN
        return when (mode) {
            SpeedPillMode.MOVING -> moving
            SpeedPillMode.ALWAYS -> true
            SpeedPillMode.MOBILE -> moving && type == NetType.MOBILE
        }
    }

    /** Keeps the last [HISTORY] readings. */
    fun push(history: List<Rate>, r: Rate): List<Rate> = (history + r).takeLast(HISTORY)
}
