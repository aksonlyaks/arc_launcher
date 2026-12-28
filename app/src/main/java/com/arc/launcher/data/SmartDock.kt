package com.arc.launcher.data

/** Situations the smart dock reacts to. */
enum class DockContext(val title: String, val emoji: String, val hint: String) {
    WORK("Work hours", "💼", "On the days and hours you pick"),
    CAR("Car", "🚗", "When your car's Bluetooth connects"),
    HEADPHONES("Headphones", "🎧", "When headphones or earbuds connect"),
    NIGHT("Charging at night", "🌙", "Charging between 10 pm and 6 am"),
}

/** One situation with the apps the dock shows in it. Times are minutes after midnight; [days] 1 = Monday … 7 = Sunday. */
data class DockRule(
    val context: DockContext,
    val on: Boolean = false,
    val apps: List<String> = emptyList(),
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    val start: Int = 9 * 60,
    val end: Int = 18 * 60,
    /** Car: the Bluetooth device's name. */
    val device: String = "",
)

/** What the phone is doing right now. [audio] holds the names of connected Bluetooth / wired audio devices. */
data class DockSignals(
    val minute: Int,
    val day: Int,
    val audio: Set<String> = emptySet(),
    val headphones: Boolean = false,
    val charging: Boolean = false,
)

/** Rules in priority order: when several situations apply, the first one wins. */
data class SmartDockConfig(val rules: List<DockRule> = DockContext.entries.map { DockRule(it) }) {
    val anyOn get() = rules.any { it.on && it.apps.isNotEmpty() }
    fun rule(c: DockContext) = rules.first { it.context == c }
    /** Adds [key] to the [context] dock (turning it on, at most [MAX] apps) or takes it out if it's there. */
    fun toggleApp(context: DockContext, key: String): SmartDockConfig {
        val r = rule(context)
        return update(if (key in r.apps) r.copy(apps = r.apps - key) else if (r.apps.size >= MAX) r else r.copy(on = true, apps = r.apps + key))
    }

    fun update(rule: DockRule) = copy(rules = rules.map { if (it.context == rule.context) rule else it })

    /** Moves [c] one place up (-1) or down (+1) in the priority list. */
    fun move(c: DockContext, by: Int): SmartDockConfig {
        val i = rules.indexOfFirst { it.context == c }
        val j = (i + by).coerceIn(0, rules.lastIndex)
        if (i == j) return this
        val l = rules.toMutableList(); val r = l.removeAt(i); l.add(j, r)
        return copy(rules = l)
    }

    fun encode(): String = rules.joinToString("\n") { r ->
        listOf(r.context.name, r.on, r.apps.joinToString(","), r.days.sorted().joinToString(","), r.start, r.end, r.device.replace('\t', ' ').replace('\n', ' '))
            .joinToString("\t")
    }

    companion object {
        const val MAX = 5
        const val NIGHT_START = 22 * 60
        const val NIGHT_END = 6 * 60

        fun decode(raw: String?): SmartDockConfig {
            if (raw.isNullOrBlank()) return SmartDockConfig()
            val read = raw.lines().mapNotNull { line ->
                val p = line.split('\t')
                val c = DockContext.entries.firstOrNull { it.name == p.getOrNull(0) } ?: return@mapNotNull null
                DockRule(
                    context = c,
                    on = p.getOrNull(1) == "true",
                    apps = p.getOrNull(2).orEmpty().split(',').filter { it.isNotBlank() },
                    days = p.getOrNull(3).orEmpty().split(',').mapNotNull { it.toIntOrNull()?.takeIf { d -> d in 1..7 } }.toSet(),
                    start = p.getOrNull(4)?.toIntOrNull()?.coerceIn(0, 1439) ?: 9 * 60,
                    end = p.getOrNull(5)?.toIntOrNull()?.coerceIn(0, 1440) ?: 18 * 60,
                    device = p.getOrNull(6).orEmpty(),
                )
            }.distinctBy { it.context }
            val missing = DockContext.entries.filter { c -> read.none { it.context == c } }.map { DockRule(it) }
            return SmartDockConfig(read + missing)
        }
    }
}

object SmartDock {
    /** True when [minute] is inside [start, end), wrapping past midnight. */
    fun within(minute: Int, start: Int, end: Int) =
        if (start <= end) minute in start until end else minute >= start || minute < end

    fun matches(r: DockRule, s: DockSignals): Boolean = r.on && r.apps.isNotEmpty() && when (r.context) {
        DockContext.WORK -> s.day in r.days && within(s.minute, r.start, r.end)
        DockContext.CAR -> r.device.isNotBlank() && s.audio.any { it.equals(r.device, ignoreCase = true) }
        DockContext.HEADPHONES -> s.headphones
        DockContext.NIGHT -> s.charging && within(s.minute, SmartDockConfig.NIGHT_START, SmartDockConfig.NIGHT_END)
    }

    /** The rule in charge now, skipping the one the user [dismissed]; null = the normal dock. */
    fun active(config: SmartDockConfig, s: DockSignals?, dismissed: DockContext? = null): DockRule? {
        s ?: return null
        val car = config.rule(DockContext.CAR)
        // The car's own Bluetooth also counts as "headphones"; let the car rule have it.
        val sig = if (car.on && car.device.isNotBlank() && s.audio.any { it.equals(car.device, true) } && s.audio.size == 1) s.copy(headphones = false) else s
        return config.rules.firstOrNull { it.context != dismissed && matches(it, sig) }
    }

    /** "09:00". */
    fun hm(minute: Int) = "%02d:%02d".format((minute / 60) % 24, minute % 60)
}
