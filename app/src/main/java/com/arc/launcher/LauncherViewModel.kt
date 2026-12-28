package com.arc.launcher

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arc.launcher.data.BuiltInWidget
import com.arc.launcher.data.AppFilter
import com.arc.launcher.data.AppInfo
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.AppSource
import com.arc.launcher.data.Calculator
import com.arc.launcher.data.Contact
import com.arc.launcher.data.ContactSource
import com.arc.launcher.data.NoContacts
import com.arc.launcher.data.SettingsShortcut
import com.arc.launcher.data.SettingsShortcuts
import kotlinx.coroutines.Job
import com.arc.launcher.data.DrawerPrefs
import com.arc.launcher.data.Folder
import com.arc.launcher.data.Gesture
import com.arc.launcher.data.GestureAction
import com.arc.launcher.data.GestureConfig
import com.arc.launcher.data.HomeLayout
import com.arc.launcher.data.LayoutStore
import com.arc.launcher.data.NoWidgets
import com.arc.launcher.data.RecentApps
import com.arc.launcher.data.WidgetOption
import com.arc.launcher.data.WidgetSource
import com.arc.launcher.data.WidgetSpot
import com.arc.launcher.data.Widgets
import com.arc.launcher.data.GridRect
import com.arc.launcher.data.HomeGrid
import com.arc.launcher.data.DrawerSort
import com.arc.launcher.data.IconSize
import com.arc.launcher.data.LaunchStat
import com.arc.launcher.data.LaunchStats
import com.arc.launcher.data.NoUsage
import com.arc.launcher.data.SystemUsage
import com.arc.launcher.data.UsageInfo
import com.arc.launcher.data.UsageSource
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import com.arc.launcher.data.NotificationBadges
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something occupying a home-grid slot. */
sealed interface HomeItem {
    val key: String
    data class App(val app: AppInfo) : HomeItem { override val key get() = app.key }
    data class FolderItem(val folder: Folder, val apps: List<AppInfo>) : HomeItem { override val key get() = folder.slotKey }
}

