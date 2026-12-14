package com.arc.launcher.data

import kotlin.math.max
import kotlin.math.min

/** How long the edge glow stays: a short pulse when an app opens, or for as long as the app is in use. */
enum class EdgeMode(val title: String) { PULSE("Pulse when app opens"), ALWAYS("Always on in app") }

/** What the glow looks like. Everything but [GLOW] is animated. */
enum class EdgeEffect(val title: String) {
    GLOW("Glow"), BREATHING("Breathing"), MOVING("Moving light"), MATRIX("Matrix rain"), RAINBOW("Rainbow");
    val animated get() = this != GLOW
}

/**
 * Edge lighting settings. [width] in dp, [brightness] in %. [excluded]: packages that never glow.
 * [colors]: per-app colour picked by the user (ARGB), instead of the one taken from the icon.
 */
data class EdgeLight(
    val enabled: Boolean = false,
    val mode: EdgeMode = EdgeMode.PULSE,
    val width: Int = 6,
    val brightness: Int = 80,
    val excluded: Set<String> = emptySet(),
    val colors: Map<String, Int> = emptyMap(),
    /** How long a pulse lasts, in seconds. */
    val pulseSeconds: Int = 5,
    val effect: EdgeEffect = EdgeEffect.GLOW,
    /** Animation speed, [MIN_SPEED]–[MAX_SPEED] (50 = normal). */
    val speed: Int = 50,
    /** Moving light: how many streaks run round the edge (1 or 2). */
    val streaks: Int = 1,
) {
    fun encode(): Map<String, String> = mapOf(
        "edge_on" to enabled.toString(), "edge_mode" to mode.name, "edge_width" to width.toString(),
        "edge_bright" to brightness.toString(), "edge_excluded" to excluded.sorted().joinToString(";"),
        "edge_pulse" to pulseSeconds.toString(),
        "edge_effect" to effect.name, "edge_speed" to speed.toString(), "edge_streaks" to streaks.toString(),
        "edge_colors" to colors.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${Integer.toHexString(it.value)}" },
    )

    companion object {
        const val MIN_WIDTH = 2
        const val MAX_WIDTH = 16
        const val MIN_PULSE = 1
        const val MAX_PULSE = 15
        const val MIN_SPEED = 10
        const val MAX_SPEED = 100
        val KEYS = listOf(
            "edge_on", "edge_mode", "edge_width", "edge_bright", "edge_excluded", "edge_colors", "edge_pulse",
            "edge_effect", "edge_speed", "edge_streaks",
        )

        /** Colours offered when choosing an app's colour by hand. */
        val PALETTE = listOf(
            0xFF25D366, 0xFF1E88E5, 0xFFE53935, 0xFFFF9800, 0xFFFFD600,
            0xFF8E24AA, 0xFFEC407A, 0xFF00BCD4, 0xFFFFFFFF,
        ).map { it.toInt() }

        fun decode(raw: Map<String, String?>) = EdgeLight(
            enabled = raw["edge_on"]?.toBooleanStrictOrNull() ?: false,
            mode = EdgeMode.entries.firstOrNull { it.name == raw["edge_mode"] } ?: EdgeMode.PULSE,
            width = raw["edge_width"]?.toIntOrNull()?.coerceIn(MIN_WIDTH, MAX_WIDTH) ?: 6,
            brightness = raw["edge_bright"]?.toIntOrNull()?.coerceIn(20, 100) ?: 80,
            excluded = raw["edge_excluded"].orEmpty().split(';').filter { it.isNotBlank() }.toSet(),
            colors = raw["edge_colors"].orEmpty().split(';').mapNotNull { e ->
                val (k, v) = e.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                v.toLongOrNull(16)?.let { k to it.toInt() }
            }.toMap(),
            pulseSeconds = raw["edge_pulse"]?.toIntOrNull()?.coerceIn(MIN_PULSE, MAX_PULSE) ?: 5,
            effect = EdgeEffect.entries.firstOrNull { it.name == raw["edge_effect"] } ?: EdgeEffect.GLOW,
            speed = raw["edge_speed"]?.toIntOrNull()?.coerceIn(MIN_SPEED, MAX_SPEED) ?: 50,
            streaks = raw["edge_streaks"]?.toIntOrNull()?.coerceIn(1, 2) ?: 1,
        )
    }
}

/** Picks the glow colour from an app icon's pixels. Pure, so it is unit-tested without a phone. */
object EdgeColors {
    /** Used for black, white and grey icons (a black glow would be invisible). */
    const val NEUTRAL = 0xFFE8E8E8.toInt()

