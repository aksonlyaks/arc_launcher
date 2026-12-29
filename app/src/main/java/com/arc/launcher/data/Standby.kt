package com.arc.launcher.data

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Full-screen clock styles, swiped through up and down. */
enum class StandbyClock(val title: String) { BOLD("Bold"), PURPLE("Purple"), OCEAN("Ocean"), ANALOG("Analog"), MAP("World map"), WORLD("World") }

/** Left half of the widgets view. */
enum class StandbyLeft(val title: String) { DIGITAL("Digital clock"), FLIP("Flip clock"), DATE("Date"), ANALOG("Analog clock") }

/** Right half of the widgets view. */
enum class StandbyRight(val title: String) { MONTH("Month"), CALENDAR("Up next"), WEATHER("Weather"), ALARM("Alarm"), MUSIC("Music"), NOTIFICATIONS("Notifications") }

/** Standby views, swiped through left and right. */
enum class StandbyPage { WIDGETS, CLOCKS, PHOTOS }

/** Clock colours. */
enum class StandbyColor(val title: String, val argb: Long, val palette: List<Long>) {
    WHITE("White", 0xFFF5F5F5, listOf(0xFFF5F5F5, 0xFFD1D1D6, 0xFFAEAEB2)),
    ORANGE("Orange", 0xFFFF9F0A, listOf(0xFFFF9F0A, 0xFFFFC23A, 0xFFFF7A1A)),
    RED("Red", 0xFFFF453A, listOf(0xFFFF453A, 0xFFFF6B5E, 0xFFE0302A)),
    GREEN("Green", 0xFF30D158, listOf(0xFF1E9BF0, 0xFF63E6BE, 0xFF34C77B)),
    BLUE("Blue", 0xFF0A84FF, listOf(0xFF0A84FF, 0xFF64D2FF, 0xFF5E5CE6)),
    PURPLE("Purple", 0xFFBF5AF2, listOf(0xFFD96BB8, 0xFFA98BFF, 0xFF9B3FC4)),
    PINK("Pink", 0xFFFF375F, listOf(0xFFFF6FA5, 0xFFFF9EC4, 0xFFE03A7A)),
    YELLOW("Yellow", 0xFFFFD60A, listOf(0xFFFFD60A, 0xFFFFE45C, 0xFFF5B400)),
}

/** Standby settings the user picks. Night times are minutes after midnight. */
data class StandbyConfig(
    val color: StandbyColor = StandbyColor.ORANGE,
    val nightStart: Int = 22 * 60,
    val nightEnd: Int = 7 * 60,
    val photos: Boolean = false,
    /** Folder picked with the system picker (a tree URI). */
    val photoFolder: String = "",
    val landscape: Boolean = true,
    /** World clock cities, [WorldClock.encode] format. */
    val cities: String = "",
) {
    val pages get() = if (photos && photoFolder.isNotBlank()) StandbyPage.entries else listOf(StandbyPage.WIDGETS, StandbyPage.CLOCKS)
    fun encode() = listOf(color.name, nightStart, nightEnd, photos, photoFolder.replace('\u0001', ' '), landscape, cities).joinToString("\u0001")

    companion object {
        fun decode(raw: String?): StandbyConfig {
            val p = raw.orEmpty().split('\u0001')
            if (p.size < 7) return StandbyConfig()
            return StandbyConfig(
                StandbyColor.entries.firstOrNull { it.name == p[0] } ?: StandbyColor.ORANGE,
                p[1].toIntOrNull()?.coerceIn(0, 1439) ?: 22 * 60, p[2].toIntOrNull()?.coerceIn(0, 1439) ?: 7 * 60,
                p[3] == "true", p[4], p[5] != "false", p[6],
            )
        }
    }
}

/** What the user last looked at, so standby opens the same way. */
data class StandbyState(
    val page: StandbyPage = StandbyPage.WIDGETS,
    val clock: StandbyClock = StandbyClock.BOLD,
    val left: StandbyLeft = StandbyLeft.DIGITAL,
    val right: StandbyRight = StandbyRight.MONTH,
) {
    fun encode() = "${page.name},${clock.name},${left.name},${right.name}"
    companion object {
        fun decode(raw: String?): StandbyState {
            val p = raw.orEmpty().split(',')
            return StandbyState(
                StandbyPage.entries.firstOrNull { it.name == p.getOrNull(0) } ?: StandbyPage.WIDGETS,
                StandbyClock.entries.firstOrNull { it.name == p.getOrNull(1) } ?: StandbyClock.BOLD,
                StandbyLeft.entries.firstOrNull { it.name == p.getOrNull(2) } ?: StandbyLeft.DIGITAL,
                StandbyRight.entries.firstOrNull { it.name == p.getOrNull(3) } ?: StandbyRight.MONTH,
            )
        }
    }
}

