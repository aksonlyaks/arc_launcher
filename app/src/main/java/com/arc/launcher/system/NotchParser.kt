package com.arc.launcher.system

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import com.arc.launcher.data.AlertItem
import com.arc.launcher.data.CallItem
import com.arc.launcher.data.MusicItem
import com.arc.launcher.data.NotchAct
import com.arc.launcher.data.NotchItem
import com.arc.launcher.data.TimerItem

/**
 * Turns a notification into something the dynamic notch shows. Only what's shown is read (a caller's name and
 * photo, a song's title, a sender's name); nothing is saved or sent anywhere.
 */
object NotchParser {
    /** A lasting item (call, music, timer) for this notification, or null. */
    fun lasting(context: Context, key: String, pkg: String, n: Notification, postTime: Long): NotchItem? =
        call(context, key, pkg, n, postTime) ?: music(context, key, pkg, n) ?: timer(key, pkg, n, appLabel(context, pkg))

    // ---- Calls -------------------------------------------------------------------------------------------

    private const val CALL_TYPE_INCOMING = 1
    private val ANSWER = Regex("answer|accept|pick up", RegexOption.IGNORE_CASE)
    private val DECLINE = Regex("decline|reject|dismiss|ignore", RegexOption.IGNORE_CASE)
    private val HANG_UP = Regex("hang ?up|end( call)?$|end call", RegexOption.IGNORE_CASE)
    private val SPEAKER = Regex("speaker", RegexOption.IGNORE_CASE)

    fun call(context: Context, key: String, pkg: String, n: Notification, postTime: Long): CallItem? {
        val x = n.extras
        val styled = Build.VERSION.SDK_INT >= 31 && x.containsKey(Notification.EXTRA_CALL_TYPE)
        if (n.category != Notification.CATEGORY_CALL && !styled) return null
        val person: Person? = if (Build.VERSION.SDK_INT >= 31) parcel(x, Notification.EXTRA_CALL_PERSON) else null
        val name = person?.name?.toString()?.takeIf { it.isNotBlank() }
            ?: x.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: "Call"
        fun styledIntent(k: String): PendingIntent? = if (Build.VERSION.SDK_INT >= 31) parcel(x, k) else null
        val answer = (if (Build.VERSION.SDK_INT >= 31) styledIntent(Notification.EXTRA_ANSWER_INTENT) else null) ?: action(n, ANSWER)
        val decline = (if (Build.VERSION.SDK_INT >= 31) styledIntent(Notification.EXTRA_DECLINE_INTENT) else null) ?: action(n, DECLINE)
        val hangUp = (if (Build.VERSION.SDK_INT >= 31) styledIntent(Notification.EXTRA_HANG_UP_INTENT) else null) ?: action(n, HANG_UP)
        val type = if (styled) x.getInt(Notification.EXTRA_CALL_TYPE) else 0
        val incoming = type == CALL_TYPE_INCOMING || (type == 0 && answer != null)
        val started = when {
            incoming -> 0L
            n.`when` > 0 && x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) -> n.`when`
            else -> postTime
        }
        val photoIcon = (if (Build.VERSION.SDK_INT >= 31) person?.icon else null) ?: n.getLargeIcon()
        return CallItem(
            key, pkg, name, bitmap(context, photoIcon, 96), incoming, started,
            answer = send(answer), decline = send(decline ?: hangUp), hangUp = send(hangUp ?: decline),
            speaker = send(action(n, SPEAKER)), open = send(n.contentIntent),
        )
    }

    // ---- Music -------------------------------------------------------------------------------------------

    fun music(context: Context, key: String, pkg: String, n: Notification): MusicItem? {
        val token: MediaSession.Token = parcel(n.extras, Notification.EXTRA_MEDIA_SESSION) ?: return null
        val c = runCatching { MediaController(context, token) }.getOrNull() ?: return null
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return null
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: bitmap(context, n.getLargeIcon(), 160)
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        val t = c.transportControls
        return MusicItem(
            key, pkg, title, artist, art?.let { scaled(it, 160) }, playing,
            playPause = { if (c.playbackState?.state == PlaybackState.STATE_PLAYING) t.pause() else t.play() },
            next = { t.skipToNext() }, previous = { t.skipToPrevious() },
            open = send(n.contentIntent),
        )
    }

    // ---- Timers ------------------------------------------------------------------------------------------

    fun timer(key: String, pkg: String, n: Notification, appLabel: String): TimerItem? {
        val x = n.extras
        if (!x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || n.`when` <= 0) return null
        if (n.category == Notification.CATEGORY_CALL || x.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null
        val label = x.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() } ?: appLabel
        val countDown = Build.VERSION.SDK_INT >= 24 && x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN)
        return TimerItem(key, pkg, label, n.`when`, countDown, send(n.contentIntent))
    }

    // ---- Notifications that pop out ----------------------------------------------------------------------

    /** A pop-out for a new notification: its app and title (the sender) only. Null for ones that shouldn't pop. */
    fun alert(context: Context, key: String, pkg: String, n: Notification, ongoing: Boolean): AlertItem? {
        if (ongoing || pkg == context.packageName) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        if (n.category == Notification.CATEGORY_CALL || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return null
        if (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) return null
        val title = n.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: return null
        val icon = runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(72, 72) }.getOrNull()
        return AlertItem(key, pkg, title, icon, send(n.contentIntent))
    }

    // ---- Helpers -----------------------------------------------------------------------------------------

    private fun action(n: Notification, words: Regex): PendingIntent? =
        n.actions?.firstOrNull { it.title?.let { t -> words.containsMatchIn(t) } == true }?.actionIntent

    private fun send(p: PendingIntent?): NotchAct = p?.let { { runCatching { it.send() }; Unit } }

    @Suppress("DEPRECATION")
    private inline fun <reified T : android.os.Parcelable> parcel(b: android.os.Bundle, k: String): T? =
        runCatching { if (Build.VERSION.SDK_INT >= 33) b.getParcelable(k, T::class.java) else b.getParcelable<T>(k) }.getOrNull()

    private fun bitmap(context: Context, icon: Icon?, size: Int): Bitmap? =
        icon?.let { runCatching { it.loadDrawable(context)?.toBitmap(size, size) }.getOrNull() }

    private fun scaled(b: Bitmap, max: Int): Bitmap =
        if (b.width <= max && b.height <= max) b else Bitmap.createScaledBitmap(b, max, max * b.height / b.width.coerceAtLeast(1), true)

    private fun appLabel(context: Context, pkg: String) = runCatching {
        context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault("Timer")
}
