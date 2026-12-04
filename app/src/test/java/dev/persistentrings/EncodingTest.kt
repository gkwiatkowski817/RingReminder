package dev.persistentrings

import org.junit.Assert.*
import org.junit.Test

class EncodingTest {
    @Test fun patternsRoundTripIncludingOddNames() {
        val list = DEFAULT_PATTERNS + PatternDef("p1", "Heart;beat\n=|x ♥", PatternType.STEPS, steps = listOf(Step(150, 150), Step(400, 1000)),
            mirror = true, repeat = 3, repeatGapMs = 800, strobeExplicitOff = true)
        assertEquals(list, decodePatterns(encodePatterns(list)))
    }

    @Test fun assignmentsRoundTrip() {
        val m = mapOf(("com.whatsapp" to EventKind.MESSAGE) to "p1", (PHONE_PKG to EventKind.INCOMING_CALL) to OFF_ID)
        assertEquals(m, decodeAssignments(encodeAssignments(m)))
    }

    @Test fun stepsClampAndDefault() {
        assertEquals(listOf(Step(200, 200), Step(MIN_BLINK_MS, MAX_GAP_MS)), decodeSteps(encodeSteps(listOf(Step(200, 200), Step(10, 99_999)))))
        assertEquals(DEFAULT_STEPS, decodeSteps("garbage"))
        assertEquals(MAX_STEPS, decodeSteps(List(15) { "100:100" }.joinToString(",")).size)
    }

    @Test fun badLinesAreSkipped() {
        assertEquals(1, decodePatterns("junk\n" + encodePatterns(listOf(DEFAULT_PATTERNS[0]))).size)
    }

    @Test fun newIdsDoNotCollide() {
        val s = RingSettings(patterns = DEFAULT_PATTERNS + PatternDef("p1", "a", PatternType.BLINK))
        assertEquals("p2", s.newPatternId())
    }
}
