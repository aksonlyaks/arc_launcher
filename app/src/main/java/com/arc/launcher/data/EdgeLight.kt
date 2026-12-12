package com.arc.launcher.data

import kotlin.math.max
import kotlin.math.min

/** How long the edge glow stays: a short pulse when an app opens, or for as long as the app is in use. */
enum class EdgeMode(val title: String) { PULSE("Pulse when app opens"), ALWAYS("Always on in app") }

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
) {
    fun encode(): Map<String, String> = mapOf(
        "edge_on" to enabled.toString(), "edge_mode" to mode.name, "edge_width" to width.toString(),
        "edge_bright" to brightness.toString(), "edge_excluded" to excluded.sorted().joinToString(";"),
        "edge_pulse" to pulseSeconds.toString(),
        "edge_colors" to colors.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${Integer.toHexString(it.value)}" },
    )

    companion object {
        const val MIN_WIDTH = 2
        const val MAX_WIDTH = 16
        const val MIN_PULSE = 1
        const val MAX_PULSE = 15
        val KEYS = listOf("edge_on", "edge_mode", "edge_width", "edge_bright", "edge_excluded", "edge_colors", "edge_pulse")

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
