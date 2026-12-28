package com.arc.launcher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A named group of apps that occupies one slot on the home grid. */
data class Folder(val id: String, val name: String, val apps: List<String> = emptyList()) {
    val slotKey: String get() = FOLDER_PREFIX + id

    companion object {
        const val FOLDER_PREFIX = "folder:"
        fun idFromSlot(slot: String): String? = if (slot.startsWith(FOLDER_PREFIX)) slot.removePrefix(FOLDER_PREFIX) else null
    }
}

/**
 * Home-screen layout. [home] holds slot keys: an app key ("package/activity") or a folder slot ("folder:<id>"),
 * in reading order. [cells] gives each one its 1x1 cell on the [HomeGrid]; keys without a cell get one from
 * [HomeGrid.arrange] (that is also how pre-0.11 list layouts migrate).
 * Immutable — every edit returns a new layout (or `this` if nothing changed).
 */
data class HomeLayout(
    val home: List<String> = emptyList(),
    val dock: List<String> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val cells: Map<String, GridRect> = emptyMap(),
    /** Number of home pages (at least 1). */
    val pages: Int = 1,
) {
    fun isOnHome(key: String) = key in home
    fun isInDock(key: String) = key in dock
    val homeFull get() = home.size >= HomeGrid.COLS * HomeGrid.ROWS * pages
    val dockFull get() = dock.size >= DOCK_CAPACITY

    fun folder(id: String) = folders.firstOrNull { it.id == id }
    fun folderOf(appKey: String) = folders.firstOrNull { appKey in it.apps }

    fun pinToHome(key: String) = if (isOnHome(key) || homeFull) this else copy(home = home + key)

    /** Removes an app or folder slot from home. Removing a folder slot deletes the folder. */
    fun removeFromHome(key: String): HomeLayout {
        val folderId = Folder.idFromSlot(key) ?: return copy(home = home - key, cells = cells - key)
        return deleteFolder(folderId)
    }

    fun pinToDock(key: String) = if (isInDock(key) || dockFull) this else copy(dock = dock + key)
    fun removeFromDock(key: String) = copy(dock = dock - key)

    /** Replaces the cells of home items (keys not on home are ignored). */
    fun withCells(newCells: Map<String, GridRect>): HomeLayout {
        val c = newCells.filterKeys { it in home }
        return if (c == cells) this else copy(cells = c)
    }

    /**
     * Places every home item on the grid next to [widgets] (see [HomeGrid.arrange]) and sorts [home] into reading
     * order. Items that don't fit are taken off Home. Returns the new layout and the placed widgets.
     */
    fun arranged(widgets: List<WidgetSpot>, startPage: Int = 0): Pair<HomeLayout, List<WidgetSpot>> {
        HomeGrid.setPages(pages)
        val a = HomeGrid.arrange(home, cells, widgets, startPage)
        var l = this
        a.dropped.forEach { l = l.removeFromHome(it) }
        val kept = l.home.filter { it in a.cells }
        val newLayout = l.copy(home = HomeGrid.readingOrder(kept, a.cells), cells = a.cells.filterKeys { it in kept })
        return (if (newLayout == this) this else newLayout) to a.widgets
    }

    /**
     * Creates a folder containing [appKey]. If the app is on home, the folder takes its slot;
     * otherwise the folder is appended (no-op when home is full).
     */
    fun createFolder(id: String, name: String, appKey: String): HomeLayout {
        if (folder(id) != null) return this
        val base = removeFromAnyFolder(appKey)
        val idx = base.home.indexOf(appKey)
        val slot = FOLDER_PREFIX + id
        val newHome = when {
            idx >= 0 -> base.home.toMutableList().apply { this[idx] = slot }
            base.homeFull -> return this
            else -> base.home + slot
        }
        val newCells = base.cells[appKey]?.let { base.cells - appKey + (slot to it) } ?: base.cells
        return base.copy(home = newHome, folders = base.folders + Folder(id, name, listOf(appKey)), cells = newCells)
    }

    /** Moves [appKey] into folder [id] (out of any other folder and off the home grid). */
    fun addToFolder(id: String, appKey: String): HomeLayout {
        val target = folder(id) ?: return this
        if (appKey in target.apps) return this
        val base = removeFromAnyFolder(appKey, keepFolder = id)
        return base.copy(
            home = base.home - appKey,
            cells = base.cells - appKey,
            folders = base.folders.map { if (it.id == id) it.copy(apps = it.apps + appKey) else it },
        )
    }

    /**
     * Drag-and-drop of home app [dragKey] onto home slot [targetKey]:
     * onto an app → a new folder [newId] holding both takes the target's slot;
     * onto a folder → the app joins it. Anything else is a no-op.
     */
    fun dropOnto(dragKey: String, targetKey: String, newId: String, name: String): HomeLayout {
        if (dragKey == targetKey || !isOnHome(dragKey) || !isOnHome(targetKey)) return this
        if (Folder.idFromSlot(dragKey) != null) return this
        Folder.idFromSlot(targetKey)?.let { return addToFolder(it, dragKey) }
        if (folder(newId) != null) return this
        val newHome = home.mapNotNull {
            when (it) {
                dragKey -> null
                targetKey -> FOLDER_PREFIX + newId
                else -> it
            }
        }
        val slot = FOLDER_PREFIX + newId
        val newCells = (cells - dragKey - targetKey).let { c -> cells[targetKey]?.let { c + (slot to it) } ?: c }
        return copy(home = newHome, folders = folders + Folder(newId, name, listOf(targetKey, dragKey)), cells = newCells)
    }

    /** Removes [appKey] from folder [id]; an emptied folder is deleted. */
    fun removeFromFolder(id: String, appKey: String): HomeLayout {
        val f = folder(id) ?: return this
        if (appKey !in f.apps) return this
        val remaining = f.apps - appKey
        return if (remaining.isEmpty()) deleteFolder(id)
        else copy(folders = folders.map { if (it.id == id) it.copy(apps = remaining) else it })
    }

    fun renameFolder(id: String, name: String): HomeLayout {
        val clean = name.trim()
        if (clean.isEmpty() || folder(id)?.name == clean || folder(id) == null) return this
        return copy(folders = folders.map { if (it.id == id) it.copy(name = clean) else it })
    }

    fun deleteFolder(id: String) = copy(
        home = home - (FOLDER_PREFIX + id),
        folders = folders.filterNot { it.id == id },
        cells = cells - (FOLDER_PREFIX + id),
    )

    private fun removeFromAnyFolder(appKey: String, keepFolder: String? = null): HomeLayout {
        var l = this
        folders.filter { appKey in it.apps && it.id != keepFolder }.forEach { l = l.removeFromFolder(it.id, appKey) }
        return l
    }

    /** Drops uninstalled apps, empty/orphaned folders and duplicates. */
    fun prune(installed: Set<String>): HomeLayout {
        val cleanFolders = folders
            .map { it.copy(apps = it.apps.filter { a -> a in installed }.distinct()) }
            .filter { it.apps.isNotEmpty() }
            .distinctBy { it.id }
        val folderSlots = cleanFolders.mapTo(HashSet()) { it.slotKey }
        val newHome = home.filter { it in installed || it in folderSlots }.distinct()
        val placed = newHome.toSet()
        return HomeLayout(
            pages = pages.coerceIn(1, HomeGrid.MAX_PAGES),
            home = newHome,
            dock = dock.filter { it in installed }.distinct().take(DOCK_CAPACITY),
            folders = cleanFolders.filter { it.slotKey in placed },
            cells = cells.filterKeys { it in placed },
        )
    }

    companion object {
        val HOME_COLUMNS get() = HomeGrid.COLS
        val HOME_ROWS get() = HomeGrid.ROWS
        val HOME_CAPACITY get() = HomeGrid.CELLS
        const val DOCK_CAPACITY = 5
        private const val FOLDER_PREFIX = Folder.FOLDER_PREFIX
    }
}

