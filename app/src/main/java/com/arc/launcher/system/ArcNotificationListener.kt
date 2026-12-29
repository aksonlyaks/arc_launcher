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
 * Opt-in listener. It counts active notifications per app for icon badges and, when the dynamic notch is on,
 * passes calls, music, timers and new-notification titles to it for display. Arc keeps no notification
 * content: only package names and counts are saved, and nothing is sent anywhere.
 */
class ArcNotificationListener : NotificationListenerService() {
    private val prefs by lazy { getSharedPreferences("home_layout", MODE_PRIVATE) }
    private val notchOn get() = prefs.getString("look_notch_on", null) == "true"
    private val popped = LinkedHashSet<String>()
    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "look_notch_on") { com.arc.launcher.data.NotchBus.clear(); if (notchOn) loadNotch() }
    }

    private var overlays: OverlayHost? = null
    /** Standby: opens when the charger goes in, or the screen comes on while charging and locked. */
    private val power = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: android.content.Intent) {
            com.arc.launcher.cover.StandbyActivity.maybeStart(c, wake = i.action == android.content.Intent.ACTION_POWER_CONNECTED)
        }
    }

    override fun onListenerConnected() {
        instance = this
        refresh(); publishTally(this)
        overlays?.destroy()
        overlays = OverlayHost(this).also { it.start() }
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        if (notchOn) loadNotch()
        runCatching { EqEngine.start(applicationContext) }
        runCatching { unregisterReceiver(power) }
        androidx.core.content.ContextCompat.registerReceiver(
            this, power,
            android.content.IntentFilter().apply { addAction(android.content.Intent.ACTION_POWER_CONNECTED); addAction(android.content.Intent.ACTION_SCREEN_ON) },
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
        )
    }
    override fun onListenerDisconnected() {
        instance = null
        com.arc.launcher.data.NoticeBus.cards.value = emptyList()
        overlays?.destroy(); overlays = null
        NotificationBadges.clear()
        com.arc.launcher.data.NotchBus.clear()
        runCatching { prefs.unregisterOnSharedPreferenceChangeListener(prefsListener) }
        runCatching { unregisterReceiver(power) }
    }
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
        if (sbn != null) { tally(sbn); notch(sbn, isNew = true); cards(sbn); guard(sbn); nav(sbn) }
    }

    /** Turn-by-turn steps for StandBy's split view. */
    private fun nav(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (sbn.packageName !in com.arc.launcher.data.NavBus.APPS || !(sbn.isOngoing || n.category == Notification.CATEGORY_NAVIGATION)) return
        val x = n.extras
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val arrow: android.graphics.Bitmap? = runCatching {
            val d = n.getLargeIcon()?.loadDrawable(this) ?: return@runCatching null
            val b = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 96, 96); d.draw(android.graphics.Canvas(b)); b
        }.getOrNull()
        com.arc.launcher.data.NavBus.nav.value = com.arc.launcher.data.NavInfo(
            sbn.key, sbn.packageName, title, text, x.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(), arrow,
        )
    }

    /** Spam-labelled calls the screening service didn't get a name for. */
    private fun guard(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (n.category != Notification.CATEGORY_CALL && !(android.os.Build.VERSION.SDK_INT >= 31 && n.extras.containsKey(Notification.EXTRA_CALL_TYPE))) return
        val call = runCatching { NotchParser.call(this, sbn.key, sbn.packageName, n, sbn.postTime) }.getOrNull() ?: return
        if (!call.incoming) return
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        runCatching { CallNotificationGuard.onIncoming(this, sbn.key, call.name, text, CallNotificationGuard.number(n), call.decline) }
    }

    /** One-time codes and delivery updates for the "Codes & deliveries" widget; a new code also shows in the notch. */
    private fun cards(sbn: StatusBarNotification) {
        val code = runCatching { SmartCardsFeed.onPosted(this, sbn) }.getOrNull() ?: return
        if (!notchOn) return
        com.arc.launcher.data.NotchBus.flash(
            com.arc.launcher.data.AlertItem(
                key = "otp|${sbn.key}", pkg = sbn.packageName, title = "Code ${code.code} · tap to copy",
                open = { ClipCapture.copy(this, code.code, sensitive = true) },
            ),
            ms = 8_000,
        )
    }

    /** The notch's calls, music and timers from what's already showing. */
    private fun loadNotch() = runCatching { activeNotifications }.getOrNull()?.forEach { notch(it, isNew = false) }

    private fun notch(sbn: StatusBarNotification, isNew: Boolean) {
        if (!notchOn) return
        val bus = com.arc.launcher.data.NotchBus
        val n = sbn.notification
        val item = runCatching { NotchParser.lasting(this, sbn.key, sbn.packageName, n, sbn.postTime) }.getOrNull()
        if (item != null) { bus.put(item); return }
        bus.remove(sbn.key)
        if (!isNew || n.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0 && sbn.key in popped) return
        // Pop out only for notifications that make a sound or show a banner, once per message.
        val ranking = Ranking()
        val loud = runCatching { currentRanking.getRanking(sbn.key, ranking) && ranking.importance >= android.app.NotificationManager.IMPORTANCE_DEFAULT }
            .getOrDefault(true)
        if (!loud) return
        val id = "${sbn.key}|${n.`when`}|${n.extras.getCharSequence(Notification.EXTRA_TEXT)?.hashCode()}"
        if (!popped.add(id)) return
        popped.add(sbn.key)
        if (popped.size > 300) popped.remove(popped.first())
        NotchParser.alert(this, sbn.key, sbn.packageName, n, sbn.isOngoing)?.let { bus.flash(it) }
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
    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refresh()
        sbn?.let { com.arc.launcher.data.NotchBus.remove(it.key); CallNotificationGuard.onRemoved(this, it.key)
            if (com.arc.launcher.data.NavBus.nav.value?.key == it.key) com.arc.launcher.data.NavBus.nav.value = null }
    }

    private fun refresh() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        NotificationBadges.publish(active.map { summarize(it) })
        runCatching { notices(active) }
    }

    /** Readable notifications for StandBy's cards; keeps each one's tap action. */
    private fun notices(active: Array<StatusBarNotification>) {
        val pm = packageManager
        val labels = HashMap<String, String>()
        val raw = active.map { sbn ->
            val n = sbn.notification
            val ex = n.extras
            val app = labels.getOrPut(sbn.packageName) { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault(sbn.packageName) }
            com.arc.launcher.data.NoticeRaw(
                sbn.key, sbn.packageName, app,
                ex.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
                (ex.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(android.app.Notification.EXTRA_TEXT))?.toString(),
                sbn.postTime, sbn.isOngoing, (n.flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0, sbn.isClearable,
                media = ex.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION),
            )
        }
        val cards = com.arc.launcher.data.Notices.cards(raw, packageName)
        val keep = cards.map { it.key }.toSet()
        synchronized(taps) {
            taps.clear()
            active.filter { it.key in keep }.forEach { sbn -> sbn.notification.contentIntent?.let { taps[sbn.key] = it } }
        }
        com.arc.launcher.data.NoticeBus.cards.value = cards
    }

    companion object {
        /** Tap actions of the notifications StandBy shows. */
        private val taps = HashMap<String, android.app.PendingIntent>()
        @Volatile private var instance: ArcNotificationListener? = null

        /** Opens a StandBy notification card's app. */
        fun open(key: String): Boolean = runCatching { synchronized(taps) { taps[key] }?.send(); true }.getOrDefault(false)
        /** Clears a notification (swiped away on StandBy). */
        fun dismiss(key: String) { runCatching { instance?.cancelNotification(key) } }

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
