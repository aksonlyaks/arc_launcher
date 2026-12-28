package com.arc.launcher.system

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.arc.launcher.data.ClipBus
import com.arc.launcher.data.ClipHistory

/** Saves copied text into [ClipBus]. Items the source app marks sensitive (passwords) are skipped. */
object ClipCapture {
    private const val PREFS = "clip_history"
    private var ready = false

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        ClipBus.load(ClipHistory.decode(prefs.getString("items", null)))
        ClipBus.save = { prefs.edit().putString("items", ClipHistory.encode(it)).apply() }
    }

    fun capture(ctx: Context) {
        init(ctx.applicationContext)
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        val desc = clip.description
        if (isSensitive(desc)) return
        val text = runCatching { clip.getItemAt(0)?.coerceToText(ctx)?.toString() }.getOrNull() ?: return
        ClipBus.update { ClipHistory.add(it, text, System.currentTimeMillis()) }
    }

    fun isSensitive(desc: ClipDescription?): Boolean {
        val extras = desc?.extras ?: return false
        return extras.getBoolean("android.content.extra.IS_SENSITIVE") ||
            (Build.VERSION.SDK_INT >= 33 && extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
    }

    /** Copies [text]; marked sensitive when it's a one-time code so the keyboard doesn't preview it. */
    fun copy(ctx: Context, text: String, sensitive: Boolean = false) {
        val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
        val clip = android.content.ClipData.newPlainText("Arc", text)
        if (sensitive) clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        runCatching { cm.setPrimaryClip(clip) }
    }
}
