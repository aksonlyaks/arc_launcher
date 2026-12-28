package com.arc.launcher.data

/** What happens to a call a rule catches: hung up on, or let ring silently. */
enum class BlockAction(val code: String, val title: String) {
    REJECT("R", "Reject"), SILENCE("S", "Silence");

    companion object { fun of(code: String) = entries.firstOrNull { it.code == code } ?: REJECT }
}

/**
 * One blocking rule. Numbers are kept as plain digits with the country code ("919876543210"), so a number typed
 * as "98765 43210", "09876543210" or "+91 98765 43210" is the same number. 'X' in a series is any digit.
 */
sealed class BlockRule {
    abstract val action: BlockAction
    abstract fun matches(number: String): Boolean
    abstract val title: String
    abstract val detail: String
    abstract fun encode(): String
    abstract fun with(action: BlockAction): BlockRule

    /** One number. */
    data class Single(val number: String, override val action: BlockAction = BlockAction.REJECT) : BlockRule() {
        override fun matches(number: String) = number == this.number
        override val title get() = "+$number"
        override val detail get() = "Number"
        override fun encode() = "N|$number|${action.code}"
        override fun with(action: BlockAction) = copy(action = action)
    }

    /** Every number starting with [prefix] ("91140" catches +91 140…). */
    data class Prefix(val prefix: String, override val action: BlockAction = BlockAction.REJECT) : BlockRule() {
        override fun matches(number: String) = number.startsWith(prefix)
        override val title get() = "+$prefix…"
        override val detail get() = "Numbers starting with this"
        override fun encode() = "S|$prefix|${action.code}"
        override fun with(action: BlockAction) = copy(action = action)
    }

    /** A full-length pattern where X is any digit ("9198765XXXXX"). */
    data class Pattern(val pattern: String, override val action: BlockAction = BlockAction.REJECT) : BlockRule() {
        override fun matches(number: String) =
            number.length == pattern.length && pattern.indices.all { pattern[it] == 'X' || pattern[it] == number[it] }
        override val title get() = "+$pattern"
        override val detail get() = "Series · X is any digit"
        override fun encode() = "P|$pattern|${action.code}"
        override fun with(action: BlockAction) = copy(action = action)
    }

    /** Every number from [from] to [to], both the same length. */
    data class Range(val from: String, val to: String, override val action: BlockAction = BlockAction.REJECT) : BlockRule() {
        override fun matches(number: String) = number.length == from.length && number >= from && number <= to
        override val title get() = "+$from – +$to"
        override val detail get() = "Range"
        override fun encode() = "G|$from|$to|${action.code}"
        override fun with(action: BlockAction) = copy(action = action)
    }

    /** Every call from one country. */
    data class Country(val code: String, override val action: BlockAction = BlockAction.REJECT) : BlockRule() {
        override fun matches(number: String) = number.startsWith(code)
        override val title get() = "${Countries.name(code) ?: "Country"} (+$code)"
        override val detail get() = "Calls from this country"
        override fun encode() = "C|$code|${action.code}"
        override fun with(action: BlockAction) = copy(action = action)
    }

    companion object {
        fun decode(line: String): BlockRule? {
            val p = line.split('|')
            val ok = { s: String -> s.isNotEmpty() && s.all { it.isDigit() || it == 'X' } }
            return when {
                p.size == 3 && p[0] == "N" && ok(p[1]) -> Single(p[1], BlockAction.of(p[2]))
                p.size == 3 && p[0] == "S" && ok(p[1]) -> Prefix(p[1], BlockAction.of(p[2]))
                p.size == 3 && p[0] == "P" && ok(p[1]) -> Pattern(p[1], BlockAction.of(p[2]))
                p.size == 4 && p[0] == "G" && ok(p[1]) && ok(p[2]) -> Range(p[1], p[2], BlockAction.of(p[3]))
                p.size == 3 && p[0] == "C" && ok(p[1]) -> Country(p[1], BlockAction.of(p[2]))
                else -> null
            }
        }
    }
}

/** Everything the call blocker is set to. [home] is the phone's own country code. */
data class CallBlock(
    val enabled: Boolean = false,
    val home: String = "91",
    val rules: List<BlockRule> = emptyList(),
    val blockHidden: Boolean = false,
    val allowContacts: Boolean = true,
    val blockInternational: Boolean = false,
    val blockStrangers: Boolean = false,
    /** Numbers (digits with country code) that always ring, e.g. after "Unblock" on a notification. */
    val allow: Set<String> = emptySet(),
    /** Post a notification for each blocked or silenced call. */
    val notify: Boolean = true,
    /** Act on the caller name the network sends (CNAP) when it reads like a spam label. */
    val labelBlock: Boolean = false,
    val labelAction: BlockAction = BlockAction.SILENCE,
    /** The user's own extra words, on top of [CallRules.SPAM_WORDS]. */
    val labelWords: List<String> = emptyList(),
    /** Add a number to the block list the first time its network label catches it. */
    val labelLearn: Boolean = true,
)

