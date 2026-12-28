package com.arc.launcher.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.arc.launcher.data.EqBus
import com.arc.launcher.data.EqMath
import com.arc.launcher.data.EqOutput
import com.arc.launcher.data.EqProfile
import com.arc.launcher.data.EqSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Applies the equaliser to music apps that open an audio-effect session (they announce it with a broadcast),
 * and optionally to the whole output (session 0). Uses DynamicsProcessing (10 bands, balance, limiter) on
 * Android 9+, with Equalizer as a fallback, plus BassBoost, Virtualizer and LoudnessEnhancer.
 */
object EqEngine {
    private const val TAG = "ArcEq"
    private const val PREFS = "equalizer"

    private class Chain(val session: Int, val pkg: String?) {
        var dp: DynamicsProcessing? = null
        var eq: Equalizer? = null
        var bass: BassBoost? = null
        var virt: Virtualizer? = null
        var loud: LoudnessEnhancer? = null
        fun release() = listOf(dp, eq, bass, virt, loud).forEach { runCatching { it?.release() } }
    }

    private val chains = LinkedHashMap<Int, Chain>()
    /** Every session a music app has announced (session → package), connected or not. */
    private val known = LinkedHashMap<Int, String?>()
    private var started = false
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Loads the saved settings (safe to call often). */
    fun load(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        EqBus.load(EqSettings.decode(prefs.getString("settings", null)))
        EqBus.save = { prefs.edit().putString("settings", it.encode()).apply() }
    }

    fun start(ctx: Context) {
        load(ctx)
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        ContextCompat.registerReceiver(app, SessionReceiver(), filter, ContextCompat.RECEIVER_EXPORTED)
        val am = app.getSystemService(AudioManager::class.java)
        am?.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>?) = refreshOutput()
            override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>?) = refreshOutput()
        }, main)
        refreshOutput()
        scope.launch { combine(EqBus.settings, EqBus.output) { s, o -> s to o }.collect { (s, o) -> applyAll(s, o) } }
    }

    /** What the music player broadcasts when it starts or stops a session. */
    class SessionReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val session = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR)
            if (session <= 0) return
            load(context)
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> open(session, intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME))
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> close(session)
            }
        }
    }

    fun refreshOutput() {
        if (!::app.isInitialized) return
        EqBus.setOutput(currentOutput(app))
    }

    fun currentOutput(ctx: Context): String {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return EqOutput.SPEAKER
        val outs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        val bt = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) + if (Build.VERSION.SDK_INT >= 31) setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER) else emptySet()
        outs.firstOrNull { it.type in bt }?.let { d -> return EqOutput.bt(d.productName?.toString()?.trim().orEmpty().ifEmpty { "Bluetooth" }) }
        if (outs.any { it.type in setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET) }) return EqOutput.WIRED
        return EqOutput.SPEAKER
    }

    @Synchronized fun open(session: Int, pkg: String?) {
        known[session] = pkg
        pkg?.let { EqBus.saw(it) }
        sync(EqBus.settings.value)
        chains[session]?.let { apply(it, EqBus.settings.value, EqBus.output.value) }
    }

    @Synchronized fun close(session: Int) {
        known.remove(session)
        chains.remove(session)?.release()
        publish()
    }

    /**
     * Connects to the sessions the settings want and lets go of the rest. With the equaliser off nothing is
     * attached at all: some players (power-saving "offload" playback) go silent when any effect attaches.
     */
    private fun sync(s: EqSettings) {
        val want = s.sessionsToConnect(known)
        (chains.keys - want).toList().forEach { chains.remove(it)?.release() }
        (want - chains.keys).forEach { session -> chains[session] = Chain(session, known[session]).also { build(it) } }
        publish()
    }

    private fun publish() {
        val pm = app.packageManager
        EqBus.setActive(chains.values.mapNotNull { c ->
            if (c.session == 0) "Whole phone" else c.pkg?.let { p -> runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p) }
        }.distinct())
    }

    private fun build(c: Chain) {
        val prio = 0
        if (Build.VERSION.SDK_INT >= 28) c.dp = runCatching {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, EqMath.BANDS.size, false, 0, false, 0, true,
            ).build()
            DynamicsProcessing(prio, c.session, cfg)
        }.onFailure { Log.w(TAG, "DynamicsProcessing failed", it) }.getOrNull()
        if (c.dp == null) c.eq = runCatching { Equalizer(prio, c.session) }.getOrNull()
        c.bass = runCatching { BassBoost(prio, c.session) }.getOrNull()
        c.virt = runCatching { Virtualizer(prio, c.session) }.getOrNull()
        c.loud = runCatching { LoudnessEnhancer(c.session) }.getOrNull()
    }

    @Synchronized private fun applyAll(s: EqSettings, output: String) {
        if (!::app.isInitialized) return
        sync(s) // phone-wide mode is session 0
        chains.values.forEach { apply(it, s, output) }
    }

    private fun apply(c: Chain, s: EqSettings, output: String) {
        val on = s.on
        val p = s.profileFor(output)
        c.dp?.let { dp -> runCatching { applyDp(dp, p); dp.enabled = on }.onFailure { Log.w(TAG, "dp", it) } }
        c.eq?.let { eq -> runCatching { applyEq(eq, p); eq.enabled = on } }
        c.bass?.let { b -> runCatching { if (b.strengthSupported) b.setStrength(p.bass.toShort()); b.enabled = on && p.bass > 0 } }
        c.virt?.let { v -> runCatching { if (v.strengthSupported) v.setStrength(p.spatial.toShort()); v.enabled = on && p.spatial > 0 } }
        c.loud?.let { l -> runCatching { l.setTargetGain(p.loudness); l.enabled = on && p.loudness > 0 } }
    }

    private fun applyDp(dp: DynamicsProcessing, p: EqProfile) {
        if (Build.VERSION.SDK_INT < 28) return
        val cut = EqMath.cutoffs()
        val head = EqMath.headroom(p.gains)
        val (l, r) = EqMath.balanceDb(p.balance)
        for (ch in 0 until 2) {
            p.gains.forEachIndexed { i, g -> dp.setPreEqBandByChannelIndex(ch, i, DynamicsProcessing.EqBand(true, cut[i], g)) }
            dp.setInputGainbyChannel(ch, head + if (ch == 0) l else r)
            val lim = if (p.compress) DynamicsProcessing.Limiter(true, true, 0, 5f, 200f, 4f, -24f, 8f)
                      else DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f)
            dp.setLimiterByChannelIndex(ch, lim)
        }
    }

    private fun applyEq(eq: Equalizer, p: EqProfile) {
        val (lo, hi) = eq.bandLevelRange.let { it[0] to it[1] }
        for (b in 0 until eq.numberOfBands) {
            val hz = eq.getCenterFreq(b.toShort()) / 1000f
            val mb = (EqMath.gainAt(p.gains, hz) * 100).toInt().coerceIn(lo.toInt(), hi.toInt())
            eq.setBandLevel(b.toShort(), mb.toShort())
        }
    }
}
