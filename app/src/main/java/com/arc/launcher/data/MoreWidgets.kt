package com.arc.launcher.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Step counter maths: the sensor counts since boot, so Arc keeps the count seen at the start of each day. */
object Steps {
    data class Baseline(val epochDay: Long, val base: Float)

    /** Steps today and the baseline to keep. A reboot resets the sensor, so a smaller count starts again from zero. */
    fun today(counter: Float, saved: Baseline?, epochDay: Long): Pair<Int, Baseline> {
        val base = when {
            saved == null || saved.epochDay != epochDay -> counter
            counter < saved.base -> 0f
            else -> saved.base
        }
        return (counter - base).roundToInt().coerceAtLeast(0) to Baseline(epochDay, base)
    }

    const val GOAL = 8_000
    fun text(steps: Int?) = steps?.let { String.format(Locale.getDefault(), "%,d", it) } ?: "—"
}

object Compass {
    private val names = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    fun normalize(deg: Float) = ((deg % 360f) + 360f) % 360f
    fun direction(deg: Float) = names[((normalize(deg) + 22.5f) / 45f).toInt() % 8]
    fun text(deg: Float) = "${normalize(deg).roundToInt() % 360}° ${direction(deg)}"
}

/** Days until a date the user picks. Stored per widget as "yyyy-MM-dd\u0003label". */
object Countdown {
    data class Config(val epochDay: Long, val label: String)

    fun encode(c: Config) = "${LocalDate.ofEpochDay(c.epochDay)}\u0003${c.label}"
    fun decode(raw: String?): Config? = raw?.takeIf { it.isNotBlank() }?.let {
        val parts = it.split('\u0003', limit = 2)
        runCatching { Config(LocalDate.parse(parts[0]).toEpochDay(), parts.getOrElse(1) { "" }) }.getOrNull()
    }

    fun daysLeft(target: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()) =
        target - Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()

    fun text(days: Long) = when {
        days == 0L -> "Today"
        days == 1L -> "1 day"
        days > 1 -> "$days days"
        days == -1L -> "1 day ago"
        else -> "${-days} days ago"
    }

    fun dateText(epochDay: Long) = LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault()))
}

/**
 * Places for the world clock. Stored per widget as "name|zone|lat|lon|area" entries joined by ";" (older versions
 * stored bare zone ids joined by ",", which still read).
 */
object WorldClock {
    data class City(val name: String, val zone: String, val lat: Double? = null, val lon: Double? = null, val area: String = "") {
        val hasPlace get() = lat != null && lon != null
    }

    val CITIES = listOf(
        City("London", "Europe/London", 51.51, -0.13, "United Kingdom"), City("New York", "America/New_York", 40.71, -74.01, "United States"),
        City("Tokyo", "Asia/Tokyo", 35.69, 139.69, "Japan"), City("San Francisco", "America/Los_Angeles", 37.77, -122.42, "United States"),
        City("Dubai", "Asia/Dubai", 25.20, 55.27, "United Arab Emirates"), City("Singapore", "Asia/Singapore", 1.29, 103.85, "Singapore"),
        City("Sydney", "Australia/Sydney", -33.87, 151.21, "Australia"), City("Paris", "Europe/Paris", 48.86, 2.35, "France"),
        City("Berlin", "Europe/Berlin", 52.52, 13.40, "Germany"), City("India", "Asia/Kolkata", 28.61, 77.21, "New Delhi"),
        City("Hong Kong", "Asia/Hong_Kong", 22.32, 114.17, "China"), City("Shanghai", "Asia/Shanghai", 31.23, 121.47, "China"),
        City("Chicago", "America/Chicago", 41.88, -87.63, "United States"), City("Toronto", "America/Toronto", 43.65, -79.38, "Canada"),
        City("São Paulo", "America/Sao_Paulo", -23.55, -46.63, "Brazil"), City("Moscow", "Europe/Moscow", 55.76, 37.62, "Russia"),
        City("Johannesburg", "Africa/Johannesburg", -26.20, 28.05, "South Africa"), City("Seoul", "Asia/Seoul", 37.57, 126.98, "South Korea"),
        City("Jakarta", "Asia/Jakarta", -6.21, 106.85, "Indonesia"), City("Auckland", "Pacific/Auckland", -36.85, 174.76, "New Zealand"),
        City("Honolulu", "Pacific/Honolulu", 21.31, -157.86, "United States"), City("Mexico City", "America/Mexico_City", 19.43, -99.13, "Mexico"),
        City("Cairo", "Africa/Cairo", 30.04, 31.24, "Egypt"), City("Istanbul", "Europe/Istanbul", 41.01, 28.98, "Türkiye"),
    )
    val DEFAULT = listOf("Europe/London", "America/New_York", "Asia/Tokyo")
    const val MAX = 3

