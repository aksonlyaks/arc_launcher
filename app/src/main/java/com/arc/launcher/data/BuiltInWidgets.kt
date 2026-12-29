package com.arc.launcher.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Widgets Arc draws itself (no other app needed). They live in the same [WidgetSpot] list as hosted widgets,
 * with negative ids: -(code * 1000 + n). Android never hands out negative appWidgetIds.
 */
enum class BuiltInWidget(
    val code: Int,
    val label: String,
    val cols: Int,
    val rows: Int,
    val minCols: Int,
    val minRows: Int,
) {
    CLOCK(1, "Clock & date", 4, 2, 2, 1),
    CALENDAR(2, "Upcoming events", 4, 3, 2, 2),
    BATTERY(3, "Battery & storage", 2, 2, 2, 1),
    SCREEN_TIME(4, "Screen time", 4, 2, 2, 2),
    NOTE(5, "Sticky note", 2, 2, 1, 1),
    DIAL_CLOCK(6, "Dial clock", 4, 3, 3, 2),
    BIG_CLOCK(7, "Big time (sideways)", 2, 4, 1, 3),
    WEATHER(8, "Weather & forecast", 4, 2, 2, 1),
    STEPS(9, "Steps today", 2, 2, 1, 1),
    COMPASS(10, "Compass", 2, 2, 2, 2),
    QUOTE(11, "Daily quote", 4, 2, 2, 1),
    COUNTDOWN(12, "Countdown", 2, 2, 1, 1),
    MUSIC(13, "Music controls", 4, 1, 3, 1),
    WORLD_CLOCK(14, "World clock", 4, 1, 2, 1),
    FLIP_WEATHER(15, "Flip clock & weather", 3, 3, 2, 2),
    STACKED_TIME(16, "Stacked time", 3, 3, 2, 2),
    TWO_TONE(17, "Two-tone time", 3, 3, 2, 2),
    TIME_CARD(18, "Time card", 3, 3, 2, 1),
    STACKED_DATE(19, "Stacked date", 3, 3, 2, 2),
    SPEED(20, "Internet speed", 2, 2, 2, 1),
    CITY_WEATHER(21, "Weather – cities", 4, 2, 2, 2),
    CLIPBOARD(22, "Clipboard", 4, 2, 2, 2),
    CODES(23, "Codes & deliveries", 4, 2, 2, 1),
    EQUALIZER(24, "Equaliser", 4, 1, 2, 1),
    SHORTCUTS(25, "App shortcuts", 4, 1, 2, 1),
    STANDBY(26, "StandBy button", 1, 1, 1, 1),
    IMD_WEATHER(27, "IMD weather", 4, 3, 2, 2);

    /** The clock styles: a tap opens the Clock app. */
    val isClock get() = this in setOf(CLOCK, DIAL_CLOCK, BIG_CLOCK, FLIP_WEATHER, STACKED_TIME, TWO_TONE, TIME_CARD, STACKED_DATE)

    /** Widgets with settings the user fills in (kept per widget id). */
    val configurable get() = this == NOTE || this == COUNTDOWN || this == WORLD_CLOCK || this == CITY_WEATHER || this == SHORTCUTS

    val provider get() = "$PREFIX${name.lowercase()}"

    companion object {
        const val PREFIX = "arc:"
        const val APP_LABEL = "Arc"

        fun of(id: Int): BuiltInWidget? = if (id >= 0) null else entries.firstOrNull { it.code == (-id) / 1000 }
        fun of(option: WidgetOption): BuiltInWidget? = entries.firstOrNull { it.provider == option.provider }
        fun isBuiltIn(id: Int) = id < 0

        /** Picker options, sized to fit the current grid. */
        fun options(): List<WidgetOption> = entries.map {
            WidgetOption(it.provider, it.label, APP_LABEL, it.rows.coerceAtMost(HomeGrid.ROWS), it.cols.coerceAtMost(HomeGrid.COLS))
        }

        /** A fresh id for another widget of [kind] that doesn't clash with [taken]. */
        fun newId(kind: BuiltInWidget, taken: Collection<Int>): Int {
            var n = 1
            while (-(kind.code * 1000 + n) in taken) n++
            return -(kind.code * 1000 + n)
        }
    }
}

