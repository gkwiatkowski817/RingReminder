package dev.persistentrings

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleStop(intent)
        setContent {
            val s by vm.runtime.settings.collectAsStateWithLifecycle()
            RingTheme(s.theme) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppHost(vm, ::openSettings) { permission.launch(it) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleStop(intent) }
    private fun handleStop(intent: Intent?) {
        if (intent?.action == RingsListener.ACTION_STOP) vm.runtime.change { it.copy(enabled = false) }
    }

    private fun openSettings(action: String) {
        val packageUri = Uri.fromParts("package", packageName, null)
        val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
        val intents = when (action) {
            Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(this, RingsListener::class.java).flattenToString()),
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS -> listOf(Intent(action, packageUri), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            OPEN_AUTOSTART -> listOf(Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"), appInfo)
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS -> listOf(appInfo)
            else -> listOf(Intent(action))
        }
        val opened = intents.any { i -> i.resolveActivity(packageManager) != null && runCatching { startActivity(i) }.isSuccess }
        if (!opened) vm.runtime.message.value = UiText(R.string.open_manually)
    }
}

const val OPEN_AUTOSTART = "openAutostart"

enum class Tab(val label: Int) { HOME(R.string.tab_home), APPS(R.string.tab_apps), PATTERNS(R.string.tab_patterns) }

@Composable
private fun AppHost(vm: MainViewModel, open: (String) -> Unit, request: (String) -> Unit) {
    val r = vm.runtime
    val lit by r.ringLit.collectAsStateWithLifecycle()
    val breathing by r.ringNative.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val focus by vm.focus.collectAsStateWithLifecycle()
    LaunchedEffect(focus) { if (focus != null) tab = Tab.APPS }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        owner.lifecycle.addObserver(observer)
        vm.refresh(); vm.refreshApps()
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (tab == Tab.HOME) "RingReminder" else stringResource(tab.label),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, letterSpacing = spacing(-0.5f))
                Text(stringResource(when (tab) { Tab.HOME -> R.string.sub_home; Tab.APPS -> R.string.sub_apps; Tab.PATTERNS -> R.string.sub_patterns }),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RingSimulator(lit, 30.dp, breathing = breathing)
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tab.entries.forEach { t ->
                val on = t == tab
                Text(stringResource(t.label), color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp))
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { tab = t }.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.HOME -> HomeScreen(vm, open, request)
                Tab.APPS -> AppsScreen(vm)
                Tab.PATTERNS -> PatternsScreen(vm)
            }
        }
    }
}

private fun timeFmt() = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)

