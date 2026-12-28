package com.arc.launcher.system

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import com.arc.launcher.data.OtpCode
import com.arc.launcher.data.OtpParser
import com.arc.launcher.data.ParcelBoard
import com.arc.launcher.data.ParcelParser
import com.arc.launcher.data.SmartCardsBus

/**
 * Feeds one-time codes and delivery updates from notifications into [SmartCardsBus].
 * Codes stay in memory only; deliveries keep just the item name, status and time.
 */
object SmartCardsFeed {
    private const val PREFS = "parcels"
    private var ready = false
    private val messageApps = setOf(
        "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging",
        "com.coloros.mms", "com.oplus.mms", "com.android.messaging", "com.truecaller", "com.whatsapp",
    )

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        SmartCardsBus.loadParcels(ParcelBoard.prune(ParcelBoard.decode(prefs.getString("list", null)), System.currentTimeMillis()))
        SmartCardsBus.saveParcels = { prefs.edit().putString("list", ParcelBoard.encode(it)).apply() }
    }

    /** Returns the code found, if any, so the notch can show it. */
    fun onPosted(ctx: Context, sbn: StatusBarNotification): OtpCode? {
        init(ctx.applicationContext)
        if (sbn.packageName == ctx.packageName || sbn.isOngoing) return null
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val now = System.currentTimeMillis()
        val pkg = sbn.packageName
        val isMessages = pkg in messageApps || n.category == Notification.CATEGORY_MESSAGE
        ParcelParser.parse(pkg, title, text, now, isMessages)?.let { SmartCardsBus.parcel(it, now) }
        val code = OtpParser.find("$title $text") ?: return null
        val from = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        return OtpCode(code, title.ifBlank { from }, pkg, now).also { SmartCardsBus.putOtp(it) }
    }
}
