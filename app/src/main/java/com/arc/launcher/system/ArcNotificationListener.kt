package com.arc.launcher.system

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.arc.launcher.data.NotificationBadges
import com.arc.launcher.data.NotificationSummary
import com.arc.launcher.data.NotificationTally

/**
 * Opt-in listener used only to count active notifications per app for icon badges.
 * Arc keeps no notification content: only package names and counts.
 */
class ArcNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() { refresh(); publishTally(this) }
    override fun onListenerDisconnected() = NotificationBadges.clear()
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
        if (sbn != null) tally(sbn)
    }

    /** Counts a new notification for the drawer's "Most notifications" list. Updates to one already shown don't count. */
    private fun tally(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || sbn.packageName == packageName) return
        val day = java.time.LocalDate.now().toEpochDay()
        synchronized(seen) {
            if (!seen.add("$day|${sbn.key}")) return
            if (seen.size > 2_000) seen.clear()
        }
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val log = NotificationTally.record(NotificationTally.decode(prefs.getString(KEY, null)), sbn.packageName, day)
        prefs.edit().putString(KEY, NotificationTally.encode(log)).apply()
        NotificationTally.publish(NotificationTally.week(log, day))
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        NotificationBadges.publish(active.map { summarize(it) })
    }

    companion object {
        private const val PREFS = "notify_tally"
        private const val KEY = "log"
        private val seen = HashSet<String>()

        /** Loads the saved tally (also used at app start, before the listener connects). */
        fun publishTally(context: Context) {
            val log = NotificationTally.decode(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
            NotificationTally.publish(NotificationTally.week(log, java.time.LocalDate.now().toEpochDay()))
        }

        fun summarize(sbn: StatusBarNotification) = NotificationSummary(
            packageName = sbn.packageName,
            isGroupSummary = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            isOngoing = sbn.isOngoing,
        )

        fun isEnabled(context: Context): Boolean =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        fun component(context: Context) = ComponentName(context, ArcNotificationListener::class.java)
    }
}
