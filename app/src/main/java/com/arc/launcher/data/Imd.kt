package com.arc.launcher.data

import java.net.URL
import kotlin.math.cos
import kotlin.math.sqrt

/** An IMD Doppler weather radar; [id] is the name IMD's radar page uses. */
data class ImdStation(val id: String, val lat: Double, val lon: Double)

/** What the IMD widget shows. */
enum class ImdView(val title: String) { SATELLITE("Satellite"), RADAR("Radar") }
enum class ImdSat(val title: String) { IR("Infrared"), COLOUR("Colour") }

/** The widget's saved choices (kept in its note). */
data class ImdPrefs(val view: ImdView = ImdView.SATELLITE, val sat: ImdSat = ImdSat.IR, val station: String = "") {
    fun encode() = "view=${view.name};sat=${sat.name};station=$station"
    companion object {
        fun decode(raw: String?): ImdPrefs {
            val m = raw.orEmpty().split(';').mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()
            return ImdPrefs(
                ImdView.entries.firstOrNull { it.name == m["view"] } ?: ImdView.SATELLITE,
                ImdSat.entries.firstOrNull { it.name == m["sat"] } ?: ImdSat.IR,
                m["station"].orEmpty(),
            )
        }
    }
}

object Imd {
    /** Attribution required for IMD imagery. */
    const val CREDIT = "Source: IMD"
    const val CREDIT_FULL = "Source: India Meteorological Department (mausam.imd.gov.in)"

    const val SATELLITE_PAGE = "https://satellite.imd.gov.in/"
    fun radarPage(id: String) = "https://mausam.imd.gov.in/responsive/radar.php?id=$id"
    /** Tried when the satellite page can't be read. */
    val SATELLITE_FALLBACK = mapOf(
        ImdSat.IR to listOf("https://mausam.imd.gov.in/Satellite/3Dasiasec_ir1.jpg"),
        ImdSat.COLOUR to listOf("https://mausam.imd.gov.in/Satellite/3Dasiasec_ir1.jpg"),
    )
    /** Images are refreshed this often. */
    const val REFRESH_MS = 30 * 60_000L

    val STATIONS = listOf(
        ImdStation("Delhi", 28.59, 77.22), ImdStation("Jaipur", 26.82, 75.80), ImdStation("Bhopal", 23.24, 77.42),
        ImdStation("Lucknow", 26.76, 80.88), ImdStation("Patna", 25.60, 85.10), ImdStation("Kolkata", 22.57, 88.36),
        ImdStation("Mumbai", 18.90, 72.81), ImdStation("Chennai", 13.07, 80.29), ImdStation("Hyderabad", 17.45, 78.47),
        ImdStation("Nagpur", 21.10, 79.05), ImdStation("Patiala", 30.34, 76.40), ImdStation("Srinagar", 34.08, 74.83),
        ImdStation("Agartala", 23.89, 91.24), ImdStation("Mohanbari", 27.48, 95.02), ImdStation("Machilipatnam", 16.18, 81.13),
        ImdStation("Visakhapatnam", 17.72, 83.30), ImdStation("Karaikal", 10.92, 79.84), ImdStation("Kochi", 9.93, 76.27),
        ImdStation("Goa", 15.49, 73.82), ImdStation("Bhuj", 23.24, 69.67), ImdStation("Paradip", 20.26, 86.67),
        ImdStation("Gopalpur", 19.26, 84.91), ImdStation("Sriharikota", 13.72, 80.23), ImdStation("Veravali", 20.91, 70.37),
    )

    fun nearest(lat: Double, lon: Double): ImdStation = STATIONS.minBy {
        val dx = (it.lon - lon) * cos(Math.toRadians(lat)); val dy = it.lat - lat
        sqrt(dx * dx + dy * dy)
    }

    /** The station to use: the saved one, else the nearest to [here], else Delhi. */
    fun station(prefs: ImdPrefs, here: Pair<Double, Double>?): ImdStation =
        STATIONS.firstOrNull { it.id == prefs.station } ?: here?.let { nearest(it.first, it.second) } ?: STATIONS.first()

    private val LINK = Regex("""(?i)(?:src|href)\s*=\s*["']([^"'>\s]+\.(?:jpe?g|gif|png))["']""")

    /** Every image link in a page, made absolute. */
    fun images(html: String, base: String): List<String> = LINK.findAll(html).mapNotNull { m ->
        runCatching { URL(URL(base), m.groupValues[1].replace("&amp;", "&")).toString() }.getOrNull()
    }.distinct().toList()

    private fun junk(u: String) = Regex("(?i)(logo|icon|banner|emblem|flag|button|arrow|bg|header|footer|social|facebook|twitter|youtube|whatsapp|loader|spinner|g20|azadi|swachh)").containsMatchIn(u.substringAfterLast('/'))

    /** The radar picture on an IMD radar page: prefers the MAX(Z) product. */
    fun pickRadar(urls: List<String>): String? {
        val r = urls.filter { !junk(it) && Regex("(?i)radar|/dwr|caz|ppi|max").containsMatchIn(it) }
        return r.firstOrNull { Regex("(?i)caz|max").containsMatchIn(it.substringAfterLast('/')) } ?: r.firstOrNull()
    }

    /** The Asia-sector satellite picture of the wanted kind. */
    fun pickSatellite(urls: List<String>, sat: ImdSat): String? {
        val ok = urls.filter { !junk(it) }
        val asia = ok.filter { Regex("(?i)asia|asiasec|_as_|3d|3r|3s").containsMatchIn(it.substringAfterLast('/')) }
        val pool = asia.ifEmpty { ok }
        return when (sat) {
            ImdSat.IR -> pool.firstOrNull { Regex("(?i)ir1|tir1|_ir").containsMatchIn(it.substringAfterLast('/')) && !Regex("(?i)blend|sand").containsMatchIn(it) }
                ?: pool.firstOrNull { Regex("(?i)ir").containsMatchIn(it.substringAfterLast('/')) }
            ImdSat.COLOUR -> pool.firstOrNull { Regex("(?i)rgb|colou?r|fcc|natural|true|blend").containsMatchIn(it.substringAfterLast('/')) }
        }
    }
}
