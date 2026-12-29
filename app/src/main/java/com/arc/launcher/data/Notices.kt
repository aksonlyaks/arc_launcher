package com.arc.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A notification as StandBy's notification cards show it. */
data class NoticeCard(
    val key: String,
    val pkg: String,
    val app: String,
    val title: String,
    val text: String,
    val time: Long,
)

/** Raw notification fields, so filtering can be tested without Android. */
data class NoticeRaw(
    val key: String, val pkg: String, val app: String, val title: String?, val text: String?, val time: Long,
    val ongoing: Boolean, val summary: Boolean, val clearable: Boolean, val media: Boolean = false,
)

object Notices {
    const val MAX = 20
    /** How long a new notification keeps StandBy's right side on the cards. */
    const val PEEK_MS = 10_000L

    /** Readable, dismissable notifications, newest first: no ongoing ones, group summaries, media players or Arc's own. */
    fun cards(raw: List<NoticeRaw>, self: String = "com.arc.launcher"): List<NoticeCard> = raw.asSequence()
        .filter { !it.ongoing && !it.summary && !it.media && it.clearable && it.pkg != self }
        .filter { !it.title.isNullOrBlank() || !it.text.isNullOrBlank() }
        .sortedByDescending { it.time }
        .distinctBy { it.key }
        .take(MAX)
        .map { NoticeCard(it.key, it.pkg, it.app, it.title?.trim().orEmpty().ifBlank { it.app }, it.text?.trim().orEmpty(), it.time) }
        .toList()

    /** What a card may show: full text, or just the app while the phone is locked and full text is off. */
    fun shown(c: NoticeCard, locked: Boolean, textWhenLocked: Boolean): Pair<String, String> =
        if (locked && !textWhenLocked) c.app to "New notification" else c.title to c.text

    /** The newest card that arrived after [since], if any — StandBy peeks at it. */
    fun fresh(cards: List<NoticeCard>, since: Long) = cards.firstOrNull()?.takeIf { it.time > since }
}

object NoticeBus {
    val cards = MutableStateFlow<List<NoticeCard>>(emptyList())
    val list: StateFlow<List<NoticeCard>> get() = cards
}
