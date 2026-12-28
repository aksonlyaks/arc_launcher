package com.arc.launcher.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.arc.launcher.data.SharedPrefsLayoutStore
import com.arc.launcher.data.Weather
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.weatherCity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume

/**
 * Weather from Open-Meteo (free, no account) for the phone's rough location, kept for 30 minutes.
 * Only runs when the user turned weather on and allowed approximate location. Sends nothing but
 * the location rounded to about 1 km.
 */
object WeatherRepository {
    private const val KEEP_MS = 30 * 60_000L
    private const val PREFS = "weather"
    private val lock = Mutex()

    suspend fun current(context: Context): WeatherInfo? = withContext(Dispatchers.IO) {
        val ctx = context.applicationContext
        val look = SharedPrefsLayoutStore(ctx).loadAppearance()
        if (!look.weather) return@withContext null
        // A place the user picked needs no location permission.
        look.weatherCity?.let { c -> return@withContext at(c.lat!!, c.lon!!)?.copy(place = c.name) }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        lock.withLock {
            val at = prefs.getLong("at", 0L)
            val cached = prefs.getString("json", null)?.let(Weather::parse)
            val name = prefs.getString("place", null)
            if (cached != null && System.currentTimeMillis() - at < KEEP_MS) return@withLock cached.copy(place = name)
            val loc = location(ctx) ?: return@withLock cached?.copy(place = name)
            val json = runCatching { fetch(loc) }.getOrNull() ?: return@withLock cached?.copy(place = name)
            val fresh = Weather.parse(json) ?: return@withLock cached?.copy(place = name)
            val place = placeName(ctx, loc) ?: name
            prefs.edit().putLong("at", System.currentTimeMillis()).putString("json", json).putString("place", place)
                .putString("ll", "${loc.latitude},${loc.longitude}").apply()
            fresh.copy(place = place)
        }
    }

    /** The weather place, or where weather was last fetched: (lat, lon), for sunrise and sunset. */
    fun lastPlace(context: Context): Pair<Double, Double>? {
        val ctx = context.applicationContext
        SharedPrefsLayoutStore(ctx).loadAppearance().weatherCity?.let { return it.lat!! to it.lon!! }
        val ll = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("ll", null) ?: return null
        val (a, b) = ll.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return null
        return a to b
    }

    /** Town name for the phone's location, from Android's geocoder (may be unavailable on some phones). */
    @Suppress("DEPRECATION")
    private fun placeName(ctx: Context, loc: android.location.Location): String? = runCatching {
        if (!android.location.Geocoder.isPresent()) return null
        android.location.Geocoder(ctx).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.let { a ->
            a.locality ?: a.subAdminArea ?: a.adminArea
        }
    }.getOrNull()

    private val places = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, WeatherInfo>>()

    /** Weather at a chosen place (world clock), kept 30 minutes in memory. */
    suspend fun at(lat: Double, lon: Double): WeatherInfo? = withContext(Dispatchers.IO) {
        val key = "%.2f,%.2f".format(java.util.Locale.US, lat, lon)
        places[key]?.takeIf { System.currentTimeMillis() - it.first < KEEP_MS }?.let { return@withContext it.second }
        val fresh = runCatching { get(Weather.url(lat, lon)) }.getOrNull()?.let(Weather::parse)
        if (fresh != null) places[key] = System.currentTimeMillis() to fresh
        fresh ?: places[key]?.second
    }

    /** Any city or town by name; null when offline. */
    suspend fun search(query: String): List<com.arc.launcher.data.WorldClock.City>? = withContext(Dispatchers.IO) {
        runCatching { get(com.arc.launcher.data.WorldClock.searchUrl(query)) }.getOrNull()?.let(com.arc.launcher.data.WorldClock::parseSearch)
    }

    private fun fetch(loc: Location): String? = get(Weather.url(loc.latitude, loc.longitude))

    private fun get(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun location(ctx: Context): Location? {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
        val last = providers.mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 6 * 3_600_000L) return last
        if (Build.VERSION.SDK_INT >= 30 && runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
            val fresh = withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = android.os.CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    runCatching {
                        lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, signal, ctx.mainExecutor) { cont.resume(it) }
                    }.onFailure { cont.resume(null) }
                }
            }
            if (fresh != null) return fresh
        }
        return last
    }
}
