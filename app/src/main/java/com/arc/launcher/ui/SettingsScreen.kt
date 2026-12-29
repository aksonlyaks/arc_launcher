package com.arc.launcher.ui

import androidx.compose.material.icons.outlined.Gradient
import androidx.compose.material.icons.outlined.Dock
import androidx.compose.material.icons.outlined.ScreenRotation
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material.icons.outlined.ScreenLockPortrait
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WbCloudy
import androidx.compose.material.icons.outlined.Place
import com.arc.launcher.data.weatherCity
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Opacity
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.Pinch
import androidx.compose.material.icons.outlined.SwipeDown
import androidx.compose.material.icons.outlined.SwipeUp
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.arc.launcher.data.next
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arc.launcher.LauncherEvent
import com.arc.launcher.LauncherState
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.Gesture
import com.arc.launcher.data.GestureAction

fun actionLabel(action: GestureAction, apps: List<AppInfo>): String = when (action) {
    is GestureAction.LaunchApp -> "Open " + (apps.firstOrNull { it.key == action.appKey }?.label ?: "app")
    else -> action.title
}

@Composable
fun LauncherSettingsScreen(
    state: LauncherState,
    isDefaultLauncher: Boolean,
    accessibilityEnabled: Boolean,
    onEvent: (LauncherEvent) -> Unit,
    notificationAccess: Boolean = false,
) {
    var pickerFor by remember { mutableStateOf<Gesture?>(null) }
    var showLocks by remember { mutableStateOf(false) }
    BackHandler { onEvent(LauncherEvent.CloseSettings) }

    Surface(Modifier.fillMaxSize().testTag("settings"), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.systemBarsPadding().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Launcher settings", fontSize = 22.sp, color = Color.White, modifier = Modifier.weight(1f))
                IconButton(onClick = { onEvent(LauncherEvent.CloseSettings) }, modifier = Modifier.testTag("close_settings")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
                }
            }

            CallBlockCard()

            val look = state.appearance
            SectionTitle("Appearance")
            ChoiceRow(
                "Theme", Icons.Outlined.DarkMode, "look_theme", look.theme, com.arc.launcher.data.ThemeMode.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(theme = it))) }
            ChoiceRow(
                "Accent colour", Icons.Outlined.Palette, "look_accent", look.accent, com.arc.launcher.data.Accent.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(accent = it))) }
            ChoiceRow(
                "Icon size", Icons.Outlined.PhotoSizeSelectLarge, "look_icons", look.iconSize, com.arc.launcher.data.IconSize.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(iconSize = it))) }
            ChoiceRow(
                "Icon shape", Icons.Outlined.Category, "look_shape", look.iconShape, com.arc.launcher.data.IconShape.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(iconShape = it))) }
            ChoiceRow(
                "Icon style", Icons.Outlined.Style, "look_icon_style", look.iconStyle, com.arc.launcher.data.IconStyle.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(iconStyle = it))) }
            ChoiceRow(
                "Home grid", Icons.Outlined.GridView, "look_grid", look.gridSize, com.arc.launcher.data.GridSize.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(gridSize = it))) }
            Row(
                Modifier.fillMaxWidth().clickable { onEvent(LauncherEvent.SetAppearance(look.copy(homeClock = !look.homeClock))) }
                    .padding(horizontal = 20.dp, vertical = 8.dp).testTag("look_clock"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Outlined.Schedule)
                Text("Clock on Home", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(checked = look.homeClock, onCheckedChange = null)
            }
            Row(
                Modifier.fillMaxWidth().clickable { onEvent(LauncherEvent.SetAppearance(look.copy(showHomeLabels = !look.showHomeLabels))) }
                    .padding(horizontal = 20.dp, vertical = 8.dp).testTag("look_labels"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Outlined.Label)
                Text("Show app names on Home", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(checked = look.showHomeLabels, onCheckedChange = null)
            }
            ChoiceRow(
                "Badge style", Icons.Outlined.Notifications, "look_badges", look.badgeStyle, com.arc.launcher.data.BadgeStyle.entries, { it.title },
            ) { onEvent(LauncherEvent.SetAppearance(look.copy(badgeStyle = it))) }
            SettingRow(
                title = "Wallpaper", subtitle = "Change your wallpaper",
                modifier = Modifier.clickable { onEvent(LauncherEvent.ChangeWallpaper) }.testTag("look_wallpaper"),
                icon = Icons.Outlined.Wallpaper,
            )
            SettingRow(
                title = "Widgets", subtitle = "Add a widget to Home",
                modifier = Modifier.clickable { onEvent(LauncherEvent.OpenWidgetPicker) }.testTag("look_widgets"),
                icon = Icons.Outlined.Widgets,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SectionTitle("Lock screen & clock")
            ChoiceRow("Clock style", Icons.Outlined.Schedule, "look_face", look.clockFace, com.arc.launcher.data.ClockFace.entries, { it.title }) {
                onEvent(LauncherEvent.SetAppearance(look.copy(clockFace = it)))
            }
            Row(
                Modifier.fillMaxWidth().clickable { onEvent(LauncherEvent.SetAppearance(look.copy(cover = !look.cover))) }
                    .padding(horizontal = 20.dp, vertical = 8.dp).testTag("look_cover"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Outlined.ScreenLockPortrait)
                Column(Modifier.weight(1f)) {
                    Text("Cover screen", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
                    Text("Shows the clock above the lock screen when the phone wakes; swipe up to unlock", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Switch(checked = look.cover, onCheckedChange = null)
            }
            if (look.cover) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val overlay = android.provider.Settings.canDrawOverlays(ctx)
                SettingRow(
                    title = "Display over other apps",
                    subtitle = if (overlay) "Allowed · the cover opens every time" else "Recommended · without it some phones skip the cover",
                    action = if (overlay) null else ("Allow" to { onEvent(LauncherEvent.RequestOverlayPermission) }),
                    modifier = Modifier.testTag("perm_overlay"),
                    icon = Icons.Outlined.Layers,
                )
                SettingRow(
                    title = "Preview cover", subtitle = "See it now",
                    modifier = Modifier.clickable { onEvent(LauncherEvent.PreviewCover) }.testTag("cover_preview"),
                    icon = Icons.Outlined.Visibility,
                )
            }
            Row(
                Modifier.fillMaxWidth().clickable {
                    val on = !look.weather
                    onEvent(LauncherEvent.SetAppearance(look.copy(weather = on)))
                    if (on) onEvent(LauncherEvent.RequestLocation)
                }.padding(horizontal = 20.dp, vertical = 8.dp).testTag("look_weather"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingIcon(Icons.Outlined.WbCloudy)
                Column(Modifier.weight(1f)) {
                    Text("Weather on the clock", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
                    Text("Uses your rough location and Open-Meteo", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
                Switch(checked = look.weather, onCheckedChange = null)
            }
            if (look.weather) {
                var placeSheet by remember { mutableStateOf(false) }
                if (placeSheet) WeatherPlaceDialog(look, onEvent) { placeSheet = false }
                SettingRow(
                    title = "Weather location",
                    subtitle = look.weatherCity?.name ?: "Your location",
                    modifier = Modifier.clickable { placeSheet = true }.testTag("look_weather_place"),
                    icon = Icons.Outlined.Place,
                )
            }
            SettingRow(
                title = "Screensaver", subtitle = "Pick \"Arc clock\" to show it while charging",
                modifier = Modifier.clickable { onEvent(LauncherEvent.OpenScreensaverSettings) }.testTag("screensaver"),
                icon = Icons.Outlined.Bedtime,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SmartSection(state, onEvent)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SectionTitle("Widgets")
            ChoiceRow("Glass tint", Icons.Outlined.Palette, "glass_tint", look.glassTint, com.arc.launcher.data.GlassTint.entries, { it.title }) {
                onEvent(LauncherEvent.SetAppearance(look.copy(glassTint = it)))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SettingIcon(Icons.Outlined.Opacity)
                Column(Modifier.weight(1f)) {
                    Text("Glass opacity · ${look.glassOpacity}%", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.testTag("glass_opacity_label"))
                    var draft by androidx.compose.runtime.remember(look.glassOpacity) { androidx.compose.runtime.mutableFloatStateOf(look.glassOpacity.toFloat()) }
                    androidx.compose.material3.Slider(
                        value = draft, onValueChange = { draft = it }, valueRange = 0f..90f, steps = 17,
                        onValueChangeFinished = { onEvent(LauncherEvent.SetAppearance(look.copy(glassOpacity = draft.toInt()))) },
                        modifier = Modifier.testTag("glass_opacity"),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            EdgeLightSection(state, accessibilityEnabled, onEvent, notificationAccess)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            NotchSection(state, accessibilityEnabled, notificationAccess, onEvent)
            PaymentAppsRow(state, onEvent)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SectionTitle("App drawer")
            val prefs = state.prefs
            val view = when {
                prefs.details -> com.arc.launcher.data.DrawerView.DETAILS
                prefs.listView -> com.arc.launcher.data.DrawerView.LIST
                else -> com.arc.launcher.data.DrawerView.GRID
            }
            ChoiceRow("Layout", Icons.Outlined.ViewModule, "drawer_view", view, com.arc.launcher.data.DrawerView.entries, { it.title }) {
                onEvent(LauncherEvent.SetDrawerView(it))
            }
            ChoiceRow("Sort apps", Icons.AutoMirrored.Outlined.Sort, "drawer_sort", prefs.sort, com.arc.launcher.data.DrawerSort.entries, { it.title }) {
                onEvent(LauncherEvent.SetDrawerSort(it))
            }
            ChoiceRow("Drawer icon size", Icons.Outlined.PhotoSizeSelectLarge, "drawer_icons", prefs.iconSize, com.arc.launcher.data.IconSize.entries, { it.title }) {
                onEvent(LauncherEvent.SetDrawerIconSize(it))
            }
            ChoiceRow("Icons per row", Icons.Outlined.GridView, "drawer_columns", prefs.columns, com.arc.launcher.data.DrawerPrefs.COLUMN_CHOICES, { if (it == 0) "Auto" else "$it" }) {
                onEvent(LauncherEvent.SetDrawerColumns(it))
            }
            ChoiceRow("A–Z bar", Icons.Outlined.SortByAlpha, "drawer_az_side", prefs.azLeft, listOf(true, false), { if (it) "Left" else "Right" }) {
                onEvent(LauncherEvent.SetAzLeft(it))
            }
            fun lists(most: Boolean = prefs.showMostUsed, least: Boolean = prefs.showLeastUsed, notified: Boolean = prefs.showNotified, tint: Boolean = prefs.usageTint) =
                onEvent(LauncherEvent.SetUsageLists(most, least, notified, tint))
            ToggleRow("Most used apps", "Top 5 by screen time this week", Icons.Outlined.TrendingUp, prefs.showMostUsed, "toggle_list_most") { lists(most = it) }
            ToggleRow("Least used apps", "5 apps you rarely open", Icons.Outlined.TrendingDown, prefs.showLeastUsed, "toggle_list_least") { lists(least = it) }
            ToggleRow("Most notifications", "Top 5 senders this week · needs Notification access", Icons.Outlined.NotificationsActive, prefs.showNotified, "toggle_list_notified") { lists(notified = it) }
            ToggleRow("Usage tint", "Shade apps by how much you use them", Icons.Outlined.Gradient, prefs.usageTint, "toggle_usage_tint") { lists(tint = it) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            SectionTitle("Gestures")
            Gesture.entries.forEach { g ->
                val current = state.gestures[g]
                ChoiceRow(
                    g.title,
                    when (g) {
                        Gesture.SWIPE_UP -> Icons.Outlined.SwipeUp
                        Gesture.SWIPE_DOWN -> Icons.Outlined.SwipeDown
                        Gesture.DOUBLE_TAP -> Icons.Outlined.TouchApp
                        Gesture.PINCH_IN -> Icons.Outlined.Pinch
                    },
                    "gesture_${g.name}",
                    current,
                    GestureAction.fixed + listOf<GestureAction?>(null),
                    { a -> a?.title ?: "Open an app…" },
                    currentLabel = actionLabel(current, state.apps),
                    optionTag = { a -> if (a == null) "action_app" else "action_${a.code}" },
                    isSelected = { a -> if (a == null) current is GestureAction.LaunchApp else a == current },
                ) { a -> if (a == null) pickerFor = g else onEvent(LauncherEvent.SetGesture(g, a)) }
            }
            val needsA11y = Gesture.entries.any { state.gestures[it].needsAccessibility }
            if (needsA11y && !accessibilityEnabled) {
                Text(
                    "Lock screen and Recent apps need the accessibility service below.",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).testTag("a11y_warning"),
                )
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Privacy")
            val lockedCount = state.lockedApps.size
            SettingRow(
                title = "Locked apps",
                subtitle = if (lockedCount == 0) "None · fingerprint or screen lock needed to open" else
                    "$lockedCount locked · " + state.lockedApps.joinToString { it.label },
                modifier = Modifier.clickable { showLocks = true }.testTag("locked_apps"),
                icon = Icons.Outlined.Lock,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Permissions")
            SettingRow(
                title = "Default Home app",
                subtitle = if (isDefaultLauncher) "Arc is your Home app" else "Not set",
                action = if (isDefaultLauncher) null else ("Set" to { onEvent(LauncherEvent.SetDefaultLauncher) }),
                modifier = Modifier.testTag("perm_default"),
                icon = Icons.Outlined.Home,
            )
            SettingRow(
                title = "Gesture accessibility service",
                subtitle = if (accessibilityEnabled) "On · some payment and bank apps refuse to open while this is on"
                    else "Off · only needed for the lock screen and recent-apps gestures",
                action = if (accessibilityEnabled) null else ("Turn on" to { onEvent(LauncherEvent.EnableAccessibility) }),
                modifier = Modifier.testTag("perm_a11y"),
                icon = Icons.Outlined.Accessibility,
            )
            SettingRow(
                title = "Notification badges",
                subtitle = if (notificationAccess) "On · nothing is kept or sent" else "Off · shows unread counts on icons",
                action = (if (notificationAccess) "Manage" else "Allow") to { onEvent(LauncherEvent.EnableNotificationAccess) },
                modifier = Modifier.testTag("perm_badges"),
                icon = Icons.Outlined.NotificationsActive,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionTitle("Advanced")
            SettingRow(
                title = "Copy widget log",
                subtitle = "Copies recent widget messages, to share if a widget won't load",
                modifier = Modifier.clickable { onEvent(LauncherEvent.CopyWidgetLog) }.testTag("copy_widget_log"),
                icon = Icons.Outlined.BugReport,
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showLocks) {
        LockedAppsDialog(state, onEvent, onDismiss = { showLocks = false })
    }

    pickerFor?.let { g ->
        ActionPicker(
            gesture = g,
            current = state.gestures[g],
            apps = state.visibleApps,
            onPick = { onEvent(LauncherEvent.SetGesture(g, it)); pickerFor = null },
            onDismiss = { pickerFor = null },
        )
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** Round tinted badge holding a setting's icon. */
@Composable
internal fun SettingIcon(icon: ImageVector) {
    Box(
        Modifier.padding(end = 16.dp).size(38.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp)) }
}

/** A setting with several choices: tapping it opens a dropdown with the current one ticked. */
@Composable
internal fun <T> ChoiceRow(
    title: String,
    icon: ImageVector,
    tag: String,
    current: T,
    options: List<T>,
    label: (T) -> String,
    currentLabel: String = label(current),
    optionTag: (T) -> String = { "${tag}_${(it as? Enum<*>)?.name ?: it.toString()}" },
    isSelected: (T) -> Boolean = { it == current },
    onPick: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable { open = true }.padding(horizontal = 20.dp, vertical = 12.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(icon)
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text(
                currentLabel, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp),
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            offset = DpOffset(160.dp, 0.dp), modifier = Modifier.testTag("${tag}_menu"),
        ) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(label(o)) },
                    trailingIcon = { if (isSelected(o)) Icon(Icons.Filled.Check, contentDescription = "Selected") },
                    onClick = { open = false; onPick(o) },
                    modifier = Modifier.testTag(optionTag(o)),
                )
            }
        }
    }
}

@Composable
internal fun SettingRow(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: Pair<String, () -> Unit>? = null,
    icon: ImageVector? = null,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        icon?.let { SettingIcon(it) }
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        action?.let { (label, onClick) -> TextButton(onClick = onClick) { Text(label) } }
    }
}

@Composable
private fun ActionPicker(
    gesture: Gesture,
    current: GestureAction,
    apps: List<AppInfo>,
    onPick: (GestureAction) -> Unit,
    onDismiss: () -> Unit,
) {
    var choosingApp by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (choosingApp) "Choose an app" else gesture.title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("action_picker")) {
                if (choosingApp) {
                    apps.forEach { app ->
                        TextButton(onClick = { onPick(GestureAction.LaunchApp(app.key)) }, modifier = Modifier.fillMaxWidth().testTag("pickapp_${app.label}")) {
                            Text(app.label, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    GestureAction.fixed.forEach { a ->
                        TextButton(onClick = { onPick(a) }, modifier = Modifier.fillMaxWidth().testTag("action_${a.code}")) {
                            Text((if (a == current) "✓ " else "") + a.title, Modifier.fillMaxWidth())
                        }
                    }
                    TextButton(onClick = { choosingApp = true }, modifier = Modifier.fillMaxWidth().testTag("action_app")) {
                        Text((if (current is GestureAction.LaunchApp) "✓ " else "") + "Open an app…", Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Pick which apps need fingerprint / screen lock to open. Unlocking asks for confirmation first. */
@Composable
private fun LockedAppsDialog(state: LauncherState, onEvent: (LauncherEvent) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Locked apps") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("lock_list")) {
                Text(
                    "Locked apps ask for your fingerprint, face or screen lock. They stay open for 1 minute or until the screen turns off.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                state.apps.forEach { app ->
                    val isLocked = state.isLocked(app)
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = isLocked, role = Role.Switch) { onEvent(LauncherEvent.SetLocked(app, it)) }
                            .padding(vertical = 6.dp).testTag("lock_${app.label}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(app.label, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                        Switch(checked = isLocked, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("lock_done")) { Text("Done") } },
    )
}

@Composable
internal fun ToggleRow(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(horizontal = 20.dp, vertical = 10.dp).testTag(tag),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        androidx.compose.material3.Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.testTag("${tag}_switch"))
    }
}


/** Standby and smart dock. */
@Composable
private fun SmartSection(state: LauncherState, onEvent: (LauncherEvent) -> Unit) {
    val look = state.appearance
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var dockOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    SectionTitle("Smart features")
    var eqOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val eq by com.arc.launcher.data.EqBus.settings.collectAsState()
    val eqOut by com.arc.launcher.data.EqBus.output.collectAsState()
    SettingRow(
        title = "Equaliser",
        subtitle = if (eq.on) "On · ${eq.profileFor(eqOut).name} on ${com.arc.launcher.data.EqOutput.label(eqOut)}" else "iPhone-like sound, presets and 10 bands",
        modifier = Modifier.clickable { eqOpen = true }.testTag("equalizer"),
        icon = Icons.Outlined.GraphicEq,
    )
    if (eqOpen) com.arc.launcher.ui.EqualizerDialog { eqOpen = false }
    val on = look.smartDock.rules.filter { it.on && it.apps.isNotEmpty() }
    SettingRow(
        title = "Smart dock",
        subtitle = if (on.isEmpty()) "Different dock apps for work, car, headphones and night" else on.joinToString(" · ") { "${it.context.emoji} ${it.context.title}" },
        modifier = Modifier.clickable { dockOpen = true }.testTag("smart_dock"),
        icon = Icons.Outlined.Dock,
    )
    if (dockOpen) com.arc.launcher.ui.SmartDockDialog(state, onSave = { onEvent(LauncherEvent.SetAppearance(look.copy(smartDock = it))); dockOpen = false }) { dockOpen = false }
    val overlay = androidx.compose.runtime.remember(look.standby) { runCatching { android.provider.Settings.canDrawOverlays(ctx) }.getOrDefault(true) }
    ToggleRow(
        "Standby", if (look.standby && !overlay) "Needs \"Display over other apps\" to open by itself" else "Bedside clock while charging and locked",
        Icons.Outlined.NightsStay, look.standby, "toggle_standby",
    ) { onEvent(LauncherEvent.SetAppearance(look.copy(standby = it))); if (it && !overlay) onEvent(LauncherEvent.RequestOverlayPermission) }
    if (look.standby) {
        ToggleRow("Red at night", "Dim red from ${com.arc.launcher.data.SmartDock.hm(look.standbyCfg.nightStart)} to ${com.arc.launcher.data.SmartDock.hm(look.standbyCfg.nightEnd)}", Icons.Outlined.DarkMode, look.standbyRed, "toggle_standby_red") {
            onEvent(LauncherEvent.SetAppearance(look.copy(standbyRed = it)))
        }
        StandbyOptions(look, onEvent)
        SettingRow(
            title = "Try standby", subtitle = "Swipe sideways for views, up and down for styles · tap to close",
            modifier = Modifier.clickable { onEvent(LauncherEvent.PreviewStandby) }.testTag("standby_try"),
            icon = Icons.Outlined.PlayCircle,
        )
    }
}


/** Standby colour, night hours, orientation, world cities and photos. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun StandbyOptions(look: com.arc.launcher.data.Appearance, onEvent: (LauncherEvent) -> Unit) {
    val cfg = look.standbyCfg
    fun set(c: com.arc.launcher.data.StandbyConfig) = onEvent(LauncherEvent.SetAppearance(look.copy(standbyCfg = c)))
    Column(Modifier.fillMaxWidth().padding(start = 60.dp, end = 16.dp)) {
        StandbyScaleSlider()
        Text("Clock colour", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.arc.launcher.data.StandbyColor.entries.forEach { c ->
                Box(
                    Modifier.padding(vertical = 4.dp).size(28.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color(c.argb))
                        .then(if (cfg.color == c) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape) else Modifier)
                        .clickable { set(cfg.copy(color = c)) }.testTag("standby_color_${c.name}"),
                )
            }
        }
        if (look.standbyRed) Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Night", fontSize = 13.sp, modifier = Modifier.width(48.dp))
            TextButton(onClick = { set(cfg.copy(nightStart = (cfg.nightStart + 1410) % 1440)) }, modifier = Modifier.testTag("standby_night_start_minus")) { Text("−") }
            Text(com.arc.launcher.data.SmartDock.hm(cfg.nightStart), fontSize = 14.sp, modifier = Modifier.testTag("standby_night_start"))
            TextButton(onClick = { set(cfg.copy(nightStart = (cfg.nightStart + 30) % 1440)) }, modifier = Modifier.testTag("standby_night_start_plus")) { Text("+") }
            Text("to", fontSize = 13.sp)
            TextButton(onClick = { set(cfg.copy(nightEnd = (cfg.nightEnd + 1410) % 1440)) }, modifier = Modifier.testTag("standby_night_end_minus")) { Text("−") }
            Text(com.arc.launcher.data.SmartDock.hm(cfg.nightEnd), fontSize = 14.sp, modifier = Modifier.testTag("standby_night_end"))
            TextButton(onClick = { set(cfg.copy(nightEnd = (cfg.nightEnd + 30) % 1440)) }, modifier = Modifier.testTag("standby_night_end_plus")) { Text("+") }
        }
    }
    ToggleRow("Always landscape", "Turns sideways like iPhone StandBy", Icons.Outlined.ScreenRotation, cfg.landscape, "toggle_standby_landscape") { set(cfg.copy(landscape = it)) }
    var cities by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val chosen = com.arc.launcher.data.WorldClock.decode(cfg.cities)
    SettingRow(
        title = "World clock cities", subtitle = chosen.joinToString(", ") { it.name }.ifEmpty { "London, New York, Tokyo" },
        modifier = Modifier.clickable { cities = true }.testTag("standby_cities"), icon = Icons.Outlined.Public,
    )
    if (cities) com.arc.launcher.ui.CityPickerDialog(chosen, 4, "World clock cities", onSave = { set(cfg.copy(cities = com.arc.launcher.data.WorldClock.encode(it))); cities = false }) { cities = false }
    ToggleRow(
        "Photos view", if (cfg.photoFolder.isBlank()) "Pick a folder of photos to show" else "Slideshow from your chosen folder",
        Icons.Outlined.PhotoLibrary, cfg.photos && cfg.photoFolder.isNotBlank(), "toggle_standby_photos",
    ) { on -> if (on && cfg.photoFolder.isBlank()) onEvent(LauncherEvent.PickStandbyPhotos) else set(cfg.copy(photos = on)) }
    if (cfg.photos && cfg.photoFolder.isNotBlank()) SettingRow(
        title = "Change photo folder", subtitle = android.net.Uri.decode(cfg.photoFolder.substringAfterLast("/")).substringAfter(':').ifBlank { "Chosen folder" },
        modifier = Modifier.clickable { onEvent(LauncherEvent.PickStandbyPhotos) }.testTag("standby_photo_folder"), icon = Icons.Outlined.Folder,
    )
}

/** Left clock size for StandBy (also changed by pinching it in StandBy). */
@Composable
private fun StandbyScaleSlider() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var v by remember { mutableStateOf(com.arc.launcher.system.StandbyScalePrefs.get(ctx)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Left clock size: ${com.arc.launcher.data.StandbyScale.percent(v)}%", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).testTag("standby_scale_label"))
        if (com.arc.launcher.data.StandbyScale.percent(v) != 100) TextButton(onClick = { v = 1f; com.arc.launcher.system.StandbyScalePrefs.set(ctx, 1f) }, modifier = Modifier.testTag("standby_scale_reset")) { Text("Reset") }
    }
    androidx.compose.material3.Slider(
        value = v, onValueChange = { v = it }, valueRange = com.arc.launcher.data.StandbyScale.MIN..com.arc.launcher.data.StandbyScale.MAX, steps = 9,
        onValueChangeFinished = { com.arc.launcher.system.StandbyScalePrefs.set(ctx, v) }, modifier = Modifier.testTag("standby_scale"),
    )
    Text("Above 100% the left side gets wider. Tip: pinch the clock in StandBy.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    var text by remember { mutableStateOf(com.arc.launcher.system.StandbyScalePrefs.noticeText(ctx)) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Notification text when locked", fontSize = 14.sp)
            Text("Off: cards show only the app until you unlock.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(text, { text = it; com.arc.launcher.system.StandbyScalePrefs.setNoticeText(ctx, it) }, Modifier.testTag("standby_notice_text"))
    }
}
