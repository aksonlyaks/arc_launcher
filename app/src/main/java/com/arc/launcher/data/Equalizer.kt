package com.arc.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * One sound setting: 10 band gains (dB, −12…+12), bass and spatial strength (0–1000), loudness boost
 * (0–1000 mB), "Late night" compression and left/right balance (−100…100).
 */
data class EqProfile(
    val name: String,
    val gains: List<Float> = List(EqMath.BANDS.size) { 0f },
    val bass: Int = 0,
    val spatial: Int = 0,
    val loudness: Int = 0,
    val compress: Boolean = false,
    val balance: Int = 0,
) {
    /** Same sound, ignoring the name and balance (balance belongs to the output, not the preset). */
    fun sameSound(o: EqProfile) = gains.zip(o.gains).all { (a, b) -> abs(a - b) < 0.05f } &&
        bass == o.bass && spatial == o.spatial && loudness == o.loudness && compress == o.compress

    fun encode() = listOf(
        name.replace(Regex("[;\t\n]"), " "), gains.joinToString(",") { "%.1f".format(java.util.Locale.US, it) },
        bass, spatial, loudness, compress, balance,
    ).joinToString(";")

    companion object {
        fun decode(raw: String): EqProfile? {
            val p = raw.split(';')
            if (p.size < 7) return null
            val g = p[1].split(',').mapNotNull { it.toFloatOrNull()?.coerceIn(-EqMath.MAX_DB, EqMath.MAX_DB) }
            if (g.size != EqMath.BANDS.size) return null
            return EqProfile(
                p[0].ifBlank { "Custom" }, g,
                p[2].toIntOrNull()?.coerceIn(0, 1000) ?: 0, p[3].toIntOrNull()?.coerceIn(0, 1000) ?: 0,
                p[4].toIntOrNull()?.coerceIn(0, 1000) ?: 0, p[5] == "true", p[6].toIntOrNull()?.coerceIn(-100, 100) ?: 0,
            )
        }
    }
}

object EqPresets {
    private fun p(name: String, vararg g: Float, bass: Int = 0, spatial: Int = 0, loudness: Int = 0, compress: Boolean = false) =
        EqProfile(name, g.toList(), bass, spatial, loudness, compress)

    /** Balanced like an iPhone: gentle low bass, clear voices, smooth highs, a touch of width. */
    val IPHONE = p("iPhone-like", 3.0f, 2.5f, 1.5f, 0.0f, -0.5f, 0.0f, 0.5f, 1.5f, 1.5f, 1.0f, bass = 150, spatial = 300, loudness = 200)
    val FLAT = p("Flat", 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
    /** Quiet and loud parts evened out; dialogue lifted. */
    val LATE_NIGHT = p("Late Night", -1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 1.5f, 1.5f, 1.0f, 0.0f, -1.0f, loudness = 500, compress = true)
    val BASS = p("Bass Booster", 6.0f, 5.0f, 4.0f, 2.0f, 0.5f, 0f, 0f, 0f, 0f, 0f, bass = 400)
    val VOCAL = p("Vocal Booster", -2.0f, -2.0f, -1.0f, 0.0f, 2.0f, 3.5f, 3.5f, 2.0f, 0.0f, -1.0f)
    val TREBLE = p("Treble Booster", 0f, 0f, 0f, 0f, 0f, 0.5f, 1.5f, 3.0f, 4.5f, 5.0f)

    val ALL = listOf(IPHONE, FLAT, LATE_NIGHT, BASS, VOCAL, TREBLE)
}

object EqMath {
    /** Band centres, Hz. */
    val BANDS = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)
    const val MAX_DB = 12f

    fun bandLabel(hz: Int) = if (hz >= 1000) "${hz / 1000}k" else "$hz"

    /** Upper edge of each band (geometric middle to the next centre); the last reaches 20 kHz. */
    fun cutoffs(): List<Float> = BANDS.indices.map { i -> if (i == BANDS.lastIndex) 20_000f else sqrt(BANDS[i].toFloat() * BANDS[i + 1]) }

    /** The curve's gain at [hz], interpolated on a log-frequency scale. Used for phones with fewer bands. */
    fun gainAt(gains: List<Float>, hz: Float): Float {
        if (hz <= BANDS.first()) return gains.first()
        if (hz >= BANDS.last()) return gains.last()
        val i = BANDS.indexOfLast { it <= hz }
        val t = (ln(hz) - ln(BANDS[i].toFloat())) / (ln(BANDS[i + 1].toFloat()) - ln(BANDS[i].toFloat()))
        return gains[i] + (gains[i + 1] - gains[i]) * t
    }

    /** Lowers the input so boosted bands don't clip: half the biggest boost. */
    fun headroom(gains: List<Float>): Float = -(gains.maxOrNull() ?: 0f).coerceAtLeast(0f) / 2f

    /** Left and right gain (dB) for a balance of −100 (all left) … 100 (all right). */
    fun balanceDb(balance: Int): Pair<Float, Float> {
        fun att(x: Int) = if (x <= 0) 0f else (20 * log10((1 - x / 100f).coerceAtLeast(0.01f)))
        return att(balance) to att(-balance)
    }
}

/** Where sound is going: "speaker", "wired" or "bt:<device name>". */
object EqOutput {
    const val SPEAKER = "speaker"
    const val WIRED = "wired"
    fun bt(name: String) = "bt:$name"
    fun label(key: String) = when {
        key == SPEAKER -> "Phone speaker"
        key == WIRED -> "Wired headphones"
        key.startsWith("bt:") -> key.removePrefix("bt:")
        else -> key
    }
}

