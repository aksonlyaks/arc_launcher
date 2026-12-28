package com.arc.launcher.system

import kotlinx.coroutines.delay
import com.arc.launcher.ui.notchAlignment
import com.arc.launcher.data.NotchPosition
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.arc.launcher.data.ChargingItem
import com.arc.launcher.data.NetSpeed
import com.arc.launcher.data.SpeedItem
import com.arc.launcher.data.NotchBus
import com.arc.launcher.data.NotchItem
import com.arc.launcher.data.NotchPick
import com.arc.launcher.data.NotchSettings
import com.arc.launcher.ui.DynamicNotch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Draws the dynamic notch below the status bar, at the bottom, or on a side edge. The window hugs the pill while
 * it's small; before the pill opens the window grows to full width first, and it shrinks back only after the
 * pill has closed, so the animation runs inside a still window and nothing jumps. While the pill is empty it
 * doesn't take touches at all.
 */
class NotchOverlay(private val context: Context, private val windowType: Int = OverlayHost.WINDOW_TYPE) {
    companion object {
        /** Height of the window while the pill is open. */
        const val ROOM_DP = 190
        /** How long the pill takes to close before the window shrinks. */
        const val CLOSE_MS = 450L
        /** Window size while a side pill is open. */
        const val SIDE_W_DP = 112
        const val SIDE_H_DP = 420
    }

    /** Hidden while a payment or bank app is open. */
    private val suppressed = MutableStateFlow(false)
    fun suppress(on: Boolean) { suppressed.value = on }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val settings = MutableStateFlow(NotchSettings())
    private var view: ComposeView? = null
    private var owner: Owner? = null
    private var params: WindowManager.LayoutParams? = null
    private var job: Job? = null
    private var shown by mutableStateOf<NotchItem?>(null)
    private var idle by mutableStateOf(false)
    private var pillHeightDp by mutableStateOf(34f)
    private var position by mutableStateOf(NotchPosition.TOP)
    /** The window has room for the open pill. */
    private var roomy by mutableStateOf(false)
    private var shrink: Job? = null

