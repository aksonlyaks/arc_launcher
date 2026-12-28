package com.arc.launcher.system

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import com.arc.launcher.data.BlockAction
import com.arc.launcher.data.BlockedCall
import com.arc.launcher.data.CallBlock
import com.arc.launcher.data.CallRules
import com.arc.launcher.data.Countries
import com.arc.launcher.data.Verdict

/** Call blocker settings and log, kept on the phone only. */
class CallBlockStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("arc_calls", Context.MODE_PRIVATE)

    fun load(): CallBlock = CallBlock(
        enabled = prefs.getBoolean("on", false),
        home = prefs.getString("home", null) ?: homeCode(app),
        rules = CallRules.decodeRules(prefs.getString("rules", null)),
        blockHidden = prefs.getBoolean("hidden", false),
        allowContacts = prefs.getBoolean("contacts", true),
        blockInternational = prefs.getBoolean("intl", false),
        blockStrangers = prefs.getBoolean("strangers", false),
        allow = prefs.getString("allow", null).orEmpty().split('\n').filter { it.isNotBlank() }.toSet(),
        notify = prefs.getBoolean("notify", true),
        labelBlock = prefs.getBoolean("label", false),
        labelAction = BlockAction.of(prefs.getString("label_action", "S") ?: "S"),
        labelWords = prefs.getString("label_words", null).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
        labelLearn = prefs.getBoolean("label_learn", true),
    )

    fun save(c: CallBlock) {
        prefs.edit()
            .putBoolean("on", c.enabled).putString("home", c.home)
            .putString("rules", CallRules.encodeRules(c.rules))
            .putBoolean("hidden", c.blockHidden).putBoolean("contacts", c.allowContacts)
            .putBoolean("intl", c.blockInternational).putBoolean("strangers", c.blockStrangers)
            .putString("allow", c.allow.sorted().joinToString("\n")).putBoolean("notify", c.notify)
            .putBoolean("label", c.labelBlock).putString("label_action", c.labelAction.code)
            .putString("label_words", c.labelWords.joinToString(","))
            .putBoolean("label_learn", c.labelLearn)
            .apply()
    }

    fun log(): List<BlockedCall> = prefs.getString("log", null).orEmpty().lines().mapNotNull { BlockedCall.decode(it) }

    fun record(call: BlockedCall) {
        val kept = (listOf(call) + log()).take(MAX_LOG)
        prefs.edit().putString("log", kept.joinToString("\n") { it.encode() }).commit()
    }

    fun clearLog() { prefs.edit().remove("log").apply() }

    /** The last caller names the network sent, newest first. Kept on the phone only. */
    fun names(): List<com.arc.launcher.data.SeenName> =
        prefs.getString("names", null).orEmpty().lines().mapNotNull { com.arc.launcher.data.SeenName.decode(it) }

    fun recordName(seen: com.arc.launcher.data.SeenName) {
        val kept = (listOf(seen) + names()).take(MAX_NAMES)
        prefs.edit().putString("names", kept.joinToString("\n") { it.encode() }).commit()
    }

    fun clearNames() { prefs.edit().remove("names").apply() }

    companion object {
        const val MAX_LOG = 200
        const val MAX_NAMES = 20

        /** The phone's own calling code, from the SIM, then the network, then India. */
        fun homeCode(context: Context): String {
            val tm = context.getSystemService(TelephonyManager::class.java)
            return Countries.codeForIso(tm?.simCountryIso?.takeIf { it.isNotBlank() })
                ?: Countries.codeForIso(tm?.networkCountryIso?.takeIf { it.isNotBlank() })
                ?: "91"
        }
    }
}

object CallScreening {
    /** Call screening needs Android 10. */
    val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun held(context: Context): Boolean {
        if (!supported) return false
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    /** The system prompt that lets Arc screen calls, or null when it can't be asked for. */
    fun request(context: Context): Intent? {
        if (!supported) return null
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        if (!rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) return null
        return rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
    }

    /** Whether a number is saved in contacts. Needs contacts permission; without it nobody counts as a contact. */
    fun isContact(context: Context, raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(raw))
        return runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
                ?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
    }

    /** When the screening service last stopped a call (the notification backup skips calls it already handled). */
    @Volatile var lastVerdictAt = 0L

    /** Decides on one incoming call, and logs it when it's stopped. */
    fun screen(context: Context, raw: String?, hidden: Boolean, now: Long = System.currentTimeMillis(), name: String? = null): Verdict? {
        val store = CallBlockStore(context)
        val cfg = store.load()
        if (!cfg.enabled) return null
        val shown = if (hidden) "Hidden number" else CallRules.normalize(raw, cfg.home)?.let { "+$it" } ?: raw.orEmpty()
        if (!name.isNullOrBlank()) store.recordName(com.arc.launcher.data.SeenName(shown, name.trim(), now))
        val contact = !hidden && (cfg.allowContacts || cfg.blockStrangers) && isContact(context, raw)
        val verdict = CallRules.judge(cfg, raw, hidden, contact, name) ?: return null
        lastVerdictAt = now
        val call = BlockedCall(shown, verdict.reason, now, verdict.action)
        store.record(call)
        val num = if (hidden) null else CallRules.normalize(raw, cfg.home)
        if (num != null && cfg.labelLearn && verdict.reason.startsWith("Network label")) store.save(CallRules.learn(cfg, num, verdict.action))
        if (cfg.notify) runCatching { BlockNotifier.post(context, call, if (hidden) null else CallRules.normalize(raw, cfg.home)) }
        return verdict
    }
}

