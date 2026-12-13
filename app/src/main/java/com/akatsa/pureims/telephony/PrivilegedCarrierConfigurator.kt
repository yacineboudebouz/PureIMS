package com.akatsa.pureims.telephony

import android.content.Context
import android.os.PersistableBundle
import android.telephony.CarrierConfigManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log

/** A SIM subscription paired with its physical slot index. */
data class SubscriptionSlot(val subId: Int, val slot: Int)

/**
 * Context-bound privileged operations that require the shell permission identity adopted by
 * [com.akatsa.pureims.broker.BrokerInstrumentation]: overriding carrier config and resetting IMS.
 *
 * Signature differences between Android versions/OEMs are handled by trying each known variant:
 * - `overrideConfig(subId, bundle)` (older) vs `overrideConfig(subId, bundle, persistent)` (newer)
 * - manager API first, direct `ICarrierConfigLoader` binder call as fallback
 * - `TelephonyManager.resetIms(slot)` vs binder `ITelephony.resetIms`
 */
class PrivilegedCarrierConfigurator(context: Context) {

    private val carrierConfig = context.getSystemService(CarrierConfigManager::class.java)
    private val telephony = context.getSystemService(TelephonyManager::class.java)
    private val subscriptions = context.getSystemService(SubscriptionManager::class.java)

    fun activeSubscriptions(): List<SubscriptionSlot> =
        // Runs under the adopted shell identity in the broker, so READ_PHONE_STATE is held
        // there; still guard the call so a missing permission degrades to "no SIMs" instead
        // of crashing (and to satisfy lint's MissingPermission check).
        try {
            subscriptions?.activeSubscriptionInfoList
                ?.map { SubscriptionSlot(it.subscriptionId, it.simSlotIndex) }
                .orEmpty()
        } catch (e: SecurityException) {
            Log.w(TAG, "No permission to list subscriptions", e)
            emptyList()
        }

    fun applyOverrides(subId: Int, overrides: PersistableBundle): Boolean =
        override(subId, overrides)

    /** Clears all overrides for the subscription, restoring carrier defaults. */
    fun clearOverrides(subId: Int): Boolean = override(subId, null)

    fun resetIms(slot: Int) {
        // Preferred: hidden TelephonyManager.resetIms(phoneId)
        val managerReset = runCatching {
            val method = findMethod(telephony, "resetIms")
            method?.invoke(telephony, slot)
        }.isSuccess

        if (!managerReset) {
            // Fallback: binder-level ITelephony.resetIms
            runCatching {
                val serviceManager = Class.forName("android.os.ServiceManager")
                val binder = serviceManager
                    .getMethod("getService", String::class.java)
                    .invoke(null, "phone") as? android.os.IBinder
                val stub = Class.forName("com.android.internal.telephony.ITelephony\$Stub")
                val iface = stub.getMethod("asInterface", android.os.IBinder::class.java)
                    .invoke(null, binder)
                val clazz = Class.forName("com.android.internal.telephony.ITelephony")
                clazz.getMethod("resetIms", Int::class.javaPrimitiveType).invoke(iface, slot)
            }.onFailure { Log.w(TAG, "Binder resetIms also failed for slot $slot", it) }
        }
    }

    private fun override(subId: Int, overrides: PersistableBundle?): Boolean {
        if (overrideViaManager(subId, overrides)) return true
        if (overrideViaBinder(subId, overrides)) return true
        Log.e(TAG, "All override attempts failed for sub $subId")
        return false
    }

    private fun overrideViaManager(subId: Int, overrides: PersistableBundle?): Boolean {
        val manager = carrierConfig ?: return false
        return runCatching {
            // Newer signature first: overrideConfig(subId, bundle, persistent)
            val threeArg = findMethod(manager, "overrideConfig", 3)
            val twoArg = if (threeArg == null) findMethod(manager, "overrideConfig", 2) else null
            val method = threeArg ?: twoArg ?: return false
            if (method.parameterTypes.size == 3) {
                method.invoke(manager, subId, overrides, true)
            } else {
                method.invoke(manager, subId, overrides)
            }
            true
        }.onFailure { Log.e(TAG, "CarrierConfigManager.overrideConfig failed for sub $subId", it) }
            .getOrDefault(false)
    }

    private fun overrideViaBinder(subId: Int, overrides: PersistableBundle?): Boolean {
        return runCatching {
            val serviceManager = Class.forName("android.os.ServiceManager")
            val binder = serviceManager
                .getMethod("getService", String::class.java)
                .invoke(null, "carrier_config") as? android.os.IBinder ?: return false
            val ifaceName = "com.android.internal.telephony.ICarrierConfigLoader"
            val stub = Class.forName("$ifaceName\$Stub")
            val iface = stub.getMethod("asInterface", android.os.IBinder::class.java)
                .invoke(null, binder)
            val clazz = Class.forName(ifaceName)
            val method = runCatching {
                clazz.getMethod(
                    "overrideConfig",
                    Int::class.javaPrimitiveType,
                    PersistableBundle::class.java,
                    Boolean::class.javaPrimitiveType,
                )
            }.getOrElse {
                clazz.getMethod(
                    "overrideConfig",
                    Int::class.javaPrimitiveType,
                    PersistableBundle::class.java,
                )
            }
            if (method.parameterTypes.size == 3) {
                method.invoke(iface, subId, overrides, true)
            } else {
                method.invoke(iface, subId, overrides)
            }
            true
        }.onFailure { Log.e(TAG, "ICarrierConfigLoader.overrideConfig failed for sub $subId", it) }
            .getOrDefault(false)
    }

    // Finds a (possibly hidden) method by name walking the class hierarchy and interfaces.
    private fun findMethod(target: Any?, name: String, argCount: Int? = null): java.lang.reflect.Method? {
        if (target == null) return null
        var clazz: Class<*>? = target.javaClass
        while (clazz != null) {
            clazz.declaredMethods
                .firstOrNull { it.name == name && (argCount == null || it.parameterCount == argCount) }
                ?.let { return it.apply { isAccessible = true } }
            clazz = clazz.superclass
        }
        for (iface in target.javaClass.interfaces) {
            iface.declaredMethods
                .firstOrNull { it.name == name && (argCount == null || it.parameterCount == argCount) }
                ?.let { return it.apply { isAccessible = true } }
        }
        return null
    }

    private companion object {
        const val TAG = "CarrierConfigurator"
    }
}
