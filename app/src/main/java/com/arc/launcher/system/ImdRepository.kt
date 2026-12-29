package com.arc.launcher.system

import android.content.Context
import com.arc.launcher.data.Imd
import com.arc.launcher.data.ImdPrefs
import com.arc.launcher.data.ImdSat
import com.arc.launcher.data.ImdView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A downloaded IMD picture, kept on disk so it still shows offline. */
data class ImdImage(val file: File, val source: String, val fetchedAt: Long, val label: String)

/** Downloads IMD satellite and radar pictures by reading IMD's own pages. */
object ImdRepository {
    private const val UA = "Mozilla/5.0 (Linux; Android) ArcLauncher"

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", UA); c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode} for $url")
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    private fun key(p: ImdPrefs, station: String) = if (p.view == ImdView.RADAR) "imd_radar_$station" else "imd_sat_${p.sat.name}"

    /** The cached picture for these choices, if one was downloaded before. */
    fun cached(ctx: Context, p: ImdPrefs, station: String): ImdImage? {
        val k = key(p, station)
        val f = File(ctx.filesDir, "$k.img")
        if (!f.exists()) return null
        val sp = ctx.getSharedPreferences("imd", Context.MODE_PRIVATE)
        return ImdImage(f, sp.getString("$k.src", "").orEmpty(), sp.getLong("$k.at", f.lastModified()), label(p, station))
    }

    private fun label(p: ImdPrefs, station: String) = if (p.view == ImdView.RADAR) "IMD radar · $station" else "INSAT · ${p.sat.title}"

    /** Downloads a fresh picture unless the cached one is newer than [Imd.REFRESH_MS] (or [force]). */
    suspend fun load(ctx: Context, p: ImdPrefs, station: String, force: Boolean = false): Result<ImdImage> = withContext(Dispatchers.IO) {
        val old = cached(ctx, p, station)
        if (!force && old != null && System.currentTimeMillis() - old.fetchedAt < Imd.REFRESH_MS) return@withContext Result.success(old)
        runCatching {
            val candidates = if (p.view == ImdView.RADAR) {
                val page = Imd.radarPage(station)
                listOfNotNull(Imd.pickRadar(Imd.images(String(get(page)), page)))
            } else {
                val found = runCatching { Imd.pickSatellite(Imd.images(String(get(Imd.SATELLITE_PAGE)), Imd.SATELLITE_PAGE), p.sat) }.getOrNull()
                listOfNotNull(found) + Imd.SATELLITE_FALLBACK[p.sat].orEmpty()
            }
            var last: Throwable = IllegalStateException("No IMD picture found")
            for (url in candidates) {
                val bytes = runCatching { get(url) }.onFailure { last = it }.getOrNull() ?: continue
                if (bytes.size < 2_000) continue
                val k = key(p, station)
                val f = File(ctx.filesDir, "$k.img")
                File(ctx.filesDir, "$k.tmp").apply { writeBytes(bytes); renameTo(f) }
                val now = System.currentTimeMillis()
                ctx.getSharedPreferences("imd", Context.MODE_PRIVATE).edit().putString("$k.src", url).putLong("$k.at", now).apply()
                return@runCatching ImdImage(f, url, now, label(p, station))
            }
            throw last
        }.recoverCatching { e -> old ?: throw e }
    }

    fun ImdSat.next() = ImdSat.entries[(ordinal + 1) % ImdSat.entries.size]
}