    private val passThroughAlpha get() = windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private val power = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != Intent.ACTION_POWER_CONNECTED) return
            val level = c.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: return
            NotchBus.flash(ChargingItem(level.coerceIn(0, 100)), 3_000)
        }
    }
    private var powerRegistered = false

    fun update(s: NotchSettings) {
        settings.value = s
        if (!s.enabled) { stop(); return }
        if (job == null) start()
        speedFeed(s.speed)
        place()
    }

    private var speedJob: Job? = null

    /** Once a second while the screen is on: puts the live speed in the notch while data is moving. */
    private fun speedFeed(on: Boolean) {
        if (!on) { speedJob?.cancel(); speedJob = null; NotchBus.remove(SpeedItem.KEY); return }
        if (speedJob != null) return
        val power = context.getSystemService(android.os.PowerManager::class.java)
        speedJob = scope.launch {
            var last: com.arc.launcher.data.Traffic? = null
            while (true) {
                val screenOn = power?.isInteractive != false
                val t = if (screenOn) NetInfo.traffic() else null
                val r = if (t != null && last != null) NetSpeed.rate(last, t) else null
                last = t
                val mode = settings.value.speedMode
                val type = if (mode == com.arc.launcher.data.SpeedPillMode.MOBILE) NetInfo.type(context) else com.arc.launcher.data.NetType.OTHER
                if (NetSpeed.showPill(mode, r, type, screenOn)) NotchBus.put(SpeedItem(r?.down ?: 0, r?.up ?: 0)) else NotchBus.remove(SpeedItem.KEY)
                delay(1_000)
            }
        }
    }

    private fun start() {
        if (!powerRegistered) {
            runCatching { context.registerReceiver(power, IntentFilter(Intent.ACTION_POWER_CONNECTED)) }
            powerRegistered = true
        }
        job = scope.launch {
            combine(NotchBus.active, NotchBus.flash, settings, combine(suppressed, com.arc.launcher.data.Standby.showing) { p, st -> p || st }) { a, f, s, hush -> Triple(NotchPick.pick(a.values, f, s), s.idle, hush) }
                .collect { (item, keepIdle, hush) ->
                    shown = item; idle = keepIdle
                    if (hush || item == null) remove() else { add(); touchable(item != null) }
                }
        }
    }

    fun stop() {
        speedFeed(false)
        job?.cancel(); job = null
        if (powerRegistered) { runCatching { context.unregisterReceiver(power) }; powerRegistered = false }
        remove()
    }

    fun destroy() { stop(); scope.cancel() }

    private fun add() {
        if (view != null) return
        val o = Owner().also { owner = it }
        val v = ComposeView(context).apply {
            setViewTreeLifecycleOwner(o)
            setViewTreeSavedStateRegistryOwner(o)
            setContent {
                Box(if (roomy) Modifier.fillMaxSize() else Modifier, contentAlignment = notchAlignment(position)) {
                    DynamicNotch(shown, idle, pillHeightDp.dp, position = position, onOpen = ::onOpen)
                }
            }
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            title = "Arc dynamic notch"
            if (passThroughAlpha) alpha = OverlayHost.PASS_THROUGH_ALPHA
        }
        params = p
        place(p)
        if (runCatching { wm.addView(v, p) }.isSuccess) { view = v; o.resume() } else { o.destroy(); owner = null }
    }

    private fun remove() {
        view?.let { runCatching { wm.removeViewImmediate(it) } }
        view = null
        owner?.destroy(); owner = null
        shrink?.cancel(); roomy = false
    }

    private fun touchable(on: Boolean) {
        val v = view ?: return; val p = params ?: return
        val f = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        // While taps pass through the empty pill, Android 12+ needs the window a little see-through.
        val a = if (!on && passThroughAlpha) OverlayHost.PASS_THROUGH_ALPHA else 1f
        if (f != p.flags || a != p.alpha) { p.flags = f; p.alpha = a; runCatching { wm.updateViewLayout(v, p) } }
    }

    /** Grow the window before the pill opens; shrink it once the pill has finished closing. */
    private fun onOpen(open: Boolean) {
        shrink?.cancel()
        if (open) { if (!roomy) { roomy = true; place() } }
        else if (roomy) shrink = scope.launch { delay(CLOSE_MS); roomy = false; place() }
    }

    /** Puts the window on the chosen edge, clear of the status and navigation bars, plus the user's nudges. */
    private fun place(p: WindowManager.LayoutParams? = params) {
        p ?: return
        val s = settings.value
        val d = context.resources.displayMetrics.density
        fun bar(name: String, fallback: Int) = context.resources.getIdentifier(name, "dimen", "android")
            .takeIf { it != 0 }?.let { context.resources.getDimensionPixelSize(it) } ?: (fallback * d).toInt()
        position = s.position
        pillHeightDp = 34f * s.size / 100f
        val wrap = WindowManager.LayoutParams.WRAP_CONTENT
        // Open on a side edge the pill grows taller, not wider.
        p.width = if (!roomy) wrap else if (s.position.side) (SIDE_W_DP * d).toInt() else WindowManager.LayoutParams.MATCH_PARENT
        p.height = if (!roomy) wrap else ((if (s.position.side) SIDE_H_DP else ROOM_DP) * d).toInt()
        val gap = (6 * d).toInt()
        when (s.position) {
            NotchPosition.TOP -> {
                p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                p.x = (s.offsetX * d).toInt(); p.y = (bar("status_bar_height", 24) + gap + s.offsetY * d).toInt().coerceAtLeast(0)
            }
            NotchPosition.BOTTOM -> {
                p.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                p.x = (s.offsetX * d).toInt(); p.y = (bar("navigation_bar_height", 48) + gap * 2 - s.offsetY * d).toInt().coerceAtLeast(0)
            }
            NotchPosition.LEFT, NotchPosition.RIGHT -> {
                p.gravity = (if (s.position == NotchPosition.LEFT) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL
                p.x = gap / 2; p.y = (s.offsetY * d).toInt()
            }
        }
        view?.let { runCatching { wm.updateViewLayout(it, p) } }
    }

    /** Lifecycle for a Compose view that lives outside any activity. */
    private class Owner : SavedStateRegistryOwner {
        private val life = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this).apply { performRestore(null) }
        override val lifecycle: Lifecycle get() = life
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        fun resume() { life.currentState = Lifecycle.State.RESUMED }
        fun destroy() { life.currentState = Lifecycle.State.DESTROYED }
    }
}
