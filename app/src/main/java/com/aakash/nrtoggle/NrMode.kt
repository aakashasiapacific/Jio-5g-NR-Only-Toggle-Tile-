package com.aakash.nrtoggle

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.Executors

/** The Jio SIM the toggle acts on. [slot] is 0-based. */
data class JioSim(val subId: Int, val slot: Int, val name: String)

/** Everything the screen and the tile need, read in one go. */
data class NrState(
    val shizukuRunning: Boolean,
    val shizukuAllowed: Boolean,
    val phoneAllowed: Boolean,
    val sim: JioSim?,
    /** Null when it couldn't be read (see [error]) or a step above is missing. */
    val nrOnly: Boolean?,
    val error: String? = null,
) {
    val ready get() = shizukuAllowed && sim != null && nrOnly != null
}

/**
 * Switches the Jio SIM between NR only (5G SA) and 5G/4G/3G/2G auto.
 *
 * Normal apps can't change the network mode, so the calls go to the phone service's
 * internal ITelephony interface through Shizuku, which runs them with ADB (shell) rights.
 */
object NrMode {

    // TelephonyManager.NETWORK_TYPE_BITMASK_*: bit (networkType - 1) for each network type.
    private val NR = 1L shl 19
    private val LTE = (1L shl 12) or (1L shl 18) // LTE, LTE_CA
    private val WCDMA = (1L shl 2) or (1L shl 7) or (1L shl 8) or (1L shl 9) or (1L shl 14) // UMTS, HSDPA, HSUPA, HSPA, HSPAP
    private val GSM = (1L shl 15) or (1L shl 0) or (1L shl 1) // GSM, GPRS, EDGE
    private val AUTO = NR or LTE or WCDMA or GSM

    // TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER, the reason the Settings app uses.
    private const val REASON_USER = 0

    // RILConstants network modes, used before Android 12.
    private const val MODE_NR_ONLY = 23
    private const val MODE_NR_LTE_GSM_WCDMA = 26

    // Reliance Jio: MCC 405, MNC 840 and 854-874.
    private val JIO_MNCS = setOf("840") + (854..874).map { it.toString() }

    private const val ITELEPHONY = "com.android.internal.telephony.ITelephony"

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    init {
        HiddenApiBypass.addHiddenApiExemptions("L")
    }

    /** Runs [work] off the main thread, one job at a time, and hands the result to [done] on it. */
    fun <T> async(work: () -> T, done: (T) -> Unit) {
        worker.execute {
            val result = work()
            main.post { done(result) }
        }
    }

    fun read(context: Context): NrState {
        val running = Shizuku.pingBinder()
        // Shizuku can stop between the two calls; that reads as "not allowed" until it's back.
        val allowed = running &&
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        val phoneAllowed = context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val sim = if (phoneAllowed) runCatching { findJio(context) }.getOrNull() else null
        var error: String? = null
        val nrOnly = if (allowed && sim != null) {
            try {
                isNrOnly(sim.subId)
            } catch (e: Exception) {
                error = describe(e)
                null
            }
        } else {
            null
        }
        return NrState(running, allowed, phoneAllowed, sim, nrOnly, error)
    }

    /** Turns NR only on or off for [sim]. Returns an error message, or null on success. */
    fun set(sim: JioSim, nrOnly: Boolean): String? {
        // Phone makers rename or reshape these internal calls, so try each known one in turn.
        val attempts = buildList<Pair<String, Array<Any>>> {
            if (Build.VERSION.SDK_INT >= 31) {
                add("setAllowedNetworkTypesForReason" to arrayOf<Any>(sim.subId, REASON_USER, if (nrOnly) NR else AUTO))
            }
            add("setAllowedNetworkTypes" to arrayOf<Any>(sim.subId, if (nrOnly) NR else AUTO))
            add("setPreferredNetworkType" to arrayOf<Any>(sim.subId, if (nrOnly) MODE_NR_ONLY else MODE_NR_LTE_GSM_WCDMA))
        }
        var lastError: String? = null
        for ((name, args) in attempts) {
            val result = try {
                call(name, *args)
            } catch (e: NoSuchMethodException) {
                continue
            } catch (e: Exception) {
                lastError = describe(e)
                continue
            }
            if (result == false) {
                lastError = "The phone refused the change"
                continue
            }
            return null
        }
        return lastError ?: ("This phone has none of the known calls. It has: " + networkMethods())
    }

