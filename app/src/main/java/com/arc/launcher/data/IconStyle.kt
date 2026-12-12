package com.arc.launcher.data

import kotlin.math.sqrt

/**
 * How app icons are drawn. [bg]/[fg] are fixed colours; null means "from the theme" (Themed).
 * [outline]: no fill, only a thin ring in the glyph colour.
 */
enum class IconStyle(val title: String, val bg: Long?, val fg: Long?, val outline: Boolean = false) {
    ORIGINAL("Original", null, null),
    THEMED("Themed (wallpaper colours)", null, null),
    BLACK_ON_WHITE("Black on white", 0xFFFFFFFF, 0xFF000000),
    WHITE_ON_BLACK("White on black", 0xFF000000, 0xFFFFFFFF),
    BLACK_ON_GREY("Black on grey", 0xFFBDBDBD, 0xFF111111),
    GREY_ON_BLACK("Grey on black", 0xFF111111, 0xFF9E9E9E),
    WHITE_OUTLINE("White outline", 0x00000000, 0xFFFFFFFF, outline = true),
    SILVER("Silver on charcoal", 0xFF2B2B2B, 0xFFD6D6D6);

    val unified get() = this != ORIGINAL
}

/**
 * Makes a one-colour glyph (white, shape in the alpha channel) out of an app icon's pixels.
 * Pure, so it is unit-tested without a phone.
 */
object GlyphMaker {
    /** Below or above these shares of the visible circle, the result isn't a usable glyph. */
    const val MIN_COVER = 0.02f
    const val MAX_COVER = 0.6f

    /** A ready monochrome layer (Android 13+): keep its shape, whatever colour it was drawn in. */
    fun fromAlpha(px: IntArray): IntArray = IntArray(px.size) { (alpha(px[it]) shl 24) or 0xFFFFFF }

    /**
     * [foreground]: the logo layer on transparency (adaptive icons), or null. [composite]: the whole icon.
     * Uses the foreground's shape when it is a logo on a clear layer; otherwise keeps what stands out from
     * the icon's main colour. Null when neither gives a clean glyph (callers then show a grey original).
     */
    fun derive(foreground: IntArray?, composite: IntArray, w: Int, h: Int): IntArray? {
        if (foreground != null) {
            val c = cover(foreground, w, h) { alpha(it) > 128 }
            if (c in MIN_COVER..MAX_COVER) return fromAlpha(foreground)
        }
        val dom = dominant(composite, w, h) ?: return null
        val out = IntArray(composite.size) { i ->
            val p = composite[i]
            val a = alpha(p)
            if (a < 128) 0 else {
                val d = distance(p, dom)
                val alphaOut = ((d - 50f) * 4f).coerceIn(0f, 255f).toInt() * a / 255
                (alphaOut shl 24) or 0xFFFFFF
            }
        }
        val c = cover(out, w, h) { alpha(it) > 128 }
        return if (c in MIN_COVER..MAX_COVER) out else null
    }

    /** Share of the visible circle (the centre of the icon) covered by pixels that pass [hit]. */
    fun cover(px: IntArray, w: Int, h: Int, hit: (Int) -> Boolean): Float {
        var inside = 0; var on = 0
        forCircle(w, h) { i -> inside++; if (hit(px[i])) on++ }
        return if (inside == 0) 0f else on.toFloat() / inside
    }

    /** Most common colour (in coarse 4-bit buckets) among opaque pixels of the visible circle. */
    fun dominant(px: IntArray, w: Int, h: Int): Int? {
        val counts = HashMap<Int, Int>()
        val sums = HashMap<Int, LongArray>()
        forCircle(w, h) { i ->
            val p = px[i]
            if (alpha(p) >= 128) {
                val k = ((p shr 20) and 0xF shl 8) or ((p shr 12) and 0xF shl 4) or ((p shr 4) and 0xF)
                counts[k] = (counts[k] ?: 0) + 1
                sums.getOrPut(k) { LongArray(3) }.let { it[0] += (p shr 16) and 0xFF; it[1] += (p shr 8) and 0xFF; it[2] += p and 0xFF }
            }
        }
        val best = counts.maxByOrNull { it.value } ?: return null
        val s = sums.getValue(best.key); val n = best.value
        return (0xFF shl 24) or ((s[0] / n).toInt() shl 16) or ((s[1] / n).toInt() shl 8) or (s[2] / n).toInt()
    }

    private inline fun forCircle(w: Int, h: Int, f: (Int) -> Unit) {
        val cx = w / 2f; val cy = h / 2f; val r = minOf(w, h) / 2f; val r2 = r * r
        for (y in 0 until h) for (x in 0 until w) {
            val dx = x + 0.5f - cx; val dy = y + 0.5f - cy
            if (dx * dx + dy * dy <= r2) f(y * w + x)
        }
    }

    private fun alpha(p: Int) = (p ushr 24) and 0xFF

    private fun distance(a: Int, b: Int): Float {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }
}