/** App-drawer preferences. */
data class DrawerPrefs(
    val hidden: Set<String> = emptySet(),
    val listView: Boolean = false,
    /** Text-only list with usage details (wins over [listView]). */
    val details: Boolean = false,
    val sort: DrawerSort = DrawerSort.NAME,
    val iconSize: IconSize = IconSize.MEDIUM,
    val showMostUsed: Boolean = true,
    val showLeastUsed: Boolean = true,
    val showNotified: Boolean = true,
    /** Shade apps by how much they're used. */
    val usageTint: Boolean = true,
    /** Icons per row in the drawer grid; 0 = fit by icon size. */
    val columns: Int = 0,
    /** The A–Z bar sits on the left edge (else the right). */
    val azLeft: Boolean = true,
) {
    companion object { val COLUMN_CHOICES = listOf(0, 3, 4, 5, 6) }
}

/** How the drawer shows apps. */
enum class DrawerView(val title: String) { GRID("Grid"), LIST("List"), DETAILS("Details") }

enum class DrawerSort(val title: String) {
    NAME("A–Z"), MOST_USED("Most used"), RECENT("Recently used"), INSTALLED("Recently installed"),
}

interface LayoutStore {
    /** Returns null when nothing has been saved yet (first run). */
    fun load(): HomeLayout?
    fun save(layout: HomeLayout)
    fun loadPrefs(): DrawerPrefs = DrawerPrefs()
    fun savePrefs(prefs: DrawerPrefs) {}
    fun loadGestures(): GestureConfig = GestureConfig()
    fun saveGestures(config: GestureConfig) {}
    fun loadAppearance(): Appearance = Appearance()
    fun saveAppearance(appearance: Appearance) {}
    /** App keys that need authentication to open. */
    fun loadLocked(): Set<String> = emptySet()
    fun saveLocked(locked: Set<String>) {}
    fun loadWidgets(): List<WidgetSpot> = emptyList()
    fun saveWidgets(widgets: List<WidgetSpot>) {}
    /** App keys, most recently launched first. */
    fun loadUsage(): Map<String, LaunchStat> = emptyMap()
    fun saveUsage(usage: Map<String, LaunchStat>) {}
    fun loadRecents(): List<String> = emptyList()
    fun saveRecents(recents: List<String>) {}
    fun loadNotes(): Map<Int, String> = emptyMap()
    fun saveNotes(notes: Map<Int, String>) {}
}

