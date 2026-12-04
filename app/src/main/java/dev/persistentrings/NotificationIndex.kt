package dev.persistentrings

/**
 * Metadata of one active notification. No notification text is stored: title/text are only read
 * by [classify] at ingestion time and dropped.
 */
data class Notice(
    val key: String,
    val pkg: String,
    val summary: Boolean,
    val ongoing: Boolean,
    val postTime: Long = 0,
    /** null = ignored (ongoing call, foreground status, group summary). */
    val kind: EventKind? = if (summary || ongoing) null else EventKind.MESSAGE,
    val category: String? = null,
    val channel: String? = null
)

/** Facts the classifier needs; built from StatusBarNotification in the listener. */
data class NoticeFacts(
    val pkg: String,
    val category: String?,
    val channelId: String?,
    /** Notification.EXTRA_CALL_TYPE: 1 incoming, 2 ongoing, 3 screening, 0 absent. */
    val callType: Int,
    val hasFullScreenIntent: Boolean,
    val usesChronometer: Boolean,
    val ongoing: Boolean,
    val summary: Boolean,
    val title: String?,
    val text: String?
)

/** Packages whose call notifications belong to SIM calls (shown as "Phone"). */
val DIALER_PACKAGES = setOf(
    "com.android.incallui", "com.android.server.telecom", "com.android.contacts", "com.android.dialer",
    "com.google.android.dialer", "com.android.phone", "com.android.mms.service"
)

private val MISSED_TEXT = listOf(
    Regex("""\bmissed (voice |video |group )?calls?\b"""),
    Regex("""nieodebran\w*\s+(połącz|rozm)"""),
    Regex("""\bpołączeni\w* nieodebran""")
)

/**
 * Incoming call → only calls TO the user (CallStyle incoming, or a full-screen ringing notification);
 * outgoing / ongoing calls are ignored. Missed call → category, channel or a short "missed call" text.
 */
fun classify(f: NoticeFacts): EventKind? {
    if (f.summary) return null
    if (f.category == "missed_call") return EventKind.MISSED_CALL
    if (f.category == "call") {
        val incoming = f.callType == 1 || (f.callType == 0 && f.hasFullScreenIntent && !f.usesChronometer)
        return if (incoming) EventKind.INCOMING_CALL else null
    }
    if (f.channelId?.contains("miss", ignoreCase = true) == true) return EventKind.MISSED_CALL
    val words = listOfNotNull(f.title, f.text).joinToString(" ").lowercase()
    if (words.length < 120 && MISSED_TEXT.any { it.containsMatchIn(words) }) return EventKind.MISSED_CALL
    if (f.ongoing) return null
    return EventKind.MESSAGE
}

/** Default and system dialer as reported by TelecomManager at runtime. */
@Volatile var extraDialers: Set<String> = emptySet()

/** SIM-call notifications are attributed to the "Phone" pseudo-app. */
fun appFor(pkg: String): String = if (pkg in DIALER_PACKAGES || pkg in extraDialers) PHONE_PKG else pkg

class NotificationIndex {
    private val entries = linkedMapOf<String, Notice>()
    fun replace(snapshot: List<Notice>) { entries.clear(); snapshot.forEach { entries[it.key] = it } }
    fun post(n: Notice) { entries[n.key] = n }
    fun remove(key: String) { entries.remove(key) }
    fun eligible(packages: Set<String>): List<Notice> = entries.values.filter {
        it.pkg in packages && !it.summary && !it.ongoing
    }.sortedBy { it.key }
    fun count(packages: Set<String>): Int = eligible(packages).size
}
