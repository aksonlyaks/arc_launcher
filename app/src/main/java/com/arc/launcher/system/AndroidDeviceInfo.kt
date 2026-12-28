package com.arc.launcher.system

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.arc.launcher.data.BatteryInfo
import com.arc.launcher.data.CalendarEvent
import com.arc.launcher.data.DeviceInfo
import com.arc.launcher.data.StorageInfo
import com.arc.launcher.data.WeatherInfo
import com.arc.launcher.data.MediaCommand
import com.arc.launcher.data.MediaInfo
import com.arc.launcher.data.Steps
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

class AndroidDeviceInfo(context: Context) : DeviceInfo {
    private val ctx = context.applicationContext

    override fun battery(): BatteryInfo? = runCatching {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return null
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        BatteryInfo(level * 100 / scale, charging)
    }.getOrNull()

    override fun storage(): StorageInfo? = runCatching {
        val s = StatFs(Environment.getDataDirectory().path)
        StorageInfo(s.availableBytes, s.totalBytes)
    }.getOrNull()

    override fun nextAlarm(): Long? = runCatching {
        ctx.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
    }.getOrNull()

    override suspend fun weather(): WeatherInfo? = WeatherRepository.current(ctx)

    override fun traffic() = NetInfo.traffic()
    override fun netType() = NetInfo.type(ctx)
    override suspend fun netDetails() = NetDetailsReader.read(ctx).also { bands.record(it, System.currentTimeMillis()) }
    private val bandPrefs by lazy { ctx.getSharedPreferences("band_history", Context.MODE_PRIVATE) }
    private val bands by lazy { com.arc.launcher.data.BandRecorder({ bandPrefs.getString("events", null) }, { bandPrefs.edit().putString("events", it).apply() }) }
    override fun bandRecorder() = bands
    override fun dockSignals() = DockSignalsReader.read(ctx)
    override suspend fun linkProbe() = SpeedTest.probe()
    override suspend fun speedTest(progress: (com.arc.launcher.data.SpeedTestStage) -> Unit) = SpeedTest.run(progress)

    override suspend fun weatherAt(lat: Double, lon: Double): WeatherInfo? = WeatherRepository.at(lat, lon)

    override suspend fun searchPlaces(query: String) = WeatherRepository.search(query)

    override fun hasCalendarAccess() =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override fun upcomingEvents(now: Long, limit: Int): List<CalendarEvent> {
        if (!hasCalendarAccess()) return emptyList()
        return runCatching {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
                android.content.ContentUris.appendId(it, now - TimeUnit.DAYS.toMillis(1))
                android.content.ContentUris.appendId(it, now + TimeUnit.DAYS.toMillis(14))
            }.build()
            val cols = arrayOf(
                CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY,
            )
            val out = ArrayList<CalendarEvent>()
            ctx.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    val e = CalendarEvent(c.getLong(0), c.getString(1).orEmpty().ifBlank { "(No title)" }, c.getLong(2), c.getLong(3), c.getInt(4) == 1)
                    // All-day events are stored in UTC midnight; keep them until their day is over.
                    if (e.end > now) out += e
                }
            }
            out.sortedBy { it.begin }.take(limit)
        }.getOrDefault(emptyList())
    }

    private val sensors get() = ctx.getSystemService(SensorManager::class.java)

    override fun hasStepSensor() = sensors?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null

    override fun hasActivityAccess() = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    override suspend fun stepsToday(): Int? {
        if (!hasActivityAccess()) return null
        val sm = sensors ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return null
        val counter = withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine<Float> { cont ->
                val l = object : SensorEventListener {
                    override fun onSensorChanged(e: SensorEvent) {
                        sm.unregisterListener(this)
                        if (cont.isActive) cont.resume(e.values[0])
                    }
                    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
                }
                cont.invokeOnCancellation { sm.unregisterListener(l) }
                sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            }
        } ?: return null
        val prefs = ctx.getSharedPreferences("steps", Context.MODE_PRIVATE)
        val saved = if (prefs.contains("day")) Steps.Baseline(prefs.getLong("day", 0), prefs.getFloat("base", 0f)) else null
        val (steps, keep) = Steps.today(counter, saved, java.time.LocalDate.now().toEpochDay())
        prefs.edit().putLong("day", keep.epochDay).putFloat("base", keep.base).apply()
        return steps
    }

    override fun headings(): Flow<Float>? {
        val sm = sensors ?: return null
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return null
        return callbackFlow {
            val m = FloatArray(9)
            val o = FloatArray(3)
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    SensorManager.getRotationMatrixFromVector(m, e.values)
                    SensorManager.getOrientation(m, o)
                    trySend(Math.toDegrees(o[0].toDouble()).toFloat())
                }
                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            }
            sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
            awaitClose { sm.unregisterListener(l) }
        }
    }

    override fun hasMediaAccess() = ArcNotificationListener.isEnabled(ctx)

    private fun controller(): MediaController? = runCatching {
        val sessions = ctx.getSystemService(MediaSessionManager::class.java)
            ?.getActiveSessions(ArcNotificationListener.component(ctx)).orEmpty()
        sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
    }.getOrNull()

    override fun media(): Flow<MediaInfo?> = flow {
        while (true) {
            emit(
                if (!hasMediaAccess()) null else controller()?.let { c ->
                    val md = c.metadata
                    val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
                    if (title.isBlank()) null else MediaInfo(
                        title,
                        md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
                        c.playbackState?.state == PlaybackState.STATE_PLAYING,
                        c.packageName,
                        art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART),
                        duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
                        position = c.playbackState?.position ?: 0,
                        positionAt = c.playbackState?.lastPositionUpdateTime?.takeIf { it > 0 }
                            ?.let { System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - it) }?.let { it / 1000 * 1000 } ?: 0,
                    )
                },
            )
            delay(1_500)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    override fun mediaCommand(command: MediaCommand) {
        val c = controller() ?: return
        val t = c.transportControls
        when (command) {
            MediaCommand.PLAY_PAUSE -> if (c.playbackState?.state == PlaybackState.STATE_PLAYING) t.pause() else t.play()
            MediaCommand.NEXT -> t.skipToNext()
            MediaCommand.PREVIOUS -> t.skipToPrevious()
            MediaCommand.OPEN -> ctx.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
                runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }
}
