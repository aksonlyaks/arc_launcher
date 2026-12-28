package com.arc.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Optional service for the gestures that need it: lock screen, recents and the notification shade. While on,
 * it also tells edge lighting which app came to the front a little sooner (its package name only). It reads
 * no screen content. Edge lighting and the notch work without it, since many payment apps refuse to run
 * while any accessibility service from outside the Play Store is on.
 */
class ArcAccessibilityService : AccessibilityService() {
    private val sorter by lazy { FrontApp.Sorter(this) }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val next = sorter.sort(pkg, event.className) ?: return
        FrontApp.set(next.ifEmpty { null }, fromService = true)
    }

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
