package com.arc.launcher.data

/** Gestures recognised on empty home-screen space. */
enum class Gesture(val title: String) {
    SWIPE_UP("Swipe up"),
    SWIPE_DOWN("Swipe down"),
    DOUBLE_TAP("Double tap"),
    PINCH_IN("Pinch in"),
}

/** What a gesture does. [isSystem] actions are carried out by the Activity, the rest by the ViewModel. */
sealed class GestureAction(val code: String, val title: String, val isSystem: Boolean) {
    data object None : GestureAction("none", "Do nothing", false)
    data object OpenDrawer : GestureAction("drawer", "Open app drawer", false)
    data object OpenSearch : GestureAction("search", "Search apps", false)
    data object LauncherSettings : GestureAction("settings", "Launcher settings", false)
    data object Notifications : GestureAction("notifications", "Open notifications", true)
    data object QuickSettings : GestureAction("quick_settings", "Open quick settings", true)
    data object LockScreen : GestureAction("lock", "Lock screen", true)
    data object RecentApps : GestureAction("recents", "Recent apps", true)
    data class LaunchApp(val appKey: String) : GestureAction("app:$appKey", "Open app", true)

    /** Needs Arc's accessibility service (lock, recents). */
    val needsAccessibility: Boolean get() = this == LockScreen || this == RecentApps

    companion object {
        val fixed: List<GestureAction> by lazy {
            listOf(None, OpenDrawer, OpenSearch, Notifications, QuickSettings, LockScreen, RecentApps, LauncherSettings)
        }

        fun decode(code: String?): GestureAction? = when {
            code == null -> null
            code.startsWith("app:") -> code.removePrefix("app:").takeIf { it.contains('/') }?.let { LaunchApp(it) }
            else -> fixed.firstOrNull { it.code == code }
        }
    }
}

/** Gesture → action bindings. Immutable. */
data class GestureConfig(val bindings: Map<Gesture, GestureAction> = DEFAULTS) {
    operator fun get(g: Gesture): GestureAction = bindings[g] ?: DEFAULTS.getValue(g)

    fun with(g: Gesture, action: GestureAction) = copy(bindings = bindings + (g to action))

    /** Resets "open app" bindings whose app was uninstalled. */
    fun prune(installed: Set<String>) = copy(
        bindings = bindings.mapValues { (g, a) ->
            if (a is GestureAction.LaunchApp && a.appKey !in installed) DEFAULTS.getValue(g) else a
        },
    )

    fun encode(): Map<String, String> = Gesture.entries.associate { it.name to get(it).code }

    companion object {
        val DEFAULTS: Map<Gesture, GestureAction> = mapOf(
            Gesture.SWIPE_UP to GestureAction.OpenDrawer,
            Gesture.SWIPE_DOWN to GestureAction.Notifications,
            Gesture.DOUBLE_TAP to GestureAction.LockScreen,
            Gesture.PINCH_IN to GestureAction.LauncherSettings,
        )

        /** Unknown or corrupt entries fall back to defaults. */
        fun decode(raw: Map<String, String?>): GestureConfig = GestureConfig(
            Gesture.entries.associateWith { g -> GestureAction.decode(raw[g.name]) ?: DEFAULTS.getValue(g) },
        )
    }
}
