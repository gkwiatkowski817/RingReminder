package dev.persistentrings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun PatternsScreen(vm: MainViewModel) {
    val r = vm.runtime
    val s by r.settings.collectAsStateWithLifecycle()
    val labels = rememberLabels(vm)
    val rs = res()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }

    val lit by r.ringLit.collectAsStateWithLifecycle()
    val breathing by r.ringNative.collectAsStateWithLifecycle()
    val testing by r.testing.collectAsStateWithLifecycle()
    val bridge by r.bridge.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Expandable(stringResource(R.string.fades), stringResource(R.string.fades_hint)) {
            val caller = r.hardware.nativeCallerPkg
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RingSimulator(lit, 48.dp, breathing = breathing)
                Text(stringResource(if (caller != null) R.string.fades_info else R.string.fades_missing),
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NativeScene.entries.forEach { sc ->
                    OutlinedButton(onClick = { r.testPattern(PatternDef("lab", rs.getString(sc.labelRes), PatternType.NATIVE, nativeStyle = sc.style, nativeMs = 4_000)) },
                        enabled = bridge.authorized && caller != null && !testing, modifier = Modifier.weight(1f)) { Text("▶ " + stringResource(sc.labelRes)) }
                }
            }
            Expandable(stringResource(R.string.speed), stringResource(R.string.speed_hint)) {
                var mode by rememberSaveable { mutableStateOf(2) }
                Text(stringResource(R.string.speed_info),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Segmented(listOf(2, 1), mode, { rs.getString(if (it == 2) R.string.breath_mode else R.string.timed_mode) }) { mode = it }
                listOf(1 to R.string.sc_incoming, 9 to R.string.sc_notification, 4 to R.string.sc_alarm).forEach { (style, name) ->
                    Text(stringResource(name) + " ($style)", fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(R.string.slow to 2_000, R.string.medium to 1_000, R.string.fast to 400).forEach { (label, ms) ->
                            OutlinedButton(onClick = { r.testBreath(BreathTest(style, mode, ms, ms)) },
                                enabled = bridge.authorized && !testing, modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp)) { Text(stringResource(label), maxLines = 1) }
                        }
                    }
                }
            }
        }
        s.patterns.forEach { p ->
            key(p.id) {
                val usedBy = buildList {
                    EventKind.entries.forEach { k -> if (s.eventDefaults[k] == p.id) add(rs.getString(R.string.used_default, rs.getString(k.labelRes).lowercase())) }
                    s.assignments.filterValues { it == p.id }.keys.forEach { (pkg, k) -> add("${labels[pkg] ?: pkg}: ${rs.getString(k.labelRes).lowercase()}") }
                    s.channelRules.filterValues { it == p.id }.keys.forEach { (pkg, ch) -> add("${labels[pkg] ?: pkg}: ${rs.channelName(ch)}") }
                }
                Expandable(rs.patternName(p.name), rs.summary(p), open = openId == p.id, onToggle = { openId = if (it) p.id else null },
                    collapsedPreview = { Timeline(p.sequence(), height = 8.dp) }) {
                    PatternEditor(p, usedBy, s, vm, onDeleted = { openId = null })
                }
            }
        }
        Button(onClick = {
            val id = s.newPatternId()
            val n = s.patterns.size + 1
            r.change { it.copy(patterns = it.patterns + PatternDef(id, rs.getString(R.string.custom_n, n), PatternType.STEPS, steps = listOf(Step(150, 150), Step(400, 1000)))) }
            openId = id
        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.new_pattern)) }
        Text(stringResource(R.string.patterns_note),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PatternEditor(saved: PatternDef, usedBy: List<String>, s: RingSettings, vm: MainViewModel, onDeleted: () -> Unit) {
    val r = vm.runtime
    val lit by r.ringLit.collectAsStateWithLifecycle()
    val breathing by r.ringNative.collectAsStateWithLifecycle()
    val testing by r.testing.collectAsStateWithLifecycle()
    val bridge by r.bridge.collectAsStateWithLifecycle()
    val rs = res()
    val secs: (Int) -> String = { rs.secs(it) }
    val ms: (Int) -> String = { rs.millis(it) }
    var d by remember(saved) { mutableStateOf(saved) }
    val dirty = d != saved

    OutlinedTextField(rs.patternName(d.name), { d = d.copy(name = it.take(24)) }, label = { Text(stringResource(R.string.name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Segmented(PatternType.entries, d.type, { rs.getString(it.labelRes) }) { d = d.copy(type = it) }
    Timeline(d.sequence(), height = 14.dp)
    Text(stringResource(R.string.length, secs(d.lengthMs())) +
        if (d.type != PatternType.NATIVE) " · " + pluralStringResource(R.plurals.blinks, d.sequence().size, d.sequence().size) else "",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    when (d.type) {
        PatternType.BLINK -> {
            Stepper(stringResource(R.string.e_blinks), d.blinkCount, 1..MAX_BLINK_COUNT, 1, 5, { "$it" }) { d = d.copy(blinkCount = it) }
            Stepper(stringResource(R.string.e_blink_len), d.blinkOnMs, MIN_BLINK_MS..MAX_BLINK_MS, 50, 500, secs) { d = d.copy(blinkOnMs = it) }
            Stepper(stringResource(R.string.e_dark), d.blinkGapMs, MIN_GAP_MS..MAX_GAP_MS, 50, 500, secs) { d = d.copy(blinkGapMs = it) }
        }
        PatternType.STROBE -> {
            Stepper(stringResource(R.string.e_strobe_time), d.strobeDurationMs, MIN_STROBE_MS..MAX_STROBE_MS, 500, 1000, secs) { d = d.copy(strobeDurationMs = it) }
            Stepper(stringResource(R.string.e_flash), d.strobeOnMs, MIN_BLINK_MS..1000, 10, 50, ms) { d = d.copy(strobeOnMs = it) }
            Stepper(stringResource(R.string.e_dark_flashes), d.strobeOffMs, MIN_GAP_MS..1000, 10, 50, ms) { d = d.copy(strobeOffMs = it) }
            ToggleRow(stringResource(R.string.e_exact), stringResource(R.string.e_exact_hint), d.strobeExplicitOff) {
                d = d.copy(strobeExplicitOff = it)
            }
        }
        PatternType.STEPS -> {
            Text(stringResource(R.string.e_steps_info, MAX_STEPS), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            d.steps.forEachIndexed { i, st ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${i + 1}", Modifier.width(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MiniStepper(stringResource(R.string.e_light), st.blinkMs, MIN_BLINK_MS..MAX_BLINK_MS, Modifier.weight(1f)) { v ->
                        d = d.copy(steps = d.steps.toMutableList().also { it[i] = it[i].copy(blinkMs = v) })
                    }
                    MiniStepper(stringResource(R.string.e_darkw), st.gapMs, MIN_GAP_MS..MAX_GAP_MS, Modifier.weight(1f)) { v ->
                        d = d.copy(steps = d.steps.toMutableList().also { it[i] = it[i].copy(gapMs = v) })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { d = d.copy(steps = d.steps + d.steps.last().let { it.copy(gapMs = (it.gapMs + 200).coerceAtMost(MAX_GAP_MS)) }) },
                    enabled = d.steps.size < MAX_STEPS, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.e_add_step)) }
                OutlinedButton(onClick = { d = d.copy(steps = d.steps.dropLast(1)) }, enabled = d.steps.size > 1, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.e_remove)) }
            }
            ToggleRow(stringResource(R.string.e_mirror), stringResource(R.string.e_mirror_hint, MAX_STEPS * 2), d.mirror) { d = d.copy(mirror = it) }
        }
        PatternType.NATIVE -> {
            Text(stringResource(R.string.e_scene), color = MaterialTheme.colorScheme.onSurfaceVariant)
            NativeScene.entries.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { sc ->
                        FilterChip(selected = d.nativeStyle == sc.style, onClick = { d = d.copy(nativeStyle = sc.style) },
                            label = { Text(stringResource(sc.labelRes), maxLines = 1) }, modifier = Modifier.weight(1f))
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Stepper(stringResource(R.string.e_play_for), d.nativeMs, MIN_NATIVE_MS..MAX_NATIVE_MS, 1_000, 5_000, secs) { d = d.copy(nativeMs = it) }
            Text(stringResource(R.string.e_native_info),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Stepper(stringResource(R.string.e_repeat), d.repeat, 1..MAX_REPEAT, 1, 3, { "${it}×" }) { d = d.copy(repeat = it) }
    if (d.repeat > 1) Stepper(stringResource(R.string.e_dark_repeats), d.repeatGapMs, MIN_GAP_MS..MAX_GAP_MS, 100, 500, secs) { d = d.copy(repeatGapMs = it) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        RingSimulator(lit, 52.dp, breathing = breathing)
        OutlinedButton(onClick = { r.testPattern(d) }, enabled = bridge.authorized && !testing, modifier = Modifier.weight(1f)) {
            Text(stringResource(if (testing) R.string.testing else R.string.test))
        }
        Button(onClick = { r.change { cur -> cur.copy(patterns = cur.patterns.map { if (it.id == d.id) d else it }) } },
            enabled = dirty && d.name.isNotBlank(), modifier = Modifier.weight(1f)) { Text(stringResource(R.string.save)) }
    }
    if (usedBy.isNotEmpty()) Text(stringResource(R.string.used_by, usedBy.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (dirty) TextButton(onClick = { d = saved }) { Text(stringResource(R.string.revert)) }
        TextButton(onClick = {
            val id = s.newPatternId()
            r.change { it.copy(patterns = it.patterns + d.copy(id = id, name = rs.getString(R.string.copy_of, rs.patternName(d.name)).take(24))) }
        }) { Text(stringResource(R.string.duplicate)) }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = {
            r.change { cur ->
                val rest = cur.patterns.filter { it.id != saved.id }
                val fallback = rest.first().id
                cur.copy(patterns = rest,
                    assignments = cur.assignments.filterValues { it != saved.id },
                    channelRules = cur.channelRules.filterValues { it != saved.id },
                    eventDefaults = cur.eventDefaults.mapValues { (_, v) -> if (v == saved.id) fallback else v })
            }
            onDeleted()
        }, enabled = s.patterns.size > 1) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.primary) }
    }
}
