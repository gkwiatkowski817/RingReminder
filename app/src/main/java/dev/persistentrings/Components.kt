package dev.persistentrings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// ---------------------------------------------------------------- theme (GUI B · Clean)

val Ruby = Color(0xFFFF2A3A)            // the physical ring colour, used by the simulator
private val LightScheme = lightColorScheme(
    primary = Color(0xFFB3261E), onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE3E0), onPrimaryContainer = Color(0xFF8C1D18),
    secondaryContainer = Color(0xFFFBE3E0), onSecondaryContainer = Color(0xFF8C1D18),
    background = Color(0xFFFBF8F7), onBackground = Color(0xFF1D1B1B),
    surface = Color.White, onSurface = Color(0xFF1D1B1B),
    surfaceVariant = Color(0xFFEFE9E7), onSurfaceVariant = Color(0xFF8A7F7C),
    outline = Color(0xFFD8CFCC), outlineVariant = Color(0xFFECE5E3)
)
private val DarkScheme = darkColorScheme(
    primary = Color(0xFFE5443A), onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1A17), onPrimaryContainer = Color(0xFFFFB4AB),
    secondaryContainer = Color(0xFF4A1A17), onSecondaryContainer = Color(0xFFFFB4AB),
    background = Color(0xFF141112), onBackground = Color(0xFFEDE0DE),
    surface = Color(0xFF1E1A1B), onSurface = Color(0xFFEDE0DE),
    surfaceVariant = Color(0xFF2A2425), onSurfaceVariant = Color(0xFFA3948F),
    outline = Color(0xFF3E3637), outlineVariant = Color(0xFF2E2829)
)

@Composable
fun RingTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, content = content)
}

// ---------------------------------------------------------------- ring simulator

/**
 * Mirrors the physical ring: it lights exactly when the app sends a light command to the
 * hardware and goes dark on every off command (tests and real reminders alike).
 */
@Composable
fun RingSimulator(lit: Boolean, size: Dp, modifier: Modifier = Modifier, breathing: Boolean = false, content: @Composable BoxScope.() -> Unit = {}) {
    val base by animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 30 else 90), label = "ring")
    val pulse = if (breathing) {
        val t = rememberInfiniteTransition(label = "breath")
        t.animateFloat(0.15f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathLevel").value
    } else 1f
    val level = base * pulse
    val idle = MaterialTheme.colorScheme.outline
    val grille = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = min(this.size.width, this.size.height) / 2f
            val stroke = r * 0.16f
            val ringR = r - stroke * 1.6f
            if (level > 0f) {
                for (i in 4 downTo 1) {
                    drawCircle(Ruby.copy(alpha = 0.10f * level), radius = ringR, style = Stroke(stroke + i * stroke * 0.55f))
                }
            }
            // subwoofer grille inside the ring
            val step = ringR / 4.2f
            var y = -ringR
            while (y <= ringR) {
                var x = -ringR
                while (x <= ringR) {
                    if (x * x + y * y < (ringR - stroke) * (ringR - stroke)) drawCircle(grille, radius = step * 0.16f, center = Offset(center.x + x, center.y + y))
                    x += step
                }
                y += step
            }
            drawCircle(idle, radius = ringR, style = Stroke(stroke))
            if (level > 0f) drawCircle(Ruby.copy(alpha = level), radius = ringR, style = Stroke(stroke))
        }
        content()
    }
}

// ---------------------------------------------------------------- timeline

@Composable
fun Timeline(steps: List<Step>, modifier: Modifier = Modifier, height: Dp = 12.dp) {
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val on = MaterialTheme.colorScheme.primary
    Canvas(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(4.dp))) {
        drawRect(bg)
        val total = steps.sumOf { it.blinkMs + it.gapMs } - (steps.lastOrNull()?.gapMs ?: 0)
        if (total <= 0) return@Canvas
        var t = 0f
        steps.forEachIndexed { i, s ->
            val x = size.width * t / total
            val w = size.width * s.blinkMs / total
            drawRect(on, topLeft = Offset(x, 0f), size = Size(w.coerceAtLeast(1f), size.height))
            t += s.blinkMs + if (i < steps.lastIndex) s.gapMs else 0
        }
    }
}

// ---------------------------------------------------------------- cards & rows

@Composable
fun Section(title: String) {
    Text(title.uppercase(), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.labelMedium, letterSpacing = spacing(0.8f), modifier = Modifier.padding(start = 4.dp, top = 6.dp))
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** A card with a tappable header that unrolls its content. */
@Composable
fun Expandable(
    title: String,
    subtitle: String? = null,
    initiallyOpen: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    open: Boolean? = null,
    onToggle: ((Boolean) -> Unit)? = null,
    collapsedPreview: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var local by remember { mutableStateOf(initiallyOpen) }
    val isOpen = open ?: local
    CardBox {
        Row(Modifier.fillMaxWidth().clickable { val n = !isOpen; local = n; onToggle?.invoke(n) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            trailing?.invoke()
            Text(if (isOpen) "⌃" else "⌄", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
        }
        if (!isOpen && collapsedPreview != null) collapsedPreview()
        AnimatedVisibility(isOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) { content() }
        }
    }
}

@Composable
fun Tag(text: String, hot: Boolean = false, muted: Boolean = false, onClick: (() -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    val bg = when { hot -> c.primary; muted -> c.surfaceVariant; else -> c.primaryContainer }
    val fg = when { hot -> c.onPrimary; muted -> c.onSurfaceVariant; else -> c.onPrimaryContainer }
    Text(text, color = fg, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 180.dp).clip(RoundedCornerShape(8.dp)).background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp))
}

@Composable
fun ToggleRow(title: String, description: String? = null, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = change, enabled = enabled)
    }
}

