package com.arc.launcher.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build

/** Result of trying to run a system gesture action. */
enum class ActionResult { DONE, NEEDS_ACCESSIBILITY, UNSUPPORTED }

object SystemActions {

    fun openNotifications(context: Context): ActionResult =
        if (expandStatusBar(context, "expandNotificationsPanel")) ActionResult.DONE
        else global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)

    fun openQuickSettings(context: Context): ActionResult =
        if (expandStatusBar(context, "expandSettingsPanel")) ActionResult.DONE
        else global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)

    fun lockScreen(): ActionResult =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) ActionResult.UNSUPPORTED
        else global(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)

    fun recents(): ActionResult = global(AccessibilityService.GLOBAL_ACTION_RECENTS)

    private fun global(action: Int): ActionResult =
        if (ArcAccessibilityService.global(action)) ActionResult.DONE else ActionResult.NEEDS_ACCESSIBILITY

    /** StatusBarManager.expand* is hidden API but works on most devices with EXPAND_STATUS_BAR. */
    @SuppressLint("WrongConstant")
    private fun expandStatusBar(context: Context, method: String): Boolean = runCatching {
        val sbm = context.getSystemService("statusbar") ?: return false
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(sbm)
        true
    }.getOrDefault(false)
}
