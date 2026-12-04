package dev.persistentrings

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.lsposed.hiddenapibypass.HiddenApiBypass

enum class IconStyle(val alias: String, val title: String, val preview: Int) {
    RED("dev.persistentrings.LauncherRed", "Red on dark", R.drawable.icon_preview_red),
    WHITE("dev.persistentrings.LauncherWhite", "White on burgundy", R.drawable.icon_preview_white),
    BURGUNDY("dev.persistentrings.LauncherBurgundy", "Burgundy on white", R.drawable.icon_preview_burgundy)
}

/** Request to show one app (and optionally one notification type) in the Apps tab. */
data class RuleFocus(val app: String, val channel: String?, val serial: Long = System.nanoTime())

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val focus = MutableStateFlow<RuleFocus?>(null)

    /** Tapping a recent notification: monitor its app, add a rule for its type (channel), then jump there. */
    fun openRuleFor(e: RecentEntry) {
        runtime.change { s ->
            val rules = if (e.channel != null && (e.app to e.channel) !in s.channelRules) {
                val inherit = e.kind?.let { k -> s.patternFor(e.app, k)?.id } ?: s.eventDefaults[EventKind.MESSAGE] ?: OFF_ID
                s.channelRules + ((e.app to e.channel) to inherit)
            } else s.channelRules
            s.copy(packages = s.packages + e.app, channelRules = rules)
        }
        focus.value = RuleFocus(e.app, e.channel)
    }
    fun focusHandled() { focus.value = null }

    val runtime = (app as RingsApp).runtime
    val access = runtime.notificationAccess
    val batteryExempt = MutableStateFlow(false)
    val postNotificationsAllowed = MutableStateFlow(false)
    private val repository = InstalledAppsRepository(app)
    private val installed = MutableStateFlow<List<InstalledApp>>(emptyList())
    val appsLoading = MutableStateFlow(true)
    val appsError = MutableStateFlow(false)
    val observedPackages = runtime.notices.map { snapshot -> snapshot.mapTo(hashSetOf()) { it.pkg } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    internal val apps = combine(installed, observedPackages) { known, observed ->
        appCatalog(known, observed, app.packageName).filter { appFor(it.packageName) != PHONE_PKG }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Package → label, including the "Phone" pseudo-app for SIM calls. */
    val labels = installed.map { list -> list.associate { it.packageName to it.label } + (PHONE_PKG to "Phone") }
        .stateIn(viewModelScope, SharingStarted.Eagerly, mapOf(PHONE_PKG to "Phone"))
    val iconStyle = MutableStateFlow(currentIcon())
    private var appLoad: Job? = null

    val deviceName: String = runCatching {
        HiddenApiBypass.invoke(Class.forName("android.os.SystemProperties"), null, "get", "ro.product.marketname") as String
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}"
    val isF9Ultra: Boolean = deviceName.contains("F9 Ultra", ignoreCase = true) || deviceName.contains("K100 Pro Max", ignoreCase = true)

    suspend fun appIcon(packageName: String) =
        if (packageName == PHONE_PKG) (extraDialers + "com.google.android.dialer").firstNotNullOfOrNull { repository.icon(it) }
        else repository.icon(packageName)

    fun refresh() {
        val app = getApplication<Application>()
        runtime.refreshNotificationAccess()
        runtime.refreshPhonePermission()
        batteryExempt.value = app.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(app.packageName) == true
        postNotificationsAllowed.value = app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        runtime.refreshBridge()
        iconStyle.value = currentIcon()
    }

    fun refreshApps() {
        if (appLoad?.isActive == true) return
        appLoad = viewModelScope.launch {
            appsLoading.value = true
            appsError.value = false
            try {
                installed.value = repository.load()
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                appsError.value = true
            } finally {
                appsLoading.value = false
            }
        }
    }

    private fun currentIcon(): IconStyle {
        val pm = getApplication<Application>().packageManager
        val pkg = getApplication<Application>().packageName
        fun state(s: IconStyle) = runCatching { pm.getComponentEnabledSetting(ComponentName(pkg, s.alias)) }.getOrDefault(0)
        return IconStyle.entries.firstOrNull { state(it) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
            ?: IconStyle.RED // manifest default
    }

    /** Switches the launcher icon by enabling one activity-alias and disabling the others. */
    fun setIcon(style: IconStyle) {
        val app = getApplication<Application>()
        val pm = app.packageManager
        runCatching {
            pm.setComponentEnabledSetting(ComponentName(app.packageName, style.alias),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            IconStyle.entries.filter { it != style }.forEach {
                pm.setComponentEnabledSetting(ComponentName(app.packageName, it.alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
            iconStyle.value = style
        }.onFailure { runtime.message.value = UiText(R.string.m_icon_failed, listOf(it.message ?: "")) }
    }

    fun confirmTest() { runtime.change { it.copy(verifiedFirmware = Build.FINGERPRINT) }; runtime.testSent.value = false }
    fun rejectTest() {
        runtime.change { it.copy(verifiedFirmware = "", enabled = false) }
        runtime.testSent.value = false
        runtime.message.value = UiText(R.string.m_not_confirmed)
    }
}