/** − value + with small and big steps. */
@Composable
fun Stepper(title: String, value: Int, range: IntRange, small: Int, big: Int, fmt: (Int) -> String, save: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Text(fmt(value), fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-big, -small, small, big).forEach { d ->
                OutlinedButton(onClick = { save((value + d).coerceIn(range.first, range.last)) },
                    modifier = Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp)) {
                    Text((if (d > 0) "+" else "−") + fmt(kotlin.math.abs(d)), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/** Compact −/+ (0.1 s) used in step rows. */
@Composable
fun MiniStepper(label: String, value: Int, range: IntRange, modifier: Modifier, save: (Int) -> Unit) {
    Row(modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { save((value - 100).coerceIn(range.first, range.last)) }, contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(36.dp)) { Text("−", fontWeight = FontWeight.Bold) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(res().secs(value), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { save((value + 100).coerceIn(range.first, range.last)) }, contentPadding = PaddingValues(0.dp),
            modifier = Modifier.size(36.dp)) { Text("+", fontWeight = FontWeight.Bold) }
    }
}

/** Own segmented control (no experimental APIs). */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, select: (T) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).border(1.dp, c.outline, RoundedCornerShape(12.dp))) {
        options.forEachIndexed { i, o ->
            val on = o == selected
            Box(Modifier.weight(1f).background(if (on) c.primaryContainer else Color.Transparent).clickable { select(o) }
                .padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                Text(label(o), color = if (on) c.onPrimaryContainer else c.onSurface, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    style = MaterialTheme.typography.labelLarge)
            }
            if (i < options.lastIndex) Box(Modifier.width(1.dp).height(36.dp).background(c.outline))
        }
    }
}

@Composable
fun AppAvatar(label: String, icon: ImageBitmap?, size: Dp = 38.dp, tint: Color = Color(0xFF4A90E2)) {
    if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape))
    else Box(Modifier.size(size).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
        Text(label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

/** A tag that opens a menu of patterns (plus "Default" and "Off"). */
@Composable
fun PatternChooser(
    current: String?,           // null = default
    defaultName: String?,
    patterns: List<PatternDef>,
    hot: Boolean,
    allowDefault: Boolean = true,
    defaultLabel: String? = null,
    choose: (String?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val r = res()
    val dflt = defaultLabel ?: r.getString(R.string.use_default)
    val off = r.getString(R.string.off)
    val defaultShown = defaultName?.let(r::patternName) ?: off.lowercase()
    val label = when (current) {
        null -> "$dflt · $defaultShown"
        OFF_ID -> off
        else -> patterns.firstOrNull { it.id == current }?.name?.let(r::patternName) ?: dflt
    }
    Box {
        Tag(label + " ▾", hot = hot && current != OFF_ID, muted = current == OFF_ID || (current == null && defaultName == null)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowDefault) DropdownMenuItem(text = { Text("$dflt ($defaultShown)") }, onClick = { open = false; choose(null) })
            patterns.forEach { p ->
                DropdownMenuItem(text = { Column { Text(r.patternName(p.name)); Text(r.summary(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    onClick = { open = false; choose(p.id) })
            }
            DropdownMenuItem(text = { Text(off) }, onClick = { open = false; choose(OFF_ID) })
        }
    }
}

/** Tiny "lit" dot used in the top bar next to the title. */
@Composable
fun TopRing(lit: Boolean) = RingSimulator(lit, 30.dp)

@Suppress("unused")
private fun polar(c: Offset, r: Float, a: Double) = Offset(c.x + r * cos(a).toFloat(), c.y + r * sin(a).toFloat())

/**
 * Letter spacing only for scripts that tolerate it. Arabic, Indic, Thai and CJK lose letter joining
 * or wrap mid-word with tracking, so they get none.
 */
@Composable
fun spacing(sp: Float): androidx.compose.ui.unit.TextUnit {
    val lang = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language
    return if (lang in TRACKING_OK) sp.sp else androidx.compose.ui.unit.TextUnit.Unspecified
}

private val TRACKING_OK = setOf(
    "en", "pl", "cs", "sk", "uk", "be", "ru", "lt", "lv", "et", "hu", "ro", "bg", "sr", "hr", "bs", "sl", "mk",
    "sq", "el", "tr", "de", "fr", "es", "it", "pt", "nl", "id", "in", "ms", "fil", "tl", "vi"
)
