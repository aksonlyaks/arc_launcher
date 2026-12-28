package com.arc.launcher.data

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Where the notch sits. Top is just below the status bar, so the clock and icons never draw over it. */
enum class NotchPosition(val code: String, val title: String) {
    TOP("top", "Top"), BOTTOM("bottom", "Bottom"), LEFT("left", "Left side"), RIGHT("right", "Right side");

    val side get() = this == LEFT || this == RIGHT

    companion object { fun of(code: String?) = entries.firstOrNull { it.code == code } ?: TOP }
}

/** When the internet speed pill shows. */
enum class SpeedPillMode(val code: String, val title: String) {
    MOVING("moving", "While data moves"), ALWAYS("always", "Always"), MOBILE("mobile", "Only on mobile data");

    companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } ?: MOVING }
}

/** Dynamic notch: a black pill that grows to show calls, music, timers and more. */
data class NotchSettings(
    val enabled: Boolean = false,
    /** Keep the empty pill on screen when nothing is happening. */
    val idle: Boolean = false,
    val calls: Boolean = true,
    val music: Boolean = true,
    val charging: Boolean = true,
    val timers: Boolean = true,
    val alerts: Boolean = true,
    /** Live internet speed while data is moving. */
    val speed: Boolean = false,
    val speedMode: SpeedPillMode = SpeedPillMode.MOVING,
    /** Nudges to line the pill up with the camera, in dp. */
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    /** Pill size in percent. */
    val size: Int = 100,
    val position: NotchPosition = NotchPosition.TOP,
    /** Apps whose notifications don't pop out of the notch. */
    val excluded: Set<String> = emptySet(),
) {
    fun encode(): Map<String, String> = mapOf(
        "notch_on" to enabled.toString(), "notch_idle" to idle.toString(), "notch_calls" to calls.toString(),
        "notch_music" to music.toString(), "notch_charging" to charging.toString(), "notch_timers" to timers.toString(),
        "notch_alerts" to alerts.toString(), "notch_speed" to speed.toString(), "notch_speed_mode" to speedMode.code, "notch_x" to offsetX.toString(), "notch_y" to offsetY.toString(),
        "notch_size" to size.toString(), "notch_pos" to position.code, "notch_excluded" to excluded.sorted().joinToString(","),
    )

    companion object {
        const val MIN_X = -60
        const val MAX_X = 60
        const val MIN_Y = -200
        const val MAX_Y = 200
        const val MIN_SIZE = 70
        const val MAX_SIZE = 140
        val KEYS = listOf(
            "notch_on", "notch_idle", "notch_calls", "notch_music", "notch_charging", "notch_timers", "notch_alerts", "notch_speed", "notch_speed_mode",
            "notch_x", "notch_y", "notch_size", "notch_pos", "notch_excluded",
        )

        fun decode(raw: Map<String, String?>): NotchSettings {
            fun flag(k: String, d: Boolean) = raw[k]?.toBooleanStrictOrNull() ?: d
            return NotchSettings(
                enabled = flag("notch_on", false), idle = flag("notch_idle", false), calls = flag("notch_calls", true),
                music = flag("notch_music", true), charging = flag("notch_charging", true), timers = flag("notch_timers", true),
                alerts = flag("notch_alerts", true), speed = flag("notch_speed", false), speedMode = SpeedPillMode.of(raw["notch_speed_mode"]),
                offsetX = raw["notch_x"]?.toIntOrNull()?.coerceIn(MIN_X, MAX_X) ?: 0,
                offsetY = raw["notch_y"]?.toIntOrNull()?.coerceIn(MIN_Y, MAX_Y) ?: 0,
                size = raw["notch_size"]?.toIntOrNull()?.coerceIn(MIN_SIZE, MAX_SIZE) ?: 100,
                position = NotchPosition.of(raw["notch_pos"]),
                excluded = raw["notch_excluded"].orEmpty().split(',').filter { it.isNotBlank() }.toSet(),
            )
        }
    }
}

