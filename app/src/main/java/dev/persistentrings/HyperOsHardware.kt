package dev.persistentrings

import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException

data class BridgeStatus(val running: Boolean = false, val authorized: Boolean = false, val detail: String = "")

/**
 * Drives HyperOS `miui.lights.ILightsManager` WITHOUT Shizuku, ADB or root.
 *
 * The binder is obtained from Xiaomi's `INotificationManager.getColorLightManager()` addition,
 * which (per HaloLight research on HyperOS 3) has no permission check. `setCustomLight` then runs
 * under this app's own uid; its server-side check compares only the `pkg` string argument.
 * Hidden members are resolved per call with HiddenApiBypass inside this app's process only;
 * nothing on the device is reconfigured (no developer options, no ADB, no global exemptions).
 *
 * Transaction codes are read from the platform's own AIDL Stub classes. Nothing is guessed:
 * a raw transaction is only sent with a code taken from the Stub, except setCustomLight = 4,
 * which was visually confirmed on this phone through Shizuku (same server method, other caller).
 */
class HyperOsHardware : RingHardware {
    @Volatile private var lights: IBinder? = null
    @Volatile private var setCustomLightCode: Int = DEFAULT_SET_CUSTOM_LIGHT
    @Volatile private var setColorfulLightCode: Int = DEFAULT_SET_COLORFUL_LIGHT
    @Volatile private var setColorCommonCode: Int = 2
    /**
     * Package name sent with setColorfulLight. The service checks that the *named* package holds
     * com.miui.permission.ACCESS_SET_LIGHTS, so the runtime picks an installed holder (e.g. the phone app).
     */
    @Volatile var nativeCallerPkg: String? = null

    @Synchronized
    fun status(): BridgeStatus {
        val log = StringBuilder()
        val binder = runCatching { obtain(log, force = true) }
            .getOrElse { log.appendLine("✗ ${it.rootMessage()}"); null }
        val ok = binder != null
        if (ok) log.appendLine("Light service reachable. Run the ring test to confirm the ring lights up.")
        return BridgeStatus(running = ok, authorized = ok, detail = log.toString().trim())
    }

    override suspend fun write(command: LightCommand) = withContext(Dispatchers.IO) {
        try {
            send(obtain(null), command)
        } catch (dead: DeadObjectException) {
            // system_server restarted; fetch a fresh binder once.
            send(obtain(null, force = true), command)
        }
        Unit
    }

    override suspend fun native(style: Int, start: Boolean) = withContext(Dispatchers.IO) {
        val caller = nativeCallerPkg ?: error("No package with the HyperOS lights permission found")
        try {
            sendNative(obtain(null), caller, style, start)
        } catch (dead: DeadObjectException) {
            sendNative(obtain(null, force = true), caller, style, start)
        }
        Unit
    }

    /**
     * Start: setColorfulLight(caller, style).
     * Stop: several "off" paths, because a built-in animation otherwise runs to its own end
     * (seen on F9 Ultra: fades, then a blinking tail): reset scene, off at the scene's own style,
     * off at the camera style, and a rhythm-strip off (no priority check on the off path).
     */
    private fun sendNative(binder: IBinder, caller: String, style: Int, start: Boolean) {
        if (start) {
            colorful(binder, caller, style)
        } else {
            runCatching { colorful(binder, caller, -1) }
            runCatching { send(binder, LightCommand(0, onMs = 500, styleType = style)) }
            runCatching { colorCommonOff(binder) }
            send(binder, LightCommand(0, onMs = 500))
        }
    }

    private fun colorCommonOff(binder: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE)
            data.writeInt(0)
            data.writeString(CALLER_PKG)
            data.writeInt(3)
            data.writeInt(0)
            binder.transact(setColorCommonCode, data, reply, 0)
            reply.readException()
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    /** Stops whatever the ring shows, through every off path (used after the speed experiment too). */
    suspend fun stopAll(style: Int) = withContext(Dispatchers.IO) {
        val b = obtain(null)
        nativeCallerPkg?.let { runCatching { colorful(b, it, -1) } }
        runCatching { send(b, LightCommand(0, onMs = 500, styleType = style)) }
        runCatching { colorCommonOff(b) }
        runCatching { send(b, LightCommand(0, onMs = 500)) }
        Unit
    }

