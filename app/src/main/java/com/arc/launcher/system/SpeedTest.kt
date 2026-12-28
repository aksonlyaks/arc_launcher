package com.arc.launcher.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import com.arc.launcher.data.NetSpeed
import com.arc.launcher.data.NetType
import com.arc.launcher.data.SpeedTestResult
import com.arc.launcher.data.SpeedTestStage
import com.arc.launcher.data.Traffic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Phone-wide data counters and connection type. */
object NetInfo {
    fun traffic(now: Long = System.currentTimeMillis()): Traffic? {
        val rx = TrafficStats.getTotalRxBytes(); val tx = TrafficStats.getTotalTxBytes()
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) return null
        return Traffic(rx, tx, now)
    }

    fun type(context: Context): NetType = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return NetType.OFFLINE
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return NetType.OFFLINE
        when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetType.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetType.MOBILE
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetType.ETHERNET
            else -> NetType.OTHER
        }
    }.getOrDefault(NetType.OFFLINE)
}

/**
 * Speed test against Cloudflare's public speed servers (speed.cloudflare.com). Each stage stops after
 * [STAGE_MS] or its byte budget, whichever comes first, so a test uses at most about 25 MB down and 10 MB up.
 */
object SpeedTest {
    private const val BASE = "https://speed.cloudflare.com"
    const val DOWN_BYTES = 25_000_000L
    const val UP_BYTES = 10_000_000
    const val STAGE_MS = 8_000L

    suspend fun run(progress: (SpeedTestStage) -> Unit): SpeedTestResult? = withContext(Dispatchers.IO) {
        progress(SpeedTestStage.Ping)
        val ping = ping() ?: return@withContext null
        val down = download(progress) ?: return@withContext null
        val up = runCatching { upload(progress) }.getOrNull()
        SpeedTestResult(down, up, ping)
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 6_000; readTimeout = 6_000; useCaches = false
        setRequestProperty("User-Agent", "ArcLauncher")
    }

    /** Link quality: a warm-up request, then four timed ones on the same connection (about 1 KB in all). */
    suspend fun probe(): com.arc.launcher.data.LinkQuality? = withContext(Dispatchers.IO) {
        samples(5).drop(1).let { com.arc.launcher.data.NetQuality.probe(it) }
    }

    /** Best of five tiny requests (the first also opens the connection, so it's usually the slowest). */
    private fun ping(): Long? = samples(5).minOrNull()

    private fun samples(n: Int): List<Long> = (1..n).mapNotNull {
        runCatching {
            val c = open("$BASE/__down?bytes=0")
            val t = System.nanoTime()
            c.inputStream.use { s -> s.readBytes() }
            ((System.nanoTime() - t) / 1_000_000)
        }.getOrNull()
    }

    private suspend fun download(progress: (SpeedTestStage) -> Unit): Double? {
        val c = runCatching { open("$BASE/__down?bytes=$DOWN_BYTES") }.getOrNull() ?: return null
        return try {
            val buf = ByteArray(64 * 1024)
            var got = 0L
            val start = System.currentTimeMillis()
            var last = start
            c.inputStream.use { s ->
                while (true) {
                    coroutineContext.ensureActive()
                    val n = s.read(buf); if (n < 0) break
                    got += n
                    val now = System.currentTimeMillis()
                    if (now - last >= 250) { last = now; progress(SpeedTestStage.Download(NetSpeed.mbps(got, now - start))) }
                    if (now - start >= STAGE_MS) break
                }
            }
            NetSpeed.mbps(got, System.currentTimeMillis() - start).takeIf { got > 0 }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally { c.disconnect() }
    }

    private suspend fun upload(progress: (SpeedTestStage) -> Unit): Double? {
        val c = open("$BASE/__up").apply {
            requestMethod = "POST"; doOutput = true
            setFixedLengthStreamingMode(UP_BYTES)
            setRequestProperty("Content-Type", "application/octet-stream")
        }
        return try {
            val chunk = ByteArray(64 * 1024)
            var sent = 0
            val start = System.currentTimeMillis()
            var last = start
            var stoppedEarly = false
            val o = c.outputStream
            while (sent < UP_BYTES) {
                coroutineContext.ensureActive()
                val n = minOf(chunk.size, UP_BYTES - sent)
                o.write(chunk, 0, n); sent += n
                val now = System.currentTimeMillis()
                if (now - last >= 250) { last = now; progress(SpeedTestStage.Upload(NetSpeed.mbps(sent.toLong(), now - start))) }
                if (now - start >= STAGE_MS) { stoppedEarly = true; break }
            }
            val ms = System.currentTimeMillis() - start
            // Stopping early leaves the body short, so closing fails; the speed is already known.
            runCatching { o.close() }
            if (!stoppedEarly) runCatching { c.responseCode }
            NetSpeed.mbps(sent.toLong(), ms)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        } finally { c.disconnect() }
    }
}
