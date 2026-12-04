package dev.persistentrings

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EngineTest {
    private class Recorder(val scope: TestScope) : RingHardware {
        val writes = mutableListOf<Pair<Long, LightCommand>>()
        override suspend fun write(command: LightCommand) { writes += scope.currentTime to command }
        fun lights() = writes.filter { it.second.color != 0 }
        fun offs() = writes.filter { it.second.color == 0 }
    }
    private val blink = PatternDef("b", "B", PatternType.BLINK, blinkCount = 3, blinkOnMs = 300, blinkGapMs = 700)
    private val strobe = PatternDef("s", "S", PatternType.STROBE, strobeDurationMs = 1000, strobeOnMs = 80, strobeOffMs = 170)

    @Test fun blinkEndsEveryBlinkWithAnOffSoGapsAreDark() = runTest {
        val hw = Recorder(this)
        BlinkEngine(hw).run(RingSettings(), listOf(blink), oneShot = true)
        assertEquals(listOf(400L, 1400L, 2400L), hw.lights().map { it.first })
        assertEquals(listOf(0L, 700L, 1700L, 2700L, 2700L), hw.offs().map { it.first })
        assertTrue(hw.lights().all { it.second == LightCommand(RING_COLOR, onMs = 300) })
    }

    @Test fun strobeWithoutExactDarkOnlyClearsAtTheEnd() = runTest {
        val hw = Recorder(this)
        BlinkEngine(hw).run(RingSettings(), listOf(strobe), oneShot = true)
        assertEquals(4, hw.lights().size)
        assertEquals(List(3) { 250L }, hw.lights().zipWithNext { a, b -> b.first - a.first })
        assertEquals(3, hw.offs().size) // opening clear, closing clear, final cleanup
        val exact = Recorder(this)
        BlinkEngine(exact).run(RingSettings(), listOf(strobe.copy(strobeExplicitOff = true)), oneShot = true)
        assertEquals(1 + 4 + 1, exact.offs().size)
    }

    @Test fun stepsMirrorAndRepeat() = runTest {
        val p = PatternDef("t", "T", PatternType.STEPS, steps = listOf(Step(200, 200), Step(300, 400)), mirror = true, repeat = 2, repeatGapMs = 1000)
        val seq = p.sequence()
        assertEquals(listOf(200, 300, 300, 200, 200, 300, 300, 200), seq.map { it.blinkMs })
        assertEquals(1000, seq[3].gapMs) // gap between the two repeats
        val hw = Recorder(this)
        BlinkEngine(hw).run(RingSettings(), listOf(p), oneShot = true)
        assertEquals(8, hw.lights().size)
        assertEquals(p.lengthMs().toLong() + 400, hw.offs()[hw.offs().size - 2].first)
    }

    @Test fun reminderCyclePausesForTheInterval() = runTest {
        val hw = Recorder(this)
        val job = launch { BlinkEngine(hw).run(RingSettings(intervalSeconds = 60), listOf(blink)) }
        advanceTimeBy(130_000); runCurrent()
        job.cancelAndJoin()
        val starts = hw.lights().map { it.first }.filterIndexed { i, _ -> i % 3 == 0 }
        assertEquals(listOf(400L, 400L + 2300 + 60_000, 400L + 2 * (2300 + 60_000)), starts)
        assertEquals(0, hw.writes.last().second.color)
    }

    @Test fun continuousLoopsWithoutThePause() = runTest {
        val hw = Recorder(this)
        val job = launch { BlinkEngine(hw).run(RingSettings(intervalSeconds = 60), listOf(strobe), continuous = true) }
        advanceTimeBy(5_000); runCurrent()
        job.cancelAndJoin()
        // each pass: 4 flashes over 830 ms + clear, then 300 ms gap → ~1.08 s per pass
        assertTrue(hw.lights().size >= 16)
    }

    @Test fun slotsPlayInOrderWithOneSecondBetween() = runTest {
        val hw = Recorder(this)
        BlinkEngine(hw).run(RingSettings(), listOf(blink.copy(blinkCount = 1), strobe), oneShot = true)
        assertEquals(300, hw.lights()[0].second.onMs)
        assertEquals(400L + 300 + 1000, hw.lights()[1].first)
    }

    @Test fun settingsChangeClearsBeforeReplacement() = runTest {
        val hw = Recorder(this)
        val state = MutableStateFlow(listOf(blink))
        val job = launch { state.collectLatest { BlinkEngine(hw).run(RingSettings(), it) } }
        advanceTimeBy(450); runCurrent()
        assertEquals(RING_COLOR, hw.writes.last().second.color)
        state.value = listOf(strobe)
        runCurrent()
        assertEquals(0, hw.writes.last().second.color)
        advanceTimeBy(450); runCurrent()
        assertEquals(80, hw.writes.last().second.onMs)
        job.cancelAndJoin()
    }

    @Test fun cancellationAlwaysEndsDarkAndStops() = runTest {
        for (p in listOf(blink, strobe, PatternDef("x", "X", PatternType.STEPS))) {
            val hw = Recorder(this)
            val job = launch { BlinkEngine(hw).run(RingSettings(), listOf(p)) }
            advanceTimeBy(1_200); runCurrent()
            job.cancelAndJoin()
            assertEquals(0, hw.writes.last().second.color)
            val n = hw.writes.size
            advanceTimeBy(120_000); runCurrent()
            assertEquals(n, hw.writes.size)
        }
    }

    @Test fun styleTypeReachesEveryCommand() = runTest {
        val hw = Recorder(this)
        BlinkEngine(hw).run(RingSettings(styleType = 9), listOf(blink), oneShot = true)
        assertTrue(hw.writes.all { it.second.styleType == 9 })
    }

    @Test fun bridgeDeathDuringCancellationDoesNotEscape() = runTest {
        var fail = false
        val hw = object : RingHardware { override suspend fun write(command: LightCommand) { if (fail) error("dead") } }
        val state = MutableStateFlow(true)
        val job = launch { state.collectLatest { if (it) BlinkEngine(hw).run(RingSettings(), listOf(blink)) } }
        advanceTimeBy(500); runCurrent()
        fail = true; state.value = false; runCurrent()
        assertTrue(job.isActive)
        job.cancelAndJoin()
    }

    @Test fun nativeSceneStartsHoldsStopsAndRepeats() = runTest {
        val events = mutableListOf<Triple<Long, Int, Boolean>>()
        val hw = object : RingHardware {
            override suspend fun write(command: LightCommand) {}
            override suspend fun native(style: Int, start: Boolean) { events += Triple(currentTime, style, start) }
        }
        val p = PatternDef("n", "Call fade", PatternType.NATIVE, nativeStyle = 1, nativeMs = 4_000, repeat = 2, repeatGapMs = 1_000)
        BlinkEngine(hw).run(RingSettings(), listOf(p), oneShot = true)
        assertEquals(listOf(Triple(400L, 1, true), Triple(4400L, 1, false), Triple(5400L, 1, true), Triple(9400L, 1, false)), events)
        assertEquals("Fade · 4 s · ×2", p.summary())
    }

    @Test fun nativeIsStoppedWhenCancelled() = runTest {
        val events = mutableListOf<Boolean>()
        val hw = object : RingHardware {
            override suspend fun write(command: LightCommand) {}
            override suspend fun native(style: Int, start: Boolean) { events += start }
        }
        val job = launch { BlinkEngine(hw).run(RingSettings(), listOf(PatternDef("n", "N", PatternType.NATIVE, nativeMs = 10_000))) }
        advanceTimeBy(2_000); runCurrent()
        job.cancelAndJoin()
        assertEquals(listOf(true, false), events)
    }

    @Test fun formatting() {
        assertEquals("0.2 s", secs(200)); assertEquals("1 s", secs(1000)); assertEquals("0.05 s", secs(50)); assertEquals("2.5 s", secs(2500))
        assertEquals(2300, blink.lengthMs())
        assertEquals("3× 0.3 s on · 0.7 s off", blink.summary())
    }
}
