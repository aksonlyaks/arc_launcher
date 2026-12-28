package com.arc.launcher.data

import java.util.Locale

/**
 * Settings of a "Weather – cities" widget, kept in its note: "T" or "W" (today or week view), a tab, then the
 * places as "name|zone|lat|lon|area" joined by ";".
 */
object CityWeather {
    const val MAX = 8

    data class Config(val cities: List<WorldClock.City>, val week: Boolean = false)

    fun encode(c: Config): String = (if (c.week) "W" else "T") + "\t" + c.cities.filter { it.hasPlace }.take(MAX).joinToString(";") { p ->
        listOf(p.name.clean(), p.zone, "%.4f".format(Locale.US, p.lat), "%.4f".format(Locale.US, p.lon), p.area.clean()).joinToString("|")
    }

    fun decode(raw: String?): Config {
        if (raw.isNullOrBlank()) return Config(emptyList())
        val tab = raw.indexOf('\t')
        val week = tab > 0 && raw.substring(0, tab) == "W"
        val body = if (tab >= 0) raw.substring(tab + 1) else raw
        val cities = body.split(';').mapNotNull { e ->
            val f = e.split('|')
            val lat = f.getOrNull(2)?.toDoubleOrNull(); val lon = f.getOrNull(3)?.toDoubleOrNull()
            if (f.size < 4 || f[0].isBlank() || lat == null || lon == null) null
            else WorldClock.City(f[0], f[1], lat, lon, f.getOrNull(4).orEmpty())
        }.take(MAX)
        return Config(cities, week)
    }

    private fun String.clean() = replace("|", " ").replace(";", " ").replace("\t", " ").trim()

    /** "Mon", "Tue"… with "Today" first. */
    fun dayName(epochDay: Long, today: Long, locale: Locale = Locale.getDefault()): String =
        if (epochDay == today) "Today" else java.time.LocalDate.ofEpochDay(epochDay).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, locale)
}
