package com.arc.launcher.system

import android.content.Context
import com.arc.launcher.data.StandbyScale

/** Saved size of StandBy's left clock, shared by StandBy (pinch) and Settings (slider). */
object StandbyScalePrefs {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("standby_state", Context.MODE_PRIVATE)
    fun get(ctx: Context) = StandbyScale.clamp(prefs(ctx).getFloat("left_scale", 1f))
    fun set(ctx: Context, v: Float) = prefs(ctx).edit().putFloat("left_scale", StandbyScale.clamp(v)).apply()
    /** Show notification text on StandBy's cards even while the phone is locked. */
    fun noticeText(ctx: Context) = prefs(ctx).getBoolean("notice_text", false)
    fun setNoticeText(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("notice_text", on).apply()
}