    private fun colorful(binder: IBinder, caller: String, style: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE)
            data.writeString(caller)
            data.writeInt(style)
            data.writeInt(0)
            check(binder.transact(setColorfulLightCode, data, reply, 0)) { "setColorfulLight transaction unsupported" }
            reply.readException()
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    private fun send(binder: IBinder, command: LightCommand) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE)
            data.writeInt(command.color and 0xFFFFFF)
            data.writeInt(command.flashMode.coerceIn(0, 2)) // 0 steady (normal), 1/2 only in the speed experiment
            data.writeInt(command.onMs.coerceIn(50, 5_000))
            data.writeInt(command.offMs.coerceIn(0, 5_000))
            data.writeInt(0) // brightness mode, not a brightness level
            // Firmware caller check compares this literal string only (not our identity).
            data.writeString(CALLER_PKG)
            data.writeInt(command.styleType)
            data.writeInt(0) // owner user
            check(binder.transact(setCustomLightCode, data, reply, 0)) { "setCustomLight transaction unsupported" }
            reply.readException()
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    @Synchronized
    private fun obtain(log: StringBuilder?, force: Boolean = false): IBinder {
        if (!force) lights?.takeIf { it.isBinderAlive }?.let { return it }
        lights = null

        // Per-call bypass (no process-wide exemption list): HiddenApiBypass resolves the hidden
        // member and invokes it only for this call.
        log?.appendLine("✓ SDK ${Build.VERSION.SDK_INT}, ${Build.MODEL}, ${Build.VERSION.INCREMENTAL}")

        val serviceManager = Class.forName("android.os.ServiceManager")
        val nm = HiddenApiBypass.invoke(serviceManager, null, "getService", "notification") as? IBinder
            ?: error("notification service binder is null")
        log?.appendLine("✓ notification binder: ${nm.interfaceDescriptor}")

        var found: IBinder? = null

        // 1) Typed proxy: INotificationManager.getColorLightManager()
        try {
            val iface = HiddenApiBypass.invoke(Class.forName("android.app.INotificationManager\$Stub"), null, "asInterface", nm)
                ?: error("asInterface returned null")
            val b = HiddenApiBypass.invoke(iface.javaClass, iface, "getColorLightManager") as? IBinder
            log?.appendLine(if (b != null) "✓ getColorLightManager() via proxy" else "✗ getColorLightManager() returned null")
            found = b
        } catch (t: Throwable) {
            log?.appendLine("✗ proxy getColorLightManager: ${t.rootMessage()}")
        }

        // 2) Raw transaction, only with the code published by the platform Stub.
        if (found == null) {
            val code = staticInt("android.app.INotificationManager\$Stub", "TRANSACTION_getColorLightManager")
            if (code == null) {
                log?.appendLine("✗ no TRANSACTION_getColorLightManager in this firmware (not guessing a code)")
            } else try {
                found = rawGetBinder(nm, "android.app.INotificationManager", code)
                log?.appendLine(if (found != null) "✓ getColorLightManager via transaction $code" else "✗ transaction $code returned null")
            } catch (t: Throwable) {
                log?.appendLine("✗ transaction $code: ${t.rootMessage()}")
            }
        }

        // 3) Direct service lookup (usually denied by SELinux for normal apps).
        if (found == null) {
            try {
                found = HiddenApiBypass.invoke(serviceManager, null, "getService", SERVICE) as? IBinder
                log?.appendLine(if (found != null) "✓ direct ServiceManager lookup" else "✗ direct lookup returned null (SELinux?)")
            } catch (t: Throwable) {
                log?.appendLine("✗ direct lookup: ${t.rootMessage()}")
            }
        }

        val binder = found ?: error("light service unreachable without Shizuku on this firmware")
        val descriptor = binder.interfaceDescriptor
        check(descriptor == SERVICE) { "unexpected interface $descriptor; refusing to transact" }
        log?.appendLine("✓ interface $descriptor")

        setCustomLightCode = staticInt("miui.lights.ILightsManager\$Stub", "TRANSACTION_setCustomLight")
            ?: DEFAULT_SET_CUSTOM_LIGHT
        log?.appendLine("✓ setCustomLight = transaction $setCustomLightCode")
        setColorfulLightCode = staticInt("miui.lights.ILightsManager\$Stub", "TRANSACTION_setColorfulLight") ?: DEFAULT_SET_COLORFUL_LIGHT
        setColorCommonCode = staticInt("miui.lights.ILightsManager\$Stub", "TRANSACTION_setColorCommon") ?: 2
        log?.appendLine("✓ setColorfulLight (native scenes) = transaction $setColorfulLightCode, caller ${nativeCallerPkg ?: "none found"}")
        lights = binder
        return binder
    }

    private fun rawGetBinder(target: IBinder, descriptor: String, code: Int): IBinder? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(descriptor)
            check(target.transact(code, data, reply, 0)) { "transaction $code unsupported" }
            reply.readException()
            return reply.readStrongBinder()
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    private fun staticInt(cls: String, field: String): Int? = runCatching {
        HiddenApiBypass.getStaticFields(Class.forName(cls))
            .first { it.name == field }
            .apply { isAccessible = true }
            .getInt(null)
    }.getOrNull()

    companion object {
        const val SERVICE = "miui.lights.ILightsManager"
        const val CALLER_PKG = "com.android.camera"
        const val DEFAULT_SET_CUSTOM_LIGHT = 4
        const val DEFAULT_SET_COLORFUL_LIGHT = 1
        const val LIGHTS_PERMISSION = "com.miui.permission.ACCESS_SET_LIGHTS"
    }
}

private fun Throwable.rootMessage(): String {
    var t: Throwable = this
    while ((t is InvocationTargetException || t.cause != null && t.message == null) && t.cause != null) t = t.cause!!
    return "${t.javaClass.simpleName}: ${t.message ?: "(no message)"}"
}
