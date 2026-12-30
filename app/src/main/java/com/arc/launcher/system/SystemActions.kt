package com.arc.launcher.system

import android.annotation.SuppressLint
import android.content.Context

/** Result of trying to run a system gesture action. */
enum class ActionResult { DONE, UNSUPPORTED }

object SystemActions {

    fun openNotifications(context: Context): ActionResult =
        if (expandStatusBar(context, "expandNotificationsPanel")) ActionResult.DONE else ActionResult.UNSUPPORTED

    fun openQuickSettings(context: Context): ActionResult =
        if (expandStatusBar(context, "expandSettingsPanel")) ActionResult.DONE else ActionResult.UNSUPPORTED

    /** StatusBarManager.expand* is hidden API but works on most devices with EXPAND_STATUS_BAR. */
    @SuppressLint("WrongConstant")
    private fun expandStatusBar(context: Context, method: String): Boolean = runCatching {
        val sbm = context.getSystemService("statusbar") ?: return false
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(sbm)
        true
    }.getOrDefault(false)
}