class SharedPrefsLayoutStore(context: Context) : LayoutStore {
    private val prefs = context.getSharedPreferences("home_layout", Context.MODE_PRIVATE)

    override fun load(): HomeLayout? {
        if (!prefs.contains(KEY_DOCK)) return null
        return HomeLayout(read(KEY_HOME), read(KEY_DOCK), readFolders(), readCells(), prefs.getInt(KEY_PAGES, 1).coerceIn(1, HomeGrid.MAX_PAGES))
    }

    override fun save(layout: HomeLayout) {
        val json = JSONArray()
        layout.folders.forEach { f ->
            json.put(JSONObject().put("id", f.id).put("name", f.name).put("apps", JSONArray(f.apps)))
        }
        prefs.edit()
            .putString(KEY_HOME, layout.home.joinToString("\n"))
            .putString(KEY_DOCK, layout.dock.joinToString("\n"))
            .putString(KEY_FOLDERS, json.toString())
            .putString(KEY_CELLS, encodeCells(layout.cells))
            .putInt(KEY_PAGES, layout.pages)
            .apply()
    }

    override fun loadPrefs() = DrawerPrefs(
        hidden = prefs.getStringSet(KEY_HIDDEN, emptySet()).orEmpty().toSet(),
        listView = prefs.getBoolean(KEY_LIST_VIEW, false),
        details = prefs.getBoolean(KEY_DETAILS, false),
        sort = DrawerSort.entries.firstOrNull { it.name == prefs.getString(KEY_SORT, null) } ?: DrawerSort.NAME,
        iconSize = IconSize.entries.firstOrNull { it.name == prefs.getString(KEY_DRAWER_ICONS, null) } ?: IconSize.MEDIUM,
        showMostUsed = prefs.getBoolean("list_most", true),
        showLeastUsed = prefs.getBoolean("list_least", true),
        showNotified = prefs.getBoolean("list_notified", true),
        usageTint = prefs.getBoolean("usage_tint", true),
        columns = prefs.getInt("drawer_columns", 0).takeIf { it in DrawerPrefs.COLUMN_CHOICES } ?: 0,
        azLeft = prefs.getBoolean("az_left", true),
    )

    override fun savePrefs(prefs: DrawerPrefs) {
        this.prefs.edit()
            .putStringSet(KEY_HIDDEN, prefs.hidden.toSet())
            .putBoolean(KEY_LIST_VIEW, prefs.listView)
            .putBoolean(KEY_DETAILS, prefs.details)
            .putString(KEY_SORT, prefs.sort.name)
            .putString(KEY_DRAWER_ICONS, prefs.iconSize.name)
            .putBoolean("list_most", prefs.showMostUsed)
            .putBoolean("list_least", prefs.showLeastUsed)
            .putBoolean("list_notified", prefs.showNotified)
            .putBoolean("usage_tint", prefs.usageTint)
            .putInt("drawer_columns", prefs.columns)
            .putBoolean("az_left", prefs.azLeft)
            .apply()
    }

