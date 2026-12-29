package com.arc.launcher.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import com.arc.launcher.data.UsageLists
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import kotlin.math.roundToInt
import kotlin.math.abs
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.Sort
import com.arc.launcher.data.next
import com.arc.launcher.data.UsageInfo
import com.arc.launcher.data.Gesture
import com.arc.launcher.data.IconSize
import com.arc.launcher.data.DrawerSort
import com.arc.launcher.data.DrawerSection
import com.arc.launcher.data.DrawerSections
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import com.arc.launcher.data.IconShape
import com.arc.launcher.data.RecentApps
import com.arc.launcher.data.WidgetOption
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.Widgets
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Satellite
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.launch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.arc.launcher.data.Accent
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.ThemeMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.key
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.zIndex
import com.arc.launcher.data.DragDrop
import com.arc.launcher.data.DropTarget
import com.arc.launcher.data.Folder
import com.arc.launcher.data.SlotBounds
import com.arc.launcher.data.BadgeStyle
import com.arc.launcher.data.NotificationBadges
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.arc.launcher.HomeItem
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.IconProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val labelStyle = TextStyle(
    color = Color.White,
    fontSize = 12.sp,
    shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 6f),
)

/** Label style for app names: white with shadow on the wallpaper, theme colour on panels. */
val LocalLabelStyle = staticCompositionLocalOf { labelStyle }
val LocalIconSize = staticCompositionLocalOf { 52.dp }
val LocalBadgeStyle = staticCompositionLocalOf { BadgeStyle.COUNT }
val LocalIconShape = staticCompositionLocalOf { IconShape.SYSTEM }
val LocalIconStyle = staticCompositionLocalOf { com.arc.launcher.data.IconStyle.ORIGINAL }

/** Superellipse (|x|^4 + |y|^4 = 1): the squircle used by many launchers. */
private val SquircleShape = GenericShape { size, _ ->
    val n = 64
    val a = size.width / 2f
    val b = size.height / 2f
    for (i in 0..n) {
        val t = 2.0 * Math.PI * i / n
        val c = kotlin.math.cos(t)
        val sn = kotlin.math.sin(t)
        val x = a + a * Math.signum(c) * Math.sqrt(kotlin.math.abs(c)).toFloat()
        val y = b + b * Math.signum(sn) * Math.sqrt(kotlin.math.abs(sn)).toFloat()
        if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat())
    }
    close()
}

/** The clip for [IconShape]; null means "leave the system icon as it is". */
fun IconShape.toShape(): Shape? = when (this) {
    IconShape.SYSTEM -> null
    IconShape.CIRCLE -> CircleShape
    IconShape.SQUIRCLE -> SquircleShape
    IconShape.ROUNDED -> RoundedCornerShape(22)
    IconShape.TEARDROP -> RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 12, bottomStartPercent = 50)
}

