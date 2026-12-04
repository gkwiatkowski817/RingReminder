package dev.persistentrings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.*
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder

private val Context.settingsDataStore by preferencesDataStore("rings")

class SettingsStore internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.settingsDataStore)

    private val enabled = booleanPreferencesKey("enabled")
    private val interval = intPreferencesKey("interval")
    private val precise = booleanPreferencesKey("precise")
    private val packages = stringSetPreferencesKey("packages")
    private val verified = stringPreferencesKey("verified_firmware")
    private val faceDownOnly = booleanPreferencesKey("face_down_only")
    private val styleType = intPreferencesKey("style_type")
    private val patterns = stringPreferencesKey("patterns_v1")
    private val assignments = stringSetPreferencesKey("assignments_v1")
    private val channelRules = stringSetPreferencesKey("channel_rules_v1")
    private val theme = stringPreferencesKey("theme")
    private val phoneAuto = booleanPreferencesKey("phone_auto_added")
    private val fadePresets = booleanPreferencesKey("fade_presets_added")
    private fun defaultKey(kind: EventKind) = stringPreferencesKey("default_${kind.storage}")

    val settings: Flow<RingSettings> = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }.map(::decode)

    private fun decode(p: Preferences): RingSettings {
        val library = p[patterns]?.let(::decodePatterns)?.takeIf { it.isNotEmpty() } ?: migratedLibrary(p)
        val ids = library.mapTo(hashSetOf()) { it.id } + OFF_ID
        val defaults = EventKind.entries.associateWith { kind ->
            p[defaultKey(kind)]?.takeIf { it in ids }
                ?: (if (kind == EventKind.MESSAGE) legacyDefault(p)?.takeIf { it in ids } else null)
                ?: DEFAULT_EVENT_PATTERNS.getValue(kind).takeIf { it in ids }
                ?: library.first().id
        }
        val assigned = (p[assignments]?.let(::decodeAssignments) ?: legacyAssignments(p))
            .filterValues { it in ids }
        return RingSettings(
            enabled = p[enabled] ?: false,
            intervalSeconds = (p[interval] ?: DEFAULT_INTERVAL_S).coerceIn(1, MAX_INTERVAL_S),
            preciseTiming = p[precise] ?: true,
            packages = p[packages] ?: emptySet(),
            verifiedFirmware = p[verified] ?: "",
            faceDownOnly = p[faceDownOnly] ?: false,
            styleType = (p[styleType] ?: 12).coerceIn(-1, 30),
            patterns = library,
            eventDefaults = defaults,
            assignments = assigned,
            channelRules = p[channelRules]?.let(::decodeChannelRules).orEmpty().filterValues { it in ids },
            theme = ThemeMode.of(p[theme]),
            phoneAutoAdded = p[phoneAuto] ?: false,
            fadePresetsAdded = p[fadePresets] ?: (p[patterns] == null)
        )
    }

    suspend fun update(transform: (RingSettings) -> RingSettings) {
        // All writers execute on the main dispatcher; DataStore itself serializes the edit.
        store.edit { p ->
            val n = transform(decode(p))
            p[enabled] = n.enabled
            p[interval] = n.intervalSeconds.coerceIn(1, MAX_INTERVAL_S)
            p[precise] = n.preciseTiming
            p[packages] = n.packages.toSet()
            p[verified] = n.verifiedFirmware
            p[faceDownOnly] = n.faceDownOnly
            p[styleType] = n.styleType.coerceIn(-1, 30)
            p[patterns] = encodePatterns(n.patterns.ifEmpty { DEFAULT_PATTERNS })
            p[assignments] = encodeAssignments(n.assignments)
            p[channelRules] = encodeChannelRules(n.channelRules)
            n.eventDefaults.forEach { (kind, id) -> p[defaultKey(kind)] = id }
            p[theme] = n.theme.storage
            p[phoneAuto] = n.phoneAutoAdded
            p[fadePresets] = n.fadePresetsAdded
        }
    }

    // ---- migration from 0.4.x (separate blink / strobe / steps settings) ----
    private fun migratedLibrary(p: Preferences): List<PatternDef> {
        val hadBlink = p[intPreferencesKey("blink_on_ms")] != null
        return DEFAULT_PATTERNS.map { d ->
            when (d.id) {
                "blink3" -> if (!hadBlink) d else d.copy(
                    name = "Blink",
                    blinkCount = (p[intPreferencesKey("blink_count")] ?: d.blinkCount).coerceIn(1, MAX_BLINK_COUNT),
                    blinkOnMs = (p[intPreferencesKey("blink_on_ms")] ?: d.blinkOnMs).coerceIn(MIN_BLINK_MS, MAX_BLINK_MS),
                    blinkGapMs = (p[intPreferencesKey("blink_gap_ms")] ?: d.blinkGapMs).coerceIn(MIN_GAP_MS, MAX_GAP_MS))
                "strobe" -> d.copy(
                    strobeDurationMs = (p[intPreferencesKey("strobe_duration_ms")] ?: d.strobeDurationMs).coerceIn(MIN_STROBE_MS, MAX_STROBE_MS),
                    strobeOnMs = (p[intPreferencesKey("strobe_on_ms")] ?: d.strobeOnMs).coerceIn(MIN_BLINK_MS, 1_000),
                    strobeOffMs = (p[intPreferencesKey("strobe_off_ms")] ?: d.strobeOffMs).coerceIn(MIN_GAP_MS, 1_000),
                    strobeExplicitOff = p[booleanPreferencesKey("strobe_explicit_off")] ?: false)
                "ramp" -> p[stringPreferencesKey("steps_v1")]?.let { d.copy(steps = decodeSteps(it), mirror = p[booleanPreferencesKey("steps_mirror")] ?: false) } ?: d
                else -> d
            }
        }
    }

    private fun legacyId(value: String?): String? = when (value) {
        "strobe" -> "strobe"
        "steps" -> "ramp"
        "blink", "steady", "pulse", "single_flash", "double_flash" -> "blink3"
        else -> null
    }

    private fun legacyDefault(p: Preferences) = legacyId(p[stringPreferencesKey("pattern")])

    private fun legacyAssignments(p: Preferences): Map<Pair<String, EventKind>, String> =
        p[stringSetPreferencesKey("app_patterns_v1")].orEmpty().mapNotNull { entry ->
            val pkg = entry.substringBefore('=')
            legacyId(entry.substringAfter('=', ""))?.let { (pkg to EventKind.MESSAGE) to it }
        }.toMap()
}

