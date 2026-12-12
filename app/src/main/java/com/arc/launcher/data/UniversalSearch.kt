package com.arc.launcher.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** A device settings page reachable from search. */
data class SettingsShortcut(val title: String, val action: String, val keywords: List<String> = emptyList())

object SettingsShortcuts {
    val all = listOf(
        SettingsShortcut("Wi-Fi", Settings.ACTION_WIFI_SETTINGS, listOf("wifi", "wireless", "network", "internet")),
        SettingsShortcut("Bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, listOf("bt", "pair", "headphones")),
        SettingsShortcut("Mobile data", Settings.ACTION_DATA_ROAMING_SETTINGS, listOf("data", "sim", "roaming", "cellular")),
        SettingsShortcut("Airplane mode", Settings.ACTION_AIRPLANE_MODE_SETTINGS, listOf("flight", "aeroplane")),
        SettingsShortcut("Display", Settings.ACTION_DISPLAY_SETTINGS, listOf("brightness", "screen", "dark mode", "font")),
        SettingsShortcut("Sound", Settings.ACTION_SOUND_SETTINGS, listOf("volume", "ringtone", "vibrate")),
        SettingsShortcut("Battery", Settings.ACTION_BATTERY_SAVER_SETTINGS, listOf("power", "battery saver")),
        SettingsShortcut("Apps", Settings.ACTION_APPLICATION_SETTINGS, listOf("applications", "manage apps")),
        SettingsShortcut("Location", Settings.ACTION_LOCATION_SOURCE_SETTINGS, listOf("gps")),
        SettingsShortcut("Security", Settings.ACTION_SECURITY_SETTINGS, listOf("lock", "password", "fingerprint")),
        SettingsShortcut("Storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, listOf("space", "memory")),
        SettingsShortcut("Accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, listOf("a11y")),
        SettingsShortcut("Date & time", Settings.ACTION_DATE_SETTINGS, listOf("clock", "timezone")),
        SettingsShortcut("Language", Settings.ACTION_LOCALE_SETTINGS, listOf("locale", "keyboard")),
        SettingsShortcut("NFC", Settings.ACTION_NFC_SETTINGS, listOf("tap to pay", "contactless")),
        SettingsShortcut("Hotspot & tethering", Settings.ACTION_WIRELESS_SETTINGS, listOf("hotspot", "tether")),
        SettingsShortcut("Developer options", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, listOf("developer", "usb debugging")),
        SettingsShortcut("Settings", Settings.ACTION_SETTINGS, listOf("preferences", "system")),
    )

    /** Matches title or keyword prefixes (word-start); needs at least 2 characters. */
    fun search(query: String, limit: Int = 4): List<SettingsShortcut> {
        val q = AppFilter.normalize(query)
        if (q.length < 2) return emptyList()
        fun hit(text: String) = AppFilter.normalize(text).let { t -> t.startsWith(q) || t.split(' ', '-', '&').any { it.startsWith(q) } }
        return all.filter { s -> hit(s.title) || s.keywords.any(::hit) }
            .sortedBy { if (hit(it.title)) 0 else 1 }
            .take(limit)
    }
}

/** Tiny calculator for the search box: + - * / % ^ and parentheses. */
object Calculator {
    /** Returns a formatted result, or null when [input] isn't a calculation (e.g. a plain number or text). */
    fun evaluate(input: String): String? {
        val expr = input.replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.')
        if (expr.isEmpty() || expr.none { it in "+-*/%^" } || !expr.any { it.isDigit() }) return null
        if (expr.any { !(it.isDigit() || it in "+-*/%^().") }) return null
        val value = runCatching { Parser(expr).parse() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return format(value)
    }

    fun format(v: Double): String {
        val bd = BigDecimal(v).round(MathContext(12, RoundingMode.HALF_UP)).stripTrailingZeros()
        return if (bd.scale() <= 0) bd.toBigInteger().toString() else bd.toPlainString()
    }

    private class Parser(val s: String) {
        var i = 0
        fun parse(): Double { val v = expr(); require(i == s.length); return v }
        private fun peek() = if (i < s.length) s[i] else '\u0000'
        private fun expr(): Double {
            var v = term()
            while (peek() == '+' || peek() == '-') { val op = s[i++]; val r = term(); v = if (op == '+') v + r else v - r }
            return v
        }
        private fun term(): Double {
            var v = power()
            while (peek() == '*' || peek() == '/' || peek() == '%') {
                val op = s[i++]; val r = power()
                v = when (op) { '*' -> v * r; '/' -> { require(r != 0.0); v / r }; else -> v % r }
            }
            return v
        }
        private fun power(): Double {
            val base = unary()
            return if (peek() == '^') { i++; Math.pow(base, power()) } else base
        }
        private fun unary(): Double = when (peek()) {
            '-' -> { i++; -unary() }
            '+' -> { i++; unary() }
            else -> atom()
        }
        private fun atom(): Double {
            if (peek() == '(') { i++; val v = expr(); require(peek() == ')'); i++; return v }
            val start = i
            while (peek().isDigit() || peek() == '.') i++
            require(i > start)
            return s.substring(start, i).toDouble()
        }
    }
}

data class Contact(val id: Long, val lookupKey: String, val name: String) {
    val uri: Uri get() = ContactsContract.Contacts.getLookupUri(id, lookupKey)
}

interface ContactSource {
    fun hasPermission(): Boolean
    fun search(query: String, limit: Int = 5): List<Contact>
}

object NoContacts : ContactSource {
    override fun hasPermission() = false
    override fun search(query: String, limit: Int) = emptyList<Contact>()
}

class AndroidContactSource(private val context: Context) : ContactSource {
    override fun hasPermission() =
        context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    override fun search(query: String, limit: Int): List<Contact> {
        if (!hasPermission() || query.isBlank()) return emptyList()
        val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query.trim()))
        val cols = arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.LOOKUP_KEY,
            ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
        )
        return runCatching {
            context.contentResolver.query(uri, cols, null, null, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)?.use { c ->
                buildList {
                    while (c.moveToNext() && size < limit) {
                        add(Contact(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: continue))
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }
}