@Composable
private fun HomeScreen(vm: MainViewModel, open: (String) -> Unit, request: (String) -> Unit) {
    val r = vm.runtime
    val s by r.settings.collectAsStateWithLifecycle()
    val act by r.activity.collectAsStateWithLifecycle()
    val lit by r.ringLit.collectAsStateWithLifecycle()
    val breathing by r.ringNative.collectAsStateWithLifecycle()
    val message by r.message.collectAsStateWithLifecycle()
    val bridge by r.bridge.collectAsStateWithLifecycle()
    val access by vm.access.collectAsStateWithLifecycle()
    val phone by r.phonePermission.collectAsStateWithLifecycle()
    val battery by vm.batteryExempt.collectAsStateWithLifecycle()
    val postAllowed by vm.postNotificationsAllowed.collectAsStateWithLifecycle()
    val testing by r.testing.collectAsStateWithLifecycle()
    val testSent by r.testSent.collectAsStateWithLifecycle()
    val labels = rememberLabels(vm)
    val rs = res()
    val recent by r.recent.collectAsStateWithLifecycle()
    val icon by vm.iconStyle.collectAsStateWithLifecycle()
    val verified = s.verifiedFirmware == Build.FINGERPRINT

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!vm.isF9Ultra) CardBox {
            Text(stringResource(R.string.made_for), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.other_device, vm.deviceName), style = MaterialTheme.typography.bodySmall)
        }

        // ---- status with the live ring
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RingSimulator(lit, 92.dp, breathing = breathing) {
                    Text(if (act.isRinging) "☎" else "${act.count}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(when {
                        !s.enabled -> stringResource(R.string.st_off)
                        act.isRinging -> stringResource(R.string.ev_call)
                        act.count == 0 -> stringResource(R.string.st_none)
                        else -> pluralStringResource(R.plurals.waiting, act.count, act.count)
                    }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(stringResource(message.id, *message.args.toTypedArray()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.ring_copies), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // ---- waiting
        val waiting = act.ringing + act.apps
        if (waiting.isNotEmpty()) {
            Section(stringResource(R.string.sec_waiting))
            CardBox {
                waiting.forEach { w ->
                    val label = labels[w.packageName] ?: w.packageName
                    val iconBmp by produceState<ImageBitmap?>(null, w.packageName) { value = vm.appIcon(w.packageName)?.asImageBitmap() }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppAvatar(label, iconBmp)
                        Column(Modifier.weight(1f)) {
                            Text(label, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(w.kind.labelRes) + (w.channel?.let { " · " + prettyChannel(it) } ?: "") + " · " +
                                if (w.kind == EventKind.INCOMING_CALL) stringResource(R.string.w_ringing) else stringResource(R.string.w_since, timeFmt().format(Date(w.latestPostTime))),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Tag(rs.patternName(w.pattern.name), hot = w.kind == EventKind.INCOMING_CALL)
                    }
                }
            }
        }

        // ---- quick settings
        Section(stringResource(R.string.sec_quick))
        CardBox {
            ToggleRow(stringResource(R.string.reminders), stringResource(if (verified) R.string.reminders_hint else R.string.reminders_test_first), s.enabled, enabled = verified || s.enabled) { v ->
                r.change { it.copy(enabled = v) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Stepper(stringResource(R.string.pause), s.intervalSeconds, 1..MAX_INTERVAL_S, 1, 10, { rs.secs(it * 1000) }) { v -> r.change { it.copy(intervalSeconds = v) } }
            Text(stringResource(R.string.pause_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ToggleRow(stringResource(R.string.face_down), stringResource(R.string.face_down_hint), s.faceDownOnly, enabled = r.orientation.available || s.faceDownOnly) { v ->
                r.change { it.copy(faceDownOnly = v && r.orientation.available) }
            }
        }

        // ---- ring test
        key(verified) { Expandable(stringResource(R.string.ring_test), stringResource(if (verified) R.string.ring_test_ok else R.string.ring_test_needed), initiallyOpen = !verified) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RingSimulator(lit, 56.dp)
                Button(onClick = r::test, enabled = bridge.authorized && !testing, modifier = Modifier.weight(1f)) {
                    Text(stringResource(if (testing) R.string.testing else R.string.test_ring))
                }
            }
            if (testSent) {
                Text(stringResource(R.string.test_question))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::confirmTest) { Text(stringResource(R.string.yes)) }
                    OutlinedButton(onClick = vm::rejectTest) { Text(stringResource(R.string.no)) }
                }
            }
        } }

        // ---- setup
        val setupOk = listOf(access, phone, postAllowed, battery, bridge.authorized).count { it }
        Expandable(stringResource(R.string.setup), stringResource(R.string.setup_ready, setupOk, 5)) {
            SetupRow(stringResource(R.string.p_access), stringResource(R.string.p_access_hint), access) { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            SetupRow(stringResource(R.string.p_phone), stringResource(R.string.p_phone_hint), phone) { request(Manifest.permission.READ_PHONE_STATE) }
            SetupRow(stringResource(R.string.p_status), stringResource(R.string.p_status_hint), postAllowed) { request(Manifest.permission.POST_NOTIFICATIONS) }
            SetupRow(stringResource(R.string.p_battery), stringResource(R.string.p_battery_hint), battery) { open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) }
            SetupRow(stringResource(R.string.p_autostart), stringResource(R.string.p_autostart_hint), null) { open(OPEN_AUTOSTART) }
            SetupRow(stringResource(R.string.p_light), stringResource(if (bridge.authorized) R.string.connected else R.string.not_reachable), bridge.authorized, action = stringResource(R.string.recheck)) { r.recheckLightService() }
            Text(stringResource(R.string.setup_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Expandable(stringResource(R.string.light_details)) {
                SelectionContainer { Text(bridge.detail.ifBlank { stringResource(R.string.no_details) }, style = MaterialTheme.typography.bodySmall) }
            }
            Expandable(stringResource(R.string.light_scripts), stringResource(R.string.light_scripts_hint)) { LightScripts() }
            ToggleRow(stringResource(R.string.exact_timing), stringResource(R.string.exact_timing_hint), s.preciseTiming) { v -> r.change { it.copy(preciseTiming = v) } }
        }

        // ---- appearance
        val langTag = remember { AppLanguage.current(vm.getApplication()) }
        Expandable(stringResource(R.string.appearance), stringResource(s.theme.labelRes) + " · " + stringResource(icon.labelRes) + " · " +
            (langTag?.let(AppLanguage::nativeName) ?: stringResource(R.string.lang_system))) {
            Text(stringResource(R.string.language), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LanguagePicker(langTag)
            Text(stringResource(R.string.theme), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Segmented(ThemeMode.entries, s.theme, { rs.getString(it.labelRes) }) { m -> r.change { it.copy(theme = m) } }
            Text(stringResource(R.string.app_icon), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconStyle.entries.forEach { st ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { vm.setIcon(st) }
                        .border(2.dp, if (st == icon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(painterResource(st.preview), contentDescription = stringResource(st.labelRes), modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
                        Text(stringResource(st.labelRes), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Text(stringResource(R.string.icon_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // ---- recent notifications: ring icon = it lit the ring; tap = set a light for that type
        Expandable(stringResource(R.string.recent), stringResource(R.string.recent_hint)) {
            if (recent.isEmpty()) Text(stringResource(R.string.none_yet), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            recent.take(15).forEach { e ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { vm.openRuleFor(e) }.padding(vertical = 6.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RingSimulator(e.lit, 28.dp)
                    Column(Modifier.weight(1f)) {
                        Text((labels[e.app] ?: e.app) + if (e.active) "" else " · " + stringResource(R.string.gone), fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Text("${e.kind?.let { rs.getString(it.labelRes) } ?: stringResource(R.string.ignored)} · ${rs.channelName(e.channel)} · ${timeFmt().format(Date(e.firstSeen))}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        if (e.reason != null) Text(stringResource(e.reason.labelRes), style = MaterialTheme.typography.labelSmall,
                            color = if (e.kind != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(e.pkg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1)
                    }
                    if (e.patternName != null) Tag(rs.patternName(e.patternName), muted = !e.lit)
                    Text(if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) "‹" else "›", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
                }
            }
            Text(stringResource(R.string.recent_legend),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SetupRow(title: String, hint: String, ok: Boolean?, action: String? = null, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text((when (ok) { true -> "✓ "; false -> "• "; null -> "" }) + title, fontWeight = FontWeight.Medium,
                color = if (ok == false) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ok != true || action != null) OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(action ?: stringResource(R.string.open)) }
    }
}

/** Lists HyperOS light animation files (read-only system files) so their timings can be inspected. */
@Composable
private fun LightScripts() {
    val files = remember {
        listOf("/product/etc/lights", "/system/etc/lights", "/system_ext/etc/lights", "/vendor/etc/lights", "/odm/etc/lights")
            .flatMap { dir -> runCatching { java.io.File(dir).listFiles()?.toList().orEmpty() }.getOrDefault(emptyList()) }
            .filter { it.isFile }.sortedBy { it.name }
    }
    if (files.isEmpty()) Text(stringResource(R.string.no_scripts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    files.forEach { f ->
        Expandable(f.name, "${f.parent} · ${f.length()} B") {
            val rs = res()
            val text = remember(f) { runCatching { f.readText().take(6_000) }.getOrElse { rs.getString(R.string.not_readable, it.message ?: "") } }
            SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            }
        }
    }
}

/** Per-app language: System default plus every bundled translation, each named in its own language. */
@Composable
private fun LanguagePicker(current: String?) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val langs = remember { AppLanguage.sorted() }
    Box {
        Tag((current?.let(AppLanguage::nativeName) ?: stringResource(R.string.lang_system)) + " ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.lang_system), fontWeight = if (current == null) FontWeight.Bold else null) },
                onClick = { open = false; AppLanguage.set(ctx, null) })
            langs.forEach { tag ->
                DropdownMenuItem(text = { Text(AppLanguage.nativeName(tag), fontWeight = if (tag == current) FontWeight.Bold else null) },
                    onClick = { open = false; AppLanguage.set(ctx, tag) })
            }
        }
    }
}
