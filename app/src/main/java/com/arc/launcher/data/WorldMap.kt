package com.arc.launcher.data

import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * A coarse land map for the dotted world clock: 96 × 40 cells from 78°N to 58°S, each row 96 bits in hex.
 * Generated from the global-land-mask dataset.
 */
object WorldMap {
    const val W = 96
    const val H = 40
    const val LAT_TOP = 78.0
    const val LAT_BOTTOM = -58.0
    private val ROWS = arrayOf(
        "0001ffe7fff00801c1fe0f00",
        "0003fff07fe000073fffe700",
        "9ffffffc7fe00fd3ffffffff",
        "ffffffff7e781fffffffffff",
        "1ffffffe38307fffffffffff",
        "1ffffe1f08027bfffffffffc",
        "0e0fffff80033ffffffff870",
        "100fffff8007fffffffffe60",
        "0003ffffc003fffffffffe00",
        "0001ffff0001fffffffffa00",
        "0001fff80007fffffffff600",
        "0001fff800073fffffffe400",
        "0001fff00003e1fffffffc00",
        "0000ffe00007ffffffffb000",
        "00007f60001fffffffff8000",
        "00003c30000fffffffff8000",
        "02001cf0001fffff3ffe8000",
        "02000f9c001fffff1e7c8000",
        "000003c0001ffffc1c788000",
        "000000cd001ffffc0cb88000",
        "0000007f800ffffc0c29c000",
        "0000001fe007fff800734004",
        "0000003fe0003ff80037a000",
        "0000013ffc003fe0003ffc00",
        "0000003ffe001fe000189fc0",
        "0000001ffe001fe0000fc760",
        "0000001ffc001fe400003e00",
        "0000001ffc001fec00007e09",
        "00000007fc001fd80000ff01",
        "00000007f8001fd80003ff08",
        "00000007f0000fd80003ff80",
        "00000007e0000f800003ff80",
        "00000007c00007000001ff80",
        "0000000f8000000000010f02",
        "0000000f8000000000000303",
        "0000000e0000000000000306",
        "0000000e000000000000000c",
        "0000000c0000000020000000",
        "0000000c8000000000000000",
        "000000040000000000000000",
    )

    fun isLand(col: Int, row: Int): Boolean {
        if (row !in 0 until H || col !in 0 until W) return false
        val nib = Character.digit(ROWS[row][col / 4], 16)
        return nib shr (3 - col % 4) and 1 == 1
    }

    /** Map cell for a place. */
    fun cell(lat: Double, lon: Double): Pair<Float, Float> =
        ((lon + 180) / 360 * W).toFloat() to ((LAT_TOP - lat) / (LAT_TOP - LAT_BOTTOM) * H).toFloat()

    /** Where the sun is overhead at [epochMs]: (lat, lon). */
    fun subsolar(epochMs: Long): Pair<Double, Double> {
        val days = epochMs / 86_400_000.0
        val dayOfYear = (days % 365.2422)
        val decl = -23.44 * cos(Math.toRadians(360 / 365.0 * (dayOfYear + 10)))
        val utcHours = (epochMs % 86_400_000L) / 3_600_000.0
        val lon = ((12 - utcHours) * 15 + 540) % 360 - 180
        return decl to lon
    }

    /** Latitude of the day/night line at [lon] for the sun at ([sunLat], [sunLon]). */
    fun terminatorLat(lon: Double, sunLat: Double, sunLon: Double): Double {
        val d = Math.toRadians(if (kotlin.math.abs(sunLat) < 0.1) 0.1 else sunLat)
        val h = Math.toRadians(lon - sunLon)
        return Math.toDegrees(atan(-cos(h) / tan(d)))
    }

    /** True when ([lat], [lon]) is in daylight. */
    fun isDay(lat: Double, lon: Double, sunLat: Double, sunLon: Double): Boolean {
        val a = Math.toRadians(lat); val d = Math.toRadians(sunLat); val h = Math.toRadians(lon - sunLon)
        return asin(sin(a) * sin(d) + cos(a) * cos(d) * cos(h)) > 0
    }
}
