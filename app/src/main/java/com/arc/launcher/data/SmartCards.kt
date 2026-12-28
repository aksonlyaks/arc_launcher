package com.arc.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A one-time code seen in a notification. Kept in memory only. */
data class OtpCode(val code: String, val from: String, val pkg: String, val at: Long) {
    fun expired(now: Long) = now - at > OtpParser.LIFETIME
}

object OtpParser {
    const val LIFETIME = 10 * 60_000L
    private val keyword = Regex("""\b(otp|one[\s-]?time|verification|verify|passcode|code|pin|password|login|2fa|security code|auth)""", RegexOption.IGNORE_CASE)
    private val candidate = Regex("""(?<![\d₹$.,/:-])(\d{4,8}|\d{3}[ -]\d{3})(?![\d%.,/:-]|\s?(rs|inr|₹))""", RegexOption.IGNORE_CASE)
    private val money = Regex("""(rs\.?|inr|₹|\$|usd|amount|amt|bal(ance)?)\s*$""", RegexOption.IGNORE_CASE)

    /** The code in [text] (title + body), or null. Needs a word like "OTP" or "code" nearby. */
    fun find(text: String): String? {
        if (!keyword.containsMatchIn(text)) return null
        val kw = keyword.findAll(text).map { it.range.first }.toList()
        return candidate.findAll(text)
            .filterNot { m -> money.containsMatchIn(text.substring(maxOf(0, m.range.first - 8), m.range.first)) }
            .filterNot { m -> Regex("""(19|20)\d\d""").matches(m.value) && Regex("""\b(19|20)\d\d\b""").containsMatchIn(text) && text.contains(Regex("(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)", RegexOption.IGNORE_CASE)) }
            .minByOrNull { m -> kw.minOf { k -> kotlin.math.abs(k - m.range.first) } }
            ?.value?.replace(Regex("[ -]"), "")
    }
}

enum class ParcelStatus(val title: String, val step: Int) {
    ORDERED("Ordered", 0), SHIPPED("Shipped", 1), OUT_FOR_DELIVERY("Out for delivery", 2), DELIVERED("Delivered", 3),
}

/** A delivery being tracked. [key] groups updates for the same order. */
data class Parcel(val key: String, val pkg: String, val item: String, val status: ParcelStatus, val at: Long)

object ParcelParser {
    /** Shopping and courier apps whose notifications count as order updates. */
    val SHOPS = mapOf(
        "in.amazon.mShop.android.shopping" to "Amazon", "com.amazon.mShop.android.shopping" to "Amazon",
        "com.flipkart.android" to "Flipkart", "com.myntra.android" to "Myntra", "com.meesho.supply" to "Meesho",
        "com.ril.ajio" to "AJIO", "com.nykaa.app" to "Nykaa", "com.tatadigital.tcp" to "Tata Neu", "com.jio.jiomart" to "JioMart",
        "com.delhivery.consumer" to "Delhivery", "com.bluedart.android" to "Blue Dart", "in.gov.indiapost" to "India Post",
        "com.ekart.app" to "Ekart", "com.shadowfax.app" to "Shadowfax", "com.xpressbees" to "XpressBees", "com.dtdc.app" to "DTDC",
        "com.ecomexpress.app" to "Ecom Express",
    )
    private val couriers = Regex("""amazon|flipkart|myntra|meesho|ajio|nykaa|delhivery|blue ?dart|india ?post|speed ?post|ekart|shadowfax|xpressbees|dtdc|ecom express|courier|shipment|parcel|package|order""", RegexOption.IGNORE_CASE)
    private val orderId = Regex("""\b(\d{3}-\d{7}-\d{7}|OD\d{10,}|[A-Z]{2}\d{9}IN|AWB[:\s#]*\w{6,})\b""")
    private val itemPats = listOf(
        Regex("""(?:your|the)\s+(?:order|package|parcel|shipment)\s+(?:for|of|containing|with)\s+["“]?(.{3,60}?)["”]?(?:\s+(?:has|is|was|will|from)\b|[.,!]|$)""", RegexOption.IGNORE_CASE),
        Regex("""^["“]?(.{3,60}?)["”]?\s+(?:has been|is|was)\s+(?:shipped|dispatched|delivered|out for delivery)""", RegexOption.IGNORE_CASE),
    )

