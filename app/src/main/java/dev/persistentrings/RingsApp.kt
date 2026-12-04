package dev.persistentrings

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** An installed package holding the HyperOS lights permission; preferred: phone, in-call UI, System UI. */
internal fun findLightsPermissionHolder(app: Application): String? = runCatching {
    val holders = app.packageManager.getPackagesHoldingPermissions(arrayOf(HyperOsHardware.LIGHTS_PERMISSION), 0).map { it.packageName }
    val preferred = listOf("com.android.phone", "com.android.incallui", "com.android.systemui", "com.android.settings", "com.android.deskclock")
    preferred.firstOrNull { it in holders } ?: holders.firstOrNull()
}.getOrNull()

class RingsApp : Application() {
    lateinit var runtime: RingsRuntime
        private set
    override fun onCreate() { super.onCreate(); runtime = RingsRuntime(this) }
}

private data class ReminderPrerequisites(
    val selected: SelectedNotifications,
    val connected: Boolean,
    val access: Boolean,
    val bridge: BridgeStatus
) {
    val settings get() = selected.settings
    val active get() = selected.active
    val armed: Boolean get() = settings.enabled && active && connected && access &&
        settings.verifiedFirmware == Build.FINGERPRINT && bridge.authorized
}

/** A one-shot test of a pattern (a saved one or an unsaved editor draft). */
private data class ManualTest(val pattern: PatternDef?, val breath: BreathTest? = null, val serial: Long = System.nanoTime())

/** Speed experiment: ask the LED driver to blink/breathe by itself with the given on/off times. */
data class BreathTest(val style: Int, val flashMode: Int, val onMs: Int, val offMs: Int, val holdMs: Int = 6_000)

private data class RunRequest(
    val prerequisites: ReminderPrerequisites,
    val foreground: Boolean,
    val orientationAllowed: Boolean,
    val test: ManualTest?,
    val retry: Int
)

