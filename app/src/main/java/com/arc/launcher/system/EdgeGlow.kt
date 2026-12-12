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
import com.arc.launcher.data.EdgeLight
import com.arc.launcher.data.EdgeMode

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
    /** Hidden in landscape, where full-screen video and games run. */
    private var fullScreen = isLandscape(resources.configuration)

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
        if (fullScreen || strength <= 0f || width == 0 || height == 0) return
        val pic = glowPicture(width, height)
        drawPaint.alpha = (255 * strength).toInt().coerceIn(0, 255)
        dst.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(pic, null, dst, drawPaint)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cache?.recycle(); cache = null
    }
}

/**
 * Shows the glow over other apps, from the accessibility service (an accessibility overlay needs no
 * "display over other apps" permission and never takes touches).
 */
class EdgeGlow(private val context: Context) {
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
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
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
