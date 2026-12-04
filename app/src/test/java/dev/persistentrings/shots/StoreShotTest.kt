package dev.persistentrings.shots

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.Build
import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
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
import org.robolectric.shadows.ShadowBuild

/**
 * Store screenshots: phone-sized (360×800 dp at 3x = 1080×2400 px), on a phone that reports itself
 * as the POCO F9 Ultra, with notification access and the light service available — i.e. what a
 * set-up user sees. Run with `./gradlew testDebugUnitTest -Proborazzi.record=true`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-w360dp-h800dp-xxhdpi")
abstract class StoreShotBase(private val theme: ThemeMode, private val tag: String) {
    @get:Rule val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<RingsApp>()
    private fun t(id: Int) = app.getString(id)

    private fun install(pkg: String, label: String) {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = pkg
            applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; enabled = true }
        })
    }

    private fun seed() {
        ShadowBuild.setManufacturer("Xiaomi")
        ShadowBuild.setModel("POCO F9 Ultra")
        // Grant what a configured phone has, in the simulated system (the app re-checks these itself).
        shadowOf(app.getSystemService(NotificationManager::class.java))
            .setNotificationListenerAccessGranted(ComponentName(app, RingsListener::class.java), true)
        shadowOf(app).grantPermissions(Manifest.permission.READ_PHONE_STATE, Manifest.permission.POST_NOTIFICATIONS)
        install("com.whatsapp", "WhatsApp"); install("org.thoughtcrime.securesms", "Signal"); install("com.google.android.apps.messaging", "Messages")
        val r = app.runtime
        r.change {
            it.copy(enabled = true, verifiedFirmware = Build.FINGERPRINT, theme = theme, intervalSeconds = 60,
                packages = setOf(PHONE_PKG, "com.whatsapp", "org.thoughtcrime.securesms"),
                assignments = mapOf(("com.whatsapp" to EventKind.MESSAGE) to "ramp"))
        }
        val now = System.currentTimeMillis()
        r.notices.value = listOf(
            Notice("1", "com.whatsapp", false, false, now - 600_000, EventKind.MESSAGE, "msg", "individual"),
            Notice("2", "com.android.incallui", false, false, now - 120_000, EventKind.MISSED_CALL, "missed_call", "missed_calls"))
        Thread.sleep(300)
    }

    /**
     * Everything granted, as on a configured phone. The runtime re-checks some of these
     * asynchronously (the light service does not exist in the simulator), so re-apply until the
     * Home status line shows it. Compose's global snapshot manager is bound to the first test's main
     * looper, so later tests in the same JVM must send snapshot apply notifications themselves.
     */
    private fun ready(checkHome: Boolean = false) {
        val r = app.runtime
        val blinking = UiText(R.string.m_blinking)
        fun apply() {
            r.notificationAccess.value = true
            r.connected.value = true
            r.phonePermission.value = true
            r.bridge.value = BridgeStatus(running = true, authorized = true)
            r.running.value = true
            r.ringLit.value = true
            r.message.value = blinking
        }
        fun settle() = repeat(4) {
            shadowOf(Looper.getMainLooper()).idle()
            Snapshot.sendApplyNotifications()
            rule.waitForIdle(); Thread.sleep(200)
        }
        fun shown(id: Int) = rule.onAllNodesWithText(t(id)).fetchSemanticsNodes().isNotEmpty()
        repeat(12) {
            apply(); settle()
            if (!checkHome || (shown(R.string.m_blinking) && !shown(R.string.m_light_down) && !shown(R.string.m_access))) return
        }
        error("store screenshot state did not settle on screen")
    }

    private var scenario: ActivityScenario<MainActivity>? = null

    @Test fun store() {
        seed()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitForIdle(); Thread.sleep(500); ready(checkHome = true)
        rule.onRoot().captureRoboImage("store-$tag-1-home.png")

        rule.onNodeWithText(t(R.string.tab_apps)).performClick(); ready()
        rule.onNodeWithText("WhatsApp").performClick(); ready()
        rule.onRoot().captureRoboImage("store-$tag-2-apps.png")

        rule.onNodeWithText(t(R.string.tab_patterns)).performClick(); ready()
        rule.onNodeWithText(t(R.string.pat_ramp)).performScrollTo().performClick(); ready()
        rule.onNodeWithText(t(R.string.e_add_step)).performScrollTo(); ready()
        rule.onRoot().captureRoboImage("store-$tag-3-patterns.png")
    }
}

class StoreEnLight : StoreShotBase(ThemeMode.LIGHT, "en-light")
class StoreEnDark : StoreShotBase(ThemeMode.DARK, "en-dark")
@Config(qualifiers = "pl-w360dp-h800dp-xxhdpi") class StorePlLight : StoreShotBase(ThemeMode.LIGHT, "pl-light")
@Config(qualifiers = "pl-w360dp-h800dp-xxhdpi") class StorePlDark : StoreShotBase(ThemeMode.DARK, "pl-dark")