data class LauncherState(
    val apps: List<AppInfo> = emptyList(),
    val layout: HomeLayout = HomeLayout(),
    val prefs: DrawerPrefs = DrawerPrefs(),
    val query: String = "",
    val drawerOpen: Boolean = false,
    val openFolderId: String? = null,
    val gestures: GestureConfig = GestureConfig(),
    val settingsOpen: Boolean = false,
    /** Set when the drawer was opened for searching; the UI focuses the search box. */
    val focusSearch: Boolean = false,
    val contacts: List<Contact> = emptyList(),
    val contactsAllowed: Boolean = false,
    val appearance: Appearance = Appearance(),
    val loaded: Boolean = false,
    /** Active notification counts per package (empty when badge access is off). */
    val badges: Map<String, Int> = emptyMap(),
    /** Notifications per package this week (counted since Arc could see them). */
    val notifyWeek: Map<String, Int> = emptyMap(),
    /** App keys locked behind fingerprint / screen lock. */
    val locked: Set<String> = emptySet(),
    /** Widgets on Home, each with its grid rect. */
    val widgets: List<WidgetSpot> = emptyList(),
    /** Smallest size (cols to rows) each widget may be resized to. */
    val widgetMins: Map<Int, Pair<Int, Int>> = emptyMap(),
    /** Non-null while the widget picker is open. */
    val widgetOptions: List<WidgetOption>? = null,
    /** App keys, most recently launched first. */
    val recents: List<String> = emptyList(),
    /** Home edit mode: icons wiggle, show remove buttons and move freely; widgets show controls. */
    val editMode: Boolean = false,
    /** The home page being shown (0-based). New icons and widgets go here first. */
    val homePage: Int = 0,
    /** Launches from this launcher, per app key. */
    val launches: Map<String, LaunchStat> = emptyMap(),
    /** What Android reports per package (install time always; the rest with Usage access). */
    val systemUsage: Map<String, SystemUsage> = emptyMap(),
    val usageAccess: Boolean = false,
    /** When usage was last read; "last used … ago" is measured from here. */
    val usageTime: Long = 0L,
    /** Sticky-note text by built-in widget id. */
    val notes: Map<Int, String> = emptyMap(),
) {
    /** Up to [RecentApps.SHOW] recently opened apps that are installed and not hidden. */
    val recentApps: List<AppInfo>
        get() = recents.asSequence().filterNot { it in prefs.hidden }.mapNotNull { byKey[it] }.take(RecentApps.SHOW).toList()

    fun isLocked(app: AppInfo) = app.key in locked
    val lockedApps: List<AppInfo> get() = apps.filter { it.key in locked }

    fun badgeFor(app: AppInfo): Int = badges[app.packageName] ?: 0
    fun badgeFor(apps: List<AppInfo>): Int = NotificationBadges.total(badges, apps.map { it.packageName })

    val settingsResults: List<SettingsShortcut> get() = SettingsShortcuts.search(query)
    val calcResult: String? get() = Calculator.evaluate(query)

    private val byKey: Map<String, AppInfo> by lazy { apps.associateBy { it.key } }

    /** Apps shown in the drawer and search: everything except hidden ones. */
    val visibleApps: List<AppInfo> by lazy { apps.filterNot { it.key in prefs.hidden } }
    val hiddenApps: List<AppInfo> get() = apps.filter { it.key in prefs.hidden }

    val homeItems: List<HomeItem>
        get() = layout.home.mapNotNull { slot ->
            Folder.idFromSlot(slot)?.let { id -> folderItem(id) } ?: byKey[slot]?.let { HomeItem.App(it) }
        }
    /** Every item on the home grid (icons by slot key, widgets by [HomeGrid.widgetKey]) with its cells. */
    val occupancy: Map<String, GridRect> get() = HomeGrid.occupancy(layout.cells, widgets)
    /** True when at least one cell is free. */
    val homeHasRoom: Boolean get() = HomeGrid.findFreeSpot(occupancy, 1, 1) != null
    fun hasRoomFor(cols: Int, rows: Int): Boolean = HomeGrid.findFreeSpot(occupancy, cols.coerceIn(1, HomeGrid.COLS), rows.coerceIn(1, HomeGrid.ROWS)) != null

    val homeApps: List<AppInfo> get() = homeItems.filterIsInstance<HomeItem.App>().map { it.app }
    val dockApps: List<AppInfo> get() = layout.dock.mapNotNull { byKey[it] }
    val filteredApps: List<AppInfo> get() = AppFilter.filter(visibleApps, query)
    val sections: List<Pair<Char, List<AppInfo>>> get() = AppFilter.group(visibleApps)
    /** Drawer apps in the chosen [DrawerPrefs.sort] order. */
    val sortedApps: List<AppInfo> get() = UsageInfo.sort(visibleApps, prefs.sort, launches, systemUsage)
    val openFolder: HomeItem.FolderItem? get() = openFolderId?.let { folderItem(it) }

    fun folderItem(id: String): HomeItem.FolderItem? =
        layout.folder(id)?.let { f -> HomeItem.FolderItem(f, f.apps.mapNotNull { byKey[it] }) }
}

sealed interface LauncherEvent {
    data object OpenDrawer : LauncherEvent
    data object CloseDrawer : LauncherEvent
    data class Query(val text: String) : LauncherEvent
    data class Launch(val app: AppInfo) : LauncherEvent
    data class PinHome(val app: AppInfo) : LauncherEvent
    data class UnpinHome(val app: AppInfo) : LauncherEvent
    data class PinDock(val app: AppInfo) : LauncherEvent
    data class UnpinDock(val app: AppInfo) : LauncherEvent
    data class ShowAppInfo(val app: AppInfo) : LauncherEvent
    data class Uninstall(val app: AppInfo) : LauncherEvent
    data object SetDefaultLauncher : LauncherEvent

    // Feature 2
    data class Hide(val app: AppInfo) : LauncherEvent
    data class Unhide(val app: AppInfo) : LauncherEvent
    data object ToggleDrawerView : LauncherEvent
    /** [folderId] null = create a new folder. */
    data class AddToFolder(val app: AppInfo, val folderId: String?) : LauncherEvent
    data class RemoveFromFolder(val folderId: String, val app: AppInfo) : LauncherEvent
    data class RenameFolder(val folderId: String, val name: String) : LauncherEvent
    data class DeleteFolder(val folderId: String) : LauncherEvent
    data class OpenFolder(val folderId: String) : LauncherEvent
    data object CloseFolder : LauncherEvent