/** An incoming call from the phone's call log. */
data class RecentCall(val number: String, val at: Long, val contact: Boolean = false, val name: String? = null)

/** A caller name the network sent with an incoming call. */
data class SeenName(val number: String, val name: String, val at: Long) {
    fun encode() = "$at|$number|${name.replace('|', '/').replace('\n', ' ')}"
    companion object {
        fun decode(line: String): SeenName? {
            val p = line.split('|', limit = 3)
            if (p.size < 3) return null
            return SeenName(p[1], p[2], p[0].toLongOrNull() ?: return null)
        }
    }
}

/** A rule worth adding, with the numbers in the log it would have caught. */
data class Suggestion(val rule: BlockRule, val numbers: List<String>, val calls: Int, val last: Long, val label: String? = null)

/** Why a call was stopped. */
data class Verdict(val action: BlockAction, val reason: String)

/** A blocked call, for the log. */
data class BlockedCall(val number: String, val reason: String, val at: Long, val action: BlockAction) {
    fun encode() = "$at|${action.code}|$number|${reason.replace('|', '/')}"

    companion object {
        fun decode(line: String): BlockedCall? {
            val p = line.split('|', limit = 4)
            if (p.size < 4) return null
            return BlockedCall(p[2], p[3], p[0].toLongOrNull() ?: return null, BlockAction.of(p[1]))
        }
    }
}

object CallRules {
    /** India's telemarketing series: commercial callers must use numbers starting 140. */
    const val TELEMARKETING_IN = "140"

    /** An incoming number as digits with country code, or null when there's nothing to go on. */
    fun normalize(raw: String?, home: String): String? {
        if (raw == null) return null
        val t = raw.trim()
        val digits = t.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        return when {
            t.startsWith("+") -> digits
            digits.startsWith("00") -> digits.drop(2)
            digits.startsWith("0") -> home + digits.drop(1)
            digits.length > 10 && digits.startsWith(home) -> digits
            else -> home + digits
        }
    }

    /**
     * Reads what the user typed into a rule. "140" or "+91 140" is a series start, "98765 4XXXX" a pattern,
     * "98765 40000 - 98765 49999" a range and anything of full length a single number.
     */
    fun parse(input: String, home: String, action: BlockAction = BlockAction.REJECT): BlockRule? {
        val text = input.trim().uppercase().replace('*', 'X').replace('#', 'X')
        val dash = Regex("\\s*[-–]\\s*").split(text)
        if (dash.size == 2 && dash.all { it.any { c -> c.isDigit() } }) {
            val a = typed(dash[0], home) ?: return null
            val b = typed(dash[1], home) ?: return null
            if (a.length != b.length || 'X' in a || 'X' in b) return null
            return BlockRule.Range(minOf(a, b), maxOf(a, b), action)
        }
        val n = typed(text, home) ?: return null
        return when {
            'X' in n -> BlockRule.Pattern(n, action)
            n.length - home.length >= 10 || (text.startsWith("+") && n.length >= 11) -> BlockRule.Single(n, action)
            else -> BlockRule.Prefix(n, action)
        }
    }

    /** Typed digits (and X) with the country code in front. */
    private fun typed(text: String, home: String): String? {
        val t = text.trim()
        val kept = t.filter { it.isDigit() || it == 'X' }
        if (kept.isEmpty() || kept.none { it.isDigit() } && !t.startsWith("+")) return null
        return when {
            t.startsWith("+") -> kept
            kept.startsWith("00") -> kept.drop(2)
            kept.startsWith("0") -> home + kept.drop(1)
            kept.length > 10 && kept.startsWith(home) -> kept
            else -> home + kept
        }
    }

    /** What to do with a call, or null to let it ring. */
    /** Words operators use when they label a call in the caller name. */
    val SPAM_WORDS = listOf("spam", "suspected spam", "likely spam", "fraud", "scam")

    /** The label word found in a network caller name, or null. Whole words only, any case. */
    fun spamLabel(name: String?, extra: List<String> = emptyList()): String? {
        val n = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return (SPAM_WORDS + extra.map { it.trim() }.filter { it.length >= 2 }).sortedByDescending { it.length }
            .firstOrNull { w -> Regex("(?i)(^|[^\\p{L}\\p{N}])" + Regex.escape(w) + "($|[^\\p{L}\\p{N}])").containsMatchIn(n) }
    }

