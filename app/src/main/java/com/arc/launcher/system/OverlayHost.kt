package com.arc.launcher.system

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.data.PaymentApps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Which app is in front: its package, or null on the Home screen. Fed by the usage-access watcher, or straight
 * away by the accessibility service when that happens to be on.
 */
object FrontApp {
    private val _pkg = MutableStateFlow<String?>(null)
    val pkg: StateFlow<String?> = _pkg

    /** When the accessibility service last reported; the watcher stays quiet while it's fresh. */
    @Volatile var reportedByService = 0L
        private set

    fun set(pkg: String?, fromService: Boolean = false) {
        if (fromService) reportedByService = System.currentTimeMillis()
        _pkg.value = pkg
    }

    /** Sorts a window or activity that came to the front: an app, Home (null) or something to ignore. */
    class Sorter(private val context: Context) {
        private val launchable = HashMap<String, Boolean>()
        private val homes: Set<String>
            get() = setOfNotNull(
                context.packageManager.resolveActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
                )?.activityInfo?.packageName,
                context.packageName,
            )

        /** Null result: ignore (keyboard, shade, system dialog). Otherwise the new front app ("" for Home). */
        fun sort(pkg: String, cls: CharSequence?): String? = when {
            // Home: only when Home's own screen comes up, not its menus or a window closing behind an app.
            pkg in homes -> if (isActivity(pkg, cls)) "" else null
            isApp(pkg) -> pkg
            else -> null
        }

        private fun isActivity(pkg: String, cls: CharSequence?): Boolean = cls != null && runCatching {
            context.packageManager.getActivityInfo(ComponentName(pkg, cls.toString()), 0); true
        }.getOrDefault(false)

        /** Apps with a launcher icon count; system overlays and keyboards don't. */
        private fun isApp(pkg: String) = launchable.getOrPut(pkg) { context.packageManager.getLaunchIntentForPackage(pkg) != null }
    }
}

/**
 * Runs edge lighting and the dynamic notch from the notification listener, so neither needs the accessibility
 * service (payment apps refuse to run while one is on). Needs "display over other apps"; edge lighting also
 * needs usage access to know which app opened. Both hide while a payment or bank app is open.
 */
class OverlayHost(private val context: Context) {
    private val prefs = context.getSharedPreferences("home_layout", Context.MODE_PRIVATE)
    private val glow = EdgeGlow(context)
    private val notch = NotchOverlay(context)
    private val sorter = FrontApp.Sorter(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var edge = EdgeLight()
    private var notchSettings = NotchSettings()
    private var added = emptySet<String>()
    private var removed = emptySet<String>()
    private var watcher: Job? = null
    private var shownFor: String? = "-"

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key.startsWith("look_edge") || key.startsWith("look_notch") || key.startsWith("look_overlay")) read()
    }

    fun start() {
        read()
        prefs.registerOnSharedPreferenceChangeListener(listener)
        scope.launch { FrontApp.pkg.collect { onFront(it) } }
    }

    fun destroy() {
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        watcher?.cancel(); scope.cancel()
        glow.hide(); notch.destroy()
    }

    private fun read() {
        fun get(k: String) = prefs.getString("look_$k", null)
        edge = EdgeLight.decode(EdgeLight.KEYS.associateWith(::get))
        notchSettings = NotchSettings.decode(NotchSettings.KEYS.associateWith(::get))
        added = get("overlay_hide_add").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        removed = get("overlay_hide_remove").orEmpty().split(',').filter { it.isNotBlank() }.toSet()
        notch.update(notchSettings)
        if (!edge.enabled) glow.hide()
        shownFor = "-"
        onFront(FrontApp.pkg.value)
        val needWatch = edge.enabled || notchSettings.enabled
        if (needWatch && watcher == null) watcher = scope.launch { watch() }
        if (!needWatch) { watcher?.cancel(); watcher = null }
    }

    private fun onFront(pkg: String?) {
        if (pkg == shownFor) return
        shownFor = pkg
        val payment = pkg != null && PaymentApps.hidden(pkg, added, removed)
        notch.suppress(payment)
        if (payment) glow.hide() else if (edge.enabled) glow.onApp(pkg, edge)
    }

    /** Polls usage events for the app in front: twice a second with the screen on, never with it off. */
    private suspend fun watch() {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return
        val power = context.getSystemService(PowerManager::class.java)
        var since = System.currentTimeMillis() - 10_000
        while (scope.isActive) {
            if (power?.isInteractive == false) { delay(1_500); continue }
            // The accessibility service, when on, reports instantly; don't fight it.
            if (System.currentTimeMillis() - FrontApp.reportedByService < 5_000) { delay(1_000); continue }
            val now = System.currentTimeMillis()
            val next = withContext(Dispatchers.Default) { latest(usm, since, now) }
            since = now - 1_000
            if (next != null) FrontApp.set(next.ifEmpty { null })
            delay(500)
        }
    }

    /** The newest app or Home that came to the front between [from] and [to], sorted. */
    private fun latest(usm: UsageStatsManager, from: Long, to: Long): String? = runCatching {
        val events = usm.queryEvents(from, to)
        val e = UsageEvents.Event()
        var found: String? = null
        val resumed = if (Build.VERSION.SDK_INT >= 29) UsageEvents.Event.ACTIVITY_RESUMED else @Suppress("DEPRECATION") UsageEvents.Event.MOVE_TO_FOREGROUND
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == resumed) sorter.sort(e.packageName, e.className)?.let { found = it }
        }
        found
    }.getOrNull()

    companion object {
        val WINDOW_TYPE = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        /** The most opaque a window can be and still let taps through to the app below (Android 12+). */
        const val PASS_THROUGH_ALPHA = 0.8f
    }
}
