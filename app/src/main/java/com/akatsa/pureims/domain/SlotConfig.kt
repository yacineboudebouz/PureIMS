package com.akatsa.pureims.domain

import android.os.PersistableBundle

/**
 * The desired configuration for one SIM slot: a toggle per [Feature] plus any user-selectable
 * integer override values (keyed by carrier-config key).
 */
data class SlotConfig(
    val enabled: Map<Feature, Boolean>,
    val values: Map<String, CfgValue>,
) {
    operator fun get(feature: Feature): Boolean = enabled[feature] ?: feature.default

    fun intValue(override: IntChoice): Int =
        (values[override.key] as? CfgValue.IntVal)?.v ?: override.default

    /** Projects this config onto a CarrierConfigManager bundle. */
    fun toCarrierOverrides(): PersistableBundle = PersistableBundle().apply {
        for (feature in Feature.entries) {
            val on = this@SlotConfig[feature]
            for (override in feature.overrides) {
                override.value(on, values[override.key]).putInto(this, override.key)
            }
        }
    }
}

/** Live snapshot read back from a SIM: IMS registration + effective carrier config per feature. */
data class SlotQuery(
    val slot: Int,
    val imsRegistered: Boolean,
    val effective: Map<Feature, Boolean>,
)
