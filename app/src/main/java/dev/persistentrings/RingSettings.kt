package dev.persistentrings

/** The ring sits behind red plastic on POCO F9 Ultra, so the colour is fixed. */
const val RING_COLOR = 0xFF0000

/** Pseudo-package for SIM calls (system dialer / telecom), shown as "Phone". */
const val PHONE_PKG = "@phone"

/** Assignment value that disables an event for an app. */
const val OFF_ID = "-"

const val MIN_BLINK_MS = 50
const val MAX_BLINK_MS = 5_000
const val MIN_GAP_MS = 50
const val MAX_GAP_MS = 5_000
const val MAX_STEPS = 10
const val MAX_BLINK_COUNT = 20
const val MAX_REPEAT = 10
const val DEFAULT_INTERVAL_S = 60
const val MAX_INTERVAL_S = 600
const val MIN_STROBE_MS = 500
const val MIN_NATIVE_MS = 1_000
const val MAX_NATIVE_MS = 30_000
const val MAX_STROBE_MS = 10_000

enum class EventKind(val storage: String, val title: String) {
    MESSAGE("msg", "Messages"),
    INCOMING_CALL("call", "Incoming call"),
    MISSED_CALL("missed", "Missed call");

    companion object { fun of(s: String) = entries.firstOrNull { it.storage == s } }
}

enum class PatternType(val storage: String, val title: String) {
    BLINK("blink", "Blink"), STROBE("strobe", "Strobe"), STEPS("steps", "Steps"), NATIVE("native", "Native");

    companion object { fun of(s: String?) = entries.firstOrNull { it.storage == s } }
}

enum class ThemeMode(val storage: String, val title: String) {
    SYSTEM("system", "System"), LIGHT("light", "Light"), DARK("dark", "Dark");

    companion object { fun of(s: String?) = entries.firstOrNull { it.storage == s } ?: SYSTEM }
}

/** HyperOS built-in light scenes (pre-baked animations, e.g. the fading call effect). */
enum class NativeScene(val style: Int, val title: String) {
    FADE(9, "Fade"), FADE_FAST(4, "Fade fast");
    companion object {
        fun of(style: Int) = entries.firstOrNull { it.style == style }
        /** Older scene numbers (call 1 had the same speed as notification 9) map to Fade. */
        fun normalize(style: Int) = of(style)?.style ?: FADE.style
    }
}

/** One blink followed by a dark spacer. */
data class Step(val blinkMs: Int, val gapMs: Int)

val DEFAULT_STEPS = listOf(Step(200, 200), Step(200, 400), Step(200, 600))