    fun judge(cfg: CallBlock, raw: String?, hidden: Boolean, isContact: Boolean, name: String? = null): Verdict? {
        if (!cfg.enabled) return null
        val number = if (hidden) null else normalize(raw, cfg.home)
        if (number == null) return if (cfg.blockHidden) Verdict(BlockAction.REJECT, "Hidden number") else null
        if (isContact && cfg.allowContacts) return null
        if (number in cfg.allow || isProtected(number, cfg.home)) return null
        cfg.rules.firstOrNull { it.matches(number) }?.let { return Verdict(it.action, "${it.detail}: ${it.title}") }
        if (cfg.labelBlock) spamLabel(name, cfg.labelWords)?.let { return Verdict(cfg.labelAction, "Network label: ${name!!.trim()}") }
        if (cfg.blockInternational && !number.startsWith(cfg.home)) {
            return Verdict(BlockAction.REJECT, "International: ${Countries.of(number)?.second ?: "abroad"}")
        }
        if (cfg.blockStrangers && !isContact) return Verdict(BlockAction.REJECT, "Not in contacts")
        return null
    }

    /**
     * India's designated service series (1600xx, 1601xx) carry bank, payment and government calls. TRAI bars
     * call-management apps from blocking them, and missing a payment alert costs more than one more call.
     */
    fun isProtected(number: String, home: String): Boolean =
        home == "91" && number.startsWith("91") && number.drop(2).let { it.startsWith("1600") || it.startsWith("1601") }

    /** Several numbers or series at once, one per line or separated by commas. Unreadable bits are skipped. */
    fun parseMany(text: String, home: String, action: BlockAction = BlockAction.REJECT): List<BlockRule> =
        text.split('\n', ',', ';').map { it.trim() }.filter { it.isNotEmpty() }
            .mapNotNull { parse(it, home, action) }.distinctBy { it.encode() }

    /**
     * From recent calls by unsaved numbers: series to block, where two or more numbers differ only in their last
     * two digits, then single numbers, most calls first. Anything already blocked, allowed or protected is left out.
     */
    fun suggest(calls: List<RecentCall>, cfg: CallBlock): List<Suggestion> {
        val seen = calls.filter { !it.contact }.mapNotNull { c -> normalize(c.number, cfg.home)?.let { it to c } }
            .filter { (n, _) -> n !in cfg.allow && !isProtected(n, cfg.home) && n.length - cfg.home.length >= 8 }
        val byNumber = seen.groupBy({ it.first }, { it.second })
        val open = byNumber.filterKeys { n -> cfg.rules.none { it.matches(n) } }
        val series = open.keys.groupBy { it.dropLast(2) }.filterValues { it.size >= 2 }
            .map { (stem, nums) ->
                Suggestion(BlockRule.Pattern(stem + "XX"), nums.sorted(), nums.sumOf { open.getValue(it).size }, open.getValue(nums.first()).maxOf { it.at })
            }
        val inSeries = series.flatMap { it.numbers }.toSet()
        val singles = open.filterKeys { it !in inSeries }.map { (n, list) ->
            val label = list.firstNotNullOfOrNull { c -> c.name?.takeIf { spamLabel(it, cfg.labelWords) != null } }
            Suggestion(BlockRule.Single(n), listOf(n), list.size, list.maxOf { it.at }, label)
        }
        // Numbers the phone or network labelled as spam come first.
        val (labelled, plain) = singles.partition { it.label != null }
        return labelled.sortedByDescending { it.last } + series.sortedByDescending { it.calls } +
            plain.sortedWith(compareByDescending<Suggestion> { it.calls }.thenByDescending { it.last })
    }

    /** [cfg] with [number] added to the block list, unless a rule already covers it. */
    fun learn(cfg: CallBlock, number: String, action: BlockAction): CallBlock =
        if (number in cfg.allow || isProtected(number, cfg.home) || cfg.rules.any { it.matches(number) }) cfg
        else cfg.copy(rules = cfg.rules + BlockRule.Single(number, action))

    /** Strips the Phone app's "Likely:" prefix and the like from a shown caller name. */
    fun cleanName(name: String) = name.trim().removePrefix("Likely:").removePrefix("Likely").trim()

    fun encodeRules(rules: List<BlockRule>) = rules.joinToString("\n") { it.encode() }
    fun decodeRules(text: String?) = text.orEmpty().lines().mapNotNull { BlockRule.decode(it) }
}

