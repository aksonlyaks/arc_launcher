package com.arc.launcher.data

/**
 * What Arc tells the user before each sensitive permission request (Google Play "prominent disclosure").
 * Shown every time, right before Android's own prompt or settings page, so the user knows what is read,
 * why, and where it goes.
 */
enum class Disclosure(val title: String, val body: String) {
    CONTACTS(
        "Allow contacts?",
        "Arc reads your contacts to show them in search results and, if you use the call blocker, to let saved numbers ring.\n\n" +
            "Contacts are read on this phone only. Arc doesn't copy, upload or share them.",
    ),
    CALENDAR(
        "Allow calendar?",
        "Arc reads your upcoming events to show them in the calendar widget, the cover screen and StandBy.\n\n" +
            "Events are read on this phone only. Arc doesn't copy, upload or share them.",
    ),
    ACTIVITY(
        "Allow physical activity?",
        "Arc reads your phone's step counter to show today's steps in the steps widget.\n\n" +
            "Steps stay on this phone. Arc doesn't upload or share them.",
    ),
    LOCATION(
        "Allow approximate location?",
        "Arc uses your approximate location to show local weather and the nearest IMD radar.\n\n" +
            "To get the forecast, your approximate position is sent to the weather service Open-Meteo, and Android looks up the place name. " +
            "Arc keeps only the last position for the widget, and doesn't share it with anyone else.",
    ),
    PRECISE_LOCATION(
        "Allow precise location?",
        "Android only shows the mobile band and cell tower to apps with precise location. Arc uses it for the network widget.\n\n" +
            "Your location isn't stored, uploaded or shared.",
    ),
    NOTIFICATIONS(
        "Allow notification access?",
        "With notification access Arc can see the notifications that arrive on this phone. It uses them for:\n" +
            "• unread badges on app icons\n" +
            "• edge lighting and the dynamic notch\n" +
            "• notification cards, music controls and Google Maps directions in StandBy\n" +
            "• the Codes & deliveries widget\n" +
            "• the spam label from your phone app, for the call blocker\n\n" +
            "Notifications are read on this phone only. Arc doesn't save, upload or share their contents.",
    ),
    USAGE(
        "Allow usage access?",
        "Usage access tells Arc which apps you opened and for how long. Arc uses it for the screen-time widget, " +
            "and so edge lighting and the notch can hide in payment and bank apps.\n\n" +
            "This stays on this phone. Arc doesn't upload or share it.",
    ),
    OVERLAY(
        "Allow display over other apps?",
        "Edge lighting and the dynamic notch are drawn on top of other apps, so Android needs you to allow this.\n\n" +
            "Arc doesn't read what's on your screen.",
    ),
    CALL_LOG(
        "Allow call history?",
        "Arc reads your recent calls so you can block a number straight from the list.\n\n" +
            "Call history is read on this phone only. Arc doesn't copy, upload or share it.",
    ),
    CALL_SCREENING(
        "Let Arc screen calls?",
        "Arc checks each incoming call's number against your block rules and stops the ones that match. Your phone app stays the same.\n\n" +
            "Numbers are checked on this phone only. Arc doesn't upload or share them.",
    ),
    ;

    companion object {
        const val CONTINUE = "Continue"
        const val NOT_NOW = "Not now"
        const val POLICY_URL = "https://aksonlyaks.github.io/arc_launcher/privacy.html"
    }
}
