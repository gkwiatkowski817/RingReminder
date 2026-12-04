package dev.persistentrings

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** One app/event pair that is waiting (message or missed call). */
internal data class ActiveReminderApp(
    val packageName: String, val kind: EventKind, val latestPostTime: Long, val pattern: PatternDef,
    /** Set when a channel rule decided the pattern. */
    val channel: String? = null
)

/**
 * What the ring should do right now.
 * Incoming calls win: while anything rings, [ringing] patterns loop without pause.
 */
internal data class SelectedNotifications(
    val settings: RingSettings,
    val eligible: List<Notice> = emptyList(),
    val telephonyRinging: Boolean = false
) {
    private data class Hit(val app: String, val kind: EventKind, val notice: Notice, val pattern: PatternDef, val byChannel: Boolean)

    private val hits: List<Hit> = eligible.mapNotNull { n ->
        val kind = n.kind ?: return@mapNotNull null
        val app = appFor(n.pkg)
        if (app !in settings.packages) return@mapNotNull null
        val pattern = settings.patternFor(app, kind, n.channel) ?: return@mapNotNull null
        Hit(app, kind, n, pattern, n.channel != null && settings.channelRules.containsKey(app to n.channel))
    }

    private fun group(list: List<Hit>) = list.groupBy { Triple(it.app, it.kind, it.pattern.id) }.map { (_, g) ->
        val newest = g.maxBy { it.notice.postTime }
        ActiveReminderApp(newest.app, newest.kind, newest.notice.postTime, newest.pattern, g.firstOrNull { it.byChannel }?.notice?.channel)
    }

    /** Apps ringing now, with their incoming-call pattern. SIM ringing comes from telephony or the dialer notification. */
    val ringing: List<ActiveReminderApp> = buildList {
        val notified = group(hits.filter { it.kind == EventKind.INCOMING_CALL })
        addAll(notified)
        if (telephonyRinging && PHONE_PKG in settings.packages && notified.none { it.packageName == PHONE_PKG }) {
            settings.patternFor(PHONE_PKG, EventKind.INCOMING_CALL)?.let { add(ActiveReminderApp(PHONE_PKG, EventKind.INCOMING_CALL, Long.MAX_VALUE, it)) }
        }
    }.sortedByDescending { it.latestPostTime }

    /** Waiting messages and missed calls, newest first. */
    val apps: List<ActiveReminderApp> = group(hits.filter { it.kind != EventKind.INCOMING_CALL })
        .sortedWith(compareByDescending<ActiveReminderApp> { it.latestPostTime }.thenBy { it.packageName }.thenBy { it.kind })

    /** Notification keys that currently make the ring light. */
    val litKeys: Set<String> get() = (if (isRinging) hits.filter { it.kind == EventKind.INCOMING_CALL } else hits.filter { it.kind != EventKind.INCOMING_CALL })
        .mapTo(hashSetOf()) { it.notice.key }

    val count get() = apps.size
    val isRinging get() = ringing.isNotEmpty()
    val active get() = isRinging || apps.isNotEmpty()

    /** Patterns to play this cycle: one slot per distinct pattern. */
    val slots: List<PatternDef> get() = (if (isRinging) ringing else apps).map { it.pattern }.distinctBy { it.id }

    fun needsOrientation(foreground: Boolean) = settings.faceDownOnly && active && foreground
}

/** Calculate state and configuration together to avoid acting on an earlier selection. */
internal fun selectedNotifications(settings: Flow<RingSettings>, notices: Flow<List<Notice>>, telephonyRinging: Flow<Boolean>) =
    combine(settings, notices, telephonyRinging) { current, snapshot, ringing ->
        SelectedNotifications(current, snapshot, ringing)
    }

internal fun RingSettings.allowsOrientation(orientation: OrientationState): Boolean =
    !faceDownOnly || orientation == OrientationState.FACE_DOWN