    override fun loadGestures() = GestureConfig.decode(
        Gesture.entries.associate { it.name to prefs.getString(KEY_GESTURE + it.name, null) },
    )

    override fun saveGestures(config: GestureConfig) {
        val e = prefs.edit()
        config.encode().forEach { (g, code) -> e.putString(KEY_GESTURE + g, code) }
        e.apply()
    }

    override fun loadAppearance() = Appearance.decode(
        Appearance.KEYS.associateWith { prefs.getString("look_$it", null) },
    )

    override fun saveAppearance(appearance: Appearance) {
        val e = prefs.edit()
        appearance.encode().forEach { (k, v) -> e.putString("look_$k", v) }
        e.apply()
    }

    override fun loadLocked(): Set<String> = prefs.getStringSet(KEY_LOCKED, emptySet()).orEmpty().toSet()

    override fun saveLocked(locked: Set<String>) {
        prefs.edit().putStringSet(KEY_LOCKED, locked.toSet()).apply()
    }

    override fun loadWidgets() = Widgets.decode(prefs.getString(KEY_WIDGETS, null))
    override fun saveWidgets(widgets: List<WidgetSpot>) { prefs.edit().putString(KEY_WIDGETS, Widgets.encode(widgets)).apply() }
    override fun loadRecents() = RecentApps.decode(prefs.getString(KEY_RECENTS, null))
    override fun saveRecents(recents: List<String>) { prefs.edit().putString(KEY_RECENTS, RecentApps.encode(recents)).apply() }
    override fun loadUsage() = LaunchStats.decode(prefs.getString(KEY_USAGE, null))
    override fun saveUsage(usage: Map<String, LaunchStat>) { prefs.edit().putString(KEY_USAGE, LaunchStats.encode(usage)).apply() }
    override fun loadNotes() = Notes.decode(prefs.getString(KEY_NOTES, null))
    override fun saveNotes(notes: Map<Int, String>) { prefs.edit().putString(KEY_NOTES, Notes.encode(notes)).apply() }

    private fun read(key: String) =
        prefs.getString(key, "").orEmpty().split("\n").filter { it.isNotBlank() }

    private fun readCells(): Map<String, GridRect> = decodeCells(prefs.getString(KEY_CELLS, null))

    private fun readFolders(): List<Folder> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_FOLDERS, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val apps = o.getJSONArray("apps")
            Folder(o.getString("id"), o.getString("name"), (0 until apps.length()).map { apps.getString(it) })
        }
    }.getOrDefault(emptyList())

    private companion object {
        const val KEY_HOME = "home"
        const val KEY_DOCK = "dock"
        const val KEY_FOLDERS = "folders"
        const val KEY_HIDDEN = "hidden"
        const val KEY_LIST_VIEW = "list_view"
        const val KEY_GESTURE = "gesture_"
        const val KEY_LOCKED = "locked_apps"
        const val KEY_WIDGETS = "widgets"
        const val KEY_RECENTS = "recents"
        const val KEY_CELLS = "home_cells"
        const val KEY_PAGES = "home_pages"
        const val KEY_DETAILS = "drawer_details"
        const val KEY_SORT = "drawer_sort"
        const val KEY_DRAWER_ICONS = "drawer_icons"
        const val KEY_USAGE = "launch_usage"
        const val KEY_NOTES = "widget_notes"
    }
}

/** JSON object of home key → [x, y] or [x, y, page] (icons are always 1x1). */
fun encodeCells(cells: Map<String, GridRect>): String {
    val o = JSONObject()
    cells.forEach { (k, r) -> o.put(k, JSONArray().put(r.x).put(r.y).apply { if (r.page > 0) put(r.page) }) }
    return o.toString()
}

fun decodeCells(raw: String?): Map<String, GridRect> = runCatching {
    if (raw.isNullOrBlank()) return@runCatching emptyMap()
    val o = JSONObject(raw)
    val out = LinkedHashMap<String, GridRect>()
    o.keys().forEach { k ->
        val a = o.getJSONArray(k)
        out[k] = GridRect(a.getInt(0), a.getInt(1), page = a.optInt(2, 0).coerceAtLeast(0))
    }
    out
}.getOrDefault(emptyMap())