/** Calling codes for the country picker and for naming where a call came from. */
object Countries {
    val all: List<Pair<String, String>> = listOf(
        "93" to "Afghanistan", "355" to "Albania", "213" to "Algeria", "54" to "Argentina", "61" to "Australia",
        "43" to "Austria", "994" to "Azerbaijan", "973" to "Bahrain", "880" to "Bangladesh", "375" to "Belarus",
        "32" to "Belgium", "229" to "Benin", "975" to "Bhutan", "591" to "Bolivia", "55" to "Brazil", "359" to "Bulgaria",
        "226" to "Burkina Faso", "855" to "Cambodia", "237" to "Cameroon", "1" to "USA / Canada", "236" to "Central African Rep.",
        "235" to "Chad", "56" to "Chile", "86" to "China", "57" to "Colombia", "243" to "Congo (DRC)", "385" to "Croatia",
        "53" to "Cuba", "357" to "Cyprus", "420" to "Czechia", "45" to "Denmark", "20" to "Egypt", "251" to "Ethiopia",
        "358" to "Finland", "33" to "France", "995" to "Georgia", "49" to "Germany", "233" to "Ghana", "30" to "Greece",
        "852" to "Hong Kong", "36" to "Hungary", "354" to "Iceland", "91" to "India", "62" to "Indonesia", "98" to "Iran",
        "964" to "Iraq", "353" to "Ireland", "972" to "Israel", "39" to "Italy", "225" to "Ivory Coast", "81" to "Japan",
        "962" to "Jordan", "7" to "Russia / Kazakhstan", "254" to "Kenya", "965" to "Kuwait", "996" to "Kyrgyzstan",
        "856" to "Laos", "961" to "Lebanon", "231" to "Liberia", "218" to "Libya", "370" to "Lithuania", "261" to "Madagascar",
        "265" to "Malawi", "60" to "Malaysia", "960" to "Maldives", "223" to "Mali", "356" to "Malta", "222" to "Mauritania",
        "230" to "Mauritius", "52" to "Mexico", "373" to "Moldova", "976" to "Mongolia", "212" to "Morocco",
        "258" to "Mozambique", "95" to "Myanmar", "977" to "Nepal", "31" to "Netherlands", "64" to "New Zealand",
        "227" to "Niger", "234" to "Nigeria", "850" to "North Korea", "47" to "Norway", "968" to "Oman", "92" to "Pakistan",
        "970" to "Palestine", "507" to "Panama", "51" to "Peru", "63" to "Philippines", "48" to "Poland", "351" to "Portugal",
        "974" to "Qatar", "40" to "Romania", "250" to "Rwanda", "966" to "Saudi Arabia", "221" to "Senegal", "381" to "Serbia",
        "232" to "Sierra Leone", "65" to "Singapore", "421" to "Slovakia", "252" to "Somalia", "27" to "South Africa",
        "82" to "South Korea", "34" to "Spain", "94" to "Sri Lanka", "249" to "Sudan", "46" to "Sweden", "41" to "Switzerland",
        "963" to "Syria", "886" to "Taiwan", "992" to "Tajikistan", "255" to "Tanzania", "66" to "Thailand", "228" to "Togo",
        "216" to "Tunisia", "90" to "Turkey", "993" to "Turkmenistan", "256" to "Uganda", "380" to "Ukraine",
        "971" to "UAE", "44" to "United Kingdom", "598" to "Uruguay", "998" to "Uzbekistan", "58" to "Venezuela",
        "84" to "Vietnam", "967" to "Yemen", "260" to "Zambia", "263" to "Zimbabwe",
    ).sortedBy { it.second }

    private val byIso = mapOf(
        "in" to "91", "us" to "1", "ca" to "1", "gb" to "44", "ae" to "971", "sa" to "966", "pk" to "92", "bd" to "880",
        "np" to "977", "lk" to "94", "sg" to "65", "my" to "60", "au" to "61", "de" to "49", "fr" to "33", "id" to "62",
        "ph" to "63", "ng" to "234", "ke" to "254", "za" to "27", "qa" to "974", "kw" to "965", "om" to "968", "bh" to "973",
    )

    fun name(code: String) = all.firstOrNull { it.first == code }?.second

    /** The country a full number belongs to, longest code first. */
    fun of(number: String) = all.filter { number.startsWith(it.first) }.maxByOrNull { it.first.length }

    fun codeForIso(iso: String?) = iso?.lowercase()?.let { byIso[it] }
}
