package com.arc.launcher.system

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.arc.launcher.data.WidgetOption
import com.arc.launcher.data.WidgetSource
import com.arc.launcher.data.HomeGrid
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap

class ArcWidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        ArcWidgetHostView(context)

    companion object { const val HOST_ID = 0x4152 }
}

/** Widget view that reports a long press (for the move / resize / remove menu) without breaking taps and scrolls. */
class ArcWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    /** Called by the error view's Retry button: the host re-creates this widget's view. */
    var onRetry: (() -> Unit)? = null
    private val handler = Handler(Looper.getMainLooper())
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private var lastW = -1
    private var lastH = -1

    private val longPress = Runnable {
        fired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false; downX = ev.x; downY = ev.y
                handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) handler.removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> handler.removeCallbacks(longPress)
        }
        return fired
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) handler.removeCallbacks(longPress)
        return fired || super.onTouchEvent(event)
    }

    /** Tells the widget how big it is (in dp) so it can pick a layout. */
    @Suppress("DEPRECATION")
    fun reportSize(widthDp: Int, heightDp: Int) {
        if (widthDp <= 0 || heightDp <= 0) return
        if (widthDp == lastW && heightDp == lastH) return
        lastW = widthDp; lastH = heightDp
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp.toFloat(), heightDp.toFloat())))
            } else {
                updateAppWidgetSize(Bundle(), widthDp, heightDp, widthDp, heightDp)
            }
        }.onFailure { Log.w(TAG, "updateAppWidgetSize failed for $appWidgetId", it) }
    }

    /** Shown instead of Android's "Couldn't add widget": says so, offers Retry, and long-press still opens the menu. */
    override fun getErrorView(): View {
        Log.w(TAG, "Widget $appWidgetId (${appWidgetInfo?.provider?.flattenToShortString()}) failed to load")
        val ctx = context
        val dp = ctx.resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 16 * dp
                setColor(0x55000000)
            }
            addView(TextView(ctx).apply {
                text = "Widget didn't load"
                setTextColor(android.graphics.Color.WHITE)
                gravity = Gravity.CENTER
            })
            addView(Button(ctx).apply {
                text = "Retry"
                setOnClickListener { Log.i(TAG, "Retry widget $appWidgetId"); onRetry?.invoke() }
            })
            setOnLongClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onLongPress?.invoke(); true }
        }
    }

    private companion object { const val TAG = "ArcWidget" }
}

class AndroidWidgetSource(private val context: Context) : WidgetSource {
    private val awm get() = AppWidgetManager.getInstance(context)
    private val previews = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(60)

    override fun options(): List<WidgetOption> {
        val pm = context.packageManager
        val density = context.resources.displayMetrics.density
        val providers = runCatching { awm.installedProviders }.getOrDefault(emptyList())
        android.util.Log.i("ArcWidgets", "Found ${providers.size} widget providers")
        return providers.mapNotNull { info ->
            runCatching {
                val pkg = info.provider.packageName
                val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                val (cols, rows) = defaultCells(info, density)
                WidgetOption(
                    provider = info.provider.flattenToString(),
                    label = runCatching { info.loadLabel(pm) }.getOrNull() ?: appLabel,
                    appLabel = appLabel,
                    rows = rows,
                    cols = cols,
                )
            }.getOrNull()
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, WidgetOption::appLabel).thenBy(String.CASE_INSENSITIVE_ORDER, WidgetOption::label))
    }

    override fun exists(id: Int) = runCatching { awm.getAppWidgetInfo(id) != null }.getOrDefault(true)

    override fun minSize(id: Int): Pair<Int, Int> = runCatching {
        val info = awm.getAppWidgetInfo(id) ?: return@runCatching 1 to 1
        val dm = context.resources.displayMetrics
        // The widget's own size is the floor: shrinking further squashes its content. Measured against Arc's real cells.
        val cellW = dm.widthPixels / dm.density / HomeGrid.COLS
        val cellH = dm.heightPixels / dm.density * HOME_SHARE / HomeGrid.ROWS
        HomeGrid.cellsFor(info.minWidth / dm.density, cellW, HomeGrid.COLS) to
            HomeGrid.cellsFor(info.minHeight / dm.density, cellH, HomeGrid.ROWS)
    }.getOrDefault(1 to 1)

    /** The widget's preview picture, or its app icon when it has none. */
    override suspend fun preview(option: WidgetOption): androidx.compose.ui.graphics.ImageBitmap? {
        previews.get(option.provider)?.let { return it }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val info = awm.installedProviders.firstOrNull { it.provider.flattenToString() == option.provider } ?: return@runCatching null
                val dpi = context.resources.displayMetrics.densityDpi
                val d = info.loadPreviewImage(context, dpi) ?: info.loadIcon(context, dpi) ?: return@runCatching null
                val w = d.intrinsicWidth.takeIf { it > 0 } ?: 256
                val h = d.intrinsicHeight.takeIf { it > 0 } ?: 256
                val scale = minOf(1f, 640f / maxOf(w, h))
                d.toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1)).asImageBitmap()
            }.getOrNull()
        }?.also { previews.put(option.provider, it) }
    }
}

/** Rough share of the screen height the Home grid gets (the rest is status bar, dock and page dots). */
private const val HOME_SHARE = 0.72f

/** Default size in cells: Android 12's target cells when given, otherwise from minWidth/minHeight. */
internal fun defaultCells(info: AppWidgetProviderInfo, density: Float): Pair<Int, Int> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
        return info.targetCellWidth.coerceIn(1, HomeGrid.COLS) to info.targetCellHeight.coerceIn(1, HomeGrid.ROWS)
    }
    return HomeGrid.cellsForDp((info.minWidth / density).toInt(), HomeGrid.COLS) to
        HomeGrid.cellsForDp((info.minHeight / density).toInt(), HomeGrid.ROWS)
}

/** Needs its setup screen before it can be shown (Android 12+ lets widgets mark setup as optional). */
internal fun needsConfiguration(info: AppWidgetProviderInfo?): Boolean {
    if (info?.configure == null) return false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
    ) return false
    return true
}

/** Recent widget-related lines from this app's own log (logcat only shows our process's lines to us). */
object WidgetLog {
    private val pattern = Regex("AppWidget|RemoteViews|Arc|Widget")

    fun filter(lines: List<String>): List<String> = lines.filter { pattern.containsMatchIn(it) }

    fun collect(): String {
        val pid = android.os.Process.myPid()
        val raw = runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-t", "400", "--pid=$pid"))
            val out = p.inputStream.bufferedReader().readLines()
            runCatching { p.waitFor() }
            out
        }.getOrElse { listOf("logcat failed: $it") }
        val header = "Arc widget log · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
        val lines = filter(raw)
        return (listOf(header, "${lines.size} of ${raw.size} lines") + lines).joinToString("\n")
    }
}