/** A button in the notch: what it does when tapped. */
typealias NotchAct = (() -> Unit)?

/** Something the notch can show. [key] is the notification's key (or a fixed one for charging). */
sealed interface NotchItem {
    val key: String
    val pkg: String
}

data class CallItem(
    override val key: String, override val pkg: String,
    val name: String, val photo: Bitmap? = null, val incoming: Boolean,
    /** When the call started (wall clock, ms); 0 if unknown. */
    val startedAt: Long = 0,
    val answer: NotchAct = null, val decline: NotchAct = null, val hangUp: NotchAct = null,
    val speaker: NotchAct = null, val open: NotchAct = null,
) : NotchItem

data class MusicItem(
    override val key: String, override val pkg: String,
    val title: String, val artist: String, val art: Bitmap? = null, val playing: Boolean,
    val playPause: NotchAct = null, val next: NotchAct = null, val previous: NotchAct = null, val open: NotchAct = null,
) : NotchItem

data class TimerItem(
    override val key: String, override val pkg: String,
    val label: String,
    /** Count-down: when it ends; count-up: when it started (wall clock, ms). */
    val base: Long, val countDown: Boolean, val open: NotchAct = null,
) : NotchItem

data class ChargingItem(val level: Int, override val key: String = "charging", override val pkg: String = "android") : NotchItem

/** Live internet speed, bytes per second. */
data class SpeedItem(val down: Long, val up: Long, override val key: String = SpeedItem.KEY, override val pkg: String = "android") : NotchItem {
    companion object { const val KEY = "net_speed" }
}

data class AlertItem(
    override val key: String, override val pkg: String,
    val title: String, val icon: Bitmap? = null, val open: NotchAct = null,
) : NotchItem

object NotchPick {
    /** What should show now. Null: nothing, just the idle pill (if that's on). */
    fun pick(active: Collection<NotchItem>, flash: NotchItem?, s: NotchSettings): NotchItem? {
        fun allowed(i: NotchItem) = when (i) {
            is CallItem -> s.calls
            is MusicItem -> s.music && i.playing
            is TimerItem -> s.timers
            is ChargingItem -> s.charging
            is AlertItem -> s.alerts && i.pkg !in s.excluded
            is SpeedItem -> s.speed
        }
        val shown = active.filter(::allowed)
        val calls = shown.filterIsInstance<CallItem>()
        calls.firstOrNull { it.incoming }?.let { return it }
        flash?.takeIf(::allowed)?.let { return it }
        return calls.firstOrNull()
            ?: shown.filterIsInstance<TimerItem>().minByOrNull { if (it.countDown) it.base else Long.MAX_VALUE }
            ?: shown.filterIsInstance<MusicItem>().firstOrNull()
            ?: shown.filterIsInstance<SpeedItem>().firstOrNull()
    }

    /** "0:07", "12:34", "1:02:03". Negative counts as 0. */
    fun clock(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600; val m = (total % 3600) / 60; val sec = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    /** The time a [TimerItem] shows at [now]. */
    fun timerText(t: TimerItem, now: Long) = clock(if (t.countDown) t.base - now + 999 else now - t.base)
}

/** Live notch content: lasting items (calls, music, timers) and one short-lived "flash" (alert, charging). */
object NotchBus {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _active = MutableStateFlow<Map<String, NotchItem>>(emptyMap())
    val active: StateFlow<Map<String, NotchItem>> = _active
    private val _flash = MutableStateFlow<NotchItem?>(null)
    val flash: StateFlow<NotchItem?> = _flash

    fun put(item: NotchItem) { _active.value = _active.value + (item.key to item) }
    fun remove(key: String) { if (key in _active.value) _active.value = _active.value - key }
    fun clear() { _active.value = emptyMap(); _flash.value = null }

    /** Shows [item] for [ms], then goes back to what was there. */
    fun flash(item: NotchItem, ms: Long = 3_500) {
        _flash.value = item
        scope.launch { delay(ms); if (_flash.value === item) _flash.value = null }
    }
}