/** Android hands every incoming call here first once Arc holds the call-screening role. */
@RequiresApi(Build.VERSION_CODES.Q)
class ArcCallScreener : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val answer = CallResponse.Builder()
        if (details.callDirection == Call.Details.DIRECTION_INCOMING) {
            val hidden = details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED || details.handle == null
            // The caller name the network sent (CNAP), where it's allowed to be shown.
            val name = details.callerDisplayName?.takeIf { details.callerDisplayNamePresentation == TelecomManager.PRESENTATION_ALLOWED }
            val verdict = runCatching { CallScreening.screen(this, details.handle?.schemeSpecificPart, hidden, name = name) }.getOrNull()
            when (verdict?.action) {
                BlockAction.REJECT -> answer.setDisallowCall(true).setRejectCall(true).setSkipNotification(true)
                BlockAction.SILENCE -> answer.setSilenceCall(true)
                null -> Unit
            }
        }
        respondToCall(details, answer.build())
    }
}

/** Tells the user about each stopped call instead of blocking in silence, with Unblock and Call back. */
object BlockNotifier {
    const val CHANNEL = "arc_blocked_calls"
    const val ACTION_UNBLOCK = "com.arc.launcher.UNBLOCK_CALLER"
    const val EXTRA_NUMBER = "number"
    const val EXTRA_ID = "id"

    fun idFor(number: String?) = 0x0CA11000 + ((number ?: "hidden").hashCode() and 0xFFF)

    fun post(context: Context, call: BlockedCall, number: String?) {
        val nm = context.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL, "Blocked calls", android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "A note each time Arc's call blocker stops or silences a call"
                    setSound(null, null)
                }
            )
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val id = idFor(number)
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        val title = if (call.action == BlockAction.SILENCE) "Silenced call from ${call.number}" else "Blocked call from ${call.number}"
        val b = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) android.app.Notification.Builder(context, CHANNEL)
                 else @Suppress("DEPRECATION") android.app.Notification.Builder(context))
            .setSmallIcon(android.R.drawable.sym_call_missed)
            .setContentTitle(title)
            .setContentText(call.reason)
            .setWhen(call.at).setShowWhen(true)
            .setAutoCancel(true)
            .setCategory(android.app.Notification.CATEGORY_CALL)
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            b.setContentIntent(android.app.PendingIntent.getActivity(context, id, it, flags))
        }
        if (number != null) {
            val unblock = Intent(ACTION_UNBLOCK).setClass(context, UnblockReceiver::class.java)
                .putExtra(EXTRA_NUMBER, number).putExtra(EXTRA_ID, id)
            b.addAction(android.app.Notification.Action.Builder(null, "Unblock", android.app.PendingIntent.getBroadcast(context, id, unblock, flags)).build())
            val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+$number"))
            b.addAction(android.app.Notification.Action.Builder(null, "Call back", android.app.PendingIntent.getActivity(context, id + 1, dial, flags)).build())
        }
        nm.notify(id, b.build())
    }
}