data class PatternDef(
    val id: String,
    val name: String,
    val type: PatternType,
    val blinkCount: Int = 3,
    val blinkOnMs: Int = 500,
    val blinkGapMs: Int = 500,
    val strobeDurationMs: Int = 3_000,
    val strobeOnMs: Int = 80,
    val strobeOffMs: Int = 170,
    /** Strobe only: send an off command after each flash (exact dark time). */
    val strobeExplicitOff: Boolean = false,
    val steps: List<Step> = DEFAULT_STEPS,
    val mirror: Boolean = false,
    /** Play the whole sequence this many times per cycle. */
    val repeat: Int = 1,
    val repeatGapMs: Int = 600,
    /** Native only: HyperOS scene style and how long it plays. */
    val nativeStyle: Int = 9,
    val nativeMs: Int = 4_000
) {
    /** Blink and Steps always end every blink explicitly; on F9 Ultra the service does not auto-off. */
    val explicitOff: Boolean get() = type != PatternType.STROBE || strobeExplicitOff

    fun onePass(): List<Step> = when (type) {
        PatternType.BLINK -> List(blinkCount.coerceIn(1, MAX_BLINK_COUNT)) { Step(blinkOnMs, blinkGapMs) }
        PatternType.STROBE -> List(maxOf(1, strobeDurationMs / (strobeOnMs + strobeOffMs).coerceAtLeast(1))) { Step(strobeOnMs, strobeOffMs) }
        PatternType.STEPS -> steps.take(MAX_STEPS).ifEmpty { DEFAULT_STEPS }.let { if (mirror) it + it.reversed() else it }
        PatternType.NATIVE -> listOf(Step(nativeMs.coerceIn(MIN_NATIVE_MS, MAX_NATIVE_MS), repeatGapMs))
    }

    /** Everything one cycle plays. The gap after the very last blink is not played. */
    fun sequence(): List<Step> {
        val pass = onePass()
        val times = repeat.coerceIn(1, MAX_REPEAT)
        return (1..times).flatMap { i ->
            if (i < times) pass.dropLast(1) + pass.last().copy(gapMs = repeatGapMs.coerceIn(MIN_GAP_MS, MAX_GAP_MS)) else pass
        }
    }

    fun lengthMs(): Int = sequence().let { seq -> seq.sumOf { it.blinkMs + it.gapMs } - seq.last().gapMs }

    fun summary(): String = when (type) {
        PatternType.BLINK -> "${blinkCount}× ${secs(blinkOnMs)} on · ${secs(blinkGapMs)} off"
        PatternType.STROBE -> "${secs(strobeDurationMs)} · ${"%.1f".format(java.util.Locale.ROOT, 1000f / (strobeOnMs + strobeOffMs))} flashes/s"
        PatternType.STEPS -> "${steps.size} steps" + if (mirror) " · mirrored" else ""
        PatternType.NATIVE -> "${NativeScene.of(nativeStyle)?.title ?: "Fade"} · ${secs(nativeMs)}"
    } + if (repeat > 1) " · ×$repeat" else ""
}

/** Human-readable label for a notification channel id, e.g. "group_chat_defaults_4" → "Group chat defaults". */
fun prettyChannel(id: String?): String {
    if (id.isNullOrBlank()) return "No channel"
    val words = id.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace(Regex("[_\\-.:]+"), " ")
        .split(' ').filter { it.isNotBlank() && it.any { c -> c.isLetter() } && !(it.length > 12 && it.all { c -> c.isLetterOrDigit() } && it.any { c -> c.isDigit() }) }
    return words.joinToString(" ").lowercase().replaceFirstChar { it.uppercase() }.ifBlank { id }
}

fun secs(ms: Int): String = String.format(java.util.Locale.ROOT, "%.2f s", ms / 1000f)
    .replace(Regex("0 s$"), " s").replace(Regex("\\.0 s$"), " s")

/** Built-in starting library. Ids are stable; the user may edit or delete them. */
val DEFAULT_PATTERNS = listOf(
    PatternDef("blink3", "Blink ×3", PatternType.BLINK, blinkCount = 3, blinkOnMs = 500, blinkGapMs = 500),
    PatternDef("blinkfast", "Blink fast", PatternType.BLINK, blinkCount = 6, blinkOnMs = 200, blinkGapMs = 300),
    PatternDef("strobe", "Strobe", PatternType.STROBE),
    PatternDef("ramp", "Steps ramp", PatternType.STEPS, steps = DEFAULT_STEPS, mirror = true),
    PatternDef("fade", "Fade", PatternType.NATIVE, nativeStyle = 9, nativeMs = 4_000),
    PatternDef("fadefast", "Fade fast", PatternType.NATIVE, nativeStyle = 4, nativeMs = 3_000)
)

/** Ids of the HyperOS fade presets, added once to existing libraries. */
val FADE_PRESET_IDS = setOf("fade", "fadefast")

val DEFAULT_EVENT_PATTERNS = mapOf(
    EventKind.MESSAGE to "blink3",
    EventKind.INCOMING_CALL to "strobe",
    EventKind.MISSED_CALL to "blinkfast"
)

