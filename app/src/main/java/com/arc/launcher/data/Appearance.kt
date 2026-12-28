package com.arc.launcher.data

enum class ThemeMode(val title: String) { SYSTEM("Follow system"), DARK("Dark"), LIGHT("Light") }

/** [argb] null = Material You colours from the wallpaper (Android 12+), blue on older phones. */
enum class Accent(val title: String, val argb: Long?) {
    WALLPAPER("From wallpaper", null),
    BLUE("Blue", 0xFF1F6FEB),
    GREEN("Green", 0xFF1E8E3E),
    ORANGE("Orange", 0xFFE8710A),
    PINK("Pink", 0xFFD01884),
    PURPLE("Purple", 0xFF7C4DFF),
}

enum class IconSize(val title: String, val dp: Int) { SMALL("Small", 44), MEDIUM("Medium", 52), LARGE("Large", 60) }

/** Mask applied to app icons. SYSTEM keeps the phone's own icon shape. */
enum class IconShape(val title: String) {
    SYSTEM("System default"), CIRCLE("Circle"), SQUIRCLE("Squircle"), ROUNDED("Rounded square"), TEARDROP("Teardrop"),
}

/** Home grid size: [cols] across, [rows] down. */
enum class GridSize(val cols: Int, val rows: Int) {
    G5X6(5, 6), G5X7(5, 7), G6X8(6, 8), G6X9(6, 9), G7X10(7, 10);
    val title get() = "$cols × $rows"
}

/** Clock design for the cover screen, screensaver and clock widgets. */
enum class ClockFace(val title: String) { DIAL("Dial"), BIG("Big time") }

/** How notification badges look on icons. */
enum class BadgeStyle(val title: String) { COUNT("Number"), DOT("Dot") }

data class Appearance(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.WALLPAPER,
    val iconSize: IconSize = IconSize.MEDIUM,
    val showHomeLabels: Boolean = true,
    val badgeStyle: BadgeStyle = BadgeStyle.COUNT,
    val iconShape: IconShape = IconShape.SYSTEM,
    val gridSize: GridSize = GridSize.G6X8,
    val homeClock: Boolean = false,
    /** Cover screen shown above the lock screen when the phone wakes. */
    val cover: Boolean = false,
    val clockFace: ClockFace = ClockFace.DIAL,
    val weather: Boolean = false,
    /** Fixed weather place ("name|zone|lat|lon|area"); blank = the phone's location. */
    val weatherPlace: String = "",
    /** Glass look of Arc's own widgets: tint colour and how solid it is (0–90 %). */
    val glassTint: GlassTint = GlassTint.SMOKE,
    val glassOpacity: Int = 35,
    /** Original app icons, or one unified colour style for all of them. */
    val iconStyle: IconStyle = IconStyle.ORIGINAL,
    /** Glow around the screen edge in the colour of the app that's open. */
    val edge: EdgeLight = EdgeLight(),
    /** Dynamic notch round the front camera. */
    val notch: NotchSettings = NotchSettings(),
    /** Payment apps: extra ones to hide glow and notch over, and detected ones to show them over after all. */
    val hideAdded: Set<String> = emptySet(),
    val hideRemoved: Set<String> = emptySet(),
    /** Standby: bedside clock while charging and locked; red and dim at night. */
    val standby: Boolean = false,
    val standbyRed: Boolean = true,
    val standbyCfg: StandbyConfig = StandbyConfig(),
    /** Smart dock: different dock apps for work, car, headphones and night charging. */
    val smartDock: SmartDockConfig = SmartDockConfig(),
) {
    fun encode(): Map<String, String> = mapOf(
        "theme" to theme.name, "accent" to accent.name, "icon_size" to iconSize.name, "labels" to showHomeLabels.toString(),
        "badges" to badgeStyle.name, "shape" to iconShape.name,
        "grid" to gridSize.name, "clock" to homeClock.toString(),
        "cover" to cover.toString(), "face" to clockFace.name, "weather" to weather.toString(),
        "weather_place" to weatherPlace, "glass_tint" to glassTint.name, "glass_opacity" to glassOpacity.toString(),
        "icon_style" to iconStyle.name,
    ) + edge.encode() + notch.encode() + mapOf(
        "overlay_hide_add" to hideAdded.sorted().joinToString(","),
        "overlay_hide_remove" to hideRemoved.sorted().joinToString(","),
        "standby" to standby.toString(), "standby_red" to standbyRed.toString(), "standby_cfg" to standbyCfg.encode(), "smart_dock" to smartDock.encode(),
    )

    companion object {
        val KEYS = listOf("theme", "accent", "icon_size", "labels", "badges", "shape", "grid", "clock", "cover", "face", "weather", "weather_place", "glass_tint", "glass_opacity", "icon_style") + EdgeLight.KEYS + NotchSettings.KEYS + listOf("overlay_hide_add", "overlay_hide_remove", "standby", "standby_red", "standby_cfg", "smart_dock")

        fun decode(raw: Map<String, String?>) = Appearance(
            theme = enumOr(raw["theme"], ThemeMode.SYSTEM),
            accent = enumOr(raw["accent"], Accent.WALLPAPER),
            iconSize = enumOr(raw["icon_size"], IconSize.MEDIUM),
            showHomeLabels = raw["labels"]?.toBooleanStrictOrNull() ?: true,
            badgeStyle = enumOr(raw["badges"], BadgeStyle.COUNT),
            iconShape = enumOr(raw["shape"], IconShape.SYSTEM),
            gridSize = enumOr(raw["grid"], GridSize.G6X8),
            homeClock = raw["clock"]?.toBooleanStrictOrNull() ?: false,
            cover = raw["cover"]?.toBooleanStrictOrNull() ?: false,
            clockFace = enumOr(raw["face"], ClockFace.DIAL),
            weather = raw["weather"]?.toBooleanStrictOrNull() ?: false,
            weatherPlace = raw["weather_place"].orEmpty(),
            glassTint = enumOr(raw["glass_tint"], GlassTint.SMOKE),
            glassOpacity = raw["glass_opacity"]?.toIntOrNull()?.coerceIn(0, 90) ?: 35,
            iconStyle = enumOr(raw["icon_style"], IconStyle.ORIGINAL),
            edge = EdgeLight.decode(raw),
            notch = NotchSettings.decode(raw),
            hideAdded = raw["overlay_hide_add"].orEmpty().split(',').filter { it.isNotBlank() }.toSet(),
            hideRemoved = raw["overlay_hide_remove"].orEmpty().split(',').filter { it.isNotBlank() }.toSet(),
            standby = raw["standby"]?.toBooleanStrictOrNull() ?: false,
            standbyRed = raw["standby_red"]?.toBooleanStrictOrNull() ?: true,
            standbyCfg = StandbyConfig.decode(raw["standby_cfg"]),
            smartDock = SmartDockConfig.decode(raw["smart_dock"]),
        )

        private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: fallback
    }
}

/** The fixed weather place, or null for the phone's location. */
val Appearance.weatherCity: WorldClock.City? get() = weatherPlace.takeIf { '|' in it }?.let { WorldClock.decode(it).firstOrNull()?.takeIf { c -> c.hasPlace } }

/** Next value, wrapping around — used by the tap-to-cycle settings rows. */
inline fun <reified E : Enum<E>> E.next(): E = enumValues<E>().let { it[(ordinal + 1) % it.size] }
