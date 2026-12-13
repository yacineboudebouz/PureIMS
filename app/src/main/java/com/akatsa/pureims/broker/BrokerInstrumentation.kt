package com.akatsa.pureims.broker

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.util.Log
import com.akatsa.pureims.data.SettingsRepository
import com.akatsa.pureims.domain.BrokerContract
import com.akatsa.pureims.system.NotificationController
import com.akatsa.pureims.telephony.PrivilegedCarrierConfigurator
import com.akatsa.pureims.telephony.SubscriptionSlot
import com.akatsa.pureims.telephony.TelephonyReflection
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Privileged runner launched over ADB with `am instrument`.
 *
 * It adopts the shell permission identity via [UiAutomation], then applies (or clears) the
 * carrier-config overrides for the requested slot and resets IMS so the new config takes
 * effect immediately. On Android < 14 the run is detached (the instrumentation kills the app
 * process), so the result is reported with a notification instead of returning to the UI.
 */
class BrokerInstrumentation : Instrumentation() {

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        val clear = arguments?.getString(BrokerContract.ARG_CLEAR).toBoolean()
        val slot = arguments?.getString(BrokerContract.ARG_SLOT)?.toIntOrNull() ?: 0
        val notify = arguments?.getString(BrokerContract.ARG_NOTIFY).toBoolean()
        Log.d(TAG, "Broker starting (clear=$clear, slot=$slot, notify=$notify)")

        Thread {
            try {
                runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
                    .onFailure { Log.e(TAG, "HiddenApiBypass exemptions failed", it) }

                val uiAutomation = connectUiAutomation()
                val adopted = runCatching { uiAutomation?.adoptShellPermissionIdentity() }
                if (adopted.isFailure || uiAutomation == null) {
                    Log.e(TAG, "Could not adopt shell permission identity", adopted.exceptionOrNull())
                }
                try {
                    val acted = patch(clear, slot)
                    if (notify) reportResult(clear, acted)
                } finally {
                    runCatching { uiAutomation?.dropShellPermissionIdentity() }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Broker patch failed", e)
            } finally {
                finish(Activity.RESULT_OK, Bundle())
            }
        }.start()
    }

    override fun finish(resultCode: Int, results: Bundle?) {
        runCatching { super.finish(resultCode, results) }
            .onFailure { Log.w(TAG, "Instrumentation.finish() ignored safely", it) }
    }

    private fun connectUiAutomation(): android.app.UiAutomation? {
        repeat(UI_AUTOMATION_RETRIES) {
            runCatching { uiAutomation }
                .onSuccess { automation -> if (automation != null) return automation }
                .onFailure { Log.w(TAG, "UiAutomation connect failed, retrying", it) }
            runCatching { Thread.sleep(UI_AUTOMATION_RETRY_DELAY_MS) }
        }
        return null
    }

    /** Applies or clears overrides for the target slot(s), then resets IMS on each. */
    private fun patch(clear: Boolean, slot: Int): List<SubscriptionSlot> {
        val settings = SettingsRepository(context)
        val configurator = PrivilegedCarrierConfigurator(context)
        val targetSlots =
            if (slot == BrokerContract.SLOT_ALL_BOOT) settings.bootSlots() else setOf(slot)
        val subs = configurator.activeSubscriptions().filter { it.slot in targetSlots }
        Log.d(TAG, "Acting on ${subs.size} SIM(s) in slots $targetSlots")

        for (sub in subs) {
            if (clear) {
                configurator.clearOverrides(sub.subId)
            } else {
                configurator.applyOverrides(sub.subId, settings.readConfig(sub.slot).toCarrierOverrides())
            }
            configurator.resetIms(sub.slot)
        }
        return subs
    }

    private fun reportResult(clear: Boolean, subs: List<SubscriptionSlot>) {
        val notifications = NotificationController(context)
        var registered = subs.associate { it.slot to TelephonyReflection.isImsRegistered(it.subId) }
        val deadline = System.currentTimeMillis() + IMS_SETTLE_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            registered = subs.associate { it.slot to TelephonyReflection.isImsRegistered(it.subId) }
            if (registered.isNotEmpty() && registered.values.all { it != clear }) break
            runCatching { Thread.sleep(IMS_POLL_INTERVAL_MS) }
        }
        runCatching { notifications.showApplyResult(clear, subs, registered) }
            .onFailure { Log.e(TAG, "Failed to post result notification", it) }
    }

    private companion object {
        const val TAG = "PureIMS-Broker"
        const val UI_AUTOMATION_RETRIES = 5
        const val UI_AUTOMATION_RETRY_DELAY_MS = 500L
        const val IMS_SETTLE_TIMEOUT_MS = 30_000L
        const val IMS_POLL_INTERVAL_MS = 1_000L
    }
}
