package com.arc.launcher.system

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import android.view.WindowManager
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import com.arc.launcher.data.EdgeColors
import com.arc.launcher.data.EdgeEffect
import com.arc.launcher.data.EdgeFx
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.EdgeMode
import com.arc.launcher.data.MatrixRain

/** Draws the glow: a soft band along the screen's rounded edge, shading between the colour and a lighter tint. */
class EdgeGlowView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    var color: Int = Color.WHITE
        set(value) { field = value; shader = null; invalidate() }
    var widthDp: Int = 6
        set(value) { field = value; invalidate() }
    /** 0–1, applied on top of the fade. */
    var strength: Float = 0.8f
        set(value) { field = value; invalidate() }
    var effect: EdgeEffect = EdgeEffect.GLOW
        set(value) { field = value; shader = null; invalidate() }
    var speed: Int = 50
    var streaks: Int = 1
        set(value) { field = value; sweep = null; invalidate() }
    /** The overlay hides in landscape; the preview in Settings doesn't. */
    var hideInLandscape = true
    /** Corner radius to use instead of the screen's (the Settings preview). */
    var cornerOverridePx: Float? = null
    /** Hidden in landscape, where full-screen video and games run. */
    private var fullScreen = isLandscape(resources.configuration)
    private val startedAt = android.os.SystemClock.uptimeMillis()
    private var lastFrameAt = 0L

    private fun isLandscape(c: android.content.res.Configuration) = c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        fullScreen = isLandscape(newConfig); shader = null; invalidate()
    }

    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var shader: Any? = null // set to null to rebuild the glow picture
    private var cache: android.graphics.Bitmap? = null
    private var cacheKey = ""
    private val dst = RectF()

    private fun cornerRadius(): Float {
        cornerOverridePx?.let { return it }
        if (Build.VERSION.SDK_INT >= 31) {
            rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.let { if (it > 0) return it.toFloat() }
        }
        return 36 * density
    }

    /**
     * The glow is drawn once (at half size, it's blurred anyway) into a picture; each frame only draws that
     * picture with the current strength, so fading costs next to nothing.
     */
    private fun glowPicture(w: Int, h: Int): android.graphics.Bitmap {
        // Rainbow is coloured while drawing, so its picture is white.
        val color = if (effect == EdgeEffect.RAINBOW) Color.WHITE else color
        val key = "$w|$h|$color|$widthDp"
        cache?.let { if (key == cacheKey && shader != null) return it }
        cache?.recycle()
        val sw = (w / 2).coerceAtLeast(1); val sh = (h / 2).coerceAtLeast(1)
        val bmp = android.graphics.Bitmap.createBitmap(sw, sh, android.graphics.Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val base = widthDp * density / 2
        val r = cornerRadius() / 2
        val gradient = SweepGradient(
            sw / 2f, sh / 2f,
            intArrayOf(color, ColorUtils.blendARGB(color, Color.WHITE, 0.4f), color, ColorUtils.blendARGB(color, Color.WHITE, 0.2f), color),
            null,
        )
        val rect = RectF(0f, 0f, sw.toFloat(), sh.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; this.shader = gradient }
        // Soft halo reaching inwards…
        p.strokeWidth = base * 3f
        p.maskFilter = android.graphics.BlurMaskFilter(base * 2.2f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        p.alpha = 200
        c.drawRoundRect(rect, r, r, p)
        // …under a bright line along the very edge.
        p.maskFilter = android.graphics.BlurMaskFilter((base * 0.5f).coerceAtLeast(0.5f), android.graphics.BlurMaskFilter.Blur.NORMAL)
        p.strokeWidth = base * 1.4f
        p.alpha = 255
        c.drawRoundRect(rect, r, r, p)
        cache = bmp; cacheKey = key; shader = Unit
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        if ((hideInLandscape && fullScreen) || strength <= 0f || width == 0 || height == 0) return
        val now = android.os.SystemClock.uptimeMillis()
        val t = (now - startedAt) / 1000f
        val dt = if (lastFrameAt == 0L) 0f else ((now - lastFrameAt) / 1000f).coerceAtMost(0.1f)
        lastFrameAt = now
        dst.set(0f, 0f, width.toFloat(), height.toFloat())
        when (effect) {
            EdgeEffect.GLOW -> glow(canvas, strength)
            EdgeEffect.BREATHING -> glow(canvas, strength * EdgeFx.breath(t, speed))
            EdgeEffect.MOVING -> {
                glow(canvas, strength * 0.15f) // the faint track the light runs along
                masked(canvas, movingShader(EdgeFx.angle(t, speed)), android.graphics.PorterDuff.Mode.DST_IN)
            }
            EdgeEffect.RAINBOW -> masked(canvas, rainbowShader(EdgeFx.angle(t, speed) * 0.5f), android.graphics.PorterDuff.Mode.SRC_IN)
            EdgeEffect.MATRIX -> {
                glow(canvas, strength * 0.3f)
                rain(canvas, dt)
            }
        }
        // Animated effects redraw themselves at up to 30 frames a second. Nothing is drawn while the
        // screen is off, so this stops by itself then.
        if (effect.animated) postInvalidateDelayed(33)
    }

    private fun glow(canvas: Canvas, s: Float) {
        drawPaint.alpha = (255 * s).toInt().coerceIn(0, 255)
        canvas.drawBitmap(glowPicture(width, height), null, dst, drawPaint)
    }

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rotation = android.graphics.Matrix()

    /** Draws the glow, then keeps (DST_IN) or recolours (SRC_IN) it with [shader]. */
    private fun masked(canvas: Canvas, shader: android.graphics.Shader, mode: android.graphics.PorterDuff.Mode) {
        val layer = canvas.saveLayer(dst, null)
        glow(canvas, strength)
        maskPaint.shader = shader
        maskPaint.xfermode = android.graphics.PorterDuffXfermode(mode)
        canvas.drawRect(dst, maskPaint)
        maskPaint.xfermode = null
        canvas.restoreToCount(layer)
    }

    private var sweep: SweepGradient? = null
    private var sweepKey = ""

    /** One or two bright heads with fading tails, turned to [deg]. */
    private fun movingShader(deg: Float): SweepGradient {
        val key = "$width|$height|$streaks"
        val g = sweep.takeIf { key == sweepKey } ?: run {
            val clear = Color.TRANSPARENT; val on = Color.WHITE
            val colors = ArrayList<Int>(); val pos = ArrayList<Float>()
            val seg = 1f / streaks
            for (k in 0 until streaks) {
                val b = k * seg
                colors += listOf(clear, clear, on, on, clear); pos += listOf(b, b + seg * 0.5f, b + seg * 0.93f, b + seg * 0.96f, b + seg * 0.995f)
            }
            colors += clear; pos += 1f
            SweepGradient(width / 2f, height / 2f, colors.toIntArray(), pos.toFloatArray()).also { sweep = it; sweepKey = key }
        }
        rotation.setRotate(deg, width / 2f, height / 2f); g.setLocalMatrix(rotation)
        return g
    }

    private var rainbow: SweepGradient? = null
    private var rainbowKey = ""

    private fun rainbowShader(deg: Float): SweepGradient {
        val key = "$width|$height"
        val g = rainbow.takeIf { key == rainbowKey } ?: SweepGradient(
            width / 2f, height / 2f,
            intArrayOf(0xFFFF3B30.toInt(), 0xFFFF9500.toInt(), 0xFFFFEB3B.toInt(), 0xFF34C759.toInt(), 0xFF00C7FF.toInt(),
                0xFF5856D6.toInt(), 0xFFFF2D92.toInt(), 0xFFFF3B30.toInt()),
            null,
        ).also { rainbow = it; rainbowKey = key }
        rotation.setRotate(deg, width / 2f, height / 2f); g.setLocalMatrix(rotation)
        return g
    }

    private var matrix: MatrixRain? = null
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.MONOSPACE }

    /** Falling characters in a strip down each side, in the app's colour with a white-hot head. */
    private fun rain(canvas: Canvas, dt: Float) {
        val cell = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        val strip = maxOf(widthDp * 5 * density, 34 * density)
        val perSide = (strip / cell).toInt().coerceIn(2, 4)
        val rows = (height / cell).toInt().coerceAtLeast(1)
        val m = matrix?.takeIf { it.lanes == perSide * 2 && it.rows == rows } ?: MatrixRain(perSide * 2, rows).also { matrix = it }
        m.step(dt, EdgeFx.speedFactor(speed))
        textPaint.textSize = cell * 0.9f; textPaint.isFakeBoldText = true
        val hot = ColorUtils.blendARGB(color, Color.WHITE, 0.7f)
        for (lane in 0 until m.lanes) {
            val x = if (lane < perSide) lane * cell + cell * 0.15f else width - (lane - perSide + 1) * cell + cell * 0.1f
            val top = (m.head[lane] - m.trail[lane]).toInt().coerceAtLeast(0)
            val bottom = m.head[lane].toInt().coerceAtMost(rows - 1)
            for (row in top..bottom) {
                val level = m.level(lane, row)
                if (level <= 0f) continue
                textPaint.color = if (level > 0.93f) hot else color
                textPaint.alpha = (255 * strength * level).toInt().coerceIn(0, 255)
                val ch = EdgeFx.GLYPHS[m.glyph[lane * m.rows + row]].toString()
                canvas.drawText(ch, x, (row + 1) * cell, textPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cache?.recycle(); cache = null
    }
}

/**
 * Shows the glow over other apps, as a "display over other apps" window that never takes touches. (It used
 * to be an accessibility overlay; payment apps refuse to run while an accessibility service is on.)
 */
class EdgeGlow(private val context: Context, private val windowType: Int = OverlayHost.WINDOW_TYPE) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private var view: EdgeGlowView? = null
    private var anim: ValueAnimator? = null
    private val colors = android.util.LruCache<String, Int>(200)

    fun colorFor(pkg: String, settings: EdgeLight): Int = settings.colors[pkg] ?: colors.get(pkg) ?: run {
        val c = runCatching {
            val bmp = context.packageManager.getApplicationIcon(pkg).toBitmap(48, 48)
            val px = IntArray(48 * 48).also { bmp.getPixels(it, 0, 48, 0, 0, 48, 48) }
            EdgeColors.pick(px)
        }.getOrDefault(EdgeColors.NEUTRAL)
        colors.put(pkg, c); c
    }

    /** [pkg] came to the front. Null (Home, system screens): the glow goes. */
    fun onApp(pkg: String?, settings: EdgeLight) {
        if (pkg == null || !settings.enabled || pkg in settings.excluded) { hide(); return }
        val v = view ?: add() ?: return
        v.color = colorFor(pkg, settings)
        v.widthDp = settings.width
        v.effect = settings.effect
        v.speed = settings.speed
        v.streaks = settings.streaks
        val peak = settings.brightness / 100f
        anim?.cancel()
        anim = if (settings.mode == EdgeMode.PULSE) {
            // Fade in (0.3 s), hold, fade out (0.8 s): [pulseSeconds] in all.
            val total = settings.pulseSeconds * 1000L
            val fadeIn = 300f / total; val fadeOut = 800f / total
            ValueAnimator.ofFloat(0f, 1f).setDuration(total).apply {
                interpolator = android.view.animation.LinearInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    v.strength = peak * when {
                        t < fadeIn -> t / fadeIn
                        t > 1f - fadeOut -> (1f - t) / fadeOut
                        else -> 1f
                    }
                }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(a: android.animation.Animator) { if (anim === a) remove() }
                })
                start()
            }
        } else {
            ValueAnimator.ofFloat(v.strength, peak).setDuration(300).apply {
                addUpdateListener { v.strength = it.animatedValue as Float }
                start()
            }
        }
    }

    fun hide() {
        val v = view ?: return
        anim?.cancel()
        anim = ValueAnimator.ofFloat(v.strength, 0f).setDuration(250).apply {
            addUpdateListener { v.strength = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (anim === a) remove() }
            })
            start()
        }
    }

    private fun add(): EdgeGlowView? = runCatching {
        val v = EdgeGlowView(context).apply { strength = 0f }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            // Android 12+ blocks taps that pass through another app's window unless it is see-through enough.
            if (windowType == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) alpha = OverlayHost.PASS_THROUGH_ALPHA
        }
        wm.addView(v, lp)
        view = v
        v
    }.getOrNull()

    private fun remove() {
        view?.let { runCatching { wm.removeView(it) } }
        view = null
    }
}