/** "Unblock" on a blocked-call notification: that number always rings from now on. */
class UnblockReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val number = intent.getStringExtra(BlockNotifier.EXTRA_NUMBER) ?: return
        val store = CallBlockStore(context)
        store.save(store.load().let { it.copy(allow = it.allow + number) })
        context.getSystemService(android.app.NotificationManager::class.java)
            ?.cancel(intent.getIntExtra(BlockNotifier.EXTRA_ID, BlockNotifier.idFor(number)))
        android.widget.Toast.makeText(context, "+$number will ring from now on", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** Incoming calls from the phone's call log, newest first. Null without call log permission. */
object RecentCallLog {
    fun load(context: Context, days: Int = 14, now: Long = System.currentTimeMillis()): List<com.arc.launcher.data.RecentCall>? {
        if (context.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return null
        val c = android.provider.CallLog.Calls.CONTENT_URI
        val since = now - days * 86_400_000L
        val types = listOf(
            android.provider.CallLog.Calls.INCOMING_TYPE, android.provider.CallLog.Calls.MISSED_TYPE,
            android.provider.CallLog.Calls.REJECTED_TYPE, android.provider.CallLog.Calls.BLOCKED_TYPE,
        ).joinToString(",")
        return runCatching {
            context.contentResolver.query(
                c,
                arrayOf(android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DATE, android.provider.CallLog.Calls.CACHED_NAME),
                "${android.provider.CallLog.Calls.DATE} >= ? AND ${android.provider.CallLog.Calls.TYPE} IN ($types)",
                arrayOf(since.toString()),
                "${android.provider.CallLog.Calls.DATE} DESC",
            )?.use { cur ->
                // The Phone app also saves caller-ID and spam names here, so a name alone doesn't make a contact.
                val canContacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                val known = HashMap<String, Boolean>()
                buildList {
                    while (cur.moveToNext() && size < 500) {
                        val n = cur.getString(0) ?: continue
                        if (n.isBlank()) continue
                        val name = cur.getString(2)?.takeIf { it.isNotBlank() }
                        val contact = when {
                            name == null -> false
                            com.arc.launcher.data.CallRules.spamLabel(name) != null -> false
                            canContacts -> known.getOrPut(n) { CallScreening.isContact(context, n) }
                            else -> true
                        }
                        add(com.arc.launcher.data.RecentCall(n, cur.getLong(1), contact, name))
                    }
                }
            } ?: emptyList()
        }.getOrNull()
    }
}


/**
 * Backup for phones that don't pass the network's caller name to screening apps: watches the Phone app's
 * incoming-call notification and, when it shows a spam label, presses its Decline button (Block) or mutes the
 * ringer until the call ends (Silence).
 */
object CallNotificationGuard {
    private val handled = LinkedHashSet<String>()
    private var mutedKey: String? = null

    fun onIncoming(context: Context, key: String, shownName: String, text: String, rawNumber: String?, decline: (() -> Unit)?) {
        val store = CallBlockStore(context)
        val cfg = store.load()
        if (!cfg.enabled || !cfg.labelBlock) return
        val now = System.currentTimeMillis()
        if (now - CallScreening.lastVerdictAt < 15_000) return
        val label = CallRules.spamLabel("$shownName $text", cfg.labelWords) ?: return
        if (!handled.add(key)) return
        if (handled.size > 50) handled.remove(handled.first())
        val num = CallRules.normalize(rawNumber, cfg.home)
        if (num != null && (num in cfg.allow || CallRules.isProtected(num, cfg.home))) return
        if (num != null && cfg.allowContacts && CallScreening.isContact(context, rawNumber)) return
        val action = if (cfg.labelAction == BlockAction.REJECT && decline != null) BlockAction.REJECT else BlockAction.SILENCE
        if (action == BlockAction.REJECT) runCatching { decline!!.invoke() } else mute(context, key)
        val call = BlockedCall(num?.let { "+$it" } ?: CallRules.cleanName(shownName), "Network label: ${CallRules.cleanName(shownName)} ($label)", now, action)
        store.record(call)
        if (num != null && cfg.labelLearn) store.save(CallRules.learn(cfg, num, cfg.labelAction))
        if (cfg.notify) runCatching { BlockNotifier.post(context, call, num) }
    }

    private fun mute(context: Context, key: String) {
        val am = context.getSystemService(android.media.AudioManager::class.java) ?: return
        if (runCatching { am.adjustStreamVolume(android.media.AudioManager.STREAM_RING, android.media.AudioManager.ADJUST_MUTE, 0) }.isSuccess) mutedKey = key
    }

    /** The call notification went away: ringing is over, so the ringer comes back. */
    fun onRemoved(context: Context, key: String) {
        if (mutedKey != key) return
        mutedKey = null
        runCatching {
            context.getSystemService(android.media.AudioManager::class.java)
                ?.adjustStreamVolume(android.media.AudioManager.STREAM_RING, android.media.AudioManager.ADJUST_UNMUTE, 0)
        }
    }

    /** The caller's number from a call notification, when the Phone app includes it. */
    fun number(n: android.app.Notification): String? {
        val x = n.extras
        val uris = buildList {
            if (Build.VERSION.SDK_INT >= 31) runCatching {
                @Suppress("DEPRECATION") (x.getParcelable<android.app.Person>(android.app.Notification.EXTRA_CALL_PERSON))?.uri?.let { add(it) }
            }
            if (Build.VERSION.SDK_INT >= 28) runCatching {
                @Suppress("DEPRECATION") x.getParcelableArrayList<android.app.Person>(android.app.Notification.EXTRA_PEOPLE_LIST)?.forEach { p -> p.uri?.let { add(it) } }
            }
            x.getStringArray(android.app.Notification.EXTRA_PEOPLE)?.let { addAll(it) }
        }
        uris.firstOrNull { it.startsWith("tel:") }?.let { return Uri.decode(it.removePrefix("tel:")) }
        val text = listOf(android.app.Notification.EXTRA_TEXT, android.app.Notification.EXTRA_SUB_TEXT, android.app.Notification.EXTRA_TITLE)
            .joinToString(" ") { x.getCharSequence(it)?.toString().orEmpty() }
        return Regex("""\+?\d[\d \-]{8,}\d""").find(text)?.value
    }
}
