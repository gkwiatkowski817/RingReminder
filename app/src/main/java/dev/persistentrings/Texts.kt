package dev.persistentrings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Resources
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.Collator
import java.text.NumberFormat
import java.util.Locale

/** A string resource plus its format arguments, resolved in the current app language when shown. */
data class UiText(val id: Int, val args: List<Any> = emptyList())

/** UI text for model values. The model keeps English titles for logs and tests; the screen uses these. */
val EventKind.labelRes: Int get() = when (this) {
    EventKind.MESSAGE -> R.string.ev_msg
    EventKind.INCOMING_CALL -> R.string.ev_call
    EventKind.MISSED_CALL -> R.string.ev_missed
}
val EventKind.shortRes: Int get() = when (this) {
    EventKind.MESSAGE -> R.string.evs_msg
    EventKind.INCOMING_CALL -> R.string.evs_call
    EventKind.MISSED_CALL -> R.string.evs_missed
}
val EventKind.hintRes: Int get() = when (this) {
    EventKind.MESSAGE -> R.string.hint_msg
    EventKind.INCOMING_CALL -> R.string.hint_call
    EventKind.MISSED_CALL -> R.string.hint_missed
}
val PatternType.labelRes: Int get() = when (this) {
    PatternType.BLINK -> R.string.t_blink
    PatternType.STROBE -> R.string.t_strobe
    PatternType.STEPS -> R.string.t_steps
    PatternType.NATIVE -> R.string.t_native
}
val ThemeMode.labelRes: Int get() = when (this) {
    ThemeMode.SYSTEM -> R.string.theme_system
    ThemeMode.LIGHT -> R.string.theme_light
    ThemeMode.DARK -> R.string.theme_dark
}
val NativeScene.labelRes: Int get() = when (this) {
    NativeScene.FADE -> R.string.fade
    NativeScene.FADE_FAST -> R.string.fade_fast
}
val IconStyle.labelRes: Int get() = when (this) {
    IconStyle.RED -> R.string.icon_red
    IconStyle.WHITE -> R.string.icon_white
    IconStyle.BURGUNDY -> R.string.icon_burgundy
}
val SkipReason.labelRes: Int get() = when (this) {
    SkipReason.SUMMARY -> R.string.r_summary
    SkipReason.ONGOING -> R.string.r_ongoing
    SkipReason.UNMONITORED -> R.string.r_unmonitored
    SkipReason.OFF -> R.string.r_off
    SkipReason.DISABLED -> R.string.r_disabled
    SkipReason.IDLE -> R.string.r_idle
}

/** Built-in pattern names are stored in English; show them translated unless the user renamed them. */
private val BUILTIN_NAMES = mapOf(
    "Blink ×3" to R.string.pat_blink3, "Blink fast" to R.string.pat_blinkfast, "Strobe" to R.string.t_strobe,
    "Steps ramp" to R.string.pat_ramp, "Fade" to R.string.fade, "Fade fast" to R.string.fade_fast
)

fun Resources.patternName(name: String): String = BUILTIN_NAMES[name]?.let(::getString) ?: name

private fun Resources.number(value: Double, digits: Int): String =
    NumberFormat.getNumberInstance(configuration.locales[0]).apply { maximumFractionDigits = digits }.format(value)

/** "0,5 s", "2 с", "0.25 秒" … in the app language. */
fun Resources.secs(ms: Int): String = getString(R.string.unit_s, number(ms / 1000.0, 2))
fun Resources.millis(ms: Int): String = getString(R.string.unit_ms, ms)

fun Resources.channelName(id: String?): String = if (id.isNullOrBlank()) getString(R.string.no_channel) else prettyChannel(id)

fun Resources.summary(p: PatternDef): String = when (p.type) {
    PatternType.BLINK -> getString(R.string.sum_blink, p.blinkCount, secs(p.blinkOnMs), secs(p.blinkGapMs))
    PatternType.STROBE -> getString(R.string.sum_strobe, secs(p.strobeDurationMs), number(1000.0 / (p.strobeOnMs + p.strobeOffMs), 1))
    PatternType.STEPS -> getQuantityString(R.plurals.steps, p.steps.size, p.steps.size) +
        if (p.mirror) " · " + getString(R.string.mirrored) else ""
    PatternType.NATIVE -> getString((NativeScene.of(p.nativeStyle) ?: NativeScene.FADE).labelRes) + " · " + secs(p.nativeMs)
} + if (p.repeat > 1) " · ×${p.repeat}" else ""

@Composable
fun res(): Resources = LocalContext.current.resources

/** App labels with "Phone" in the current app language. */
@Composable
fun rememberLabels(vm: MainViewModel): Map<String, String> {
    val raw by vm.labels.collectAsStateWithLifecycle()
    val phone = stringResource(R.string.phone)
    return remember(raw, phone) { raw + (PHONE_PKG to phone) }
}

/** Per-app language (Android 13+). Empty tag = follow the system. */
object AppLanguage {
    private fun manager(context: Context) = runCatching { context.getSystemService(LocaleManager::class.java) }.getOrNull()

    private fun norm(tag: String) = Locale.forLanguageTag(tag).toLanguageTag()

    fun current(context: Context): String? = runCatching {
        manager(context)?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.toLanguageTag()
    }.getOrNull()?.let { cur -> APP_LANGUAGES.firstOrNull { norm(it) == norm(cur) } ?: cur }

    fun set(context: Context, tag: String?) {
        runCatching {
            manager(context)?.applicationLocales = if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
    }

    /** Name of a language in that language, e.g. "Polski", "Українська", "日本語". */
    fun nativeName(tag: String): String {
        val l = Locale.forLanguageTag(tag)
        return l.getDisplayName(l).replaceFirstChar { it.titlecase(l) }
    }

    fun sorted(): List<String> {
        val collator = Collator.getInstance(Locale.ROOT)
        return APP_LANGUAGES.sortedWith { a, b -> collator.compare(nativeName(a), nativeName(b)) }
    }
}