    /**
     * The icon's main vivid colour: saturated, not-too-dark pixels are grouped by hue (24 groups) and
     * weighted by how vivid they are; the winning group's average, lifted to full brightness. [NEUTRAL]
     * when fewer than 6 % of the visible pixels are vivid.
     */
    fun pick(px: IntArray): Int {
        val weight = FloatArray(24); val r = FloatArray(24); val g = FloatArray(24); val b = FloatArray(24)
        var visible = 0; var vivid = 0
        for (p in px) {
            if ((p ushr 24) < 128) continue
            visible++
            val pr = (p shr 16) and 0xFF; val pg = (p shr 8) and 0xFF; val pb = p and 0xFF
            val mx = max(pr, max(pg, pb)); val mn = min(pr, min(pg, pb))
            if (mx < 60) continue
            val s = (mx - mn) / mx.toFloat()
            if (s < 0.35f) continue
            vivid++
            val h = hue(pr, pg, pb, mx, mn)
            val k = ((h / 15f).toInt()).coerceIn(0, 23)
            val w = s * (mx / 255f)
            weight[k] += w; r[k] += pr * w; g[k] += pg * w; b[k] += pb * w
        }
        if (visible == 0 || vivid < visible * 0.06f) return NEUTRAL
        val k = weight.indices.maxBy { weight[it] }
        val w = weight[k]
        return brighten((r[k] / w).toInt(), (g[k] / w).toInt(), (b[k] / w).toInt())
    }

    private fun hue(r: Int, g: Int, b: Int, mx: Int, mn: Int): Float {
        val d = (mx - mn).toFloat()
        val h = when (mx) {
            r -> ((g - b) / d) % 6f
            g -> (b - r) / d + 2f
            else -> (r - g) / d + 4f
        } * 60f
        return if (h < 0) h + 360f else h
    }

    /** Same hue, scaled so the strongest channel is 255: glows read better bright. */
    private fun brighten(r: Int, g: Int, b: Int): Int {
        val mx = max(r, max(g, b)).coerceAtLeast(1)
        val f = 255f / mx
        return (0xFF shl 24) or ((r * f).toInt().coerceAtMost(255) shl 16) or ((g * f).toInt().coerceAtMost(255) shl 8) or (b * f).toInt().coerceAtMost(255)
    }
}

/** The timing maths behind the animated effects. Pure, so it is unit-tested without a phone. */
object EdgeFx {
    /** 0.5× at the slowest setting, 1× at 50, 2× at the fastest. */
    fun speedFactor(speed: Int): Float {
        val s = speed.coerceIn(EdgeLight.MIN_SPEED, EdgeLight.MAX_SPEED)
        return if (s <= 50) 0.5f + 0.5f * (s - EdgeLight.MIN_SPEED) / (50f - EdgeLight.MIN_SPEED) else 1f + (s - 50) / 50f
    }

    /** Breathing brightness, 0.2–1: a smooth out-and-in every 3 s at normal speed, starting bright. */
    fun breath(seconds: Float, speed: Int): Float {
        val period = 3f / speedFactor(speed)
        val phase = (seconds % period) / period
        return 0.2f + 0.8f * (1f + kotlin.math.cos(phase * 2f * Math.PI.toFloat())) / 2f
    }

    /** Moving light / rainbow: rotation in degrees; one lap every 2.5 s at normal speed. */
    fun angle(seconds: Float, speed: Int): Float = (seconds * 360f / 2.5f * speedFactor(speed)) % 360f

    /** Characters used for the matrix rain. */
    const val GLYPHS = "ｱｲｳｴｵｶｷｸｹｺｻｼｽｾｿﾀﾁﾂﾃﾄﾅﾆﾇﾈﾉﾊﾋﾌﾍﾎﾏﾐﾑﾒﾓﾔﾕﾖﾗﾘﾙﾚﾛﾜﾝ0123456789"
}

/**
 * Matrix rain in [lanes] columns of [rows] cells: each lane has one falling drop (its head row, trail length
 * and speed in rows per second). Drops start anywhere on the screen (so the rain shows at once) and start again above the top once off the bottom.
 */
class MatrixRain(val lanes: Int, val rows: Int, seed: Long = 7L) {
    private val rnd = java.util.Random(seed)
    val head = FloatArray(lanes) { rnd.nextInt(rows.coerceAtLeast(1)).toFloat() }
    val trail = IntArray(lanes) { 10 + rnd.nextInt(15) }
    val rate = FloatArray(lanes) { 8f + rnd.nextFloat() * 10f }
    /** Glyph shown in each cell; some flicker to a new one each step. */
    val glyph = IntArray(lanes * rows.coerceAtLeast(1)) { rnd.nextInt(EdgeFx.GLYPHS.length) }

    fun step(dtSeconds: Float, speedFactor: Float) {
        for (i in 0 until lanes) {
            head[i] += rate[i] * speedFactor * dtSeconds
            if (head[i] - trail[i] > rows) {
                head[i] = -rnd.nextInt(rows.coerceAtLeast(1) / 2 + 1).toFloat()
                trail[i] = 10 + rnd.nextInt(15); rate[i] = 8f + rnd.nextFloat() * 10f
            }
        }
        repeat((glyph.size / 20).coerceAtLeast(1)) { glyph[rnd.nextInt(glyph.size)] = rnd.nextInt(EdgeFx.GLYPHS.length) }
    }

    /** Brightness of a cell: 1 at the head, fading to 0 at the end of the trail; 0 outside the drop. */
    fun level(lane: Int, row: Int): Float {
        val d = head[lane] - row
        if (d < 0f || d > trail[lane]) return 0f
        return 1f - d / trail[lane]
    }
}
