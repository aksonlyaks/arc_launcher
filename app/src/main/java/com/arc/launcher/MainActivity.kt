package com.arc.launcher

import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import android.os.SystemClock
import com.arc.launcher.data.AppLockSession
import com.arc.launcher.system.AppAuthenticator
import com.arc.launcher.system.SystemAppAuthenticator
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.arc.launcher.data.AndroidContactSource
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.GestureAction
import com.arc.launcher.system.ActionResult
import com.arc.launcher.system.ArcAccessibilityService
import com.arc.launcher.system.ArcNotificationListener
import com.arc.launcher.data.NotificationBadges
import android.service.notification.NotificationListenerService
import com.arc.launcher.system.SystemActions
import com.arc.launcher.data.PackageIconProvider
import com.arc.launcher.data.PackageManagerAppSource
import com.arc.launcher.data.SharedPrefsLayoutStore
import com.arc.launcher.ui.LauncherScreen
import com.arc.launcher.ui.LauncherTheme
import com.arc.launcher.ui.PlaceholderWidget
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.system.AndroidWidgetSource
import com.arc.launcher.system.ArcWidgetHost
import com.arc.launcher.system.ArcWidgetHostView
import android.appwidget.AppWidgetManager
import android.view.ViewGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import android.util.Log
import com.arc.launcher.system.WidgetLog
import com.arc.launcher.system.defaultCells
import com.arc.launcher.system.needsConfiguration

class MainActivity : FragmentActivity() {

    private val vm: LauncherViewModel by viewModels {
        viewModelFactory {
            initializer {
                LauncherViewModel(
                    PackageManagerAppSource(applicationContext),
                    SharedPrefsLayoutStore(applicationContext),
                    contactSource = AndroidContactSource(applicationContext),
                    badges = NotificationBadges.counts,
                    notifyWeek = com.arc.launcher.data.NotificationTally.counts,
                    widgetSource = widgetSource,
                    usageSource = com.arc.launcher.system.AndroidUsageSource(applicationContext),
                )
            }
        }
    }
    private val icons by lazy { PackageIconProvider(applicationContext) }
    private val widgetSource by lazy { AndroidWidgetSource(applicationContext) }
    private val widgetHost by lazy { ArcWidgetHost(applicationContext) }
    private val widgetManager by lazy { AppWidgetManager.getInstance(applicationContext) }
    private val widgetViews = HashMap<Int, ArcWidgetHostView>()
    /** Bumped to re-create a widget's view (the error view's Retry). */
    private val widgetRevision = mutableStateMapOf<Int, Int>()