// ---------- text encodings (plain JVM, unit-testable) ----------

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

internal fun encodeSteps(steps: List<Step>): String =
    steps.take(MAX_STEPS).joinToString(",") { "${it.blinkMs}:${it.gapMs}" }

internal fun decodeSteps(raw: String?): List<Step> {
    val parsed = raw.orEmpty().split(',').mapNotNull { part ->
        val b = part.substringBefore(':').toIntOrNull()
        val g = part.substringAfter(':', "").toIntOrNull()
        if (b == null || g == null) null
        else Step(b.coerceIn(MIN_BLINK_MS, MAX_BLINK_MS), g.coerceIn(MIN_GAP_MS, MAX_GAP_MS))
    }.take(MAX_STEPS)
    return parsed.ifEmpty { DEFAULT_STEPS }
}

internal fun encodePatterns(list: List<PatternDef>): String = list.joinToString("\n") { p ->
    listOf(enc(p.id), enc(p.name), p.type.storage, p.blinkCount, p.blinkOnMs, p.blinkGapMs,
        p.strobeDurationMs, p.strobeOnMs, p.strobeOffMs, if (p.strobeExplicitOff) 1 else 0,
        encodeSteps(p.steps), if (p.mirror) 1 else 0, p.repeat, p.repeatGapMs, p.nativeStyle, p.nativeMs).joinToString(";")
}

internal fun decodePatterns(raw: String): List<PatternDef> = raw.lines().mapNotNull { line ->
    val f = line.split(';')
    if (f.size < 14) return@mapNotNull null
    val type = PatternType.of(f[2]) ?: return@mapNotNull null
    fun i(n: Int) = f[n].toIntOrNull()
    PatternDef(
        id = dec(f[0]).ifBlank { return@mapNotNull null },
        name = dec(f[1]).ifBlank { "Pattern" },
        type = type,
        blinkCount = (i(3) ?: 3).coerceIn(1, MAX_BLINK_COUNT),
        blinkOnMs = (i(4) ?: 500).coerceIn(MIN_BLINK_MS, MAX_BLINK_MS),
        blinkGapMs = (i(5) ?: 500).coerceIn(MIN_GAP_MS, MAX_GAP_MS),
        strobeDurationMs = (i(6) ?: 3000).coerceIn(MIN_STROBE_MS, MAX_STROBE_MS),
        strobeOnMs = (i(7) ?: 80).coerceIn(MIN_BLINK_MS, 1_000),
        strobeOffMs = (i(8) ?: 170).coerceIn(MIN_GAP_MS, 1_000),
        strobeExplicitOff = f[9] == "1",
        steps = decodeSteps(f[10]),
        mirror = f[11] == "1",
        repeat = (i(12) ?: 1).coerceIn(1, MAX_REPEAT),
        repeatGapMs = (i(13) ?: 600).coerceIn(MIN_GAP_MS, MAX_GAP_MS),
        nativeStyle = NativeScene.normalize(f.getOrNull(14)?.toIntOrNull() ?: NativeScene.FADE.style),
        nativeMs = (f.getOrNull(15)?.toIntOrNull() ?: 4_000).coerceIn(MIN_NATIVE_MS, MAX_NATIVE_MS)
    )
}.distinctBy { it.id }

internal fun encodeAssignments(map: Map<Pair<String, EventKind>, String>): Set<String> =
    map.mapTo(mutableSetOf()) { (k, v) -> "${enc(k.first)}|${k.second.storage}=${enc(v)}" }

internal fun decodeAssignments(set: Set<String>): Map<Pair<String, EventKind>, String> = set.mapNotNull { e ->
    val key = e.substringBefore('=')
    val value = e.substringAfter('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    val kind = EventKind.of(key.substringAfter('|', "")) ?: return@mapNotNull null
    (dec(key.substringBefore('|')) to kind) to dec(value)
}.toMap()

internal fun encodeChannelRules(map: Map<Pair<String, String>, String>): Set<String> =
    map.mapTo(mutableSetOf()) { (k, v) -> "${enc(k.first)}|${enc(k.second)}=${enc(v)}" }

internal fun decodeChannelRules(set: Set<String>): Map<Pair<String, String>, String> = set.mapNotNull { e ->
    val key = e.substringBefore('=')
    val value = e.substringAfter('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    val pkg = key.substringBefore('|').takeIf { '|' in key } ?: return@mapNotNull null
    (dec(pkg) to dec(key.substringAfter('|'))) to dec(value)
}.toMap()