data class BatteryInfo(val percent: Int, val charging: Boolean)
data class StorageInfo(val freeBytes: Long, val totalBytes: Long)
data class DayForecast(val epochDay: Long, val code: Int, val maxC: Int, val minC: Int)
data class WeatherInfo(val tempC: Int, val code: Int, val daily: List<DayForecast> = emptyList(), val place: String? = null) {
    val description get() = Weather.describe(code)
}

data class CalendarEvent(val id: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean)

/** Phone facts the built-in widgets show. */
interface DeviceInfo {
    fun battery(): BatteryInfo? = null
    fun storage(): StorageInfo? = null
    /** Time of the next alarm, or null. */
    fun nextAlarm(): Long? = null
    fun hasCalendarAccess(): Boolean = false
    fun upcomingEvents(now: Long, limit: Int): List<CalendarEvent> = emptyList()
    /** Current weather when the user turned weather on, else null. Cached; safe to call often. */
    suspend fun weather(): WeatherInfo? = null
    /** Weather at a place (no location permission needed: the place is given). Cached; null when offline. */
    suspend fun weatherAt(lat: Double, lon: Double): WeatherInfo? = null
    /** Places matching [query] from an online search; null when the search couldn't run (offline). */
    suspend fun searchPlaces(query: String): List<WorldClock.City>? = null
    /** Steps since midnight, or null when there's no step sensor or no permission. */
    suspend fun stepsToday(): Int? = null
    fun hasStepSensor(): Boolean = false
    fun hasActivityAccess(): Boolean = false
    /** Compass heading in degrees (0 = north), or null when the phone has no compass. */
    fun headings(): kotlinx.coroutines.flow.Flow<Float>? = null
    /** What's playing now; null when nothing plays. Needs notification access. */
    fun media(): kotlinx.coroutines.flow.Flow<MediaInfo?>? = null
    fun hasMediaAccess(): Boolean = false
    fun mediaCommand(command: MediaCommand) {}
    /** Bytes received and sent since boot, or null when the phone doesn't count them. */
    fun traffic(): Traffic? = null
    fun netType(): NetType = NetType.OFFLINE
    /** Measures ping, download and upload against a speed-test server; null when it couldn't run (offline). */
    suspend fun speedTest(progress: (SpeedTestStage) -> Unit): SpeedTestResult? = null
    /** Band, tower, signal and Wi-Fi link details; null when unavailable. */
    suspend fun netDetails(): NetDetails? = null
    /** Ping and jitter from a few tiny requests; null when offline. */
    suspend fun linkProbe(): LinkQuality? = null
    /** Band switch history, newest first; recording happens when details are read. */
    fun bandRecorder(): BandRecorder? = null

    /** What the smart dock reacts to (time, connected audio devices, charging). */
    fun dockSignals(): DockSignals? = null
}

data class MediaInfo(
    val title: String, val artist: String, val playing: Boolean, val packageName: String,
    val art: android.graphics.Bitmap? = null,
    /** Track length and position (ms); [positionAt] is when [position] was read (wall clock). 0 = unknown. */
    val duration: Long = 0, val position: Long = 0, val positionAt: Long = 0,
) {
    /** Position now, moving on while playing. */
    fun positionNow(now: Long) = if (duration <= 0) 0L else (position + if (playing && positionAt > 0) now - positionAt else 0L).coerceIn(0, duration)
}
enum class MediaCommand { PLAY_PAUSE, NEXT, PREVIOUS, OPEN }

object Weather {
    /** WMO weather code to words, as Open-Meteo reports it. */
    fun describe(code: Int): String = when (code) {
        0 -> "clear sky"
        1 -> "mainly clear"
        2 -> "partly cloudy"
        3 -> "overcast clouds"
        45, 48 -> "fog"
        51, 53, 55 -> "drizzle"
        56, 57 -> "freezing drizzle"
        61 -> "light rain"
        63 -> "rain"
        65 -> "heavy rain"
        66, 67 -> "freezing rain"
        71, 73, 75, 77 -> "snow"
        80, 81, 82 -> "rain showers"
        85, 86 -> "snow showers"
        95 -> "thunderstorm"
        96, 99 -> "thunderstorm, hail"
        else -> "—"
    }

    fun line(w: WeatherInfo?) = w?.let { "${it.description} · ${it.tempC}°" }