    private fun isNrOnly(subId: Int): Boolean =
        try {
            if (Build.VERSION.SDK_INT < 31) throw NoSuchMethodException()
            val allowed = (call("getAllowedNetworkTypesForReason", subId, REASON_USER) as Number).toLong()
            (allowed and NR) != 0L && (allowed and (LTE or WCDMA or GSM)) == 0L
        } catch (e: NoSuchMethodException) {
            (call("getPreferredNetworkType", subId) as Number).toInt() == MODE_NR_ONLY
        }

    private fun findJio(context: Context): JioSim? {
        val subs = context.getSystemService(SubscriptionManager::class.java)
            .activeSubscriptionInfoList.orEmpty()
        val info = subs.firstOrNull(::isJio) ?: return null
        val name = info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: "Jio"
        return JioSim(info.subscriptionId, info.simSlotIndex, name)
    }

    private fun isJio(info: SubscriptionInfo): Boolean =
        (info.mccString == "405" && info.mncString in JIO_MNCS) ||
            listOf(info.carrierName, info.displayName).any { it?.contains("jio", ignoreCase = true) == true }

    private fun telephonyMethods(): List<Method> {
        val cls = Class.forName(ITELEPHONY)
        // HiddenApiBypass lists methods that plain reflection hides on some phones.
        val bypass = runCatching { HiddenApiBypass.getDeclaredMethods(cls).filterIsInstance<Method>() }
            .getOrDefault(emptyList())
        return (bypass + cls.methods).distinctBy { it.toGenericString() }
    }

    /** The phone's network-mode calls with their parameter types, for the error message. */
    private fun networkMethods(): String = runCatching {
        telephonyMethods()
            .filter { it.name.contains("NetworkType", ignoreCase = true) && it.name.startsWith("set") }
            .joinToString { m -> m.name + m.parameterTypes.joinToString(",", "(", ")") { it.simpleName } }
            .ifEmpty { "nothing" }
    }.getOrElse { it.toString() }

    /**
     * Calls ITelephony.[name] on the phone service, through Shizuku. A method with extra
     * trailing parameters (some phone makers add them) gets default values for them.
     */
    private fun call(name: String, vararg args: Any): Any? {
        val binder = ShizukuBinderWrapper(SystemServiceHelper.getSystemService(Context.TELEPHONY_SERVICE))
        val telephony = Class.forName("$ITELEPHONY\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)
        val candidates = telephonyMethods().filter { it.name == name && it.parameterCount >= args.size }
            .sortedBy { it.parameterCount }
        val method = candidates.firstOrNull { m -> m.parameterTypes.take(args.size).zip(args.toList()).all { (t, a) -> fits(t, a) } }
            ?: throw NoSuchMethodException(name)
        val full = Array<Any?>(method.parameterCount) { i ->
            if (i < args.size) convert(method.parameterTypes[i], args[i]) else defaultFor(method.parameterTypes[i])
        }
        method.isAccessible = true
        return try {
            method.invoke(telephony, *full)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    private fun fits(type: Class<*>, arg: Any): Boolean = when (arg) {
        is Long -> type == Long::class.javaPrimitiveType || type == Int::class.javaPrimitiveType
        is Int -> type == Int::class.javaPrimitiveType || type == Long::class.javaPrimitiveType
        else -> type.isInstance(arg)
    }

    private fun convert(type: Class<*>, arg: Any): Any = when {
        type == Long::class.javaPrimitiveType && arg is Int -> arg.toLong()
        type == Int::class.javaPrimitiveType && arg is Long -> arg.toInt()
        else -> arg
    }

    private fun defaultFor(type: Class<*>): Any? = when (type) {
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Boolean::class.javaPrimitiveType -> false
        String::class.java -> "com.android.shell"
        else -> null
    }

    private fun describe(e: Throwable): String = when (e) {
        is SecurityException -> "Permission denied: ${e.message}"
        else -> e.message ?: e.javaClass.simpleName
    }
}