/** Placeholder used when no real widget host is available (tests, previews). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaceholderWidget(spot: WidgetSpot, onLongPress: () -> Unit, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.18f))
            .combinedClickable(onClick = {}, onLongClick = onLongPress),
        contentAlignment = Alignment.Center,
    ) { Text("Widget ${spot.id}", color = Color.White) }
}

typealias WidgetContent = @Composable (spot: WidgetSpot, onLongPress: () -> Unit, modifier: Modifier) -> Unit

/** Notification badge drawn at an icon's top-right corner. Nothing when [count] is 0. */
@Composable
fun NotificationBadge(count: Int, tag: String, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val dot = LocalBadgeStyle.current == BadgeStyle.DOT
    val color = MaterialTheme.colorScheme.error
    if (dot) {
        Box(modifier.size(10.dp).clip(CircleShape).background(color).semantics { contentDescription = "New notifications" }.testTag(tag))
    } else {
        Box(
            modifier.heightIn(min = 18.dp).widthIn(min = 18.dp).clip(CircleShape).background(color).padding(horizontal = 4.dp)
                .semantics(mergeDescendants = true) { contentDescription = "$count notifications" }.testTag(tag),
            contentAlignment = Alignment.Center,
        ) {
            Text(NotificationBadges.label(count), color = MaterialTheme.colorScheme.onError, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
fun LauncherTheme(appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = when (appearance.theme) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val argb = appearance.accent.argb
    val scheme = when {
        argb == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        else -> {
            val c = Color(argb ?: Accent.BLUE.argb!!)
            if (dark) darkColorScheme(primary = c, secondary = c, tertiary = c)
            else lightColorScheme(primary = c, secondary = c, tertiary = c)
        }
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Provides theme-coloured labels for content drawn on a panel instead of the wallpaper. */
@Composable
private fun OnPanel(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLabelStyle provides TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp),
        content = content,
    )
}

/** Where an app's long-press menu is shown; decides which actions it offers. */
internal enum class MenuPlace { HOME, DOCK, DRAWER, FOLDER }

@Composable
fun LauncherScreen(
    state: LauncherState,
    icons: IconProvider,
    isDefaultLauncher: Boolean,
    onEvent: (LauncherEvent) -> Unit,
    showClock: Boolean = true,
    accessibilityEnabled: Boolean = false,
    notificationAccess: Boolean = false,
    widgetContent: WidgetContent = { spot, lp, m -> PlaceholderWidget(spot, lp, m) },
    widgetPreview: suspend (WidgetOption) -> ImageBitmap? = { null },
) {
    val hosted = widgetContent
    var editingNote by remember { mutableStateOf<Int?>(null) }
    @Suppress("NAME_SHADOWING")
    val widgetContent: WidgetContent = { spot, lp, m ->
        if (com.arc.launcher.data.BuiltInWidget.isBuiltIn(spot.id)) BuiltInWidgetView(spot, state, icons, onEvent, m) { editingNote = it }
        else hosted(spot, lp, m)
    }
    var folderPickerFor by remember { mutableStateOf<AppInfo?>(null) }
    var smartDockFor by remember { mutableStateOf<AppInfo?>(null) }
    val homeRoom = state.homeHasRoom
    val menus = remember(state.layout, state.locked, homeRoom, onEvent) { MenuBuilder(state.layout, state.locked, homeRoom, onEvent, { folderPickerFor = it }) { smartDockFor = it } }

    BackHandler(enabled = state.drawerOpen) { onEvent(LauncherEvent.CloseDrawer) }
    CompositionLocalProvider(
        LocalIconSize provides state.appearance.iconSize.dp.dp,
        LocalBadgeStyle provides state.appearance.badgeStyle,
        LocalIconShape provides state.appearance.iconShape,
        LocalIconStyle provides state.appearance.iconStyle,
    ) {
    val homeDrag = remember { HomeDragState() }
    val latestState by rememberUpdatedState(state)
    val dropFromDrawer: (AppInfo, Offset) -> Unit = { app, pos ->
        val s = latestState
        val page = s.homePage.coerceIn(0, s.layout.pages - 1)
        val b = homeDrag.pageBounds[page]
        when {
            homeDrag.dockBounds?.contains(pos) == true -> onEvent(LauncherEvent.PinDock(app))
            b != null && b.contains(pos) && b.width > 0f && b.height > 0f -> {
                val x = ((pos.x - b.left) / (b.width / HomeGrid.COLS)).toInt().coerceIn(0, HomeGrid.COLS - 1)
                val y = ((pos.y - b.top) / (b.height / HomeGrid.ROWS)).toInt().coerceIn(0, HomeGrid.ROWS - 1)
                onEvent(LauncherEvent.PlaceOnHome(app, page, x, y))
            }
            else -> onEvent(LauncherEvent.PlaceOnHome(app, page, -1, -1))
        }
    }
    CompositionLocalProvider(LocalHomeDrag provides homeDrag) {
    Box(Modifier.fillMaxSize().trackHomeDrag(homeDrag, dropFromDrawer).testTag("launcher_root")) {
        HomeContent(state, icons, isDefaultLauncher, showClock, menus, onEvent, widgetContent)
        AnimatedVisibility(
            visible = state.drawerOpen,
            enter = slideInVertically { it / 3 } + fadeIn(),
            exit = slideOutVertically { it / 3 } + fadeOut(),
        ) {
            AppDrawer(state, icons, menus, onEvent)
        }
        if (state.settingsOpen) LauncherSettingsScreen(state, isDefaultLauncher, accessibilityEnabled, onEvent, notificationAccess)
        homeDrag.app?.let { app ->
            // The app under the finger while it's dragged from the drawer.
            val size = LocalIconSize.current
            val half = with(LocalDensity.current) { (size / 2).toPx() }
            Box(
                Modifier.offset { IntOffset((homeDrag.pointer.x - half).roundToInt(), (homeDrag.pointer.y - half).roundToInt()) }
                    .size(size).zIndex(10f).graphicsLayer { scaleX = 1.1f; scaleY = 1.1f; alpha = 0.9f }.testTag("drag_ghost"),
            ) { IconImage(app, icons, size, null) }
        }
    }
    }
    }

    state.openFolder?.let {
        CompositionLocalProvider(
            LocalBadgeStyle provides state.appearance.badgeStyle,
            LocalIconShape provides state.appearance.iconShape,
            LocalIconStyle provides state.appearance.iconStyle,
        ) { FolderDialog(it, state, icons, menus, onEvent) }
    }

    editingNote?.let { id ->
        when (com.arc.launcher.data.BuiltInWidget.of(id)) {
            com.arc.launcher.data.BuiltInWidget.COUNTDOWN -> CountdownDialog(
                state.notes[id], onSave = { onEvent(LauncherEvent.SetNote(id, it)); editingNote = null }, onDismiss = { editingNote = null },
            )
            com.arc.launcher.data.BuiltInWidget.CITY_WEATHER -> CityWeatherDialog(
                state.notes[id], onSave = { onEvent(LauncherEvent.SetNote(id, it)); editingNote = null }, onDismiss = { editingNote = null },
            )
            com.arc.launcher.data.BuiltInWidget.SHORTCUTS -> AppShortcutsDialog(
                state.notes[id], state.apps, onSave = { onEvent(LauncherEvent.SetNote(id, it)); editingNote = null }, onDismiss = { editingNote = null },
            )
            com.arc.launcher.data.BuiltInWidget.WORLD_CLOCK -> WorldClockDialog(
                state.notes[id], onSave = { onEvent(LauncherEvent.SetNote(id, it)); editingNote = null }, onDismiss = { editingNote = null },
            )
            else -> NoteDialog(
            state.notes[id].orEmpty(),
            onSave = { onEvent(LauncherEvent.SetNote(id, it)); editingNote = null },
            onDismiss = { editingNote = null },
        )
        }
    }

    state.widgetOptions?.let { options ->
        WidgetPickerDialog(state, options, widgetPreview, icons, state.apps, onPick = { onEvent(LauncherEvent.PickWidget(it)) }, onDismiss = { onEvent(LauncherEvent.CloseWidgetPicker) })
    }

    smartDockFor?.let { app ->
        SmartDockPicker(app, state.appearance.smartDock, onSave = { onEvent(LauncherEvent.SetAppearance(state.appearance.copy(smartDock = it))) }) { smartDockFor = null }
    }

    folderPickerFor?.let { app ->
        FolderPicker(
            folders = state.layout.folders.map { it.id to it.name },
            onPick = { id -> onEvent(LauncherEvent.AddToFolder(app, id)); folderPickerFor = null },
            onDismiss = { folderPickerFor = null },
        )
    }
}

/** Builds long-press menus for app icons. */
internal class MenuBuilder(
    private val layout: HomeLayout,
    private val locked: Set<String>,
    private val homeRoom: Boolean,
    private val onEvent: (LauncherEvent) -> Unit,
    private val pickFolder: (AppInfo) -> Unit,
    private val pickSmartDock: (AppInfo) -> Unit = {},
) {
    fun forApp(app: AppInfo, place: MenuPlace, folderId: String? = null): List<Pair<String, () -> Unit>> = buildList {
        com.arc.launcher.data.Shortcuts.forPackage(app.packageName).forEach { sc ->
            add(com.arc.launcher.data.Shortcuts.menuTitle(sc) to { com.arc.launcher.data.Shortcuts.source?.launch(sc); Unit })
        }
        if (place == MenuPlace.FOLDER && folderId != null) {
            add("Remove from folder" to { onEvent(LauncherEvent.RemoveFromFolder(folderId, app)) })
        } else {
            val inFolder = layout.folderOf(app.key) != null
            if (layout.isOnHome(app.key)) add("Remove from Home" to { onEvent(LauncherEvent.UnpinHome(app)) })
            else if (homeRoom && !inFolder) add("Pin to Home" to { onEvent(LauncherEvent.PinHome(app)) })
            if (!inFolder) add("Add to folder…" to { pickFolder(app) })
        }
        if (layout.isInDock(app.key)) add("Remove from Dock" to { onEvent(LauncherEvent.UnpinDock(app)) })
        else if (!layout.dockFull) add("Add to Dock" to { onEvent(LauncherEvent.PinDock(app)) })
        add("Add to Smart dock…" to { pickSmartDock(app) })
        if (place == MenuPlace.DRAWER) add("Hide app" to { onEvent(LauncherEvent.Hide(app)) })
        if (app.key in locked) add("Unlock app" to { onEvent(LauncherEvent.SetLocked(app, false)) })
        else add("Lock app" to { onEvent(LauncherEvent.SetLocked(app, true)) })
        add("App info" to { onEvent(LauncherEvent.ShowAppInfo(app)) })
        add("Uninstall" to { onEvent(LauncherEvent.Uninstall(app)) })
    }
}

/** Detects a vertical fling: negative threshold = swipe up, positive = swipe down. */
private fun Modifier.verticalSwipe(threshold: Float, onSwipe: () -> Unit) = pointerInput(threshold) {
    var total = 0f
    detectVerticalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = {
            if ((threshold < 0 && total < threshold) || (threshold > 0 && total > threshold)) onSwipe()
        },
    ) { _, dy -> total += dy }
}

@Composable
private fun HomeContent(
    state: LauncherState,
    icons: IconProvider,
    isDefaultLauncher: Boolean,
    showClock: Boolean,
    menus: MenuBuilder,
    onEvent: (LauncherEvent) -> Unit,
    widgetContent: WidgetContent,
) {
    val editing = state.editMode
    val swipeGuard = LocalSwipeGuard.current
    BackHandler(enabled = editing) { onEvent(LauncherEvent.ExitEditMode) }
    val homeSwipe = LocalHomeDrag.current
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .homeGestures(
                guard = swipeGuard,
                onLongPress = { if (!editing) onEvent(LauncherEvent.EnterEditMode) },
                onVertical = { v -> homeSwipe.verticalSwipe = v && !editing },
            ) { g ->
                val swipe = g == Gesture.SWIPE_UP || g == Gesture.SWIPE_DOWN
                if (!editing && !(swipe && homeSwipe.paged)) onEvent(LauncherEvent.GestureDetected(g))
            }
            .padding(horizontal = 12.dp)
            .testTag("home"),
    ) {
        if (showClock && state.appearance.homeClock) ClockHeader()
        if (!isDefaultLauncher && state.loaded) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("default_banner"),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Make Arc your Home app", Modifier.weight(1f))
                    TextButton(onClick = { onEvent(LauncherEvent.SetDefaultLauncher) }) { Text("Set default") }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        if (editing) {
            Text(
                "Drag to move · hold at the screen edge to change page · drag handles to resize · ✕ removes",
                style = labelStyle.copy(fontSize = 13.sp), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("edit_hint"),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().testTag("home_grid")) {
            if (state.loaded && !editing && state.homeItems.isEmpty() && state.widgets.isEmpty()) {
                Text(
                    "Swipe up for all apps.\nLong-press any app to pin it here.",
                    style = labelStyle.copy(fontSize = 14.sp),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                )
            }
            HomePages(state, icons, menus, onEvent, widgetContent)
        }
        PageDots(state, onEvent)

        if (editing) {
            EditBar(state, onEvent)
        } else IconButton(
            onClick = { onEvent(LauncherEvent.OpenDrawer) },
            modifier = Modifier.align(Alignment.CenterHorizontally).testTag("open_drawer"),
        ) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "All apps", tint = Color.White)
        }

        val dockDrag = LocalHomeDrag.current
        val smart = rememberSmartDock(state, editing)
        val dockApps = smart.apps ?: state.dockApps
        smart.rule?.let { r ->
            Text(
                "${r.context.emoji} ${r.context.title} · tap for usual dock",
                color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(12.dp))
                    .clickable { smart.dismiss() }.padding(horizontal = 10.dp, vertical = 3.dp).testTag("smart_dock_label"),
            )
        }
        if (dockApps.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.White.copy(alpha = 0.16f),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    .onGloballyPositioned { dockDrag.dockBounds = it.boundsInRoot() }.testTag("dock"),
            ) {
                Row(Modifier.padding(vertical = 10.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    dockApps.forEach { app -> key(app.key) {
                        Box(Modifier.weight(1f).wiggle(editing), contentAlignment = Alignment.TopCenter) {
                            AppIcon(
                                app = app,
                                icons = icons,
                                showLabel = false,
                                onClick = { if (!editing) onEvent(LauncherEvent.Launch(app)) },
                                menu = { menus.forApp(app, MenuPlace.DOCK) },
                                badge = state.badgeFor(app),
                            )
                            if (editing) RemoveButton("remove_dock_${app.label}", Modifier.align(Alignment.TopStart)) {
                                onEvent(LauncherEvent.UnpinDock(app))
                            }
                        }
                    } }
                }
            }
        }
    }
    }
}