    private fun clean(t: String) = t.replace("|", " ").replace(";", " ").trim()

    fun decode(raw: String?): List<City> {
        if (raw != null && '|' in raw) {
            return raw.split(';').mapNotNull { e ->
                val f = e.split('|')
                if (f.size < 2 || f[0].isBlank() || runCatching { ZoneId.of(f[1]) }.isFailure) return@mapNotNull null
                City(f[0], f[1], f.getOrNull(2)?.toDoubleOrNull(), f.getOrNull(3)?.toDoubleOrNull(), f.getOrNull(4).orEmpty())
            }.take(MAX).ifEmpty { decode(null) }
        }
        val zones = raw?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty().ifEmpty { DEFAULT }
        return zones.mapNotNull { z -> CITIES.firstOrNull { it.zone == z } }.take(MAX)
    }

    fun encode(cities: List<City>) = cities.take(MAX).joinToString(";") { c ->
        listOf(clean(c.name), c.zone, c.lat?.let { "%.4f".format(Locale.US, it) }.orEmpty(), c.lon?.let { "%.4f".format(Locale.US, it) }.orEmpty(), clean(c.area))
            .joinToString("|")
    }

    /** The same place, whichever list it came from. */
    fun same(a: City, b: City) = a.zone == b.zone && a.name.equals(b.name, ignoreCase = true)

    /** Open-Meteo's free place search (no account): any city or town. */
    fun searchUrl(query: String) =
        "https://geocoding-api.open-meteo.com/v1/search?count=10&language=en&format=json&name=" + java.net.URLEncoder.encode(query.trim(), "UTF-8")

    fun parseSearch(json: String): List<City> = runCatching {
        val arr = org.json.JSONObject(json).optJSONArray("results") ?: return@runCatching emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val zone = o.optString("timezone").takeIf { z -> z.isNotBlank() && runCatching { ZoneId.of(z) }.isSuccess } ?: return@mapNotNull null
            val area = listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotBlank() }.distinct().joinToString(", ")
            City(o.getString("name"), zone, o.getDouble("latitude"), o.getDouble("longitude"), area)
        }
    }.getOrDefault(emptyList())

    /** Built-in cities whose name or area starts a word with [query]. */
    fun localMatches(query: String): List<City> {
        val q = query.trim()
        if (q.isEmpty()) return CITIES
        val words = Regex("(^|[\\s,])" + Regex.escape(q), RegexOption.IGNORE_CASE)
        return CITIES.filter { c -> words.containsMatchIn(c.name + ", " + c.area) }
    }

    fun time(now: Long, zone: String, is24h: Boolean, locale: Locale = Locale.getDefault()): String =
        Instant.ofEpochMilli(now).atZone(ZoneId.of(zone)).format(DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", locale))

    /** "+5:30", "−8", "Same time": the city's time compared with [here]. */
    fun offset(now: Long, zone: String, here: ZoneId = ZoneId.systemDefault()): String {
        val i = Instant.ofEpochMilli(now)
        val diffMin = (ZoneId.of(zone).rules.getOffset(i).totalSeconds - here.rules.getOffset(i).totalSeconds) / 60
        if (diffMin == 0) return "Same time"
        val sign = if (diffMin > 0) "+" else "−"
        val h = abs(diffMin) / 60
        val m = abs(diffMin) % 60
        return if (m == 0) "$sign$h h" else "$sign$h:${m.toString().padStart(2, '0')}"
    }

    fun isNight(now: Long, zone: String) = Instant.ofEpochMilli(now).atZone(ZoneId.of(zone)).hour.let { it < 6 || it >= 19 }
}

/** Tint for the glass look of Arc's own widgets. */
enum class GlassTint(val title: String, val argb: Long) {
    SMOKE("Smoke", 0xFF000000), FROST("Frost", 0xFFFFFFFF), OCEAN("Ocean", 0xFF1E5BB8),
    VIOLET("Violet", 0xFF6A3FC8), FOREST("Forest", 0xFF1E7A46), ROSE("Rose", 0xFFC2185B),
}

