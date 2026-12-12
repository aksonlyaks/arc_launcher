package com.arc.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Opt-in service: runs global actions (lock screen, recents, notifications) and, for edge lighting, notes
 * which app came to the front (its package name only). It reads no screen content.
 */
class ArcAccessibilityService : AccessibilityService() {
    private var glow: EdgeGlow? = null
    private var edge = com.arc.launcher.data.EdgeLight()
    private var front: String? = null
    private val prefs by lazy { getSharedPreferences("home_layout", MODE_PRIVATE) }
    private val launchable = HashMap<String, Boolean>()
    /** The Home app in use (and Arc). Only the default one: Settings also offers a fallback Home screen. */
    private val homes: Set<String>
        get() = setOfNotNull(
            packageManager.resolveActivity(
                android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME),
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
            )?.activityInfo?.packageName,
            packageName,
        )
    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key.startsWith("look_edge")) {
            readEdge()
            if (!edge.enabled) glow?.hide()
        }
    }

    private fun readEdge() {
        edge = com.arc.launcher.data.EdgeLight.decode(
            com.arc.launcher.data.EdgeLight.KEYS.associateWith { prefs.getString("look_$it", null) },
        )
    }

    override fun onServiceConnected() {
        instance = this
        glow = EdgeGlow(this)
        readEdge()
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }
    override fun onUnbind(intent: android.content.Intent?): Boolean { cleanup(); return super.onUnbind(intent) }
    override fun onDestroy() { cleanup(); super.onDestroy() }

    private fun cleanup() {
        instance = null
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) }
        glow?.hide()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val next = when {
            // Home screen: no glow. Only when Home's own screen comes up: its menus, dialogs and the window
            // closing behind a just-opened app also send events, and must not switch the glow off.
            pkg in homes -> if (isActivity(pkg, event.className)) null else return
            isApp(pkg) -> pkg
            else -> return // keyboard, notification shade, system dialogs: keep things as they are
        }
        if (next == front) return
        front = next
        if (edge.enabled) glow?.onApp(next, edge)
    }

    private fun isActivity(pkg: String, cls: CharSequence?): Boolean = cls != null && runCatching {
        packageManager.getActivityInfo(ComponentName(pkg, cls.toString()), 0); true
    }.getOrDefault(false)

    /** Apps with a launcher icon count; system overlays and keyboards don't. */
    private fun isApp(pkg: String) = launchable.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null }

    override fun onInterrupt() = Unit

    companion object {
        @Volatile var instance: ArcAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val me = ComponentName(context, ArcAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return enabled.split(':').any { it.equals(me, ignoreCase = true) }
        }

        /** Runs [action] (an AccessibilityService.GLOBAL_ACTION_*). False if the service isn't running. */
        fun global(action: Int): Boolean = instance?.performGlobalAction(action) ?: false
    }
}
