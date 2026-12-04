package dev.persistentrings

import org.junit.Assert.*
import org.junit.Test

class ChannelRulesTest {
    private val wa = "com.whatsapp"
    private fun n(key: String, ch: String?, kind: EventKind? = EventKind.MESSAGE, t: Long = 1, pkg: String = wa) =
        Notice(key, pkg, false, kind == EventKind.INCOMING_CALL, t, kind, "msg", ch)
    private val base = RingSettings(packages = setOf(wa))

    @Test fun channelRuleWinsOverAppEventAndCanSwitchOff() {
        val s = base.copy(assignments = mapOf((wa to EventKind.MESSAGE) to "blink3"),
            channelRules = mapOf((wa to "group_chat_defaults_4") to OFF_ID, (wa to "individual_chat_defaults_3") to "strobe"))
        assertNull(s.patternFor(wa, EventKind.MESSAGE, "group_chat_defaults_4"))
        assertEquals("strobe", s.patternFor(wa, EventKind.MESSAGE, "individual_chat_defaults_3")?.id)
        assertEquals("blink3", s.patternFor(wa, EventKind.MESSAGE, "other")?.id)
        assertEquals("blink3", s.patternFor(wa, EventKind.MESSAGE, null)?.id)
        // a rule pointing to a deleted pattern falls back to the app setting
        assertEquals("blink3", s.copy(channelRules = mapOf((wa to "x") to "gone")).patternFor(wa, EventKind.MESSAGE, "x")?.id)
    }

    @Test fun oneAppCanPlaySeveralPatternsByType() {
        val s = base.copy(channelRules = mapOf((wa to "groups") to "ramp", (wa to "muted") to OFF_ID))
        val sel = SelectedNotifications(s, listOf(n("1", "chats", t = 5), n("2", "groups", t = 9), n("3", "muted", t = 12)))
        assertEquals(listOf("ramp", "blink3"), sel.slots.map { it.id })
        assertEquals("groups", sel.apps.first().channel)
        assertEquals(setOf("1", "2"), sel.litKeys)
    }

    @Test fun prettyNames() {
        assertEquals("Group chat defaults", prettyChannel("group_chat_defaults_4"))
        assertEquals("Telecom missed calls", prettyChannel("TelecomMissedCalls"))
        assertEquals("Messages", prettyChannel("messages_3f9a2c1e77b04d2a9f"))
        assertEquals("No channel", prettyChannel(null))
    }

    @Test fun runtimeDialersCountAsPhone() {
        assertEquals("com.xiaomi.dialer.custom", appFor("com.xiaomi.dialer.custom"))
        extraDialers = setOf("com.xiaomi.dialer.custom")
        try { assertEquals(PHONE_PKG, appFor("com.xiaomi.dialer.custom")) } finally { extraDialers = emptySet() }
    }

    @Test fun nativeFieldsRoundTrip() {
        val p = PatternDef("n", "Fade", PatternType.NATIVE, nativeStyle = 9, nativeMs = 7_000, repeat = 3)
        assertEquals(listOf(p), decodePatterns(encodePatterns(listOf(p))))
        // 0.6 lines (14 fields) still decode, with native defaults
        val old = encodePatterns(listOf(DEFAULT_PATTERNS[0])).split(';').take(14).joinToString(";")
        assertEquals(DEFAULT_PATTERNS[0], decodePatterns(old).single())
    }

    @Test fun rulesRoundTrip() {
        val m = mapOf((wa to "group|chat=4") to "p1", (PHONE_PKG to "missed") to OFF_ID)
        assertEquals(m, decodeChannelRules(encodeChannelRules(m)))
    }

    @Test fun recentLogMarksLitAndKeepsHistory() {
        val s = base.copy(channelRules = mapOf((wa to "muted") to OFF_ID))
        val snap1 = listOf(n("a", "chats", t = 10), n("b", "muted", t = 20), n("c", null, kind = null, t = 30, pkg = "music.app"))
        val sel1 = SelectedNotifications(s, snap1)
        var log = updateRecent(emptyList(), snap1, s, sel1.litKeys, ringActive = true)
        assertEquals(listOf("c", "b", "a"), log.map { it.key })
        assertEquals(mapOf("a" to true, "b" to false, "c" to false), log.associate { it.key to it.lit })
        assertNull(log.first { it.key == "b" }.patternName)
        assertEquals("set to Off", log.first { it.key == "b" }.reason?.text)
        assertEquals("ongoing/status — never lights", log.first { it.key == "c" }.reason?.text)
        assertNull(log.first { it.key == "a" }.reason?.text)
        val unmonitored = updateRecent(emptyList(), listOf(n("z", "x", pkg = "other.app")), s, emptySet(), true)
        assertEquals("app not monitored — tap to add", unmonitored.single().reason?.text)
        // "a" is read (removed): stays in history as inactive but still marked lit
        log = updateRecent(log, snap1.drop(1), s, SelectedNotifications(s, snap1.drop(1)).litKeys, ringActive = true)
        val a = log.first { it.key == "a" }
        assertFalse(a.active); assertTrue(a.lit)
        // not lit while the ring is not active
        val quiet = updateRecent(emptyList(), snap1, s, sel1.litKeys, ringActive = false)
        assertTrue(quiet.none { it.lit })
        assertEquals(RECENT_LIMIT, updateRecent(emptyList(), List(40) { n("k$it", "c", t = it.toLong()) }, s, emptySet(), false).size)
    }
}
