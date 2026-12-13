package com.akatsa.pureims.domain

/**
 * Typed contract for the two privileged channels:
 *
 * 1. `am instrument` arguments passed to the ADB broker (`-e clear/-e slot/-e notify`).
 * 2. The stdout protocol of the `app_process` status tool (one fact per line):
 *    ```
 *    IMS:<slot>:<bool>
 *    FEAT:<slot>:<featureKey>:<bool>
 *    ```
 */
object BrokerContract {

    const val ARG_CLEAR = "clear"
    const val ARG_SLOT = "slot"
    const val ARG_NOTIFY = "notify"

    /** Slot argument meaning "every slot the user opted into apply-on-boot". */
    const val SLOT_ALL_BOOT = -1

    private const val IMS_PREFIX = "IMS:"
    private const val FEATURE_PREFIX = "FEAT:"

    fun encodeIms(slot: Int, registered: Boolean): String = "$IMS_PREFIX$slot:$registered"

    fun encodeFeature(slot: Int, feature: Feature, enabled: Boolean): String =
        "$FEATURE_PREFIX$slot:${feature.key}:$enabled"

    /** Aggregates multi-line query [output] into one [SlotQuery] per slot mentioned. */
    fun decodeQuery(output: String): List<SlotQuery> {
        val ims = HashMap<Int, Boolean>()
        val features = HashMap<Int, MutableMap<Feature, Boolean>>()

        for (raw in output.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith(IMS_PREFIX) -> {
                    val parts = line.removePrefix(IMS_PREFIX).split(":")
                    if (parts.size == 2) {
                        val slot = parts[0].toIntOrNull()
                        if (slot != null) ims[slot] = parts[1].toBoolean()
                    }
                }

                line.startsWith(FEATURE_PREFIX) -> {
                    val parts = line.removePrefix(FEATURE_PREFIX).split(":")
                    if (parts.size == 3) {
                        val slot = parts[0].toIntOrNull()
                        val feature = Feature.byKey(parts[1])
                        if (slot != null && feature != null) {
                            features.getOrPut(slot) { mutableMapOf() }[feature] =
                                parts[2].toBoolean()
                        }
                    }
                }
            }
        }

        return (ims.keys + features.keys).toSortedSet().map { slot ->
            SlotQuery(
                slot = slot,
                imsRegistered = ims[slot] == true,
                effective = features[slot]?.toMap() ?: emptyMap(),
            )
        }
    }
}
