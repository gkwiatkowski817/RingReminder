package dev.persistentrings.shots

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.persistentrings.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the real screens with demo state for visual review (not an assertion test). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h1500dp-xxhdpi")
abstract class ScreensBase(private val theme: ThemeMode, private val tag: String) {
    @get:Rule val rule = createEmptyComposeRule()

    private fun install(pkg: String, label: String) {
        val app = ApplicationProvider.getApplicationContext<RingsApp>()
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; enabled = true }
        })
    }

    private fun seed() {
        install("com.whatsapp", "WhatsApp"); install("org.thoughtcrime.securesms", "Signal"); install("com.google.android.apps.messaging", "Messages")
        val r = ApplicationProvider.getApplicationContext<RingsApp>().runtime
        r.change {
            it.copy(enabled = true, verifiedFirmware = Build.FINGERPRINT, theme = theme, intervalSeconds = 60,
                packages = setOf(PHONE_PKG, "com.whatsapp", "org.thoughtcrime.securesms"),
                patterns = it.patterns + PatternDef("p1", "Heartbeat", PatternType.STEPS, steps = listOf(Step(150, 150), Step(400, 1000)), repeat = 2),
                assignments = mapOf(("org.thoughtcrime.securesms" to EventKind.MESSAGE) to "p1"))
        }
        val now = System.currentTimeMillis()
        r.notices.value = listOf(
            Notice("1", "com.whatsapp", false, false, now - 600_000, EventKind.MESSAGE, "msg", "individual"),
            Notice("2", "com.android.incallui", false, false, now - 120_000, EventKind.MISSED_CALL, "missed_call", "missed_calls"),
            Notice("3", "com.whatsapp", false, false, now - 60_000, EventKind.MESSAGE, "msg", "group_chat_defaults_4"),
            Notice("4", "com.spotify.music", false, true, now - 30_000, null, "transport", "playback"))
        r.running.value = true
        r.ringLit.value = true
        Thread.sleep(300)
    }

    private fun t(id: Int) = ApplicationProvider.getApplicationContext<RingsApp>().getString(id)

    @Test fun screens() {
        seed()
        ActivityScenario.launch(MainActivity::class.java)
        rule.waitForIdle(); Thread.sleep(500); rule.waitForIdle()
        rule.onNodeWithText(t(R.string.appearance)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(t(R.string.recent)).performClick(); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$tag-1-home.png")
        rule.onNodeWithText(t(R.string.recent)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(t(R.string.appearance)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(t(R.string.setup)).performClick(); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$tag-5-setup.png")
        rule.onNodeWithText(t(R.string.setup)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(t(R.string.recent)).performClick(); rule.waitForIdle()
        rule.onAllNodesWithText("Group chat defaults", substring = true)[0].performClick(); rule.waitForIdle(); Thread.sleep(400); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$tag-4-type-rule.png")
        rule.onNodeWithText(t(R.string.tab_home)).performClick(); rule.waitForIdle()
        rule.onNodeWithText(t(R.string.tab_apps)).performClick(); rule.waitForIdle()
        rule.onNodeWithText("WhatsApp").performClick(); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$tag-2-apps.png")
        rule.onNodeWithText(t(R.string.tab_patterns)).performClick(); rule.waitForIdle()
        rule.onNodeWithText("Heartbeat").performClick(); rule.waitForIdle()
        rule.onRoot().captureRoboImage("$tag-3-patterns.png")
    }
}

class LightScreens : ScreensBase(ThemeMode.LIGHT, "light")
class DarkScreens : ScreensBase(ThemeMode.DARK, "dark")

@Config(qualifiers = "pl-w400dp-h1500dp-xxhdpi") class PolishScreens : ScreensBase(ThemeMode.DARK, "pl")
@Config(qualifiers = "de-w400dp-h1500dp-xxhdpi") class GermanScreens : ScreensBase(ThemeMode.LIGHT, "de")
@Config(qualifiers = "uk-w400dp-h1500dp-xxhdpi") class UkrainianScreens : ScreensBase(ThemeMode.DARK, "uk")
@Config(qualifiers = "hu-w400dp-h1500dp-xxhdpi") class HungarianScreens : ScreensBase(ThemeMode.LIGHT, "hu")
@Config(qualifiers = "ja-w400dp-h1500dp-xxhdpi") class JapaneseScreens : ScreensBase(ThemeMode.DARK, "ja")
@Config(qualifiers = "b+sr+Latn-w400dp-h1500dp-xxhdpi") class SerbianLatinScreens : ScreensBase(ThemeMode.LIGHT, "sr-Latn")
@Config(qualifiers = "ar-ldrtl-w400dp-h1500dp-xxhdpi") class ArabicScreens : ScreensBase(ThemeMode.DARK, "ar")
@Config(qualifiers = "ta-w400dp-h1500dp-xxhdpi") class TamilScreens : ScreensBase(ThemeMode.LIGHT, "ta")
@Config(qualifiers = "th-w400dp-h1500dp-xxhdpi") class ThaiScreens : ScreensBase(ThemeMode.DARK, "th")
@Config(qualifiers = "b+fil-w400dp-h1500dp-xxhdpi") class FilipinoScreens : ScreensBase(ThemeMode.LIGHT, "fil")
