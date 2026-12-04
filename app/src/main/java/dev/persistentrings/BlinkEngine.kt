package dev.persistentrings

import kotlinx.coroutines.*

data class LightCommand(
    val color: Int,
    val onMs: Int = 500,
    val styleType: Int = 12,
    /** 0 steady (normal use); 1 timed blink / 2 breath only for the speed experiment. */
    val flashMode: Int = 0,
    val offMs: Int = 0
)

interface RingHardware {
    suspend fun write(command: LightCommand)

    /** Start (or stop) a HyperOS built-in scene animation. */
    suspend fun native(style: Int, start: Boolean): Unit = throw UnsupportedOperationException("Native effects are not supported")
}

/**
 * Plays pattern sequences on the ring. The caller owns exactly one session (collectLatest: cancel + join).
 *
 * Blink and Steps end every blink with an explicit off command: on POCO F9 Ultra the light service
 * does not switch a light off by itself after onMs, so without it the gap would not be dark.
 * Strobe relies on the next command unless [PatternDef.strobeExplicitOff] is set, because very
 * short gaps after an off command can be dropped by the service.
 */
class BlinkEngine(private val hardware: RingHardware) {

    /**
     * @param continuous loop the slots back to back with no pause (incoming call ringing).
     * Otherwise every cycle is followed by [RingSettings.intervalSeconds] of darkness.
     */
    suspend fun run(settings: RingSettings, slots: List<PatternDef>, oneShot: Boolean = false, continuous: Boolean = false) {
        require(slots.isNotEmpty())
        val style = settings.styleType
        try {
            hardware.clear(style)
            delay(SETTLE_MS)
            do {
                slots.forEachIndexed { index, pattern ->
                    if (index > 0) delay(BETWEEN_SLOTS_MS)
                    playSequence(settings.color, style, pattern)
                }
                if (oneShot) break
                if (continuous) delay(CONTINUOUS_GAP_MS)
                else delay(settings.intervalSeconds * 1000L)
            } while (currentCoroutineContext().isActive)
        } finally {
            val cancelled = !currentCoroutineContext().isActive
            withContext(NonCancellable) {
                try { hardware.clear(style) }
                catch (e: Exception) {
                    // A dead bridge during cancellation must not kill the state collector.
                    if (!cancelled) throw e
                }
            }
        }
    }

    private suspend fun playSequence(color: Int, styleType: Int, pattern: PatternDef) {
        if (pattern.type == PatternType.NATIVE) return playNative(pattern)
        val sequence = pattern.sequence()
        val explicitOff = pattern.explicitOff
        sequence.forEachIndexed { i, step ->
            val on = step.blinkMs.coerceIn(MIN_BLINK_MS, MAX_BLINK_MS)
            hardware.write(LightCommand(color, onMs = on, styleType = styleType))
            delay(on.toLong())
            if (explicitOff) hardware.write(LightCommand(0, onMs = on, styleType = styleType))
            if (i < sequence.lastIndex) delay(step.gapMs.coerceIn(MIN_GAP_MS, MAX_GAP_MS).toLong())
        }
        if (!explicitOff) hardware.clear(styleType)
    }

    /** HyperOS scene animation for its duration, repeated; always stopped explicitly. */
    private suspend fun playNative(p: PatternDef) {
        val times = p.repeat.coerceIn(1, MAX_REPEAT)
        repeat(times) { i ->
            try {
                hardware.native(p.nativeStyle, true)
                delay(p.nativeMs.coerceIn(MIN_NATIVE_MS, MAX_NATIVE_MS).toLong())
            } finally {
                withContext(NonCancellable) { runCatching { hardware.native(p.nativeStyle, false) } }
            }
            if (i < times - 1) delay(p.repeatGapMs.coerceIn(MIN_GAP_MS, MAX_GAP_MS).toLong())
        }
    }

    private suspend fun RingHardware.clear(styleType: Int) {
        write(LightCommand(color = 0, onMs = CLEAR_ON_MS, styleType = styleType))
    }

    companion object {
        const val SETTLE_MS = 400L
        const val BETWEEN_SLOTS_MS = 1_000L
        /** Dark moment between repetitions while a call rings, so the pattern stays readable. */
        const val CONTINUOUS_GAP_MS = 300L
        const val CLEAR_ON_MS = 500
    }
}