/**
 * Closes the drawer when a finger that went down while the list was at the top moves down far enough.
 * Watches touches without consuming them (Initial pass), so it works whatever the list's overscroll effect does.
 */
private fun Modifier.pullDownToClose(
    grid: androidx.compose.foundation.lazy.grid.LazyGridState,
    thresholdPx: Float,
    onClose: () -> Unit,
) = pointerInput(grid, thresholdPx) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (grid.canScrollBackward) return@awaitEachGesture
        while (true) {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!c.pressed || ev.changes.count { it.pressed } > 1) break
            val d = c.position - down.position
            if (grid.canScrollBackward) break
            if (d.y > thresholdPx && d.y > 2 * kotlin.math.abs(d.x)) { onClose(); break }
        }
    }
}

/** Gentle rocking used for icons in edit mode. */
@Composable
fun Modifier.wiggle(on: Boolean): Modifier {
    if (!on) return this
    val t = rememberInfiniteTransition(label = "wiggle")
    val angle by t.animateFloat(
        initialValue = -2f, targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(140), RepeatMode.Reverse), label = "angle",
    )
    return this.graphicsLayer { rotationZ = angle }
}

@Composable
internal fun RemoveButton(tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.offset(x = 2.dp, y = (-2).dp).size(22.dp).clip(CircleShape).background(Color(0xFF3C3C3C))
            .clickable(onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(14.dp)) }
}