    fun status(text: String): ParcelStatus? {
        val t = text.lowercase()
        return when {
            Regex("""out for delivery|arriving today|on (its|the) way to you today|will be delivered today""").containsMatchIn(t) -> ParcelStatus.OUT_FOR_DELIVERY
            Regex("""\bdelivered\b""").containsMatchIn(t) && !Regex("""(will be|to be|expected|by|get it|arriv\w*)\s+delivered|not delivered|undelivered|delivery attempt""").containsMatchIn(t) -> ParcelStatus.DELIVERED
            Regex("""\b(shipped|dispatched|in transit|handed over to|picked up)\b""").containsMatchIn(t) -> ParcelStatus.SHIPPED
            Regex("""order (placed|confirmed|received)|thank(s| you) for (your )?order""").containsMatchIn(t) -> ParcelStatus.ORDERED
            else -> null
        }
    }

    /** An order update from a shopping or courier app, or an SMS that names one. */
    fun parse(pkg: String, title: String, text: String, now: Long, isMessages: Boolean = false): Parcel? {
        val all = "$title. $text"
        if (pkg !in SHOPS && !(isMessages && couriers.containsMatchIn(all))) return null
        val st = status(all) ?: return null
        val item = itemPats.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.trim() }
            ?: itemPats.firstNotNullOfOrNull { it.find(title)?.groupValues?.get(1)?.trim() }
        val shop = SHOPS[pkg] ?: couriers.find(all)?.value?.replaceFirstChar { it.uppercase() }.orEmpty()
        val id = orderId.find(all)?.value
        val name = item ?: title.takeIf { it.isNotBlank() && it.length <= 60 } ?: "$shop order"
        return Parcel(key = "$pkg|${id ?: name.lowercase()}", pkg = pkg, item = name, status = st, at = now)
    }
}

object ParcelBoard {
    const val DELIVERED_KEEP = 24 * 3_600_000L
    const val STALE = 14 * 24 * 3_600_000L
    const val MAX = 12

    /** Adds or updates [p]; a later step replaces an earlier one, and the newest goes first. */
    fun update(list: List<Parcel>, p: Parcel): List<Parcel> {
        val old = list.firstOrNull { it.key == p.key }
        val merged = if (old != null && old.status.step > p.status.step) old.copy(at = p.at) else p
        return (listOf(merged) + list.filterNot { it.key == p.key }).take(MAX)
    }

    fun prune(list: List<Parcel>, now: Long) = list.filterNot {
        (it.status == ParcelStatus.DELIVERED && now - it.at > DELIVERED_KEEP) || now - it.at > STALE
    }

    fun encode(list: List<Parcel>): String = list.joinToString("\n") { "${it.key}\t${it.pkg}\t${it.item.replace('\t', ' ').replace('\n', ' ')}\t${it.status.name}\t${it.at}" }
    fun decode(raw: String?): List<Parcel> = raw.orEmpty().lines().mapNotNull { l ->
        val p = l.split('\t')
        if (p.size < 5) return@mapNotNull null
        val st = ParcelStatus.entries.firstOrNull { it.name == p[3] } ?: return@mapNotNull null
        Parcel(p[0], p[1], p[2], st, p[4].toLongOrNull() ?: 0)
    }
}

/** Live codes and deliveries from the notification listener. */
object SmartCardsBus {
    private val _otp = MutableStateFlow<OtpCode?>(null)
    val otp: StateFlow<OtpCode?> = _otp
    private val _parcels = MutableStateFlow<List<Parcel>>(emptyList())
    val parcels: StateFlow<List<Parcel>> = _parcels
    var saveParcels: (List<Parcel>) -> Unit = {}

    fun putOtp(code: OtpCode?) { _otp.value = code }
    fun loadParcels(list: List<Parcel>) { _parcels.value = list }
    fun parcel(p: Parcel, now: Long) {
        val n = ParcelBoard.prune(ParcelBoard.update(_parcels.value, p), now)
        _parcels.value = n; saveParcels(n)
    }
    fun dismissParcel(key: String) {
        val n = _parcels.value.filterNot { it.key == key }
        _parcels.value = n; saveParcels(n)
    }
}