data class EqSettings(
    val on: Boolean = false,
    /** Also apply to the phone's whole output (session 0) for apps that don't let an equaliser connect. */
    val global: Boolean = false,
    /** Sound per output. Outputs without one use [EqPresets.IPHONE]. */
    val profiles: Map<String, EqProfile> = emptyMap(),
    /** The user's saved presets. */
    val user: List<EqProfile> = emptyList(),
    /** Outputs seen so far (so they can be set up even when not connected). */
    val outputs: List<String> = listOf(EqOutput.SPEAKER),
    /** Music apps the equaliser never connects to (their package names). */
    val ignored: Set<String> = emptySet(),
) {
    /** Whether the equaliser should connect to [pkg]'s sound. Off means it leaves every app alone. */
    fun wants(pkg: String?) = on && (pkg == null || pkg !in ignored)
    /** Which of the [known] sessions (session → package) to connect to; 0 is the whole phone. */
    fun sessionsToConnect(known: Map<Int, String?>): Set<Int> =
        known.filter { (_, pkg) -> wants(pkg) }.keys + (if (on && global) setOf(0) else emptySet())
    fun toggleIgnore(pkg: String) = copy(ignored = if (pkg in ignored) ignored - pkg else ignored + pkg)

    fun profileFor(output: String) = profiles[output] ?: EqPresets.IPHONE
    val presets get() = EqPresets.ALL + user

    fun set(output: String, p: EqProfile) = copy(profiles = profiles + (output to p), outputs = (outputs + output).distinct())

    /** Picks [preset] for [output], keeping that output's balance. */
    fun pick(output: String, preset: EqProfile) = set(output, preset.copy(balance = profileFor(output).balance))

    /** Changes the sound by hand: the name becomes "Custom" unless it now matches a preset. */
    fun edit(output: String, f: (EqProfile) -> EqProfile): EqSettings {
        val n = f(profileFor(output))
        val match = presets.firstOrNull { it.sameSound(n) }
        return set(output, n.copy(name = match?.name ?: "Custom"))
    }

    fun savePreset(output: String, name: String): EqSettings {
        val n = name.trim().ifEmpty { return this }
        val p = profileFor(output).copy(name = n, balance = 0)
        return copy(user = user.filterNot { it.name.equals(n, true) } + p).set(output, profileFor(output).copy(name = n))
    }

    fun deletePreset(name: String) = copy(user = user.filterNot { it.name == name })

    /** The next preset after the one [output] uses (for the notch). */
    fun cycle(output: String): EqSettings {
        val cur = profileFor(output)
        val i = presets.indexOfFirst { it.name == cur.name }
        return pick(output, presets[(i + 1).mod(presets.size)])
    }

    fun encode(): String = buildString {
        append("on=").append(on).append('\n').append("global=").append(global).append('\n')
        outputs.forEach { append("out=").append(it.replace('\n', ' ')).append('\n') }
        profiles.forEach { (k, v) -> append("p=").append(k.replace('\t', ' ').replace('\n', ' ')).append('\t').append(v.encode()).append('\n') }
        user.forEach { append("u=").append(it.encode()).append('\n') }
        ignored.sorted().forEach { append("ign=").append(it.replace('\n', ' ')).append('\n') }
    }

    companion object {
        fun decode(raw: String?): EqSettings {
            if (raw.isNullOrBlank()) return EqSettings()
            var on = false; var global = false
            val outs = mutableListOf<String>(); val profiles = LinkedHashMap<String, EqProfile>(); val user = mutableListOf<EqProfile>(); val ign = mutableSetOf<String>()
            raw.lines().forEach { l ->
                val (k, v) = l.split('=', limit = 2).let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "") }
                when (k) {
                    "on" -> on = v == "true"
                    "global" -> global = v == "true"
                    "out" -> if (v.isNotBlank()) outs += v
                    "p" -> v.split('\t', limit = 2).takeIf { it.size == 2 }?.let { (o, e) -> EqProfile.decode(e)?.let { profiles[o] = it } }
                    "u" -> EqProfile.decode(v)?.let { user += it }
                    "ign" -> if (v.isNotBlank()) ign += v
                }
            }
            return EqSettings(on, global, profiles, user, (listOf(EqOutput.SPEAKER) + outs).distinct(), ign)
        }
    }
}

/** Live equaliser state shared by the screen, the widget, the notch and the sound engine. */
object EqBus {
    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings
    private val _output = MutableStateFlow(EqOutput.SPEAKER)
    val output: StateFlow<String> = _output
    /** Apps the equaliser is connected to right now. */
    private val _active = MutableStateFlow<List<String>>(emptyList())
    val active: StateFlow<List<String>> = _active
    var save: (EqSettings) -> Unit = {}

    fun load(s: EqSettings) { _settings.value = s }
    fun update(f: (EqSettings) -> EqSettings) {
        val n = f(_settings.value)
        if (n != _settings.value) { _settings.value = n; save(n) }
    }
    fun setOutput(key: String) {
        _output.value = key
        if (key !in _settings.value.outputs) update { it.copy(outputs = it.outputs + key) }
    }
    fun setActive(apps: List<String>) { _active.value = apps }
    /** Package names of music apps that have announced their sound, newest first. */
    private val _seen = MutableStateFlow<List<String>>(emptyList())
    val seen: StateFlow<List<String>> = _seen
    fun saw(pkg: String) { _seen.value = (listOf(pkg) + _seen.value).distinct().take(12) }
}