/** A standby photo with its caption: where (from the photo's GPS) and when it was taken. */
class StandbyPhoto(val image: androidx.compose.ui.graphics.ImageBitmap, val place: String?, val date: Long?)

/** A turn-by-turn step from a navigation app's notification (Google Maps and the like). */
data class NavInfo(val key: String, val pkg: String, val distance: String, val instruction: String, val eta: String, val arrow: android.graphics.Bitmap? = null)

/** Live navigation for StandBy's split view. */
object NavBus {
    val nav = kotlinx.coroutines.flow.MutableStateFlow<NavInfo?>(null)
    const val GOOGLE_MAPS = "com.google.android.apps.maps"
    /** Only Google Maps drives StandBy's navigation view. */
    val APPS = setOf(GOOGLE_MAPS)
}

/** Standby: a bedside clock shown while charging. */
object Standby {
    /** True while StandBy is on screen; the notch pill hides then. */
    val showing = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Days of [year]/[month] (1–12) laid out Monday-first: nulls pad the first week. */
    fun monthGrid(year: Int, month: Int): List<Int?> {
        val first = java.time.LocalDate.of(year, month, 1)
        val pad = first.dayOfWeek.value - 1
        return List(pad) { null } + (1..first.lengthOfMonth()).toList()
    }

    const val NIGHT_START = 22 * 60
    const val NIGHT_END = 7 * 60

    fun isNight(minute: Int, start: Int = NIGHT_START, end: Int = NIGHT_END) = SmartDock.within(minute, start, end)

    /** A small shift (dp) that changes every minute so nothing burns into the screen. */
    fun drift(epochMinute: Long): Pair<Int, Int> {
        val step = (epochMinute % 16).toInt()
        val xs = intArrayOf(0, 6, 12, 6, 0, -6, -12, -6)
        return xs[step % 8] to xs[(step + 2) % 8]
    }

    /** Whether to open standby: it's on, the phone is charging, and the screen is locked or off. */
    fun shouldShow(enabled: Boolean, charging: Boolean, locked: Boolean) = enabled && charging && locked

    /**
     * Sunrise and sunset (minutes after local midnight) at [lat], [lon] on [date], from the NOAA sunrise
     * equation. Null in polar day or night.
     */
    fun sun(lat: Double, lon: Double, date: LocalDate, zone: ZoneId): Pair<Int, Int>? {
        val n = date.dayOfYear
        val g = 2 * Math.PI / 365 * (n - 1)
        val eqTime = 229.18 * (0.000075 + 0.001868 * cos(g) - 0.032077 * sin(g) - 0.014615 * cos(2 * g) - 0.040849 * sin(2 * g))
        val decl = 0.006918 - 0.399912 * cos(g) + 0.070257 * sin(g) - 0.006758 * cos(2 * g) + 0.000907 * sin(2 * g) -
            0.002697 * cos(3 * g) + 0.00148 * sin(3 * g)
        val latR = Math.toRadians(lat)
        val c = cos(Math.toRadians(90.833)) / (cos(latR) * cos(decl)) - tan(latR) * tan(decl)
        if (c < -1 || c > 1) return null
        val ha = Math.toDegrees(acos(c))
        val offset = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 60.0
        val rise = 720 - 4 * (lon + ha) - eqTime + offset
        val set = 720 - 4 * (lon - ha) - eqTime + offset
        return (rise.toInt().mod(1440)) to (set.toInt().mod(1440))
    }

    /** Where the sun is: 0 at sunrise, 1 at sunset; below 0 or above 1 at night. */
    fun sunProgress(minute: Int, rise: Int, set: Int): Float = (minute - rise).toFloat() / (set - rise).coerceAtLeast(1)
}

/** Size of StandBy's left clock: below 1 shrinks the text, above 1 widens the left card. */
object StandbyScale {
    const val MIN = 0.5f
    const val MAX = 1.5f
    fun clamp(v: Float) = if (v.isNaN()) 1f else v.coerceIn(MIN, MAX)
    /** Text size factor (never above 1, so text stays inside its card). */
    fun text(v: Float) = minOf(1f, clamp(v))
    /** Left card's width weight against the right card's 1. */
    fun weight(v: Float) = maxOf(1f, clamp(v))
    fun percent(v: Float) = Math.round(clamp(v) * 100)
}
