package com.akatsa.pureims.telephony

import com.akatsa.pureims.domain.BrokerContract
import com.akatsa.pureims.domain.Feature

/**
 * Minimal `app_process` entry point launched over ADB to read IMS state with shell privileges:
 *
 * ```
 * CLASSPATH=/data/app/.../base.apk app_process /system/bin com.akatsa.pureims.telephony.ImsQueryTool
 * ```
 *
 * Runs in a bare JVM (no Android `Context`), so it relies only on the context-free
 * [TelephonyReflection] and reports results on stdout using [BrokerContract]. Using
 * `app_process` (instead of a second instrumentation run) keeps status polling from
 * killing/restarting the UI process on Android < 14.
 */
object ImsQueryTool {

    @JvmStatic
    fun main(@Suppress("UNUSED_PARAMETER") args: Array<String>) {
        for (slot in 0 until TelephonyReflection.slotCount()) {
            // Only emit lines for slots that actually hold a SIM.
            val subId = TelephonyReflection.subIdForSlot(slot) ?: continue
            println(BrokerContract.encodeIms(slot, TelephonyReflection.isImsRegistered(subId)))

            val features = Feature.displayed
            val effective =
                TelephonyReflection.readFeatureConfig(subId, features.map { it.effectiveKey })
            features.forEach { feature ->
                println(
                    BrokerContract.encodeFeature(
                        slot,
                        feature,
                        effective[feature.effectiveKey] == true,
                    )
                )
            }
        }
        System.out.flush()
    }
}
