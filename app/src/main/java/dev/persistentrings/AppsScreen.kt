package dev.persistentrings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private fun eventsFor(pkg: String) =
    if (pkg == PHONE_PKG) listOf(EventKind.INCOMING_CALL, EventKind.MISSED_CALL) else EventKind.entries


@Composable
internal fun AppsScreen(vm: MainViewModel) {
    val r = vm.runtime
    val s by r.settings.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val labels = rememberLabels(vm)
    val rs = res()
    val observed by vm.observedPackages.collectAsStateWithLifecycle()
    val loading by vm.appsLoading.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    var openPkg by rememberSaveable { mutableStateOf<String?>(null) }

    val monitored = s.packages.sortedWith(compareBy<String> { it != PHONE_PKG }.thenBy { (labels[it] ?: it).lowercase() })
    val focus by vm.focus.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var highlight by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(focus, monitored) {
        val f = focus ?: return@LaunchedEffect
        val index = monitored.indexOf(f.app)
        if (index < 0) return@LaunchedEffect      // settings not saved yet; runs again when they are
        openPkg = f.app
        highlight = f.channel?.let { f.app to it }
        listState.animateScrollToItem(index)
        vm.focusHandled()
    }
    LaunchedEffect(highlight) { if (highlight != null) { delay(4_000); highlight = null } }
    val available = remember(apps, query, showSystem, observed, s.packages) {
        apps.visibleApps(query, showSystem, observed, emptySet()).filter { it.packageName !in s.packages }
    }
    val phoneName = stringResource(R.string.phone)
    val phoneAvailable = PHONE_PKG !in s.packages && (query.isBlank() || listOf("phone", phoneName.lowercase()).any { it.contains(query.trim().lowercase()) })

    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (monitored.isEmpty()) item {
            CardBox { Text(stringResource(R.string.no_apps), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(monitored, key = { "m:$it" }) { pkg ->
            val label = labels[pkg] ?: pkg
            val icon by produceState<ImageBitmap?>(null, pkg) { value = vm.appIcon(pkg)?.asImageBitmap() }
            val rules = s.channelRules.filterKeys { it.first == pkg }
            val summary = eventsFor(pkg).joinToString(" · ") { k ->
                val p = s.patternFor(pkg, k)
                rs.getString(k.shortRes) + " " + (p?.name?.let(rs::patternName) ?: rs.getString(R.string.off).lowercase())
            } + if (rules.isNotEmpty()) " · " + pluralStringResource(R.plurals.types, rules.size, rules.size) else ""
            Expandable(label, summary, open = openPkg == pkg, onToggle = { openPkg = if (it) pkg else null },
                leading = { AppAvatar(label, icon) }) {
                eventsFor(pkg).forEach { kind ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(kind.labelRes), fontWeight = FontWeight.Medium)
                            Text(stringResource(kind.hintRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        PatternChooser(
                            current = s.assignments[pkg to kind],
                            defaultName = s.pattern(s.eventDefaults[kind])?.name,
                            patterns = s.patterns,
                            hot = kind == EventKind.INCOMING_CALL
                        ) { id ->
                            r.change { cur -> cur.copy(assignments = if (id == null) cur.assignments - (pkg to kind) else cur.assignments + ((pkg to kind) to id)) }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(R.string.notif_types), fontWeight = FontWeight.Medium)
                Text(if (rules.isEmpty()) stringResource(R.string.types_empty, label) else stringResource(R.string.types_rule),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                rules.toSortedMap(compareBy<Pair<String, String>>({ prettyChannel(it.second) }, { it.second })).forEach { (key, value) ->
                    val hl = highlight == key
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (hl) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(prettyChannel(key.second), fontWeight = FontWeight.Medium)
                            Text(key.second, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        PatternChooser(current = value, defaultName = s.patternFor(pkg, EventKind.MESSAGE)?.name, patterns = s.patterns,
                            hot = false, defaultLabel = stringResource(R.string.use_app)) { id ->
                            r.change { cur -> cur.copy(channelRules = if (id == null) cur.channelRules - key else cur.channelRules + (key to id)) }
                        }
                    }
                }
                TextButton(onClick = { r.change { it.copy(packages = it.packages - pkg) }; openPkg = null }) { Text(stringResource(R.string.stop_monitoring, label)) }
            }
        }

        item {
            Expandable(stringResource(R.string.defaults), stringResource(R.string.defaults_hint)) {
                EventKind.entries.forEach { kind ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(kind.labelRes), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        PatternChooser(current = s.eventDefaults[kind], defaultName = null, patterns = s.patterns,
                            hot = kind == EventKind.INCOMING_CALL, allowDefault = false) { id ->
                            if (id != null) r.change { it.copy(eventDefaults = it.eventDefaults + (kind to id)) }
                        }
                    }
                }
            }
        }

        item { Section(stringResource(R.string.add_apps)) }
        item {
            OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.search_apps)) })
        }
        item { ToggleRow(stringResource(R.string.show_system), null, showSystem) { showSystem = it } }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (phoneAvailable) item(key = "a:phone") {
            AddRow(phoneName, stringResource(R.string.phone_sub), null) { r.change { it.copy(packages = it.packages + PHONE_PKG) }; openPkg = PHONE_PKG }
        }
        items(available, key = { "a:" + it.packageName }) { app ->
            val icon by produceState<ImageBitmap?>(null, app.packageName) { value = vm.appIcon(app.packageName)?.asImageBitmap() }
            AddRow(app.label, app.packageName, icon) { r.change { it.copy(packages = it.packages + app.packageName) }; openPkg = app.packageName }
        }
    }
}

@Composable
private fun AddRow(label: String, sub: String, icon: ImageBitmap?, add: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppAvatar(label, icon, 34.dp)
        Column(Modifier.weight(1f)) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(sub, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalButton(onClick = add, contentPadding = PaddingValues(horizontal = 14.dp)) { Text(stringResource(R.string.add)) }
    }
}
