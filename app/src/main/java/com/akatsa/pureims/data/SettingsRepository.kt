package com.akatsa.pureims.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import com.akatsa.pureims.domain.CfgValue
import com.akatsa.pureims.domain.Feature
import com.akatsa.pureims.domain.IntChoice
import com.akatsa.pureims.domain.Override
import com.akatsa.pureims.domain.SlotConfig

/**
 * Single source of truth for the persisted per-slot configuration.
 *
 * The on-disk format (keys like `volte_slot_0`) is read by the ADB broker process at apply
 * time, so key names must stay stable across versions.
 */
class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readConfig(slot: Int): SlotConfig = SlotConfig(
        enabled = Feature.entries.associateWith { prefs.getBoolean(flagKey(it, slot), it.default) },
        values = editableOverrides().associate { (override, default) ->
            override.key to CfgValue.IntVal(
                prefs.getInt(valueKey(override.key, slot), (default as CfgValue.IntVal).v)
            )
        },
    )

    fun setFlag(slot: Int, feature: Feature, value: Boolean) {
        prefs.edit(commit = true) { putBoolean(flagKey(feature, slot), value) }
    }

    fun setIntValue(slot: Int, override: IntChoice, value: Int) {
        prefs.edit(commit = true) { putInt(valueKey(override.key, slot), value) }
    }

    /** Back to first-run defaults; also opts the slot out of apply-on-boot (nothing to re-apply). */
    fun resetToDefaults(slot: Int) {
        prefs.edit(commit = true) {
            Feature.entries.forEach { feature ->
                putBoolean(flagKey(feature, slot), feature.default)
            }
            editableOverrides().forEach { (override, default) ->
                putInt(valueKey(override.key, slot), (default as CfgValue.IntVal).v)
            }
            putStringSet(KEY_BOOT_SLOTS, encodeSlots(bootSlots() - slot))
        }
    }

    /** Slots the user opted to re-apply automatically after a reboot. */
    fun bootSlots(): Set<Int> =
        prefs.getStringSet(KEY_BOOT_SLOTS, emptySet()).orEmpty()
            .mapNotNull(String::toIntOrNull).toSet()

    fun setApplyOnBoot(slot: Int, enabled: Boolean) {
        val updated = if (enabled) bootSlots() + slot else bootSlots() - slot
        prefs.edit(commit = true) { putStringSet(KEY_BOOT_SLOTS, encodeSlots(updated)) }
    }

    fun markBootApplyFired() {
        prefs.edit(commit = true) { putLong(KEY_BOOT_FIRED_AT, SystemClock.elapsedRealtime()) }
    }

    /**
     * Whether the boot re-apply was already dispatched during the *current* boot. On Android < 14
     * the detached broker force-stops the process, so this prevents a re-fire loop. Elapsed
     * realtime resets on reboot, so a marker from a previous boot reads as "not fired".
     */
    fun bootApplyAlreadyFired(): Boolean {
        val firedAt = prefs.getLong(KEY_BOOT_FIRED_AT, -1L)
        return firedAt in 0..SystemClock.elapsedRealtime()
    }

    private fun editableOverrides(): List<Pair<Override, CfgValue>> =
        Feature.entries.flatMap { it.overrides }
            .mapNotNull { override -> override.editableDefault?.let { override to it } }

    private fun flagKey(feature: Feature, slot: Int) = "${feature.key}_slot_$slot"

    private fun valueKey(key: String, slot: Int) = "${key}_slot_$slot"

    private fun encodeSlots(slots: Set<Int>): Set<String> = slots.map(Int::toString).toSet()

    companion object {
        private const val PREFS_NAME = "ims_settings"
        private const val KEY_BOOT_SLOTS = "apply_on_boot_slots"
        private const val KEY_BOOT_FIRED_AT = "boot_apply_fired_at"
    }
}