    // Feature 3
    data class GestureDetected(val gesture: Gesture) : LauncherEvent
    data object OpenSettings : LauncherEvent
    data object CloseSettings : LauncherEvent
    data class SetGesture(val gesture: Gesture, val action: GestureAction) : LauncherEvent
    data object EnableAccessibility : LauncherEvent
    data object SearchFocused : LauncherEvent

    // Feature 5
    data class OpenContact(val contact: Contact) : LauncherEvent
    data class OpenSetting(val shortcut: SettingsShortcut) : LauncherEvent
    data class WebSearch(val query: String) : LauncherEvent
    data object AllowContacts : LauncherEvent
    data object ContactsPermissionChanged : LauncherEvent

    // Feature 6
    data class SetAppearance(val appearance: Appearance) : LauncherEvent
    data object ChangeWallpaper : LauncherEvent

    // Feature 7: drag and drop on Home
    // Feature 8: notification badges
    data object EnableNotificationAccess : LauncherEvent

    // Feature 11: app lock. Unlocking (locked = false) is confirmed by the Activity first.
    data class SetLocked(val app: AppInfo, val locked: Boolean) : LauncherEvent

    /** Moves a home item (slot key, or [HomeGrid.widgetKey]) so its top-left is at cell ([x], [y]); a 1x1 item there swaps. */
    data class MoveItem(val key: String, val x: Int, val y: Int) : LauncherEvent
    /** A home app ([dragKey]) was dropped onto another home slot ([targetKey]). */
    data class DropOnHome(val dragKey: String, val targetKey: String) : LauncherEvent

    // Widgets
    data object EnterEditMode : LauncherEvent
    data object ExitEditMode : LauncherEvent
    data object OpenWidgetPicker : LauncherEvent
    data object CloseWidgetPicker : LauncherEvent
    /** Handled by the Activity: allocate, bind and configure, then [AddWidget]. */
    data class PickWidget(val option: WidgetOption) : LauncherEvent
    /** Places widget [id] at the first free spot of [cols]x[rows] (no-op when there's no room; see [LauncherViewModel.addWidget]). */
    data class AddWidget(val id: Int, val rows: Int, val cols: Int = HomeGrid.COLS) : LauncherEvent
    data class RemoveWidget(val id: Int) : LauncherEvent
    data class ResizeWidget(val id: Int, val rect: GridRect) : LauncherEvent

    // Home pages
    data class SetHomePage(val page: Int) : LauncherEvent
    data object AddPage : LauncherEvent
    /** Removes [page]: its icons go back to the drawer and its widgets are deleted (the Activity frees their ids). */
    data class RemovePage(val page: Int) : LauncherEvent
    /** Moves home item [key] to the first free spot on [page]; [page] == page count adds a page. */
    data class MoveToPage(val key: String, val page: Int) : LauncherEvent