/** Short sayings from authors who died long ago (public domain). */
object Quotes {
    data class Quote(val text: String, val by: String)

    val ALL = listOf(
        Quote("Well done is better than well said.", "Benjamin Franklin"),
        Quote("Energy and persistence conquer all things.", "Benjamin Franklin"),
        Quote("Lost time is never found again.", "Benjamin Franklin"),
        Quote("An investment in knowledge pays the best interest.", "Benjamin Franklin"),
        Quote("Little strokes fell great oaks.", "Benjamin Franklin"),
        Quote("Diligence is the mother of good luck.", "Benjamin Franklin"),
        Quote("Luck is what happens when preparation meets opportunity.", "Seneca"),
        Quote("While we wait for life, life passes.", "Seneca"),
        Quote("Begin at once to live.", "Seneca"),
        Quote("Difficulties strengthen the mind, as labour does the body.", "Seneca"),
        Quote("We suffer more often in imagination than in reality.", "Seneca"),
        Quote("He who is brave is free.", "Seneca"),
        Quote("The best revenge is not to be like your enemy.", "Marcus Aurelius"),
        Quote("Waste no more time arguing what a good man should be. Be one.", "Marcus Aurelius"),
        Quote("Very little is needed to make a happy life.", "Marcus Aurelius"),
        Quote("The happiness of your life depends upon the quality of your thoughts.", "Marcus Aurelius"),
        Quote("Our life is what our thoughts make it.", "Marcus Aurelius"),
        Quote("First say to yourself what you would be; then do what you have to do.", "Epictetus"),
        Quote("No man is free who is not master of himself.", "Epictetus"),
        Quote("It's not what happens to you, but how you react to it that matters.", "Epictetus"),
        Quote("Wealth consists not in having great possessions, but in having few wants.", "Epictetus"),
        Quote("The journey of a thousand miles begins with a single step.", "Lao Tzu"),
        Quote("Nature does not hurry, yet everything is accomplished.", "Lao Tzu"),
        Quote("Knowing others is wisdom; knowing yourself is enlightenment.", "Lao Tzu"),
        Quote("It does not matter how slowly you go as long as you do not stop.", "Confucius"),
        Quote("Real knowledge is to know the extent of one's ignorance.", "Confucius"),
        Quote("Everything has beauty, but not everyone sees it.", "Confucius"),
        Quote("The man who moves a mountain begins by carrying away small stones.", "Confucius"),
        Quote("Quality is not an act, it is a habit.", "Aristotle"),
        Quote("Well begun is half done.", "Aristotle"),
        Quote("Knowing yourself is the beginning of all wisdom.", "Aristotle"),
        Quote("The unexamined life is not worth living.", "Socrates"),
        Quote("Be kind, for everyone you meet is fighting a hard battle.", "Plato"),
        Quote("The beginning is the most important part of the work.", "Plato"),
        Quote("No man ever steps in the same river twice.", "Heraclitus"),
        Quote("Character is destiny.", "Heraclitus"),
        Quote("Fortune favours the bold.", "Virgil"),
        Quote("They can because they think they can.", "Virgil"),
        Quote("Seize the day.", "Horace"),
        Quote("He who has begun has half done. Dare to be wise.", "Horace"),
        Quote("Dripping water hollows out stone, not through force but through persistence.", "Ovid"),
        Quote("Patience and time do more than strength or passion.", "Jean de La Fontaine"),
        Quote("Simplicity is the ultimate sophistication.", "Leonardo da Vinci"),
        Quote("Learning never exhausts the mind.", "Leonardo da Vinci"),
        Quote("Knowledge is power.", "Francis Bacon"),
        Quote("I think, therefore I am.", "René Descartes"),
        Quote("Nothing is more active than thought.", "Voltaire"),
        Quote("The perfect is the enemy of the good.", "Voltaire"),
        Quote("Genius is one percent inspiration, ninety-nine percent perspiration.", "Thomas Edison"),
        Quote("There is no substitute for hard work.", "Thomas Edison"),
        Quote("I have not failed. I've just found 10,000 ways that won't work.", "Thomas Edison"),
        Quote("Whatever you are, be a good one.", "Abraham Lincoln"),
        Quote("The best way to predict the future is to create it.", "Abraham Lincoln"),
        Quote("Do what you can, with what you have, where you are.", "Theodore Roosevelt"),
        Quote("Believe you can and you're halfway there.", "Theodore Roosevelt"),
        Quote("Nothing in the world is worth having or worth doing unless it means effort.", "Theodore Roosevelt"),
        Quote("What lies behind us and what lies before us are tiny matters compared to what lies within us.", "Ralph Waldo Emerson"),
        Quote("Do not go where the path may lead; go instead where there is no path and leave a trail.", "Ralph Waldo Emerson"),
        Quote("Write it on your heart that every day is the best day in the year.", "Ralph Waldo Emerson"),
        Quote("Adopt the pace of nature: her secret is patience.", "Ralph Waldo Emerson"),
        Quote("Go confidently in the direction of your dreams.", "Henry David Thoreau"),
        Quote("Our life is frittered away by detail. Simplify, simplify.", "Henry David Thoreau"),
        Quote("It's not what you look at that matters, it's what you see.", "Henry David Thoreau"),
        Quote("The secret of getting ahead is getting started.", "Mark Twain"),
        Quote("Kindness is the language which the deaf can hear and the blind can see.", "Mark Twain"),
        Quote("Twenty years from now you will be more disappointed by the things you didn't do.", "Mark Twain"),
        Quote("Be yourself; everyone else is already taken.", "Oscar Wilde"),
        Quote("To live is the rarest thing in the world. Most people exist, that is all.", "Oscar Wilde"),
        Quote("Experience is simply the name we give our mistakes.", "Oscar Wilde"),
        Quote("It is never too late to be what you might have been.", "George Eliot"),
        Quote("I am not afraid of storms, for I am learning how to sail my ship.", "Louisa May Alcott"),
        Quote("Hope is the thing with feathers that perches in the soul.", "Emily Dickinson"),
        Quote("The best way out is always through.", "Robert Frost"),
        Quote("In three words I can sum up everything I've learned about life: it goes on.", "Robert Frost"),
        Quote("Don't judge each day by the harvest you reap but by the seeds that you plant.", "Robert Louis Stevenson"),
        Quote("To be what we are, and to become what we are capable of becoming, is the only end of life.", "Robert Louis Stevenson"),
        Quote("He who has a why to live can bear almost any how.", "Friedrich Nietzsche"),
        Quote("Life can only be understood backwards; but it must be lived forwards.", "Søren Kierkegaard"),
        Quote("The two most powerful warriors are patience and time.", "Leo Tolstoy"),
        Quote("If you want to be happy, be.", "Leo Tolstoy"),
        Quote("Taking a new step is what people fear most.", "Fyodor Dostoevsky"),
        Quote("Nothing will come of nothing.", "William Shakespeare"),
        Quote("We know what we are, but know not what we may be.", "William Shakespeare"),
        Quote("Our doubts are traitors.", "William Shakespeare"),
        Quote("Hope is a waking dream.", "Aristotle"),
        Quote("Arise, awake, and stop not till the goal is reached.", "Swami Vivekananda"),
        Quote("Take up one idea. Make that one idea your life.", "Swami Vivekananda"),
        Quote("You cannot believe in God until you believe in yourself.", "Swami Vivekananda"),
        Quote("Let your life lightly dance on the edges of time like dew on the tip of a leaf.", "Rabindranath Tagore"),
        Quote("You can't cross the sea merely by standing and staring at the water.", "Rabindranath Tagore"),
        Quote("Faith is the bird that feels the light when the dawn is still dark.", "Rabindranath Tagore"),
        Quote("He who conquers himself is the mightiest warrior.", "Confucius"),
        Quote("A smooth sea never made a skilled sailor.", "English proverb"),
        Quote("Rome wasn't built in a day.", "Proverb"),
        Quote("Fall seven times, stand up eight.", "Japanese proverb"),
        Quote("The best time to plant a tree was twenty years ago. The second best time is now.", "Chinese proverb"),
        Quote("Where there is a will, there is a way.", "Proverb"),
        Quote("A journey is best measured in friends, rather than miles.", "Proverb"),
        Quote("Slow and steady wins the race.", "Aesop"),
        Quote("No act of kindness, no matter how small, is ever wasted.", "Aesop"),
        Quote("United we stand, divided we fall.", "Aesop"),
    )

    /** Today's quote, moved on by [skip] taps. */
    fun forDay(epochDay: Long, skip: Int = 0): Quote = ALL[Math.floorMod(epochDay * 7 + skip, ALL.size.toLong()).toInt()]

    fun epochDay(now: Long, zone: ZoneId = ZoneId.systemDefault()) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
}