/** Bottom bar shown in home edit mode. */
@Composable
private fun EditBar(state: LauncherState, onEvent: (LauncherEvent) -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp), color = Color.Black.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("edit_bar"),
    ) {
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(
                Triple(Icons.Outlined.Widgets, "Widgets", "edit_widgets") to LauncherEvent.OpenWidgetPicker,
                Triple(Icons.Outlined.AddBox, "Add page", "edit_add_page") to LauncherEvent.AddPage,
                Triple(Icons.Outlined.Wallpaper, "Wallpaper", "edit_wallpaper") to LauncherEvent.ChangeWallpaper,
                Triple(Icons.Outlined.Settings, "Settings", "edit_settings") to LauncherEvent.OpenSettings,
                Triple(Icons.Filled.Check, "Done", "edit_done") to LauncherEvent.ExitEditMode,
            ).filter { (meta, _) -> meta.third != "edit_add_page" || state.layout.pages < HomeGrid.MAX_PAGES }.forEach { (meta, event) ->
                val (icon, label, tag) = meta
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onEvent(event) }.padding(vertical = 6.dp).testTag(tag),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White)
                    Text(label, color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun WidgetPickerDialog(
    state: LauncherState,
    options: List<WidgetOption>,
    preview: suspend (WidgetOption) -> ImageBitmap?,
    icons: IconProvider,
    apps: List<AppInfo>,
    onPick: (WidgetOption) -> Unit,
    onDismiss: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Widgets", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_widgets")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
                if (options.isEmpty()) {
                    Text(
                        "No widgets found. Apps that offer widgets will show up here.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp).testTag("widgets_empty"),
                    )
                    return@Column
                }
                val appByPackage = remember(apps) { apps.associateBy { it.packageName } }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).testTag("widget_list"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    options.groupBy { it.appLabel }.forEach { (appLabel, list) ->
                        item(key = "h_$appLabel", span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.padding(top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                appByPackage[list.first().provider.substringBefore('/')]?.let { IconImage(it, icons, 24.dp, null) ; Spacer(Modifier.width(8.dp)) }
                                Text(appLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                        items(list, key = { it.provider }) { opt -> WidgetCard(opt, preview, state, icons) { onPick(opt) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCard(opt: WidgetOption, preview: suspend (WidgetOption) -> ImageBitmap?, state: LauncherState, icons: IconProvider, onClick: () -> Unit) {
    val builtIn = com.arc.launcher.data.BuiltInWidget.of(opt)
    val image by produceState<ImageBitmap?>(null, opt.provider) {
        if (com.arc.launcher.data.BuiltInWidget.of(opt) == null) value = preview(opt)
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).testTag("widget_option_${opt.label}"),
    ) {
        Column(Modifier.padding(10.dp)) {
            Box(Modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) {
                if (builtIn != null) BuiltInSample(builtIn, state, icons, opt.provider, onClick) else image?.let {
                    Image(it, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize())
                } ?: Icon(builtInIcon(opt) ?: Icons.Outlined.Widgets, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(opt.label, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
            Text("${opt.cols} × ${opt.rows}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

/**
 * Arc's own widget, drawn live at its real Home size and scaled down to fit the picker card, over a dark
 * backdrop like a wallpaper. Touches go to the card, not the sample.
 */
@Composable
private fun BuiltInSample(kind: com.arc.launcher.data.BuiltInWidget, state: LauncherState, icons: IconProvider, provider: String, onClick: () -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF2B3A4F), Color(0xFF151B24))))
            .testTag("widget_sample_$provider"),
        contentAlignment = Alignment.Center,
    ) {
        val screen = androidx.compose.ui.platform.LocalConfiguration.current
        val cellW = screen.screenWidthDp.dp / HomeGrid.COLS
        val cellH = screen.screenHeightDp.dp * 0.72f / HomeGrid.ROWS
        val w = cellW * kind.cols - 8.dp
        val h = cellH * kind.rows - 8.dp
        val scale = minOf(maxWidth / w, maxHeight / h, 1f) * 0.92f
        Box(
            Modifier.requiredSize(w, h).graphicsLayer { scaleX = scale; scaleY = scale },
        ) {
            BuiltInWidgetView(
                com.arc.launcher.data.WidgetSpot(-(kind.code * 1000 + 999), kind.rows, 0, 0, kind.cols),
                state, icons, {}, Modifier.fillMaxSize(),
            )
        }
        // Covers the sample so a tap picks the widget instead of pressing the sample's buttons.
        Box(Modifier.fillMaxSize().clickable(onClick = onClick))
    }
}

@Composable
private fun ClockHeader() {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000)
        }
    }
    val date = Date(now)
    Column(Modifier.padding(top = 24.dp, start = 8.dp).testTag("clock")) {
        Text(
            DateFormat.getTimeFormat(ctx).format(date),
            style = labelStyle.copy(fontSize = 56.sp, fontWeight = FontWeight.Light),
        )
        Text(
            SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(date),
            style = labelStyle.copy(fontSize = 16.sp),
        )
    }
}

@Composable
private fun rememberIcon(app: AppInfo, icons: IconProvider, shaped: Boolean): ImageBitmap? {
    // Start from the cache so recycled grid cells show their icon on the first frame (smooth scrolling).
    // Keyed state: a reused slot (e.g. the dock switching to a smart dock) must not keep the previous app's icon.
    val bitmap = remember(app.key, shaped) { mutableStateOf(icons.cached(app, shaped)) }
    LaunchedEffect(app.key, shaped) { if (bitmap.value == null) bitmap.value = icons.icon(app, shaped) }
    return bitmap.value
}

/** Icon with its notification badge overlaid at the top-right corner. */
@Composable
private fun BadgedIcon(app: AppInfo, icons: IconProvider, size: Dp, description: String?, badge: Int) {
    Box {
        IconImage(app, icons, size, description)
        NotificationBadge(badge, "badge_${app.label}", Modifier.align(Alignment.TopEnd).offset(y = (-3).dp))
    }
}

@Composable
internal fun IconImage(app: AppInfo, icons: IconProvider, size: Dp, description: String?) {
    val style = LocalIconStyle.current
    if (style.unified) { UnifiedIcon(app, icons, size, description, style); return }
    val shape = LocalIconShape.current.toShape()
    val b = rememberIcon(app, icons, shape != null)
    if (b != null) {
        Image(b, contentDescription = description, modifier = Modifier.size(size).then(if (shape != null) Modifier.clip(shape) else Modifier))
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)),
            contentAlignment = Alignment.Center,
        ) { Text(app.label.take(1), color = Color.White, fontSize = (size.value * 0.38f).sp) }
    }
}

/** Colours of a unified icon style; Themed follows the theme (and the wallpaper on Android 12+). */
@Composable
internal fun iconColors(style: com.arc.launcher.data.IconStyle): Pair<Color, Color> {
    val cs = MaterialTheme.colorScheme
    return if (style.bg == null || style.fg == null) cs.primaryContainer to cs.onPrimaryContainer
    else Color(style.bg) to Color(style.fg)
}

/**
 * The app's one-colour glyph on a circle in the style's colours. Apps where no clean glyph can be made
 * show their original icon in grey on the same circle, so every icon still matches.
 */
@Composable
private fun UnifiedIcon(app: AppInfo, icons: IconProvider, size: Dp, description: String?, style: com.arc.launcher.data.IconStyle) {
    val (bg, fg) = iconColors(style)
    val glyphState = remember(app.key) { mutableStateOf(icons.cachedGlyph(app)) }
    LaunchedEffect(app.key) { if (glyphState.value == null) glyphState.value = Result.success(icons.glyph(app)) }
    val g = glyphState.value?.getOrNull()
    val circle = Modifier.size(size).clip(CircleShape).background(bg)
        .then(if (style.outline) Modifier.border(1.5.dp, fg, CircleShape) else Modifier)
    Box(circle.testTag("unified_${app.label}"), contentAlignment = Alignment.Center) {
        when {
            g != null -> Image(
                g, contentDescription = description,
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(fg),
                modifier = Modifier.fillMaxSize().testTag("glyph_${app.label}"),
            )
            glyphState.value != null -> {
                // No clean glyph: the original in grey, a bit smaller, inside the circle.
                val b = rememberIcon(app, icons, shaped = false)
                if (b != null) Image(
                    b, contentDescription = description,
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                        androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) },
                    ),
                    modifier = Modifier.fillMaxSize(0.72f).testTag("grey_${app.label}"),
                ) else Text(app.label.take(1), color = fg, fontSize = (size.value * 0.4f).sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AppIcon(
    app: AppInfo,
    icons: IconProvider,
    showLabel: Boolean,
    onClick: () -> Unit,
    menu: () -> List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
    asRow: Boolean = false,
    tagPrefix: String = "app_",
    /** Hoisted menu state; when given, the caller handles touches (e.g. drag and drop on Home). */
    menuState: MutableState<Boolean>? = null,
    badge: Int = 0,
    /** Drawer: moving after a long press drags the app out (to Home). */
    onDragOut: (() -> Unit)? = null,
    /** Drawer Details view: a text-only row with these lines under the name. */
    details: List<String>? = null,
) {
    val menuOpenState = menuState ?: remember { mutableStateOf(false) }
    var menuOpen by menuOpenState
    val longPressed = remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Box(modifier, contentAlignment = if (asRow || details != null) Alignment.CenterStart else Alignment.TopCenter) {
        val clickable = Modifier
            .clip(RoundedCornerShape(12.dp))
            .then(if (onDragOut != null) Modifier.dragOutAfterLongPress(longPressed) { menuOpen = false; onDragOut() } else Modifier)
            .then(
                if (menuState != null) Modifier else Modifier.combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        if (onDragOut != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        longPressed.value = true
                        menuOpen = true
                    },
                )
            )
        if (details != null) {
            Row(
                clickable.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag(tagPrefix + app.label),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgedIcon(app, icons, 40.dp, null, badge)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.label, style = LocalLabelStyle.current.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    details.forEach { line ->
                        Text(
                            line,
                            style = LocalLabelStyle.current.copy(fontSize = 12.sp, color = LocalLabelStyle.current.color.copy(alpha = 0.7f)),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else if (asRow) {
            Row(
                clickable.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).testTag(tagPrefix + app.label),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BadgedIcon(app, icons, 40.dp, null, badge)
                Spacer(Modifier.width(16.dp))
                Text(app.label, style = LocalLabelStyle.current.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Column(
                clickable.padding(6.dp).testTag(tagPrefix + app.label),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BadgedIcon(app, icons, LocalIconSize.current, if (showLabel) null else app.label, badge)
                if (showLabel) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        app.label,
                        style = LocalLabelStyle.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 76.dp),
                    )
                }
            }
        }
        if (menuOpen) DropdownMenu(expanded = true, onDismissRequest = { menuOpen = false }) {
            val items = menu()
            val shortcutCount = items.count { com.arc.launcher.data.Shortcuts.fromMenuTitle(it.first) != null }
            items.forEachIndexed { i, (title, action) ->
                val sc = com.arc.launcher.data.Shortcuts.fromMenuTitle(title)
                if (sc != null) ShortcutMenuItem(sc, i) { menuOpen = false; action() }
                else DropdownMenuItem(text = { Text(title) }, onClick = { menuOpen = false; action() })
                if (shortcutCount > 0 && i == shortcutCount - 1) androidx.compose.material3.HorizontalDivider()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FolderIcon(
    item: HomeItem.FolderItem,
    icons: IconProvider,
    onEvent: (LauncherEvent) -> Unit,
    modifier: Modifier,
    menuState: MutableState<Boolean>? = null,
    badge: Int = 0,
) {
    val menuOpenState = menuState ?: remember { mutableStateOf(false) }
    var menuOpen by menuOpenState
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .then(
                    if (menuState != null) Modifier else Modifier.combinedClickable(
                        onClick = { onEvent(LauncherEvent.OpenFolder(item.folder.id)) },
                        onLongClick = { menuOpen = true },
                    )
                )
                .padding(6.dp)
                .testTag("folder_${item.folder.name}"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(LocalIconSize.current).clip(LocalIconShape.current.toShape() ?: RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.25f)).padding(5.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item.apps.take(4).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            pair.forEach { IconImage(it, icons, (LocalIconSize.current - 14.dp) / 2, null) }
                        }
                    }
                }
                NotificationBadge(badge, "badge_folder_${item.folder.name}", Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-8).dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                item.folder.name, style = labelStyle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.width(76.dp),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Open") }, onClick = { menuOpen = false; onEvent(LauncherEvent.OpenFolder(item.folder.id)) })
            DropdownMenuItem(text = { Text("Remove folder") }, onClick = { menuOpen = false; onEvent(LauncherEvent.DeleteFolder(item.folder.id)) })
        }
    }
}

@Composable
private fun FolderDialog(item: HomeItem.FolderItem, state: LauncherState, icons: IconProvider, menus: MenuBuilder, onEvent: (LauncherEvent) -> Unit) {
    val id = item.folder.id
    var name by remember(id) { mutableStateOf(item.folder.name) }
    val latestName by rememberUpdatedState(name)
    // Save the name whenever the dialog goes away.
    DisposableEffect(id) { onDispose { onEvent(LauncherEvent.RenameFolder(id, latestName)) } }

    Dialog(onDismissRequest = { onEvent(LauncherEvent.CloseFolder) }) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.testTag("folder_dialog")) {
            OnPanel {
            Column(Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onEvent(LauncherEvent.RenameFolder(id, name)) }),
                    modifier = Modifier.fillMaxWidth().testTag("folder_name"),
                )
                Spacer(Modifier.height(12.dp))
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    item.apps.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { app ->
                                AppIcon(
                                    app = app,
                                    icons = icons,
                                    showLabel = true,
                                    onClick = { onEvent(LauncherEvent.Launch(app)) },
                                    menu = { menus.forApp(app, MenuPlace.FOLDER, id) },
                                    badge = state.badgeFor(app),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun FolderPicker(folders: List<Pair<String, String>>, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to folder") },
        text = {
            Column(Modifier.testTag("folder_picker")) {
                folders.forEach { (id, name) ->
                    TextButton(onClick = { onPick(id) }, modifier = Modifier.fillMaxWidth().testTag("pick_$name")) {
                        Text(name, Modifier.fillMaxWidth())
                    }
                }
                TextButton(onClick = { onPick(null) }, modifier = Modifier.fillMaxWidth().testTag("pick_new")) {
                    Text("+ New folder", Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun HiddenAppsDialog(apps: List<AppInfo>, onUnhide: (AppInfo) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hidden apps") },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()).testTag("hidden_list")) {
                if (apps.isEmpty()) Text("No hidden apps. Long-press an app in the drawer and choose “Hide app”.")
                apps.forEach { app ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(app.label, Modifier.weight(1f))
                        TextButton(onClick = { onUnhide(app) }, modifier = Modifier.testTag("unhide_${app.label}")) { Text("Unhide") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun AppDrawer(state: LauncherState, icons: IconProvider, menus: MenuBuilder, onEvent: (LauncherEvent) -> Unit) {
    val searching = state.query.isNotBlank()
    val results = if (searching) state.filteredApps else emptyList()
    val listView = state.prefs.listView
    val details = state.prefs.details
    val drag = LocalHomeDrag.current
    val dragOut: (AppInfo) -> () -> Unit = { app -> { drag.app = app; onEvent(LauncherEvent.CloseDrawer) } }
    val now = state.usageTime
    var overflowOpen by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.focusSearch) {
        if (state.focusSearch) {
            runCatching { searchFocus.requestFocus(); keyboard?.show() }
            onEvent(LauncherEvent.SearchFocused)
        }
    }

    // Solid, so Home never shows through the drawer.
    Surface(Modifier.fillMaxSize().testTag("drawer"), color = MaterialTheme.colorScheme.surface) {
        OnPanel {
        Column(Modifier.systemBarsPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .verticalSwipe(150f) { onEvent(LauncherEvent.CloseDrawer) }
                    .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = state.query,
                    onValueChange = { onEvent(LauncherEvent.Query(it)) },
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = {
                        val first = results.firstOrNull()
                        if (first != null) onEvent(LauncherEvent.Launch(first))
                        else if (state.query.isNotBlank()) onEvent(LauncherEvent.WebSearch(state.query.trim()))
                    }),
                    modifier = Modifier.weight(1f).focusRequester(searchFocus).testTag("search_field"),
                )
                Box {
                    IconButton(onClick = { overflowOpen = true }, modifier = Modifier.testTag("drawer_menu")) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Hidden apps (${state.hiddenApps.size})") },
                            leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
                            onClick = { overflowOpen = false; showHidden = true },
                            modifier = Modifier.testTag("menu_hidden"),
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Home screen") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, null) },
                            onClick = { overflowOpen = false; onEvent(LauncherEvent.EnterEditMode) },
                            modifier = Modifier.testTag("menu_edit_home"),
                        )
                        DropdownMenuItem(
                            text = { Text("Widgets") },
                            leadingIcon = { Icon(Icons.Outlined.Widgets, null) },
                            onClick = { overflowOpen = false; onEvent(LauncherEvent.OpenWidgetPicker) },
                            modifier = Modifier.testTag("menu_widgets"),
                        )
                        DropdownMenuItem(
                            text = { Text("Launcher settings") },
                            leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                            onClick = { overflowOpen = false; onEvent(LauncherEvent.OpenSettings) },
                            modifier = Modifier.testTag("menu_settings"),
                        )
                    }
                }
                IconButton(onClick = { onEvent(LauncherEvent.CloseDrawer) }, modifier = Modifier.testTag("close_drawer")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
                }
            }

            if (searching && results.isEmpty()) {
                Text(
                    "No apps match \"${state.query}\"",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(32.dp).testTag("no_results"),
                    textAlign = TextAlign.Center,
                )
            }

            val gridState = rememberLazyGridState()
            val hasRecent = !searching && state.recentApps.isNotEmpty()
            // Keep the Recent row in view when it first appears at the top.
            LaunchedEffect(hasRecent) { if (hasRecent && gridState.firstVisibleItemIndex <= 1) gridState.scrollToItem(0) }
            // Switching view or sort starts from the top (so the Usage access banner shows).
            LaunchedEffect(details, state.prefs.sort) { gridState.scrollToItem(0) }
            val closeThreshold = with(LocalDensity.current) { 90.dp.toPx() }
            val latestOnEvent by rememberUpdatedState(onEvent)
            val pullToClose = remember(closeThreshold) {
                object : NestedScrollConnection {
                    var pulled = 0f
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        // Leftover downward drag means the list is already at the top: the user is pulling the drawer down.
                        if (source == NestedScrollSource.UserInput && available.y > 0f) {
                            pulled += available.y
                            if (pulled > closeThreshold * 4) { pulled = 0f; latestOnEvent(LauncherEvent.CloseDrawer) }
                        } else if (consumed.y != 0f || available.y < 0f) {
                            pulled = 0f
                        }
                        return Offset.Zero
                    }
                    override suspend fun onPreFling(available: Velocity): Velocity { pulled = 0f; return Velocity.Zero }
                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        // A fast downward flick at the top also closes.
                        if (consumed.y == 0f && available.y > 2500f) latestOnEvent(LauncherEvent.CloseDrawer)
                        return Velocity.Zero
                    }
                }
            }
            // Usage lists under Recent (each can be turned off in Settings).
            val p = state.prefs
            val pool = state.visibleApps
            val most = if (searching || !p.showMostUsed) emptyList() else
                UsageLists.mostUsed(pool, state.systemUsage, state.launches, state.usageAccess)
            val least = if (searching || !p.showLeastUsed) emptyList() else
                UsageLists.leastUsed(pool, state.systemUsage, state.launches, state.usageAccess, exclude = most)
            val loud = if (searching || !p.showNotified) emptyList() else UsageLists.mostNotifying(pool, state.notifyWeek)
            val tints = if (p.usageTint) UsageLists.tints(pool, state.systemUsage, state.launches, state.usageAccess) else emptyMap()
            val tintColor = MaterialTheme.colorScheme.primary
            fun usage(app: AppInfo) = if (state.usageAccess) UsageInfo.duration(state.systemUsage[app.packageName]?.weekMs ?: 0L)
                else "${state.launches[app.key]?.count ?: 0} opens"
            val lists = listOfNotNull(
                most.takeIf { it.isNotEmpty() }?.let { Triple("MOST USED · THIS WEEK", "list_most", it) to ::usage },
                least.takeIf { it.size >= 3 }?.let { Triple("LEAST USED", "list_least", it) to { a: AppInfo ->
                    if (UsageInfo.lastUsed(a.key, a.packageName, state.launches, state.systemUsage) == 0L) "Never" else usage(a) } },
                loud.takeIf { it.isNotEmpty() }?.let { Triple("MOST NOTIFICATIONS · THIS WEEK", "list_notified", it) to { a: AppInfo ->
                    "${state.notifyWeek[a.packageName] ?: 0} alerts" } },
            )
            // Headed sections that follow the sort: letters for A–Z, time or use bands for the others.
            val sections = if (searching) emptyList() else
                DrawerSections.of(state.prefs.sort, state.visibleApps, state.launches, state.systemUsage, state.usageAccess, now)
            val letters: List<Pair<String, Int>> = if (searching) emptyList() else {
                var index = (if (details && !state.usageAccess) 1 else 0) + (if (state.recentApps.isNotEmpty()) 1 else 0) + lists.size
                sections.map { sec -> (sec.short to index).also { index += 1 + sec.apps.size } }
            }
            val scrubber = letters.size > 1
            val chosenIcon = when (state.prefs.iconSize) { IconSize.SMALL -> 46.dp; IconSize.MEDIUM -> 50.dp; IconSize.LARGE -> 58.dp }
            val fixedCols = state.prefs.columns.takeIf { it > 0 && !details && !listView }
            val azLeft = state.prefs.azLeft
            BoxWithConstraints(Modifier.fillMaxSize()) {
            // With a fixed count, icons shrink to fit their cell (6 per row on a narrow phone is tight).
            val cell = fixedCols?.let { (maxWidth - 12.dp - if (scrubber) 26.dp else 12.dp) / it }
            val iconSize = cell?.let { minOf(chosenIcon, it - 16.dp).coerceAtLeast(30.dp) } ?: chosenIcon
            val label = LocalLabelStyle.current
            CompositionLocalProvider(
                LocalIconSize provides iconSize,
                LocalLabelStyle provides if ((fixedCols ?: 0) >= 5) label.copy(fontSize = if (fixedCols == 6) 10.sp else 11.sp) else label,
            ) {
            LazyVerticalGrid(
                state = gridState,
                columns = if (details || listView) GridCells.Fixed(1) else if (fixedCols != null) GridCells.Fixed(fixedCols) else GridCells.Adaptive(
                    when (state.prefs.iconSize) {
                        IconSize.SMALL -> 82.dp
                        IconSize.MEDIUM -> 88.dp
                        IconSize.LARGE -> 112.dp
                    }
                ),
                verticalArrangement = Arrangement.spacedBy(if (details || listView) 0.dp else 12.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(pullToClose)
                    .pullDownToClose(gridState, closeThreshold) { latestOnEvent(LauncherEvent.CloseDrawer) }
                    .padding(start = if (scrubber && azLeft) 26.dp else 12.dp, end = if (scrubber && !azLeft) 26.dp else 12.dp)
                    .testTag(if (details) "drawer_details" else if (listView) "drawer_list" else "drawer_grid"),
            ) {
                if (details && !searching && !state.usageAccess) {
                    item(key = "usage_banner", span = { GridItemSpan(maxLineSpan) }) {
                        Surface(
                            shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("usage_banner"),
                        ) {
                            Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Allow Usage access to see screen time and app size", Modifier.weight(1f), fontSize = 14.sp)
                                TextButton(onClick = { onEvent(LauncherEvent.RequestUsageAccess) }, Modifier.testTag("usage_access")) { Text("Allow") }
                            }
                        }
                    }
                }
                val recent = if (searching) emptyList() else state.recentApps
                if (recent.isNotEmpty()) {
                    item(key = "recent", span = { GridItemSpan(maxLineSpan) }, contentType = "recent") {
                        Column(
                            Modifier.padding(top = 4.dp, bottom = 8.dp).clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                .padding(vertical = 10.dp).testTag("recent_row"),
                        ) {
                            Text("RECENT", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                                letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
                            Row(Modifier.fillMaxWidth()) {
                                recent.forEach { app ->
                                    AppIcon(
                                        app = app, icons = icons, showLabel = true,
                                        onClick = { onEvent(LauncherEvent.Launch(app)) },
                                        menu = { menus.forApp(app, MenuPlace.DRAWER) },
                                        badge = state.badgeFor(app),
                                        tagPrefix = "recent_",
                                        modifier = Modifier.weight(1f),
                                        onDragOut = dragOut(app),
                                    )
                                }
                                repeat(RecentApps.SHOW - recent.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                lists.forEach { (info, caption) ->
                    val (title, tag, apps) = info
                    item(key = tag, span = { GridItemSpan(maxLineSpan) }, contentType = "recent") {
                        Column(
                            Modifier.padding(bottom = 8.dp).clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                .padding(vertical = 10.dp).testTag(tag),
                        ) {
                            Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                                letterSpacing = 1.5.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
                            Row(Modifier.fillMaxWidth()) {
                                apps.forEach { app ->
                                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                        AppIcon(
                                            app = app, icons = icons, showLabel = true,
                                            onClick = { onEvent(LauncherEvent.Launch(app)) },
                                            menu = { menus.forApp(app, MenuPlace.DRAWER) },
                                            badge = state.badgeFor(app),
                                            tagPrefix = "${tag}_",
                                            onDragOut = dragOut(app),
                                        )
                                        Text(caption(app), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1,
                                            modifier = Modifier.testTag("${tag}_caption_${app.label}"))
                                    }
                                }
                                repeat(UsageLists.SIZE - apps.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                if (searching) state.calcResult?.let { value ->
                    item(key = "calc", span = { GridItemSpan(maxLineSpan) }) { CalcCard(state.query, value) }
                }
                val groups: List<Pair<DrawerSection?, List<AppInfo>>> =
                    if (searching) listOf(null to results) else sections.map { it to it.apps }
                // A full-width header starts each section; the side bar jumps to one.
                groups.forEach { (sec, apps) ->
                    val letter = sec?.key
                    if (sec != null) item(key = "h_${sec.key}", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Text(
                            sec.title, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp,
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 2.dp).testTag("header_${sec.key}"),
                        )
                    }
                    itemsIndexed(apps, key = { _, a -> "a_${a.key}" }, contentType = { _, _ -> "app" }) { i, app ->
                        val share = tints[app.packageName] ?: 0f
                        val tintMod = when {
                            share <= 0f -> Modifier
                            // Rows: a soft bar behind the row as long as the app's share of use.
                            details || listView -> Modifier.drawBehind {
                                drawRoundRect(tintColor.copy(alpha = 0.10f + 0.12f * share), size = Size(size.width * share, size.height), cornerRadius = CornerRadius(14.dp.toPx()))
                            }
                            // Grid: a short line under the label.
                            else -> Modifier.drawWithContent {
                                drawContent()
                                val w = 36.dp.toPx() * share
                                val y = size.height - 1.5.dp.toPx()
                                drawLine(tintColor.copy(alpha = 0.35f + 0.5f * share), Offset(size.width / 2 - w / 2, y), Offset(size.width / 2 + w / 2, y), 3.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }
                        AppIcon(
                            modifier = (if (letter != null && i == 0) Modifier.testTag("section_$letter") else Modifier)
                                .then(tintMod).semantics { if (share > 0f) stateDescription = "usage ${(share * 100).toInt()}%" },
                            app = app,
                            icons = icons,
                            showLabel = true,
                            onClick = { onEvent(LauncherEvent.Launch(app)) },
                            menu = { menus.forApp(app, MenuPlace.DRAWER) },
                            badge = state.badgeFor(app),
                            asRow = listView,
                            onDragOut = dragOut(app),
                            details = if (details) UsageInfo.lines(app, state.launches, state.systemUsage, state.usageAccess, now) else null,
                        )
                    }
                }
                if (searching) searchExtras(state, onEvent)
            }
            }
            if (scrubber) AzScrubber(letters, gridState, azLeft, Modifier.align(if (azLeft) Alignment.CenterStart else Alignment.CenterEnd))
            }
        }
    }

    }
    if (showHidden) {
        HiddenAppsDialog(state.hiddenApps, onUnhide = { onEvent(LauncherEvent.Unhide(it)) }, onDismiss = { showHidden = false })
    }
}


/**
 * A–Z rail on the drawer's edge (left or right). Tap or slide to jump to a letter. The letters near the finger
 * swell and lean away from the edge in a wave that follows it; while the list scrolls, a gentler wave rides on
 * the letter of the section in view.
 */
@Composable
private fun AzScrubber(
    letters: List<Pair<String, Int>>,
    grid: androidx.compose.foundation.lazy.grid.LazyGridState,
    left: Boolean,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<String?>(null) }
    var fingerY by remember { mutableStateOf<Float?>(null) }
    var railHeight by remember { mutableStateOf(1) }
    val latest by rememberUpdatedState(letters)
    // Where each letter sits on the rail, so the one under the finger is picked exactly.
    val centers = remember { mutableStateMapOf<String, Float>() }
    fun centerOf(c: String): Float {
        val l = latest
        return centers[c] ?: ((l.indexOfFirst { it.first == c } + 0.5f) * railHeight / l.size.coerceAtLeast(1))
    }
    fun pick(y: Float) {
        fingerY = y
        val hit = latest.minByOrNull { (c, _) -> abs(centerOf(c) - y) } ?: return
        if (active != hit.first) {
            active = hit.first
            scope.launch { grid.scrollToItem(hit.second) }
        }
    }
    // The section in view while scrolling.
    val first by remember { derivedStateOf { grid.firstVisibleItemIndex } }
    val current = letters.lastOrNull { it.second <= first }?.first ?: letters.firstOrNull()?.first
    val touching = fingerY != null
    val amplitude by animateFloatAsState(
        when { touching -> 1f; grid.isScrollInProgress -> 0.45f; else -> 0f },
        animationSpec = tween(if (touching) 120 else 380), label = "az_wave",
    )
    val target = fingerY ?: current?.let { centerOf(it) } ?: 0f
    val waveY by animateFloatAsState(target, animationSpec = if (touching) snap() else tween(220), label = "az_wave_y")
    val density = LocalDensity.current
    val spread = with(density) { 46.dp.toPx() }
    val lean = with(density) { 34.dp.toPx() } * if (left) 1f else -1f
    val highlight = active ?: current.takeIf { grid.isScrollInProgress }
    val side = if (left) Alignment.CenterStart else Alignment.CenterEnd

    Box(modifier.fillMaxHeight().padding(vertical = 24.dp)) {
        Column(
            Modifier.align(side).width(26.dp).heightIn(max = (letters.size * 26).dp).fillMaxHeight()
                .onSizeChanged { railHeight = it.height.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pick(down.position.y)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!c.pressed) break
                            c.consume()
                            pick(c.position.y)
                        }
                        active = null
                        fingerY = null
                    }
                }
                .testTag("az_scrubber"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Each letter gets an equal share of the rail, so all of A–Z fit on any screen.
            letters.forEach { (letter, _) ->
                Box(
                    Modifier.weight(1f).fillMaxWidth().onPlaced { centers[letter] = it.positionInParent().y + it.size.height / 2f }
                        .graphicsLayer {
                            val d = ((centers[letter] ?: 0f) - waveY) / spread
                            val f = amplitude * kotlin.math.exp(-d * d)
                            translationX = lean * f
                            scaleX = 1f + 0.9f * f
                            scaleY = 1f + 0.9f * f
                        }
                        .testTag("az_$letter"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        letter, fontSize = if (letter.length > 1) 8.sp else 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.Medium,
                        color = if (letter == highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
        active?.let { letter ->
            // The bubble rides beside the finger, clear of the swollen letters.
            val y = with(density) { ((fingerY ?: 0f) - railHeight / 2f).toDp() }
            Box(
                Modifier.align(side).offset(y = y).padding(start = if (left) 84.dp else 0.dp, end = if (left) 0.dp else 84.dp).size(64.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape).testTag("az_bubble"),
                contentAlignment = Alignment.Center,
            ) { Text(letter, fontSize = if (letter.length > 2) 20.sp else if (letter.length > 1) 24.sp else 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary) }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.searchExtras(
    state: LauncherState,
    onEvent: (LauncherEvent) -> Unit,
) {
    val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
    val q = state.query.trim()

    if (state.contactsAllowed) {
        if (state.contacts.isNotEmpty()) {
            item(key = "h_contacts", span = full) { ResultHeader("Contacts") }
            state.contacts.forEach { c ->
                item(key = "c_${c.id}", span = full) {
                    ResultRow(c.name, "Contact", "contact_${c.name}") { onEvent(LauncherEvent.OpenContact(c)) }
                }
            }
        }
    } else {
        item(key = "allow_contacts", span = full) {
            ResultRow("Show contacts in search", "Tap to allow access", "allow_contacts") { onEvent(LauncherEvent.AllowContacts) }
        }
    }

    val settings = state.settingsResults
    if (settings.isNotEmpty()) {
        item(key = "h_settings", span = full) { ResultHeader("Settings") }
        settings.forEach { st ->
            item(key = "s_${st.title}", span = full) {
                ResultRow(st.title, "Settings", "setting_${st.title}") { onEvent(LauncherEvent.OpenSetting(st)) }
            }
        }
    }

    item(key = "h_web", span = full) { ResultHeader("Web") }
    item(key = "web", span = full) {
        ResultRow("Search the web for \u201c$q\u201d", "Opens your browser", "web_search") { onEvent(LauncherEvent.WebSearch(q)) }
    }
}

@Composable
private fun ResultHeader(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun ResultRow(title: String, subtitle: String, tag: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickableCompat(onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag(tag),
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

@Composable
private fun CalcCard(expr: String, value: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().padding(8.dp).semantics(mergeDescendants = true) {}.testTag("calc_result"),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(expr.trim() + " =", fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
            Text(value, fontSize = 30.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

private fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.clickable(onClick = onClick)

private fun builtInIcon(opt: WidgetOption) = when (com.arc.launcher.data.BuiltInWidget.of(opt)) {
    com.arc.launcher.data.BuiltInWidget.CLOCK, com.arc.launcher.data.BuiltInWidget.DIAL_CLOCK,
    com.arc.launcher.data.BuiltInWidget.BIG_CLOCK -> Icons.Outlined.Schedule
    com.arc.launcher.data.BuiltInWidget.CALENDAR -> Icons.Outlined.Event
    com.arc.launcher.data.BuiltInWidget.BATTERY -> Icons.Outlined.BatteryStd
    com.arc.launcher.data.BuiltInWidget.SCREEN_TIME -> Icons.Outlined.HourglassBottom
    com.arc.launcher.data.BuiltInWidget.NOTE -> Icons.Outlined.StickyNote2
    com.arc.launcher.data.BuiltInWidget.WEATHER -> Icons.Outlined.WbSunny
    com.arc.launcher.data.BuiltInWidget.STEPS -> Icons.AutoMirrored.Outlined.DirectionsWalk
    com.arc.launcher.data.BuiltInWidget.COMPASS -> Icons.Outlined.Explore
    com.arc.launcher.data.BuiltInWidget.QUOTE -> Icons.Outlined.FormatQuote
    com.arc.launcher.data.BuiltInWidget.COUNTDOWN -> Icons.Outlined.HourglassTop
    com.arc.launcher.data.BuiltInWidget.MUSIC -> Icons.Outlined.MusicNote
    com.arc.launcher.data.BuiltInWidget.WORLD_CLOCK -> Icons.Outlined.Public
    com.arc.launcher.data.BuiltInWidget.SPEED -> Icons.Outlined.Speed
    com.arc.launcher.data.BuiltInWidget.CITY_WEATHER -> Icons.Outlined.WbSunny
    com.arc.launcher.data.BuiltInWidget.CLIPBOARD -> Icons.Outlined.ContentPaste
    com.arc.launcher.data.BuiltInWidget.CODES -> Icons.Outlined.LocalShipping
    com.arc.launcher.data.BuiltInWidget.EQUALIZER -> Icons.Outlined.GraphicEq
    com.arc.launcher.data.BuiltInWidget.SHORTCUTS -> Icons.Outlined.Bolt
    com.arc.launcher.data.BuiltInWidget.STANDBY -> Icons.Outlined.Bedtime
    com.arc.launcher.data.BuiltInWidget.IMD_WEATHER -> Icons.Outlined.Satellite
    null -> null
    else -> Icons.Outlined.Schedule
}