    // Drawer
    data class SetDrawerSort(val sort: DrawerSort) : LauncherEvent
    data class SetDrawerIconSize(val size: IconSize) : LauncherEvent
    data class SetDrawerColumns(val columns: Int) : LauncherEvent
    data class SetAzLeft(val left: Boolean) : LauncherEvent
    /** The drawer's usage lists and tint switches (the hidden set is kept). */
    data class SetUsageLists(val mostUsed: Boolean, val leastUsed: Boolean, val notified: Boolean, val tint: Boolean) : LauncherEvent
    data object ToggleDetails : LauncherEvent
    data class SetDrawerView(val view: com.arc.launcher.data.DrawerView) : LauncherEvent
    /** Handled by the Activity: opens Android's Usage access settings. */
    data object RequestUsageAccess : LauncherEvent
    /** Re-reads usage data (e.g. after returning from settings). */
    data object RefreshUsage : LauncherEvent
    /** A tap on a built-in widget (Activity opens the clock, calendar, battery…). */
    data class WidgetTap(val kind: com.arc.launcher.data.BuiltInWidget, val eventId: Long? = null) : LauncherEvent
    data class SetNote(val id: Int, val text: String) : LauncherEvent
    data object RequestCalendarAccess : LauncherEvent
    /** Activity-side: step-count permission and music controls. */
    data object RequestActivityAccess : LauncherEvent
    /** Precise location for band and tower details; opens location settings when location is off. */
    data object RequestNetDetailsAccess : LauncherEvent
    data class Media(val command: com.arc.launcher.data.MediaCommand) : LauncherEvent
    /** Activity-side: permissions and screens for the cover / screensaver / weather. */
    data object RequestOverlayPermission : LauncherEvent
    data object RequestLocation : LauncherEvent
    data object OpenScreensaverSettings : LauncherEvent
    data object PreviewCover : LauncherEvent
    /** Activity-side: open an app by package (delivery cards), and preview standby. */
    data class OpenPackage(val pkg: String) : LauncherEvent
    data object PreviewStandby : LauncherEvent
    /** Activity-side: pick the folder Standby's photo view shows. */
    data object PickStandbyPhotos : LauncherEvent
    /** An app dragged out of the drawer was dropped on Home [page] at cell ([x], [y]); x < 0 = any free spot. */
    data class PlaceOnHome(val app: AppInfo, val page: Int, val x: Int, val y: Int) : LauncherEvent
    /** Handled by the Activity: copies recent widget-related log lines to the clipboard. */
    data object CopyWidgetLog : LauncherEvent
}