    /** Parses Open-Meteo's `current` block and, when present, the `daily` forecast. */
    fun parse(json: String): WeatherInfo? = runCatching {
        val root = org.json.JSONObject(json)
        val current = root.getJSONObject("current")
        val daily = root.optJSONObject("daily")?.let { d ->
            val time = d.getJSONArray("time")
            val codes = d.getJSONArray("weather_code")
            val max = d.getJSONArray("temperature_2m_max")
            val min = d.getJSONArray("temperature_2m_min")
            (0 until time.length()).map { i ->
                DayForecast(
                    java.time.LocalDate.parse(time.getString(i)).toEpochDay(), codes.getInt(i),
                    Math.round(max.getDouble(i)).toInt(), Math.round(min.getDouble(i)).toInt(),
                )
            }
        }.orEmpty()
        WeatherInfo(Math.round(current.getDouble("temperature_2m")).toInt(), current.getInt("weather_code"), daily)
    }.getOrNull()

    fun url(lat: Double, lon: Double) = String.format(
        java.util.Locale.ROOT,
        "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=7&timezone=auto",
        lat, lon,
    )

    /** A small symbol for a WMO code. */
    fun symbol(code: Int): String = when (code) {
        0, 1 -> "☀"
        2 -> "⛅"
        3, 45, 48 -> "☁"
        in 51..67, in 80..82 -> "☂"
        in 71..77, 85, 86 -> "❄"
        in 95..99 -> "⚡"
        else -> "·"
    }
}

object NoDeviceInfo : DeviceInfo

object WidgetText {
    fun battery(b: BatteryInfo?) = if (b == null) "Battery —" else "${b.percent}%" + if (b.charging) " · Charging" else ""

    fun storage(s: StorageInfo?): String {
        if (s == null || s.totalBytes <= 0) return "Storage —"
        val used = ((s.totalBytes - s.freeBytes) * 100 / s.totalBytes).toInt()
        return "${UsageInfo.size(s.freeBytes)} free · $used% used"
    }

    fun storageUsedFraction(s: StorageInfo?): Float =
        if (s == null || s.totalBytes <= 0) 0f else ((s.totalBytes - s.freeBytes).toFloat() / s.totalBytes).coerceIn(0f, 1f)

    /** "Today 3:00 PM", "Tomorrow · All day", "Mon 15 Dec 9:30 AM". */
    fun eventWhen(e: CalendarEvent, now: Long, locale: Locale = Locale.getDefault(), is24h: Boolean = false): String {
        val day = Calendar.getInstance().apply { timeInMillis = now }
        val at = Calendar.getInstance().apply { timeInMillis = e.begin }
        val days = daysBetween(day, at)
        val dayLabel = when (days) {
            0 -> "Today"
            1 -> "Tomorrow"
            else -> SimpleDateFormat("EEE d MMM", locale).format(at.time)
        }
        if (e.allDay) return "$dayLabel · All day"
        if (e.begin <= now && now < e.end) return "Now"
        val time = SimpleDateFormat(if (is24h) "HH:mm" else "h:mm a", locale).format(at.time)
        return "$dayLabel $time"
    }

    private fun daysBetween(a: Calendar, b: Calendar): Int {
        fun dayStart(c: Calendar) = (c.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return Math.round((dayStart(b) - dayStart(a)) / 86_400_000.0).toInt()
    }

    /** Top apps by screen time today, longest first. */
    fun topScreenTime(apps: List<AppInfo>, usage: Map<String, SystemUsage>, limit: Int = 3): List<Pair<AppInfo, Long>> =
        apps.distinctBy { it.packageName }
            .map { it to (usage[it.packageName]?.todayMs ?: 0L) }
            .filter { it.second >= 60_000L }
            .sortedByDescending { it.second }
            .take(limit)

    fun totalToday(usage: Map<String, SystemUsage>): Long = usage.values.sumOf { it.todayMs }
}

/** Sticky-note texts by widget id. */
object Notes {
    fun encode(notes: Map<Int, String>) = notes.entries.joinToString("\u0001") { "${it.key}\u0002${it.value}" }
    fun decode(raw: String?): Map<Int, String> = raw.orEmpty().split("\u0001").mapNotNull { part ->
        val i = part.indexOf('\u0002')
        if (i <= 0) null else part.substring(0, i).toIntOrNull()?.let { it to part.substring(i + 1) }
    }.toMap()
}
