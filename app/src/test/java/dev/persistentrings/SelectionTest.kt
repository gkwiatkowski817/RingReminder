package dev.persistentrings

import org.junit.Assert.*
import org.junit.Test

class SelectionTest {
    private val wa = "com.whatsapp"
    private val signal = "org.thoughtcrime.securesms"
    private fun n(key: String, pkg: String, kind: EventKind?, t: Long) =
        Notice(key, pkg, summary = false, ongoing = kind == EventKind.INCOMING_CALL, postTime = t, kind = kind)

    private val base = RingSettings(packages = setOf(wa, signal, PHONE_PKG))

    @Test fun messagesAndMissedCallsUseTheirOwnPatternsNewestFirst() {
        val s = base.copy(assignments = mapOf((wa to EventKind.MESSAGE) to "ramp"))
        val sel = SelectedNotifications(s, listOf(
            n("1", wa, EventKind.MESSAGE, 10), n("2", wa, EventKind.MESSAGE, 30),
            n("3", "com.android.incallui", EventKind.MISSED_CALL, 20)))
        assertEquals(listOf(wa to EventKind.MESSAGE, PHONE_PKG to EventKind.MISSED_CALL), sel.apps.map { it.packageName to it.kind })
        assertEquals(listOf("ramp", "blinkfast"), sel.slots.map { it.id })
        assertFalse(sel.isRinging)
    }

    @Test fun ringingWinsAndUsesTheCallPattern() {
        val sel = SelectedNotifications(base, listOf(n("1", wa, EventKind.MESSAGE, 10), n("2", signal, EventKind.INCOMING_CALL, 50)))
        assertTrue(sel.isRinging)
        assertEquals(listOf("strobe"), sel.slots.map { it.id })
        assertEquals(1, sel.count) // the message still waits
    }

    @Test fun simRingingFromTelephonyOrDialerNotification() {
        assertTrue(SelectedNotifications(base, emptyList(), telephonyRinging = true).isRinging)
        assertTrue(SelectedNotifications(base, listOf(n("c", "com.android.incallui", EventKind.INCOMING_CALL, 5))).isRinging)
        // Phone not monitored → nothing
        assertFalse(SelectedNotifications(base.copy(packages = setOf(wa)), emptyList(), telephonyRinging = true).isRinging)
        // Incoming call switched off for Phone → nothing
        val off = base.copy(assignments = mapOf((PHONE_PKG to EventKind.INCOMING_CALL) to OFF_ID))
        assertFalse(SelectedNotifications(off, emptyList(), telephonyRinging = true).isRinging)
    }

    @Test fun offEventsAndUnmonitoredAppsAreIgnored() {
        val s = base.copy(assignments = mapOf((wa to EventKind.MESSAGE) to OFF_ID))
        val sel = SelectedNotifications(s, listOf(n("1", wa, EventKind.MESSAGE, 1), n("2", "other.app", EventKind.MESSAGE, 2), n("3", wa, null, 3)))
        assertTrue(sel.apps.isEmpty())
        assertFalse(sel.active)
    }

    @Test fun deletedPatternFallsBackToEventDefault() {
        val s = base.copy(assignments = mapOf((wa to EventKind.MESSAGE) to "gone"))
        assertEquals("blink3", s.patternFor(wa, EventKind.MESSAGE)?.id)
        assertNull(s.copy(eventDefaults = s.eventDefaults + (EventKind.MESSAGE to OFF_ID)).patternFor(signal, EventKind.MESSAGE))
    }

    @Test fun samePatternFromSeveralAppsPlaysOnce() {
        val sel = SelectedNotifications(base, listOf(n("1", wa, EventKind.MESSAGE, 1), n("2", signal, EventKind.MESSAGE, 2)))
        assertEquals(1, sel.slots.size)
    }
}
