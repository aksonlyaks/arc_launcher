package com.arc.launcher.cover

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.arc.launcher.data.NotificationBadges
import com.arc.launcher.data.SharedPrefsLayoutStore
import com.arc.launcher.data.Standby
import com.arc.launcher.system.AndroidDeviceInfo
import com.arc.launcher.system.DockSignalsReader
import kotlinx.coroutines.delay

/**
 * Standby: shown over the lock screen while charging. Keeps the screen on, dims it, and closes when the
 * charger is unplugged or the clock is tapped (the lock screen is still there underneath).
 */
class StandbyActivity : ComponentActivity() {
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }
    private val icons = HashMap<String, ImageBitmap?>()
    /** True while StandBy shares the screen with another app (Android split screen). */
    private var split by androidx.compose.runtime.mutableStateOf(false)

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        split = isInMultiWindowMode
    }

    /** Opens a notification's app, asking to unlock first when the phone is locked. */
    private fun openNotice(key: String) {
        val km = getSystemService(android.app.KeyguardManager::class.java)
        if (km?.isKeyguardLocked == true) km.requestDismissKeyguard(this, object : android.app.KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { com.arc.launcher.system.ArcNotificationListener.open(key) }
        }) else com.arc.launcher.system.ArcNotificationListener.open(key)
    }

    /** Opens Google Maps; [beside] asks Android to put it next to StandBy in split screen. */
    private fun openMaps(beside: Boolean) {
        val maps = packageManager.getLaunchIntentForPackage(com.arc.launcher.data.NavBus.GOOGLE_MAPS) ?: run {
            android.widget.Toast.makeText(this, "Google Maps isn't installed", android.widget.Toast.LENGTH_SHORT).show(); return
        }
        maps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (beside) maps.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        runCatching { startActivity(maps) }
        if (!beside) { finish(); return }
        if (!isInMultiWindowMode) window.decorView.postDelayed({
            if (!isInMultiWindowMode) android.widget.Toast.makeText(
                applicationContext,
                "To see both: open Recents, tap the StandBy card's icon › Split screen, then pick Google Maps.",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }, 1200)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wake = intent.getBooleanExtra(EXTRA_WAKE, false)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); if (wake) setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Draw under the camera cutout too, so no coloured strip shows beside it in landscape.
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                                        else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (!intent.getBooleanExtra(EXTRA_PREVIEW, false)) {
            ContextCompat.registerReceiver(this, unplugged, IntentFilter(Intent.ACTION_POWER_DISCONNECTED), ContextCompat.RECEIVER_EXPORTED)
        }
        val look = SharedPrefsLayoutStore(this).loadAppearance()
        val cfg = look.standbyCfg
        requestedOrientation = if (cfg.landscape) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                               else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        split = isInMultiWindowMode
        val leftScale = com.arc.launcher.system.StandbyScalePrefs.get(this)
        val noticeText = com.arc.launcher.system.StandbyScalePrefs.noticeText(this)
        val info = AndroidDeviceInfo(this)
        val statePrefs = getSharedPreferences("standby_state", MODE_PRIVATE)
        val cities = com.arc.launcher.data.WorldClock.decode(cfg.cities)
        setContent {
            var state by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.arc.launcher.data.StandbyState.decode(statePrefs.getString("s", null))) }
            val now by produceState(System.currentTimeMillis()) {
                while (true) { value = System.currentTimeMillis(); delay(60_000 - value % 60_000 + 200) }
            }
            val weather by produceState<com.arc.launcher.data.WeatherInfo?>(null) {
                if (look.weather) while (true) { value = runCatching { info.weather() }.getOrNull() ?: value; delay(30 * 60_000L) }
            }
            val events by produceState(emptyList<com.arc.launcher.data.CalendarEvent>(), now / 600_000) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { info.upcomingEvents(System.currentTimeMillis(), 3) }.getOrDefault(emptyList()) }
            }
            val media by (androidx.compose.runtime.remember { info.media() } ?: kotlinx.coroutines.flow.flowOf(null)).collectAsState(null)
            val photos by produceState(emptyList<com.arc.launcher.data.StandbyPhoto>()) {
                if (cfg.photos && cfg.photoFolder.isNotBlank()) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { loadPhotos(cfg.photoFolder) }
            }
            val sun = androidx.compose.runtime.remember(now / 3_600_000) {
                com.arc.launcher.system.WeatherRepository.lastPlace(this)?.let { (lat, lon) ->
                    Standby.sun(lat, lon, java.time.LocalDate.now(), java.time.ZoneId.systemDefault())
                }
            }
            val alarm = remember(now / 600_000) { info.nextAlarm() }
            val here = androidx.compose.runtime.remember(now / 3_600_000) { com.arc.launcher.system.WeatherRepository.lastPlace(this) }
            val am = androidx.compose.runtime.remember { getSystemService(android.media.AudioManager::class.java) }
            var volTick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
            val volume = androidx.compose.runtime.remember(volTick, media) {
                am?.let { it.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat() / it.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
            }
            val counts by NotificationBadges.counts.collectAsState()
            val nav by com.arc.launcher.data.NavBus.nav.collectAsState()
            val minute = java.util.Calendar.getInstance().let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
            dim(look.standbyRed && Standby.isNight(minute, cfg.nightStart, cfg.nightEnd))
            val notices by com.arc.launcher.data.NoticeBus.cards.collectAsState()
            val keyguard = getSystemService(android.app.KeyguardManager::class.java)
            val locked = remember(now / 5_000, notices) { keyguard?.isKeyguardLocked == true }
            StandbyScreen(
                now, DateFormat.is24HourFormat(this),
                StandbyData(
                    weather, alarm, events, media, counts.keys.sorted(), ::iconFor, photos, sun, cities, info::mediaCommand,
                    place = weather?.place, here = here, volume = volume,
                    nav = nav, onOpenNav = { openMaps(beside = split) }, onSplitMaps = { openMaps(beside = true) },
                    notices = notices, locked = locked, noticeText = noticeText,
                    onNotice = { key -> openNotice(key) },
                    onDismissNotice = { key -> com.arc.launcher.system.ArcNotificationListener.dismiss(key) },
                    onVolume = { d ->
                        runCatching { am?.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, if (d > 0) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0) }
                        volTick++
                    },
                ),
                cfg, state, look.standbyRed,
                onState = { f -> state = f(state); statePrefs.edit().putString("s", state.encode()).apply() },
                split = split,
                leftScale = leftScale, onLeftScale = { com.arc.launcher.system.StandbyScalePrefs.set(this, it) },
                onExit = ::finish,
            )
        }
    }

    /** Up to 40 pictures from the chosen folder, scaled down to screen size, with place and date from their details. */
    private fun loadPhotos(tree: String): List<com.arc.launcher.data.StandbyPhoto> = runCatching {
        val root = android.net.Uri.parse(tree)
        val kids = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(root, android.provider.DocumentsContract.getTreeDocumentId(root))
        val docs = contentResolver.query(
            kids,
            arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE, android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED),
            null, null, null,
        )?.use { c -> buildList { while (c.moveToNext()) if (c.getString(1)?.startsWith("image/") == true) add(c.getString(0) to c.getLong(2)) } }
            .orEmpty().shuffled().take(80)
        val max = maxOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        val places = HashMap<String, String?>()
        docs.mapNotNull { (id, modified) ->
            val uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(root, id)
            runCatching {
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2
                val bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return@runCatching null
                val exif = runCatching { contentResolver.openInputStream(uri)?.use { android.media.ExifInterface(it) } }.getOrNull()
                val turned = when (exif?.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f; android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
                }
                val img = if (turned == 0f) bmp else android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(turned) }, true)
                val date = exif?.getAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL)?.let {
                    runCatching { java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.US).parse(it)?.time }.getOrNull()
                } ?: modified.takeIf { it > 0 }
                val ll = FloatArray(2)
                val place = if (exif?.getLatLong(ll) == true) places.getOrPut("%.2f,%.2f".format(java.util.Locale.US, ll[0], ll[1])) { placeName(ll[0].toDouble(), ll[1].toDouble()) } else null
                // StandBy is sideways: only landscape photos fill it well.
                if (img.width <= img.height) return@runCatching null
                com.arc.launcher.data.StandbyPhoto(img.asImageBitmap(), place, date)
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    @Suppress("DEPRECATION")
    private fun placeName(lat: Double, lon: Double): String? = runCatching {
        if (!android.location.Geocoder.isPresent()) return null
        android.location.Geocoder(this).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { a ->
            a.featureName?.takeIf { it.any(Char::isLetter) && it != a.locality } ?: a.subLocality ?: a.locality ?: a.subAdminArea ?: a.adminArea
        }
    }.getOrNull()

    private var dimmed: Boolean? = null
    private fun dim(night: Boolean) {
        if (dimmed == night) return
        dimmed = night
        window.attributes = window.attributes.apply { screenBrightness = if (night) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }

    private fun iconFor(pkg: String): ImageBitmap? = icons.getOrPut(pkg) {
        runCatching { packageManager.getApplicationIcon(pkg).toBitmap(64, 64).asImageBitmap() }.getOrNull()
    }

    // Start/stop rather than resume/pause: in split screen StandBy stays visible while Maps has focus.
    override fun onStart() { super.onStart(); Standby.showing.value = true }
    override fun onStop() { Standby.showing.value = false; super.onStop() }

    override fun onDestroy() {
        runCatching { unregisterReceiver(unplugged) }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_PREVIEW = "preview"
        const val EXTRA_WAKE = "wake"

        fun intent(context: Context, preview: Boolean = false, wake: Boolean = false) = Intent(context, StandbyActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_PREVIEW, preview).putExtra(EXTRA_WAKE, wake)

        /** Opens standby when it's on and the phone is charging while locked. Needs "Display over other apps" from the background. */
        fun maybeStart(context: Context, wake: Boolean = false) {
            val look = SharedPrefsLayoutStore(context).loadAppearance()
            val km = context.getSystemService(android.app.KeyguardManager::class.java)
            val pm = context.getSystemService(android.os.PowerManager::class.java)
            val locked = km?.isKeyguardLocked == true || pm?.isInteractive == false
            if (!Standby.shouldShow(look.standby, DockSignalsReader.charging(context), locked)) return
            runCatching { context.startActivity(intent(context, wake = wake)) }
        }
    }
}
