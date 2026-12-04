package dev.persistentrings

/** One line of "Recent notifications". Metadata only, no notification content. */
data class RecentEntry(
    val key: String,
    val pkg: String,
    /** Attributed app ([PHONE_PKG] for SIM-call notifications). */
    val app: String,
    val kind: EventKind?,
    val category: String?,
    val channel: String?,
    val firstSeen: Long,
    val active: Boolean,
    /** True once this notification has made the ring light. */
    val lit: Boolean,
    /** Pattern it used (or would use) — last known. */
    val patternName: String?,
    /** Why it did not light, when it did not. */
    val reason: SkipReason? = null
)

enum class SkipReason(val text: String) {
    SUMMARY("group summary"), ONGOING("ongoing/status — never lights"), UNMONITORED("app not monitored — tap to add"),
    OFF("set to Off"), DISABLED("reminders are off"), IDLE("ring not running")
}

const val RECENT_LIMIT = 30

/**
 * Updates the log from a fresh notification snapshot. Entries that disappear stay as inactive
 * history; [litKeys] marks the notifications that are lighting the ring right now.
 */
fun updateRecent(
    previous: List<RecentEntry>,
    snapshot: List<Notice>,
    settings: RingSettings,
    litKeys: Set<String>,
    ringActive: Boolean
): List<RecentEntry> {
    val byKey = LinkedHashMap<String, RecentEntry>()
    previous.forEach { byKey[it.key] = it.copy(active = false) }
    snapshot.forEach { n ->
        val app = appFor(n.pkg)
        val pattern = n.kind?.let { k -> if (app in settings.packages) settings.patternFor(app, k, n.channel) else null }
        val prev = byKey[n.key]
        val litNow = ringActive && n.key in litKeys
        val reason = when {
            litNow || prev?.lit == true -> null
            n.kind == null -> if (n.summary) SkipReason.SUMMARY else SkipReason.ONGOING
            app !in settings.packages -> SkipReason.UNMONITORED
            pattern == null -> SkipReason.OFF
            !settings.enabled -> SkipReason.DISABLED
            else -> SkipReason.IDLE
        }
        byKey[n.key] = RecentEntry(
            key = n.key, pkg = n.pkg, app = app, kind = n.kind, category = n.category, channel = n.channel,
            firstSeen = prev?.firstSeen ?: n.postTime,
            active = true,
            lit = (prev?.lit ?: false) || litNow,
            patternName = pattern?.name ?: prev?.patternName,
            reason = reason
        )
    }
    return byKey.values.sortedByDescending { it.firstSeen }.take(RECENT_LIMIT)
}
