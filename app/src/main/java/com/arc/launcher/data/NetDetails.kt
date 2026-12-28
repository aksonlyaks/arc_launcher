package com.arc.launcher.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Quality(val label: String, val bars: Int) {
    EXCELLENT("Excellent", 4), GOOD("Good", 3), FAIR("Fair", 2), POOR("Poor", 1), NONE("—", 0)
}

data class CellBand(val name: String, val mhz: Int?, val channel: Int?) {
    val text get() = name + (mhz?.let { " ($it MHz)" } ?: "")
}

/** The data SIM's connection. Values the phone doesn't report are null. */
data class CellDetails(
    val tech: String,
    val operator: String? = null,
    val bands: List<CellBand> = emptyList(),
    val cellId: Long? = null,
    val tac: Int? = null,
    val pci: Int? = null,
    val rsrp: Int? = null,
    val rsrq: Int? = null,
    val sinr: Int? = null,
    /** Plain signal for 2G/3G, dBm. */
    val dbm: Int? = null,
) {
    val quality get() = NetQuality.cell(rsrp ?: dbm, rsrp != null)
}

data class WifiDetails(
    val ssid: String? = null,
    val freqMhz: Int = 0,
    val standard: String? = null,
    val rssi: Int? = null,
    val rxMbps: Int? = null,
    val txMbps: Int? = null,
) {
    val channel get() = Bands.wifiChannel(freqMhz)
    val band get() = Bands.wifiBand(freqMhz)
    val quality get() = NetQuality.wifi(rssi)
}

data class LinkQuality(val pingMs: Long, val jitterMs: Long) {
    val label get() = NetQuality.link(pingMs, jitterMs)
}

/** What the details panel shows. [locationNeeded]: band, tower and Wi-Fi name need location access (and location on). */
data class NetDetails(
    val type: NetType,
    val cell: CellDetails? = null,
    val wifi: WifiDetails? = null,
    val locationNeeded: Boolean = false,
    val locationOff: Boolean = false,
) {
    /** Signal of the link in use. */
    fun signalQuality(): Quality = if (type == NetType.WIFI && wifi != null) wifi.quality else cell?.quality ?: Quality.NONE

    /** "Jio 5G NSA · n78 · Good" / "MyWiFi · 5 GHz · Excellent". */
    fun summary(): String = when {
        type == NetType.WIFI && wifi != null -> listOfNotNull(wifi.ssid ?: "Wi-Fi", wifi.band, wifi.quality.takeIf { it != Quality.NONE }?.label).joinToString(" · ")
        cell != null -> listOfNotNull(
            listOfNotNull(cell.operator, cell.tech).joinToString(" ").ifBlank { null },
            cell.bands.firstOrNull()?.name, cell.quality.takeIf { it != Quality.NONE }?.label,
        ).joinToString(" · ")
        else -> type.label
    }
}

object NetQuality {
    /** RSRP (4G/5G) or plain dBm (2G/3G). */
    fun cell(dbm: Int?, rsrp: Boolean): Quality = when {
        dbm == null -> Quality.NONE
        rsrp -> when { dbm >= -90 -> Quality.EXCELLENT; dbm >= -105 -> Quality.GOOD; dbm >= -115 -> Quality.FAIR; else -> Quality.POOR }
        else -> when { dbm >= -75 -> Quality.EXCELLENT; dbm >= -85 -> Quality.GOOD; dbm >= -100 -> Quality.FAIR; else -> Quality.POOR }
    }

    fun wifi(rssi: Int?): Quality = when {
        rssi == null || rssi <= -127 -> Quality.NONE
        rssi >= -55 -> Quality.EXCELLENT
        rssi >= -67 -> Quality.GOOD
        rssi >= -75 -> Quality.FAIR
        else -> Quality.POOR
    }

    fun link(ping: Long, jitter: Long) = when {
        ping <= 60 && jitter <= 20 -> "Good"
        ping <= 150 && jitter <= 50 -> "Okay"
        else -> "Laggy"
    }

    /** Ping is the best sample; jitter the average change between samples. */
    fun probe(samples: List<Long>): LinkQuality? {
        if (samples.isEmpty()) return null
        val jitter = if (samples.size < 2) 0L else samples.zipWithNext { a, b -> abs(a - b) }.average().roundToInt().toLong()
        return LinkQuality(samples.min(), jitter)
    }
}

object Bands {
    private data class LteRange(val band: Int, val from: Int, val to: Int, val mhz: Int)

