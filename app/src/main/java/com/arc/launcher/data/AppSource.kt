package com.arc.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface AppSource {
    fun loadApps(): List<AppInfo>
    /** Keys of sensible first-run dock apps (phone, messages, browser, camera, …). */
    fun defaultDock(apps: List<AppInfo>): List<String>
}

class PackageManagerAppSource(private val context: Context) : AppSource {
    private val pm: PackageManager = context.packageManager

    override fun loadApps(): List<AppInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo to it }
            .filter { (ai, _) -> ai.packageName != context.packageName }
            .map { (ai, ri) -> AppInfo(ri.loadLabel(pm).toString(), ai.packageName, ai.name) }
            .distinctBy { it.key }
    }

    override fun defaultDock(apps: List<AppInfo>): List<String> {
        val candidates = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY),
        )
        val byPackage = apps.groupBy { it.packageName }
        return candidates.mapNotNull { intent ->
            val pkg = runCatching {
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            }.getOrNull()
            pkg?.let { byPackage[it]?.firstOrNull()?.key }
        }.distinct().take(HomeLayout.DOCK_CAPACITY)
    }
}

interface IconProvider {
    /** [shaped]: return a full-bleed square icon that the UI clips to the chosen shape. */
    suspend fun icon(app: AppInfo, shaped: Boolean = false): ImageBitmap?
    /** Already-loaded icon, so scrolling never shows a placeholder for icons seen before. */
    fun cached(app: AppInfo, shaped: Boolean = false): ImageBitmap? = null
    /** One-colour version of the icon (white, shape in alpha) for unified icon styles; null if none can be made. */
    suspend fun glyph(app: AppInfo): ImageBitmap? = null
    /** Whether [glyph] was already tried for this app, and its result. */
    fun cachedGlyph(app: AppInfo): Result<ImageBitmap?>? = null
}

class PackageIconProvider(context: Context) : IconProvider {
    private val pm = context.packageManager
    private val sizePx = (56 * context.resources.displayMetrics.density).toInt()
    private val cache = LruCache<String, ImageBitmap>(600)

    private fun cacheKey(app: AppInfo, shaped: Boolean) = if (shaped) "s|" + app.key else app.key

    override fun cached(app: AppInfo, shaped: Boolean): ImageBitmap? = cache.get(cacheKey(app, shaped))

    override suspend fun icon(app: AppInfo, shaped: Boolean): ImageBitmap? {
        cached(app, shaped)?.let { return it }
        return withContext(Dispatchers.IO) { load(app, shaped) }?.also { cache.put(cacheKey(app, shaped), it) }
    }

    /** Loads every icon in the background so the drawer scrolls without loading work. */
    suspend fun prewarm(apps: List<AppInfo>, shaped: Boolean) = withContext(Dispatchers.IO) {
        apps.forEach { app ->
            if (cached(app, shaped) == null) load(app, shaped)?.let { cache.put(cacheKey(app, shaped), it) }
        }
    }

    private val glyphs = LruCache<String, Result<ImageBitmap?>>(600)

    override fun cachedGlyph(app: AppInfo): Result<ImageBitmap?>? = glyphs.get(app.key)

    override suspend fun glyph(app: AppInfo): ImageBitmap? {
        cachedGlyph(app)?.let { return it.getOrNull() }
        val g = withContext(Dispatchers.Default) { runCatching { makeGlyph(drawableOf(app), sizePx) }.getOrNull() }
        glyphs.put(app.key, Result.success(g))
        return g
    }

    /** Makes the one-colour glyphs in the background so a style switch draws at once. */
    suspend fun prewarmGlyphs(apps: List<AppInfo>) = apps.forEach { glyph(it) }

    private fun drawableOf(app: AppInfo): Drawable = runCatching {
        pm.getActivityIcon(ComponentName(app.packageName, app.activityName))
    }.getOrElse { pm.defaultActivityIcon }

    private fun load(app: AppInfo, shaped: Boolean): ImageBitmap? {
        val drawable = drawableOf(app)
        return runCatching {
            (if (shaped) fullBleed(drawable, sizePx) else drawable.toBitmap(sizePx, sizePx)).asImageBitmap()
        }.getOrNull()
    }

    fun clear() { cache.evictAll(); glyphs.evictAll() }

    companion object {
        /** One-colour glyph: the app's own monochrome layer (Android 13+), else one made by [GlyphMaker]. */
        fun makeGlyph(d: Drawable, size: Int): ImageBitmap? {
            val inset = size / 4
            fun layer(l: Drawable?): IntArray? = l?.let {
                val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                it.setBounds(-inset, -inset, size + inset, size + inset)
                it.draw(Canvas(bmp))
                pixels(bmp)
            }
            val mono = if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable) layer(d.monochrome) else null
            val out = when {
                mono != null -> GlyphMaker.fromAlpha(mono)
                d is AdaptiveIconDrawable -> GlyphMaker.derive(layer(d.foreground), pixels(fullBleed(d, size)), size, size)
                else -> {
                    val px = pixels(d.toBitmap(size, size))
                    GlyphMaker.derive(px, px, size, size)
                }
            } ?: return null
            return Bitmap.createBitmap(out, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
        }

        private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

        /**
         * Square icon without the system mask. Adaptive icons draw both layers edge to edge (the layers are 50%
         * larger than the visible icon); legacy icons are centred on a white tile.
         */
        fun fullBleed(d: Drawable, size: Int): Bitmap {
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            if (d is AdaptiveIconDrawable) {
                val inset = size / 4
                listOfNotNull(d.background, d.foreground).forEach { layer ->
                    layer.setBounds(-inset, -inset, size + inset, size + inset)
                    layer.draw(canvas)
                }
            } else {
                canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), android.graphics.Paint().apply { color = android.graphics.Color.WHITE })
                val pad = (size * 0.16f).toInt()
                d.toBitmap(size - 2 * pad, size - 2 * pad).let { canvas.drawBitmap(it, pad.toFloat(), pad.toFloat(), null) }
            }
            return bmp
        }
    }
}
