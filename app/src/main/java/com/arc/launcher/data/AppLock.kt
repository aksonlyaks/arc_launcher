package com.arc.launcher.data

/**
 * Remembers which locked apps were recently unlocked. An unlock lasts [windowMs] (1 minute)
 * or until [lockAll] is called (screen off).
 */
class AppLockSession(
    private val clock: () -> Long,
    val windowMs: Long = DEFAULT_WINDOW_MS,
) {
    private val unlockedUntil = HashMap<String, Long>()

    /** True when [key] is locked and has no live unlock. */
    fun needsAuth(key: String, locked: Set<String>): Boolean {
        if (key !in locked) return false
        val until = unlockedUntil[key] ?: return true
        if (clock() < until) return false
        unlockedUntil.remove(key)
        return true
    }

    fun markUnlocked(key: String) { unlockedUntil[key] = clock() + windowMs }

    fun lockAll() = unlockedUntil.clear()

    companion object {
        const val DEFAULT_WINDOW_MS = 60_000L
    }
}