    /** LTE downlink EARFCN ranges (3GPP 36.101), common bands. */
    private val LTE = listOf(
        LteRange(1, 0, 599, 2100), LteRange(2, 600, 1199, 1900), LteRange(3, 1200, 1949, 1800), LteRange(4, 1950, 2399, 1700),
        LteRange(5, 2400, 2649, 850), LteRange(7, 2750, 3449, 2600), LteRange(8, 3450, 3799, 900), LteRange(12, 5010, 5179, 700),
        LteRange(13, 5180, 5279, 700), LteRange(17, 5730, 5849, 700), LteRange(20, 6150, 6449, 800), LteRange(25, 8040, 8689, 1900),
        LteRange(26, 8690, 9039, 850), LteRange(28, 9210, 9659, 700), LteRange(38, 37750, 38249, 2600), LteRange(39, 38250, 38649, 1900),
        LteRange(40, 38650, 39649, 2300), LteRange(41, 39650, 41589, 2500), LteRange(42, 41590, 43589, 3500),
        LteRange(66, 66436, 67335, 1700), LteRange(71, 68586, 68935, 600),
    )

    fun lteBand(earfcn: Int?): Int? = earfcn?.let { e -> LTE.firstOrNull { e in it.from..it.to }?.band }
    fun lteMhz(band: Int): Int? = LTE.firstOrNull { it.band == band }?.mhz
    fun lte(earfcn: Int?, reported: Int? = null): CellBand? {
        val b = reported?.takeIf { it > 0 } ?: lteBand(earfcn) ?: return null
        return CellBand("B$b", lteMhz(b), earfcn)
    }

    /** Downlink MHz for an NR-ARFCN (3GPP 38.104). */
    fun nrFreq(arfcn: Int): Double = when {
        arfcn < 600_000 -> arfcn * 0.005
        arfcn < 2_016_667 -> 3000 + (arfcn - 600_000) * 0.015
        else -> 24250.08 + (arfcn - 2_016_667) * 0.06
    }

    /** NR bands by downlink range, those used in India first so overlaps pick them (n78 over n77, n1 over n66). */
    private val NR = listOf(
        Triple(78, 3300.0, 3800.0), Triple(28, 758.0, 803.0), Triple(3, 1805.0, 1880.0), Triple(1, 2110.0, 2170.0),
        Triple(5, 869.0, 894.0), Triple(8, 925.0, 960.0), Triple(40, 2300.0, 2400.0), Triple(41, 2496.0, 2690.0),
        Triple(77, 3300.0, 4200.0), Triple(79, 4400.0, 5000.0), Triple(71, 617.0, 652.0), Triple(2, 1930.0, 1990.0),
        Triple(66, 2110.0, 2200.0), Triple(258, 24250.0, 27500.0), Triple(257, 26500.0, 29500.0), Triple(260, 37000.0, 40000.0),
    )

    fun nrBand(arfcn: Int?): Int? = arfcn?.let { a -> val f = nrFreq(a); NR.firstOrNull { f >= it.second && f <= it.third }?.first }
    fun nr(arfcn: Int?, reported: Int? = null): CellBand? {
        val b = reported?.takeIf { it > 0 } ?: nrBand(arfcn) ?: return null
        val mhz = arfcn?.let { nrFreq(it).roundToInt() } ?: NR.firstOrNull { it.first == b }?.let { ((it.second + it.third) / 2).roundToInt() }
        return CellBand("n$b", mhz, arfcn)
    }

    fun wifiChannel(freq: Int): Int? = when {
        freq == 2484 -> 14
        freq in 2412..2472 -> (freq - 2407) / 5
        freq in 5160..5885 -> (freq - 5000) / 5
        freq in 5955..7115 -> (freq - 5950) / 5
        else -> null
    }

    fun wifiBand(freq: Int): String? = when (freq) {
        in 2400..2500 -> "2.4 GHz"
        in 4900..5900 -> "5 GHz"
        in 5925..7125 -> "6 GHz"
        else -> null
    }

    /** android.net.wifi.ScanResult.WIFI_STANDARD_* codes. */
    fun wifiStandard(code: Int): String? = when (code) {
        4 -> "Wi-Fi 4"; 5 -> "Wi-Fi 5"; 6 -> "Wi-Fi 6"; 7 -> "WiGig"; 8 -> "Wi-Fi 7"; 1 -> "Wi-Fi (legacy)"; else -> null
    }

    fun dbm(v: Int?, unit: String = "dBm") = v?.let { "$it $unit" } ?: "—"
    fun num(v: Number?) = v?.toString() ?: "—"
    fun mbps(rx: Int?, tx: Int?) = String.format(Locale.ROOT, "↓ %s / ↑ %s Mbps", rx?.toString() ?: "—", tx?.toString() ?: "—")
}