    /** A widget being bound / configured: its id and default size in cells. */
    private data class PendingWidget(val id: Int, val cols: Int, val rows: Int)
    private var pendingWidget: PendingWidget? = null

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val p = pendingWidget ?: return@registerForActivityResult
        Log.i(TAG, "Bind result for ${p.id}: ${result.resultCode}")
        if (result.resultCode == RESULT_OK) configureOrAdd(p) else cancelWidget(p.id)
    }

    /** Fallback for widgets whose setup screen can't be started through the widget host. */
    private val configureWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val p = pendingWidget ?: return@registerForActivityResult
        pendingWidget = null
        Log.i(TAG, "Configure (fallback) result for ${p.id}: ${result.resultCode}")
        if (result.resultCode == RESULT_OK) placeWidget(p) else cancelWidget(p.id)
    }
    private var isDefault by mutableStateOf(true)
    private var a11yOn by mutableStateOf(false)
    private var badgesOn by mutableStateOf(false)

    private val roleRequest = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = isDefaultLauncher()
        if (!isDefault) openHomeSettings()
    }

    private val calendarPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.onEvent(LauncherEvent.RefreshUsage) // refreshes the widgets too
    }

    private val deviceInfo by lazy { com.arc.launcher.system.AndroidDeviceInfo(this) }

    private val contactsPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(this, "Contacts stay hidden from search", Toast.LENGTH_SHORT).show()
        vm.onEvent(LauncherEvent.ContactsPermissionChanged)
    }

    /** Confirms identity for locked apps. Replaceable in tests. */
    internal lateinit var authenticator: AppAuthenticator
    internal val lockSession = AppLockSession(clock = { SystemClock.elapsedRealtime() })

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            lockSession.lockAll()
            // Ready the cover for when the phone wakes.
            // While charging with Standby on, standby takes the cover's place.
            val look = vm.state.value.appearance
            val standby = look.standby && com.arc.launcher.system.DockSignalsReader.charging(this@MainActivity)
            if (look.cover && !standby) runCatching { startActivity(com.arc.launcher.cover.CoverActivity.intent(this@MainActivity)) }
        }
    }

    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(this, "Weather needs approximate location", Toast.LENGTH_SHORT).show()
    }

    private val netPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[android.Manifest.permission.ACCESS_FINE_LOCATION] != true) Toast.makeText(this, "Band and tower need precise location", Toast.LENGTH_SHORT).show()
        else if (!com.arc.launcher.system.NetDetailsReader.locationOn(this)) safeStart(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            icons.clear()
            vm.refresh()
        }
    }

    /** Standby photos: a folder the user picks; Arc keeps read access to it. */
    private val photoFolder = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val look = vm.state.value.appearance
        vm.onEvent(LauncherEvent.SetAppearance(look.copy(standbyCfg = look.standbyCfg.copy(photos = true, photoFolder = uri.toString()))))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(applicationContext)
        CrashLog.showIfAny(this)
        com.arc.launcher.system.ArcNotificationListener.publishTally(applicationContext)
        com.arc.launcher.data.Shortcuts.source = com.arc.launcher.system.LauncherShortcuts(applicationContext)
        com.arc.launcher.system.ClipCapture.init(applicationContext)
        com.arc.launcher.system.SmartCardsFeed.init(applicationContext)
        runCatching { com.arc.launcher.system.EqEngine.start(applicationContext) }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
        // Screen off ends every app-lock unlock. (Protected system broadcast; must be registered at runtime.)
        ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_EXPORTED)
        authenticator = SystemAppAuthenticator(this)

        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            LauncherTheme(state.appearance) {
                androidx.compose.runtime.CompositionLocalProvider(com.arc.launcher.ui.LocalDeviceInfo provides deviceInfo) {
                LauncherScreen(
                    state, icons, isDefault, ::handle, accessibilityEnabled = a11yOn, notificationAccess = badgesOn,
                    widgetContent = { spot, onLongPress, modifier -> HostedWidget(spot, onLongPress, modifier) },
                    widgetPreview = { widgetSource.preview(it) },
                )
                }
                // Decode every icon in the background so the drawer never loads icons while scrolling.
                val shaped = state.appearance.iconShape != com.arc.launcher.data.IconShape.SYSTEM
                LaunchedEffect(state.apps, shaped) { icons.prewarm(state.apps, shaped) }
                val unified = state.appearance.iconStyle.unified
                LaunchedEffect(state.apps, unified) { if (unified) icons.prewarmGlyphs(state.apps) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { widgetHost.startListening() }
    }

    override fun onStop() {
        super.onStop()
        runCatching { widgetHost.stopListening() }
    }

    @Composable
    private fun HostedWidget(spot: WidgetSpot, onLongPress: () -> Unit, modifier: Modifier) {
        val info = runCatching { widgetManager.getAppWidgetInfo(spot.id) }.getOrNull()
        if (info == null) {
            PlaceholderWidget(spot.copy(), onLongPress, modifier)
            return
        }
        val revision = widgetRevision[spot.id] ?: 0
        BoxWithConstraints(modifier) {
            val w = maxWidth.value.toInt()
            val h = maxHeight.value.toInt()
            key(spot.id, revision) {
                AndroidView(
                    factory = { ctx ->
                        widgetViews.getOrPut(spot.id) {
                            Log.i(TAG, "Creating view for widget ${spot.id} (${info.provider.flattenToShortString()})")
                            widgetHost.createView(ctx, spot.id, info) as ArcWidgetHostView
                        }.also { (it.parent as? ViewGroup)?.removeView(it) }
                    },
                    update = { v ->
                        v.onLongPress = onLongPress
                        v.onRetry = { retryWidget(spot.id) }
                        v.reportSize(w, h)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    /** Drops the cached view so the next composition asks the host for a fresh one. */
    private fun retryWidget(id: Int) {
        widgetViews.remove(id)
        widgetRevision[id] = (widgetRevision[id] ?: 0) + 1
    }

    private fun pickWidget(option: com.arc.launcher.data.WidgetOption) {
        val provider = ComponentName.unflattenFromString(option.provider) ?: return
        val minFit = vm.state.value.hasRoomFor(1, 1)
        if (!minFit) { noRoom(); return }
        val id = widgetHost.allocateAppWidgetId()
        val p = PendingWidget(id, option.cols, option.rows)
        pendingWidget = p
        val allowed = runCatching { widgetManager.bindAppWidgetIdIfAllowed(id, provider) }.getOrDefault(false)
        Log.i(TAG, "Picked ${option.provider} as $id (${option.cols}x${option.rows}), bound without asking: $allowed")
        if (allowed) {
            configureOrAdd(p)
        } else {
            val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
            runCatching { bindWidget.launch(ask) }.onFailure {
                cancelWidget(id)
                Toast.makeText(this, "Couldn't add that widget", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Runs the widget's own setup screen when it needs one (not when Android 12+ marks setup optional), then places it.
     * The widget is only added once setup reports RESULT_OK.
     */
    private fun configureOrAdd(p: PendingWidget) {
        val info = runCatching { widgetManager.getAppWidgetInfo(p.id) }.getOrNull()
        // The real default size is known now that the widget is bound.
        val sized = info?.let { val (c, r) = defaultCells(it, resources.displayMetrics.density); p.copy(cols = c, rows = r) } ?: p
        if (needsConfiguration(info)) {
            pendingWidget = sized
            try {
                widgetHost.startAppWidgetConfigureActivityForResult(this, p.id, 0, REQUEST_CONFIGURE_WIDGET, null)
                Log.i(TAG, "Started configure for ${p.id} via host")
                return
            } catch (e: Exception) {
                Log.w(TAG, "Host configure failed for ${p.id}, trying the intent", e)
            }
            try {
                configureWidget.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                        .setComponent(info!!.configure)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, p.id)
                )
                return
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't start configure for ${p.id}", e)
                cancelWidget(p.id)
                Toast.makeText(this, "Couldn't open that widget's setup", Toast.LENGTH_SHORT).show()
                return
            }
        }
        pendingWidget = null
        placeWidget(sized)
    }

    private fun placeWidget(p: PendingWidget) {
        if (vm.addWidget(p.id, p.cols, p.rows)) {
            Log.i(TAG, "Placed widget ${p.id}")
        } else {
            cancelWidget(p.id)
            noRoom()
        }
    }

    private fun noRoom() = Toast.makeText(this, "No room on Home for this widget", Toast.LENGTH_SHORT).show()

    private fun copyWidgetLog() {
        lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) { WidgetLog.collect() }
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Arc widget log", text))
            Toast.makeText(this@MainActivity, "Widget log copied — paste it in the chat", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cancelWidget(id: Int) {
        pendingWidget = null
        runCatching { widgetHost.deleteAppWidgetId(id) }
    }

    @Deprecated("Widget configure screens only report back through onActivityResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE_WIDGET) return
        val p = pendingWidget ?: return
        pendingWidget = null
        Log.i(TAG, "Configure result for ${p.id}: $resultCode")
        if (resultCode == RESULT_OK) placeWidget(p) else cancelWidget(p.id)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android only lets the app in front read the clipboard, so Arc saves what was copied each time Home comes back.
        if (hasFocus) com.arc.launcher.system.ClipCapture.capture(this)
    }

    override fun onResume() {
        super.onResume()
        if (vm.state.value.loaded) vm.onEvent(LauncherEvent.RefreshUsage)
        isDefault = isDefaultLauncher()
        a11yOn = ArcAccessibilityService.isEnabled(this)
        badgesOn = ArcNotificationListener.isEnabled(this)
        if (badgesOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Ask the system to (re)bind the listener in case it was killed.
            runCatching { NotificationListenerService.requestRebind(ArcNotificationListener.component(this)) }
        } else if (!badgesOn) {
            NotificationBadges.clear()
        }
        vm.refresh()
    }

    /** Pressing Home while already on the launcher: return to the home screen. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        vm.closeDrawer()
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        unregisterReceiver(screenOffReceiver)
        super.onDestroy()
    }

    internal fun handle(event: LauncherEvent) {
        when (event) {
            is LauncherEvent.SetLocked -> {
                if (event.locked) vm.onEvent(event)
                else withAuth(event.app, "Unlock ${event.app.label}") { vm.onEvent(event) }
            }
            is LauncherEvent.Launch -> launch(event.app)
            is LauncherEvent.ShowAppInfo -> safeStart(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", event.app.packageName, null))
            )
            is LauncherEvent.Uninstall -> safeStart(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", event.app.packageName, null))
            )
            LauncherEvent.SetDefaultLauncher -> requestDefault()
            LauncherEvent.EnableAccessibility -> openAccessibilitySettings()
            LauncherEvent.EnableNotificationAccess -> openNotificationAccessSettings()
            LauncherEvent.ChangeWallpaper -> {
                if (!safeStart(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Choose wallpaper"))) Unit
            }
            LauncherEvent.AllowContacts -> contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
            is LauncherEvent.OpenContact -> {
                if (safeStart(Intent(Intent.ACTION_VIEW, event.contact.uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) vm.closeDrawer()
            }
            is LauncherEvent.OpenSetting -> {
                if (safeStart(Intent(event.shortcut.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) ||
                    safeStart(Intent(Settings.ACTION_SETTINGS))) vm.closeDrawer()
            }
            is LauncherEvent.WebSearch -> webSearch(event.query)
            is LauncherEvent.GestureDetected -> {
                val action = vm.actionFor(event.gesture)
                if (action.isSystem) runSystemAction(action) else vm.onEvent(event)
            }
            is LauncherEvent.PickWidget -> {
                vm.onEvent(event)
                if (com.arc.launcher.data.BuiltInWidget.of(event.option) == null) pickWidget(event.option)
            }
            is LauncherEvent.WidgetTap -> openWidgetTarget(event)
            LauncherEvent.RequestCalendarAccess -> calendarPermission.launch(android.Manifest.permission.READ_CALENDAR)
            LauncherEvent.RequestActivityAccess -> if (android.os.Build.VERSION.SDK_INT >= 29) {
                calendarPermission.launch(android.Manifest.permission.ACTIVITY_RECOGNITION)
            }
            is LauncherEvent.Media -> deviceInfo.mediaCommand(event.command)
            LauncherEvent.RequestNetDetailsAccess ->
                if (com.arc.launcher.system.NetDetailsReader.hasLocation(this)) safeStart(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                else netPermission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
            LauncherEvent.RequestLocation -> locationPermission.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            LauncherEvent.RequestOverlayPermission -> safeStart(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            LauncherEvent.OpenScreensaverSettings -> {
                if (!runCatching { startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
                    safeStart(Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            LauncherEvent.PreviewCover -> safeStart(com.arc.launcher.cover.CoverActivity.intent(this))
            LauncherEvent.PickStandbyPhotos -> runCatching { photoFolder.launch(null) }
            LauncherEvent.PreviewStandby -> safeStart(com.arc.launcher.cover.StandbyActivity.intent(this, preview = true))
            is LauncherEvent.OpenPackage -> packageManager.getLaunchIntentForPackage(event.pkg)?.let { safeStart(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            is LauncherEvent.RemovePage -> {
                vm.state.value.widgets.filter { it.placed && it.page == event.page }.forEach { w ->
                    if (w.id >= 0) runCatching { widgetHost.deleteAppWidgetId(w.id) }
                    widgetViews.remove(w.id)
                }
                vm.onEvent(event)
            }
            is LauncherEvent.RemoveWidget -> {
                vm.onEvent(event)
                widgetViews.remove(event.id)
                if (event.id >= 0) runCatching { widgetHost.deleteAppWidgetId(event.id) }
            }
            is LauncherEvent.AddWidget -> if (!vm.addWidget(event.id, event.cols, event.rows)) { cancelWidget(event.id); noRoom() }
            LauncherEvent.CopyWidgetLog -> copyWidgetLog()
            LauncherEvent.RequestUsageAccess -> safeStart(
                Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            else -> vm.onEvent(event)
        }
    }

    /** The Clock app: the standard alarms screen, then known clock apps (Realme/Oppo, Google, Samsung…), then any app called "Clock". */
    private fun clockIntents(): List<Intent> {
        val known = listOf(
            "com.coloros.alarmclock", "com.oplus.alarmclock", "com.google.android.deskclock", "com.android.deskclock",
            "com.sec.android.app.clockpackage", "com.miui.clock", "com.oneplus.deskclock", "com.huawei.deskclock", "com.vivo.alarmclock",
        )
        val byLabel = vm.state.value.apps.filter { it.label.equals("Clock", true) || it.label.equals("Clock & alarm", true) }
            .mapNotNull { packageManager.getLaunchIntentForPackage(it.packageName) }
        val showAlarms = Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
        return listOfNotNull(showAlarms.takeIf { it.resolveActivity(packageManager) != null }) +
            known.mapNotNull { packageManager.getLaunchIntentForPackage(it) } + byLabel
    }

    /** Built-in widget taps: open the matching system screen, trying fallbacks in order. */
    private fun openWidgetTarget(tap: LauncherEvent.WidgetTap) {
        val tries: List<Intent> = when {
            tap.kind.isClock -> clockIntents()
            else -> when (tap.kind) {
            com.arc.launcher.data.BuiltInWidget.CALENDAR -> listOfNotNull(
                tap.eventId?.let {
                    Intent(Intent.ACTION_VIEW, android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, it))
                },
                Intent(Intent.ACTION_VIEW, android.provider.CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
                    .appendPath(System.currentTimeMillis().toString()).build()),
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR),
            )
            com.arc.launcher.data.BuiltInWidget.BATTERY -> listOf(
                Intent(Intent.ACTION_POWER_USAGE_SUMMARY), Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            )
            com.arc.launcher.data.BuiltInWidget.SCREEN_TIME -> listOfNotNull(
                packageManager.getLaunchIntentForPackage("com.google.android.apps.wellbeing"),
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            )
            com.arc.launcher.data.BuiltInWidget.WORLD_CLOCK -> clockIntents()
            com.arc.launcher.data.BuiltInWidget.STEPS -> listOfNotNull(packageManager.getLaunchIntentForPackage("com.google.android.apps.fitness"))
            com.arc.launcher.data.BuiltInWidget.WEATHER -> listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=weather")),
            )
            else -> emptyList()
            }
        }
        val opened = tries.any { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
        if (!opened && tries.isNotEmpty()) Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show()
    }

    private fun runSystemAction(action: GestureAction) {
        val result = when (action) {
            GestureAction.Notifications -> SystemActions.openNotifications(this)
            GestureAction.QuickSettings -> SystemActions.openQuickSettings(this)
            GestureAction.LockScreen -> SystemActions.lockScreen()
            GestureAction.RecentApps -> SystemActions.recents()
            is GestureAction.LaunchApp -> {
                vm.state.value.apps.firstOrNull { it.key == action.appKey }?.let { launch(it) }
                    ?: Toast.makeText(this, "That app isn't installed any more", Toast.LENGTH_SHORT).show()
                ActionResult.DONE
            }
            else -> ActionResult.DONE
        }
        when (result) {
            ActionResult.DONE -> Unit
            ActionResult.UNSUPPORTED -> Toast.makeText(this, "${action.title} needs Android 9 or newer", Toast.LENGTH_SHORT).show()
            ActionResult.NEEDS_ACCESSIBILITY -> AlertDialog.Builder(this)
                .setTitle("Turn on Arc gestures")
                .setMessage(
                    "\"${action.title}\" needs Arc's accessibility service. It is only used for gestures and doesn't read your screen.\n\n" +
                        "Settings › Accessibility › Installed apps › Arc Launcher gestures › On.\n\n" +
                        "If the switch is greyed out (Android 13+), open App info › ⋮ › Allow restricted settings first."
                )
                .setPositiveButton("Open settings") { _, _ -> openAccessibilitySettings() }
                .setNegativeButton("Not now", null)
                .show()
        }
    }

    private fun webSearch(query: String) {
        val ok = runCatching {
            startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query))
        }.isSuccess || safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))))
        if (ok) vm.closeDrawer()
    }

    private fun openNotificationAccessSettings() {
        safeStart(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun openAccessibilitySettings() {
        safeStart(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    /** Runs [action] right away, or after fingerprint / screen-lock confirmation when the device has a lock. */
    private fun withAuth(app: AppInfo, title: String, action: () -> Unit) {
        if (!authenticator.isAvailable()) {
            Toast.makeText(this, "Set a screen lock to protect locked apps", Toast.LENGTH_LONG).show()
            action()
            return
        }
        authenticator.authenticate(title) {
            lockSession.markUnlocked(app.key)
            action()
        }
    }

    private fun launch(app: AppInfo) {
        if (lockSession.needsAuth(app.key, vm.state.value.locked)) {
            withAuth(app, "Open ${app.label}") { startApp(app) }
        } else {
            startApp(app)
        }
    }

    private fun startApp(app: AppInfo) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.packageName, app.activityName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        if (safeStart(intent)) { vm.recordLaunch(app); vm.closeDrawer() } else vm.refresh()
    }

    private fun safeStart(intent: Intent): Boolean = try {
        startActivity(intent); true
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(this, "Can't open that app", Toast.LENGTH_SHORT).show(); false
    } catch (e: SecurityException) {
        Toast.makeText(this, "Not allowed to open that app", Toast.LENGTH_SHORT).show(); false
    }

    private fun isDefaultLauncher(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == packageName
    }

    private fun requestDefault() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleRequest.launch(rm.createRequestRoleIntent(RoleManager.ROLE_HOME))
                return
            }
        }
        openHomeSettings()
    }

    private fun openHomeSettings() {
        if (!safeStart(Intent(Settings.ACTION_HOME_SETTINGS))) safeStart(Intent(Settings.ACTION_SETTINGS))
    }

    private companion object {
        const val REQUEST_CONFIGURE_WIDGET = 0x5764
        const val TAG = "ArcWidget"
    }
}

/** Saves the last crash so it can be shown (and copied) the next time the launcher opens. */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(context.applicationContext, previous))
    }

    fun showIfAny(activity: android.app.Activity) {
        val f = java.io.File(activity.filesDir, FILE)
        if (!f.exists()) return
        val text = runCatching { f.readText() }.getOrDefault("")
        f.delete()
        if (text.isBlank()) return
        android.app.AlertDialog.Builder(activity)
            .setTitle("Arc Launcher stopped last time")
            .setMessage(text.take(1500))
            .setPositiveButton("Copy details") { _, _ ->
                val cm = activity.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Arc crash", text))
                Toast.makeText(activity, "Copied — paste it in the chat", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private class Handler(private val context: Context, private val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            runCatching {
                val trace = android.util.Log.getStackTraceString(e)
                java.io.File(context.filesDir, FILE).writeText(
                    "Arc ${BuildConfigInfo.version(context)} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}\n\n$trace",
                )
            }
            next?.uncaughtException(t, e)
        }
    }
}

private object BuildConfigInfo {
    fun version(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
}
