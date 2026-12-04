package dev.persistentrings

import org.junit.Assert.*
import org.junit.Test

class MigrationsTest {
    private val dialer = "com.google.android.dialer"

    @Test fun separatelyAddedDialerMergesIntoPhone() {
        val s = RingSettings(packages = setOf(dialer, "com.whatsapp"),
            assignments = mapOf((dialer to EventKind.MISSED_CALL) to "ramp", (dialer to EventKind.MESSAGE) to "strobe"),
            channelRules = mapOf((dialer to "phone_missed_call") to "fade"))
        val m = s.mergeDialers(setOf(dialer))
        assertEquals(setOf(PHONE_PKG, "com.whatsapp"), m.packages)
        assertEquals("ramp", m.assignments[PHONE_PKG to EventKind.MISSED_CALL])
        assertNull(m.assignments[PHONE_PKG to EventKind.MESSAGE])          // Phone has no message event
        assertTrue(m.assignments.keys.none { it.first == dialer })
        assertEquals("fade", m.channelRules[PHONE_PKG to "phone_missed_call"])
    }

    @Test fun phoneSettingsWinOverTheMergedDuplicate() {
        val s = RingSettings(packages = setOf(PHONE_PKG, dialer),
            assignments = mapOf((PHONE_PKG to EventKind.MISSED_CALL) to "blink3", (dialer to EventKind.MISSED_CALL) to "ramp"))
        assertEquals("blink3", s.mergeDialers(setOf(dialer)).assignments[PHONE_PKG to EventKind.MISSED_CALL])
        val clean = RingSettings(packages = setOf(PHONE_PKG))
        assertSame(clean, clean.mergeDialers(setOf(dialer)))      // nothing to merge → unchanged
    }

    @Test fun fadePresetsAddedOnceAndNotResurrected() {
        val old = RingSettings(patterns = DEFAULT_PATTERNS.filter { it.id !in FADE_PRESET_IDS }, fadePresetsAdded = false)
        val added = old.withFadePresets()
        assertTrue(added.fadePresetsAdded)
        assertEquals(setOf("fade", "fadefast"), added.patterns.filter { it.type == PatternType.NATIVE }.map { it.id }.toSet())
        val deleted = added.copy(patterns = added.patterns.filter { it.id != "fade" })
        assertSame(deleted, deleted.withFadePresets())
    }

    @Test fun oldSceneNumbersBecomeFade() {
        assertEquals(9, NativeScene.normalize(1))
        assertEquals(4, NativeScene.normalize(4))
        assertEquals(9, NativeScene.normalize(13))
        val line = encodePatterns(listOf(PatternDef("x", "X", PatternType.NATIVE, nativeStyle = 9))).replace(";9;", ";2;")
        assertEquals(9, decodePatterns(line).single().nativeStyle)
    }
}