class RingsRuntime(private val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store = SettingsStore(app)
    val settings = store.settings.stateIn(scope, SharingStarted.Eagerly, RingSettings())
    val notices = MutableStateFlow<List<Notice>>(emptyList())
    val connected = MutableStateFlow(false)
    val notificationAccess = MutableStateFlow(hasNotificationAccess())
    val foregroundActive = MutableStateFlow(false)
    internal val orientation = DeviceOrientationMonitor(AndroidOrientationSource(app))
    val hardware = HyperOsHardware().also { it.nativeCallerPkg = findLightsPermissionHolder(app) }
    val bridge = MutableStateFlow(hardware.status())
    /** Status line, resolved on screen so it follows the app language. */
    val message = MutableStateFlow(UiText(R.string.m_ready))
    private fun t(id: Int, vararg args: Any) = UiText(id, args.toList())
    val running = MutableStateFlow(false)
    /** Mirror of the physical ring: true while the last command sent was a light, false after an off. */
    val ringLit = MutableStateFlow(false)
    /** True while a HyperOS built-in scene (e.g. the fading call effect) is playing. */
    val ringNative = MutableStateFlow(false)
    /** SIM call ringing (incoming only), from TelephonyCallback. */
    val telephonyRinging = MutableStateFlow(false)
    val phonePermission = MutableStateFlow(false)
    private var telephonyCallback: TelephonyCallback? = null
    private val manualTest = MutableStateFlow<ManualTest?>(null)
    val testing = manualTest.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)
    val testSent = MutableStateFlow(false)
    private val retry = MutableStateFlow(0)
    // Bound listener controls its foreground notification; no arbitrary background FGS start.
    var listener: RingsListener? = null
    internal val activity = selectedNotifications(settings, notices, telephonyRinging)
        .stateIn(scope, SharingStarted.Eagerly, SelectedNotifications(RingSettings()))
    val count = activity.map { it.count }.stateIn(scope, SharingStarted.Eagerly, 0)
    /** Recent notifications (active + recently removed) with a "lit the ring" flag. Metadata only. */
    val recent = MutableStateFlow<List<RecentEntry>>(emptyList())

    init {
        refreshPhonePermission()
        refreshDialers()
        scope.launch {
            // One-time fixes: Phone monitored out of the box, a separately added dialer merged into it,
            // and the Fade presets added to older libraries.
            store.update { s ->
                (if (s.phoneAutoAdded) s else s.copy(packages = s.packages + PHONE_PKG, phoneAutoAdded = true))
                    .mergeDialers(DIALER_PACKAGES + extraDialers)
                    .withFadePresets()
            }
        }
        scope.launch {
            combine(activity, running, testing) { a, run, test -> a to (run && !test) }.collect { (a, ringActive) ->
                recent.value = updateRecent(recent.value, a.eligible, a.settings, a.litKeys, ringActive)
            }
        }
        val prerequisites = combine(activity, connected, notificationAccess, bridge) { selected, bound, access, bridgeStatus ->
            ReminderPrerequisites(selected, bound, access, bridgeStatus)
        }
        scope.launch {
            // Keep the foreground status while waiting for orientation so Android will deliver
            // continuous sensor events. LED sessions and their wake locks are separate.
            combine(prerequisites, retry) { p, attempt -> if (p.armed) attempt else null }
                .distinctUntilChanged().collectLatest { attempt ->
                    if (attempt == null) return@collectLatest
                    val service = listener ?: return@collectLatest
                    if (!hasNotificationAccess()) {
                        refreshNotificationAccess()
                        return@collectLatest
                    }
                    try {
                        service.beginForeground()
                        foregroundActive.value = true
                        awaitCancellation()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        message.value = t(R.string.m_service_failed, error.message ?: error.javaClass.simpleName)
                    } finally {
                        foregroundActive.value = false
                        service.endForeground()
                    }
                }
        }
        scope.launch {
            orientation.track(combine(activity, foregroundActive) { selected, foreground ->
                selected.needsOrientation(foreground)
            })
        }
        scope.launch {
            combine(prerequisites, foregroundActive, orientation.state, manualTest, retry) { p, foreground, position, test, attempt ->
                RunRequest(p, foreground, test != null || p.settings.allowsOrientation(position), test, attempt)
            }
                .distinctUntilChanged().collectLatest { request ->
                    val p = request.prerequisites
                    val s = p.settings
                    val isTest = request.test != null
                    if (!isTest && !p.armed) {
                        if (!testSent.value) message.value = when {
                            !s.enabled -> t(R.string.m_off)
                            !p.access -> t(R.string.m_access)
                            !p.connected -> t(R.string.m_listener)
                            s.verifiedFirmware != Build.FINGERPRINT -> t(R.string.m_test_once)
                            p.active && !p.bridge.authorized -> t(R.string.m_light_down)
                            else -> t(R.string.m_nothing)
                        }
                        return@collectLatest
                    }
                    if (!p.bridge.authorized) {
                        message.value = t(R.string.m_light_down)
                        manualTest.value = null
                        return@collectLatest
                    }
                    if (!isTest && !request.foreground) return@collectLatest
                    if (!request.orientationAllowed) {
                        message.value = t(R.string.m_face_down)
                        return@collectLatest
                    }
                    if (!isTest && !hasNotificationAccess()) {
                        refreshNotificationAccess()
                        return@collectLatest
                    }
                    var wake: PowerManager.WakeLock? = null
                    try {
                        if (s.preciseTiming || isTest) {
                            wake = requireNotNull(app.getSystemService(PowerManager::class.java))
                                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RingReminder:active")
                                .apply { setReferenceCounted(false); acquire(120_000) }
                        }
                        running.value = true
                        val ringing = !isTest && p.selected.isRinging
                        message.value = when {
                            isTest -> t(R.string.m_testing)
                            ringing -> t(R.string.m_call)
                            else -> t(R.string.m_blinking)
                        }
                        // Renew a bounded wake lock only when an actual LED command is sent, and mirror the ring.
                        val wrapped = object : RingHardware {
                            override suspend fun write(command: LightCommand) {
                                wake?.acquire(120_000)
                                hardware.write(command)
                                ringLit.value = command.color != 0
                                ringNative.value = false
                            }
                            override suspend fun native(style: Int, start: Boolean) {
                                wake?.acquire(120_000)
                                hardware.native(style, start)
                                ringNative.value = start
                                ringLit.value = start
                            }
                        }
                        val breath = request.test?.breath
                        if (breath != null) {
                            try {
                                wrapped.write(LightCommand(0, onMs = 500))
                                delay(BlinkEngine.SETTLE_MS)
                                hardware.write(LightCommand(s.color, onMs = breath.onMs, styleType = breath.style, flashMode = breath.flashMode, offMs = breath.offMs))
                                ringLit.value = true; ringNative.value = true
                                delay(breath.holdMs.toLong())
                            } finally {
                                withContext(NonCancellable) { runCatching { hardware.stopAll(breath.style) } }
                            }
                        } else {
                            val slots = if (isTest) listOf(request.test?.pattern ?: s.patternFor("", EventKind.MESSAGE) ?: s.patterns.first())
                                else p.selected.slots
                            BlinkEngine(wrapped).run(s, slots, oneShot = isTest, continuous = ringing)
                        }
                        if (isTest) {
                            testSent.value = true
                            message.value = t(R.string.m_test_sent)
                        }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (e: Exception) {
                        message.value = t(R.string.m_stopped, e.message ?: e.javaClass.simpleName)
                    } finally {
                        ringLit.value = false
                        ringNative.value = false
                        wake?.let { if (it.isHeld) it.release() }
                        running.value = false
                        // A settings change cancels this test before its replacement starts.
                        if (isTest && currentCoroutineContext().isActive) manualTest.value = null
                    }
                }
        }
    }

    private fun hasNotificationAccess(): Boolean =
        app.getSystemService(NotificationManager::class.java)
            ?.isNotificationListenerAccessGranted(ComponentName(app, RingsListener::class.java)) == true

    fun refreshNotificationAccess() { notificationAccess.value = hasNotificationAccess() }
    fun refreshBridge() { bridge.value = hardware.status() }
    fun recheckLightService() {
        refreshBridge()
        message.value = t(if (bridge.value.authorized) R.string.m_light_ok else R.string.m_light_details)
    }

    /** Registers the SIM call-state listener once READ_PHONE_STATE is granted. RINGING is reported only for incoming calls. */
    fun refreshPhonePermission() {
        val granted = app.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        phonePermission.value = granted
        if (!granted || telephonyCallback != null) return
        runCatching {
            val tm = requireNotNull(app.getSystemService(TelephonyManager::class.java))
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    telephonyRinging.value = state == TelephonyManager.CALL_STATE_RINGING
                }
            }
            tm.registerTelephonyCallback(app.mainExecutor, cb)
            telephonyCallback = cb
        }.onFailure { message.value = t(R.string.m_call_detect, it.message ?: "") }
    }

    /** Default and system dialer packages count as "Phone". */
    fun refreshDialers() {
        runCatching {
            val tm = app.getSystemService(TelecomManager::class.java)
            extraDialers = setOfNotNull(tm?.defaultDialerPackage, tm?.systemDialerPackage)
        }
    }

    fun change(transform: (RingSettings) -> RingSettings) {
        scope.launch { runCatching { store.update(transform) }.onFailure { message.value = t(R.string.m_save_failed, it.message ?: "") } }
    }
    fun test() = startTest(ManualTest(null))
    fun testPattern(pattern: PatternDef) = startTest(ManualTest(pattern))
    fun testBreath(test: BreathTest) = startTest(ManualTest(null, breath = test))
    fun stopTest() { manualTest.value = null }

    private fun startTest(test: ManualTest) {
        if (manualTest.value != null) return
        testSent.value = false
        manualTest.value = test
    }
    fun retry() { refreshNotificationAccess(); refreshBridge(); refreshPhonePermission(); refreshDialers(); retry.value++ }
}