class LauncherViewModel(
    private val source: AppSource,
    private val store: LayoutStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val newId: () -> String = { UUID.randomUUID().toString().take(8) },
    private val contactSource: ContactSource = NoContacts,
    badges: Flow<Map<String, Int>> = emptyFlow(),
    notifyWeek: Flow<Map<String, Int>> = emptyFlow(),
    private val widgetSource: WidgetSource = NoWidgets,
    private val usageSource: UsageSource = NoUsage,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private var contactJob: Job? = null

    private val _state = MutableStateFlow(LauncherState())
    val state: StateFlow<LauncherState> = _state.asStateFlow()

    init {
        viewModelScope.launch { badges.collect { b -> _state.update { it.copy(badges = b) } } }
        viewModelScope.launch { notifyWeek.collect { n -> _state.update { it.copy(notifyWeek = n) } } }
    }

    fun refresh() {
        viewModelScope.launch {
            val apps = withContext(io) { AppFilter.sort(source.loadApps()) }
            val installed = apps.mapTo(HashSet()) { it.key }
            val saved = withContext(io) { store.load() }
            val savedWidgets = withContext(io) { store.loadWidgets().filter { w -> BuiltInWidget.isBuiltIn(w.id) || widgetSource.exists(w.id) } }
            val appearance = withContext(io) { store.loadAppearance() }
            HomeGrid.configure(appearance.gridSize)
            val (layout, widgets) = (saved ?: HomeLayout(dock = source.defaultDock(apps))).prune(installed).arranged(savedWidgets)
            if (layout != saved) withContext(io) { store.save(layout) }
            if (widgets != savedWidgets) withContext(io) { store.saveWidgets(widgets) }
            val mins = withContext(io) { widgets.associate { it.id to minSizeOf(it.id) } }
            val prefs = withContext(io) { store.loadPrefs() }
            val gestures = withContext(io) { store.loadGestures() }.prune(installed)
            // Locks of apps that are missing right now are kept, so they stay locked if they come back.
            val locked = withContext(io) { store.loadLocked() }
            val recents = withContext(io) { store.loadRecents() }
            val launches = withContext(io) { store.loadUsage() }
            val notes = withContext(io) { store.loadNotes() }
            _state.update {
                it.copy(
                    widgets = widgets, widgetMins = mins, notes = notes, recents = recents, launches = launches,
                    apps = apps, layout = layout, prefs = prefs, gestures = gestures, appearance = appearance, loaded = true,
                    locked = locked,
                    openFolderId = it.openFolderId?.takeIf { id -> layout.folder(id) != null },
                )
            }
            refreshUsage()
        }
    }

    private fun refreshUsage() {
        viewModelScope.launch {
            val pkgs = _state.value.apps.mapTo(HashSet()) { it.packageName }
            val (access, usage) = withContext(io) { usageSource.hasAccess() to usageSource.load(pkgs) }
            _state.update { it.copy(usageAccess = access, systemUsage = usage, usageTime = now()) }
        }
    }

    /** Handles state-only events; Android-side events (launch, uninstall…) are no-ops here. */
    fun onEvent(event: LauncherEvent) {
        when (event) {
            LauncherEvent.OpenDrawer -> {
                _state.update { it.copy(drawerOpen = true, openFolderId = null, editMode = false) }
                val p = _state.value.prefs
                if (p.details || p.sort != DrawerSort.NAME || p.showMostUsed || p.showLeastUsed || p.usageTint) refreshUsage()
            }
            LauncherEvent.RefreshUsage -> refreshUsage()
            is LauncherEvent.SetDrawerSort -> { editPrefs { it.copy(sort = event.sort) }; refreshUsage() }
            is LauncherEvent.SetDrawerIconSize -> editPrefs { it.copy(iconSize = event.size) }
            is LauncherEvent.SetDrawerColumns -> editPrefs { it.copy(columns = event.columns) }
            is LauncherEvent.SetAzLeft -> editPrefs { it.copy(azLeft = event.left) }
            is LauncherEvent.SetUsageLists -> {
                editPrefs { it.copy(showMostUsed = event.mostUsed, showLeastUsed = event.leastUsed, showNotified = event.notified, usageTint = event.tint) }
                refreshUsage()
            }
            is LauncherEvent.SetDrawerView -> {
                editPrefs { it.copy(listView = event.view == com.arc.launcher.data.DrawerView.LIST, details = event.view == com.arc.launcher.data.DrawerView.DETAILS) }
                if (event.view == com.arc.launcher.data.DrawerView.DETAILS) refreshUsage()
            }
            LauncherEvent.ToggleDetails -> { editPrefs { it.copy(details = !it.details) }; refreshUsage() }
            is LauncherEvent.PlaceOnHome -> placeOnHome(event.app.key, event.page, event.x, event.y)
            LauncherEvent.CloseDrawer -> closeDrawer()
            is LauncherEvent.Query -> {
                _state.update { it.copy(query = event.text) }
                searchContacts(event.text)
            }
            LauncherEvent.ContactsPermissionChanged -> searchContacts(_state.value.query)
            is LauncherEvent.SetAppearance -> {
                val gridChanged = event.appearance.gridSize != _state.value.appearance.gridSize
                _state.update { it.copy(appearance = event.appearance) }
                viewModelScope.launch(io) { store.saveAppearance(event.appearance) }
                if (gridChanged) {
                    HomeGrid.configure(event.appearance.gridSize)
                    val s = _state.value
                    commit(s.layout, s.widgets, force = true)
                }
            }
            is LauncherEvent.PinHome -> {
                val roomy = _state.value.homeHasRoom
                edit { l -> (if (roomy || l.pages >= HomeGrid.MAX_PAGES) l else l.copy(pages = l.pages + 1)).pinToHome(event.app.key) }
            }
            is LauncherEvent.SetHomePage -> _state.update { it.copy(homePage = event.page.coerceIn(0, it.layout.pages - 1)) }
            LauncherEvent.AddPage -> addPage()
            is LauncherEvent.RemovePage -> removePage(event.page)
            is LauncherEvent.MoveToPage -> moveToPage(event.key, event.page)
            is LauncherEvent.UnpinHome -> edit { it.removeFromHome(event.app.key) }
            is LauncherEvent.PinDock -> edit { it.pinToDock(event.app.key) }
            is LauncherEvent.UnpinDock -> edit { it.removeFromDock(event.app.key) }

            is LauncherEvent.Hide -> editPrefs { it.copy(hidden = it.hidden + event.app.key) }
            is LauncherEvent.Unhide -> editPrefs { it.copy(hidden = it.hidden - event.app.key) }
            LauncherEvent.ToggleDrawerView -> editPrefs { it.copy(listView = !it.listView) }

            is LauncherEvent.AddToFolder -> {
                val key = event.app.key
                if (event.folderId == null) {
                    val name = "Folder ${_state.value.layout.folders.size + 1}"
                    edit { it.createFolder(newId(), name, key) }
                } else {
                    edit { it.addToFolder(event.folderId, key) }
                }
            }
            is LauncherEvent.RemoveFromFolder -> {
                edit { it.removeFromFolder(event.folderId, event.app.key) }
                if (_state.value.layout.folder(event.folderId) == null) _state.update { it.copy(openFolderId = null) }
            }
            is LauncherEvent.RenameFolder -> edit { it.renameFolder(event.folderId, event.name) }
            is LauncherEvent.DeleteFolder -> {
                edit { it.deleteFolder(event.folderId) }
                _state.update { it.copy(openFolderId = null) }
            }
            is LauncherEvent.OpenFolder -> _state.update { it.copy(openFolderId = event.folderId) }
            LauncherEvent.CloseFolder -> _state.update { it.copy(openFolderId = null) }

            is LauncherEvent.GestureDetected -> perform(_state.value.gestures[event.gesture])
            LauncherEvent.OpenSettings -> perform(GestureAction.LauncherSettings)
            LauncherEvent.CloseSettings -> _state.update { it.copy(settingsOpen = false) }
            is LauncherEvent.SetGesture -> {
                val new = _state.value.gestures.with(event.gesture, event.action)
                _state.update { it.copy(gestures = new) }
                viewModelScope.launch(io) { store.saveGestures(new) }
            }
            LauncherEvent.SearchFocused -> _state.update { it.copy(focusSearch = false) }
            is LauncherEvent.SetLocked -> {
                val new = if (event.locked) _state.value.locked + event.app.key else _state.value.locked - event.app.key
                if (new != _state.value.locked) {
                    _state.update { it.copy(locked = new) }
                    viewModelScope.launch(io) { store.saveLocked(new) }
                }
            }
            is LauncherEvent.MoveItem -> moveItem(event.key, event.x, event.y)
            is LauncherEvent.DropOnHome -> {
                val name = "Folder ${_state.value.layout.folders.size + 1}"
                edit { it.dropOnto(event.dragKey, event.targetKey, newId(), name) }
            }
            is LauncherEvent.Launch -> recordLaunch(event.app)

            LauncherEvent.EnterEditMode -> _state.update { it.copy(editMode = true, drawerOpen = false, query = "", openFolderId = null) }
            LauncherEvent.ExitEditMode -> _state.update { it.copy(editMode = false) }
            LauncherEvent.OpenWidgetPicker -> {
                _state.update { it.copy(drawerOpen = false, settingsOpen = false, query = "", openFolderId = null) }
                viewModelScope.launch {
                    val options = BuiltInWidget.options() + withContext(io) { widgetSource.options() }
                    _state.update { it.copy(widgetOptions = options) }
                }
            }
            LauncherEvent.CloseWidgetPicker -> _state.update { it.copy(widgetOptions = null) }
            is LauncherEvent.PickWidget -> {
                _state.update { it.copy(widgetOptions = null) }
                BuiltInWidget.of(event.option)?.let { kind ->
                    addWidget(BuiltInWidget.newId(kind, _state.value.widgets.map { it.id }), event.option.cols, event.option.rows)
                }
            }
            is LauncherEvent.SetNote -> {
                val notes = if (event.text.isBlank()) _state.value.notes - event.id else _state.value.notes + (event.id to event.text)
                _state.update { it.copy(notes = notes) }
                viewModelScope.launch { withContext(io) { store.saveNotes(notes) } }
            }
            is LauncherEvent.AddWidget -> addWidget(event.id, event.cols, event.rows)
            is LauncherEvent.RemoveWidget -> {
                commit(_state.value.layout, Widgets.remove(_state.value.widgets, event.id))
                if (event.id in _state.value.notes) onEvent(LauncherEvent.SetNote(event.id, ""))
            }
            is LauncherEvent.ResizeWidget -> resizeWidget(event.id, event.rect)
            else -> Unit
        }
    }

    /** Remembers an app launch for the drawer's Recent row. */
    fun recordLaunch(app: AppInfo) {
        val stats = LaunchStats.record(_state.value.launches, app.key, now())
        _state.update { it.copy(launches = stats, usageTime = now()) }
        viewModelScope.launch(io) { store.saveUsage(stats) }
        val new = RecentApps.record(_state.value.recents, app.key)
        if (new == _state.value.recents) return
        _state.update { it.copy(recents = new) }
        viewModelScope.launch(io) { store.saveRecents(new) }
    }

    /**
     * Places a new widget at the first free spot fitting [cols]x[rows] (shrinking to the widget's minimum if needed).
     * Returns false when there's no room; the caller then deletes the widget id.
     */
    fun addWidget(id: Int, cols: Int, rows: Int): Boolean {
        val s = _state.value
        if (s.widgets.any { it.id == id }) return true
        val w = cols.coerceIn(1, HomeGrid.COLS)
        val h = rows.coerceIn(1, HomeGrid.ROWS)
        val min = minSizeOf(id)
        val occ = s.occupancy
        var layout = s.layout
        var spot = HomeGrid.findFreeSpot(occ, w, h, startPage = s.homePage)
            ?: HomeGrid.findFreeSpot(occ, min.first.coerceIn(1, w), min.second.coerceIn(1, h), startPage = s.homePage)
        if (spot == null && layout.pages < HomeGrid.MAX_PAGES) {
            // Every page is full: the widget gets a new page of its own.
            layout = layout.copy(pages = layout.pages + 1)
            spot = GridRect(0, 0, w, h, page = layout.pages - 1)
            _state.update { it.copy(homePage = layout.pages - 1) }
        }
        if (spot == null) return false
        _state.update { it.copy(widgetMins = it.widgetMins + (id to min)) }
        commit(layout, s.widgets + WidgetSpot(id).at(spot))
        return true
    }

    private fun minSizeOf(id: Int): Pair<Int, Int> =
        BuiltInWidget.of(id)?.let { it.minCols to it.minRows } ?: widgetSource.minSize(id)

    private fun placeOnHome(key: String, page: Int, x: Int, y: Int) {
        val s = _state.value
        val occ = s.occupancy
        var layout = s.layout
        if (!layout.isOnHome(key)) {
            layout = (if (s.homeHasRoom || layout.pages >= HomeGrid.MAX_PAGES) layout else layout.copy(pages = layout.pages + 1)).pinToHome(key)
        }
        if (!layout.isOnHome(key)) return
        HomeGrid.setPages(layout.pages)
        val want = GridRect(x, y, page = page)
        val spot = want.takeIf { x >= 0 && y >= 0 && HomeGrid.canPlace(occ, it, ignore = key) }
            ?: HomeGrid.findFreeSpot(occ, 1, 1, ignore = key, startPage = page)
        if (spot == null) { HomeGrid.setPages(s.layout.pages); return }
        _state.update { it.copy(homePage = spot.page) }
        commit(layout.copy(cells = layout.cells + (key to spot)), s.widgets)
    }

    private fun addPage() {
        val s = _state.value
        if (s.layout.pages >= HomeGrid.MAX_PAGES) return
        val layout = s.layout.copy(pages = s.layout.pages + 1)
        _state.update { it.copy(homePage = layout.pages - 1) }
        commit(layout, s.widgets)
    }

    private fun removePage(page: Int) {
        val s = _state.value
        if (s.layout.pages <= 1 || page !in 0 until s.layout.pages) return
        var layout = s.layout
        s.layout.cells.filterValues { it.page == page }.keys.forEach { layout = layout.removeFromHome(it) }
        layout = layout.copy(pages = layout.pages - 1, cells = HomeGrid.removePage(layout.cells, page))
        val widgets = s.widgets.filterNot { it.placed && it.page == page }.map { if (it.placed && it.page > page) it.copy(page = it.page - 1) else it }
        val newPage = (if (s.homePage >= page) s.homePage - 1 else s.homePage).coerceIn(0, layout.pages - 1)
        _state.update { it.copy(homePage = newPage) }
        commit(layout, widgets, force = true)
    }

    private fun moveToPage(key: String, page: Int) {
        val s = _state.value
        val r = s.occupancy[key] ?: return
        if (page == r.page) return
        var layout = s.layout
        if (page == layout.pages && layout.pages < HomeGrid.MAX_PAGES) layout = layout.copy(pages = layout.pages + 1)
        if (page !in 0 until layout.pages) return
        HomeGrid.setPages(layout.pages)
        val spot = HomeGrid.findFreeSpot(s.occupancy, r.w, r.h, ignore = key, startPage = page, onlyPage = true)
        if (spot == null) { HomeGrid.setPages(s.layout.pages); return }
        _state.update { it.copy(homePage = page) }
        applyOccupancy(s.occupancy + (key to spot), layout)
    }

    private fun moveItem(key: String, x: Int, y: Int) {
        val s = _state.value
        val moved = HomeGrid.move(s.occupancy, key, x, y) ?: return
        applyOccupancy(moved)
    }

    private fun resizeWidget(id: Int, rect: GridRect) {
        val s = _state.value
        val min = s.widgetMins[id] ?: (1 to 1)
        val now = s.occupancy[HomeGrid.widgetKey(id)]
        val minW = now?.let { min.first.coerceAtMost(it.w) } ?: min.first
        val minH = now?.let { min.second.coerceAtMost(it.h) } ?: min.second
        val resized = HomeGrid.applyResize(s.occupancy, HomeGrid.widgetKey(id), rect, minW, minH) ?: return
        applyOccupancy(resized)
    }

    private fun applyOccupancy(occ: Map<String, GridRect>, base: HomeLayout = _state.value.layout) {
        val s = _state.value
        val layout = base.withCells(occ.filterKeys { HomeGrid.widgetId(it) == null })
        val widgets = s.widgets.map { w -> occ[HomeGrid.widgetKey(w.id)]?.let { w.at(it) } ?: w }
        commit(layout, widgets)
    }

    /** Arranges [layout] and [widgets] on the grid, updates state and saves whatever changed. */
    private fun commit(layout: HomeLayout, widgets: List<WidgetSpot>, force: Boolean = false) {
        val old = _state.value
        val (l, w) = layout.arranged(widgets, old.homePage)
        if (l == old.layout && w == old.widgets && !force) return
        _state.update { it.copy(layout = l, widgets = w, homePage = it.homePage.coerceIn(0, l.pages - 1)) }
        viewModelScope.launch(io) {
            if (l != old.layout) store.save(l)
            if (w != old.widgets) store.saveWidgets(w)
        }
    }

    private fun searchContacts(query: String) {
        contactJob?.cancel()
        val allowed = contactSource.hasPermission()
        if (!allowed || query.isBlank()) {
            _state.update { it.copy(contacts = emptyList(), contactsAllowed = allowed) }
            return
        }
        contactJob = viewModelScope.launch {
            val found = withContext(io) { contactSource.search(query) }
            if (_state.value.query == query) _state.update { it.copy(contacts = found, contactsAllowed = true) }
        }
    }

    /** The action bound to [gesture] (the Activity runs system actions itself). */
    fun actionFor(gesture: Gesture): GestureAction = _state.value.gestures[gesture]

    /** Runs a non-system gesture action. System actions are ignored here. */
    private fun perform(action: GestureAction) {
        when (action) {
            GestureAction.OpenDrawer -> _state.update { it.copy(drawerOpen = true, openFolderId = null) }
            GestureAction.OpenSearch -> _state.update { it.copy(drawerOpen = true, openFolderId = null, focusSearch = true) }
            GestureAction.LauncherSettings -> _state.update {
                it.copy(settingsOpen = true, drawerOpen = false, query = "", openFolderId = null)
            }
            else -> Unit
        }
    }

    /** Back to a clean home screen (Home button, app launched). */
    fun closeDrawer() = _state.update {
        it.copy(
            drawerOpen = false, query = "", openFolderId = null, settingsOpen = false, focusSearch = false, contacts = emptyList(),
            editMode = false, widgetOptions = null,
        )
    }

    private fun edit(change: (HomeLayout) -> HomeLayout) {
        val old = _state.value.layout
        val new = change(old)
        if (new == old) return
        commit(new, _state.value.widgets)
    }

    private fun editPrefs(change: (DrawerPrefs) -> DrawerPrefs) {
        val new = change(_state.value.prefs)
        if (new == _state.value.prefs) return
        _state.update { it.copy(prefs = new) }
        viewModelScope.launch(io) { store.savePrefs(new) }
    }
}