data class RingSettings(
    val enabled: Boolean = false,
    /** Dark pause after the reminder patterns before they repeat. */
    val intervalSeconds: Int = 5,
    val color: Int = RING_COLOR,
    val preciseTiming: Boolean = true,
    /** Monitored apps (package names, plus [PHONE_PKG] for SIM calls). */
    val packages: Set<String> = emptySet(),
    val verifiedFirmware: String = "",
    val faceDownOnly: Boolean = false,
    val styleType: Int = 12,
    val patterns: List<PatternDef> = DEFAULT_PATTERNS,
    /** Default pattern id per event (or [OFF_ID]). */
    val eventDefaults: Map<EventKind, String> = DEFAULT_EVENT_PATTERNS,
    /** Per app and event: pattern id or [OFF_ID]. Missing = event default. */
    val assignments: Map<Pair<String, EventKind>, String> = emptyMap(),
    /** Per app and notification channel ("type of notification"): pattern id or [OFF_ID]. Wins over [assignments]. */
    val channelRules: Map<Pair<String, String>, String> = emptyMap(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Phone (SIM calls) is added to the monitored apps once, automatically. */
    val phoneAutoAdded: Boolean = false,
    /** Fade / Fade fast presets were added to the library once. */
    val fadePresetsAdded: Boolean = false
) {
    fun pattern(id: String?): PatternDef? = patterns.firstOrNull { it.id == id }

    /** The id assigned to this app and event, falling back to the event default. */
    fun assignedId(pkg: String, kind: EventKind): String =
        assignments[pkg to kind] ?: eventDefaults[kind] ?: DEFAULT_EVENT_PATTERNS.getValue(kind)

    /** Resolved pattern, or null when the event is off for this app. A deleted pattern falls back to the first one. */
    fun patternFor(pkg: String, kind: EventKind): PatternDef? {
        val id = assignedId(pkg, kind)
        if (id == OFF_ID) return null
        return pattern(id) ?: pattern(eventDefaults[kind]) ?: patterns.firstOrNull()
    }

    /** Resolution order: channel rule, then the app's event setting, then the event default. */
    fun patternFor(pkg: String, kind: EventKind, channel: String?): PatternDef? {
        val rule = channel?.let { channelRules[pkg to it] } ?: return patternFor(pkg, kind)
        if (rule == OFF_ID) return null
        return pattern(rule) ?: patternFor(pkg, kind)
    }

    fun newPatternId(): String = generateSequence(1) { it + 1 }.map { "p$it" }.first { id -> patterns.none { it.id == id } }
}

/**
 * Dialer packages are the "Phone" pseudo-app. An older version could add the dialer itself as a
 * second "Phone": remove it and move its call settings to [PHONE_PKG] where Phone has none.
 */
fun RingSettings.mergeDialers(dialers: Set<String>): RingSettings {
    val dupes = packages.filter { it in dialers }
    if (dupes.isEmpty()) return this
    var a = assignments
    dupes.forEach { d ->
        listOf(EventKind.INCOMING_CALL, EventKind.MISSED_CALL).forEach { k ->
            val v = a[d to k]
            if (v != null && (PHONE_PKG to k) !in a) a = a + ((PHONE_PKG to k) to v)
        }
        a = a.filterKeys { it.first != d }
    }
    var c = channelRules
    dupes.forEach { d ->
        c.filterKeys { it.first == d }.forEach { (k, v) -> if ((PHONE_PKG to k.second) !in c) c = c + ((PHONE_PKG to k.second) to v) }
        c = c.filterKeys { it.first != d }
    }
    return copy(packages = packages - dupes.toSet() + PHONE_PKG, assignments = a, channelRules = c)
}

/** Adds the Fade presets to a library that predates them (once). */
fun RingSettings.withFadePresets(): RingSettings {
    if (fadePresetsAdded) return this
    val missing = DEFAULT_PATTERNS.filter { it.id in FADE_PRESET_IDS && patterns.none { p -> p.id == it.id } }
    return copy(patterns = patterns + missing, fadePresetsAdded = true)
}
