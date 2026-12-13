package com.akatsa.pureims.domain

/** UI grouping for the feature catalog. */
enum class FeatureCategory { IMS, COSMETIC }

/**
 * The single catalog of every carrier-config feature PureIMS manages.
 *
 * Each entry owns its behavior:
 * - [key]: stable SharedPreferences key prefix (read by the ADB broker at apply time — never rename)
 * - [default]: value on first run / after a reset
 * - [userFacing]: whether a toggle is shown (hidden features are still applied with their default)
 * - [overrides]: the CarrierConfigManager keys this feature drives
 * - [exclusiveGroup]: features sharing a group are mutually exclusive
 */
enum class Feature(
    val key: String,
    val title: String,
    val description: String,
    val default: Boolean,
    val userFacing: Boolean,
    val overrides: List<Override>,
    val category: FeatureCategory = FeatureCategory.IMS,
    val exclusiveGroup: String? = null,
) {
    VOLTE(
        "volte",
        title = "VoLTE (4G calling)",
        description = "Enhanced 4G LTE voice, provisioned by default and editable in SIM settings.",
        default = true, userFacing = true,
        overrides = listOf(
            BoolOverride("carrier_volte_available_bool"),
            BoolOverride("enhanced_4g_lte_on_by_default_bool"),
            BoolOverride("hide_enhanced_4g_lte_bool", inverted = true),
            BoolOverride("editable_enhanced_4g_lte_bool"),
            BoolOverride("carrier_volte_provisioned_bool"),
            BoolOverride("carrier_volte_provisioning_required_bool", const = false),
        ),
    ),
    VONR(
        "vonr",
        title = "VoNR (5G calling)",
        description = "Voice over 5G standalone (SA). Needs a 5G SA network and a supported modem.",
        default = true, userFacing = true,
        overrides = listOf(
            BoolOverride("vonr_enabled_bool"),
            BoolOverride("vonr_setting_visibility_bool"),
        ),
    ),
    VOWIFI(
        "vowifi",
        title = "Wi-Fi calling (VoWiFi)",
        description = "Carrier Wi-Fi calling over IMS, editable mode and provisioning.",
        default = true, userFacing = true,
        overrides = listOf(
            BoolOverride("carrier_wfc_ims_available_bool"),
            BoolOverride("carrier_default_wfc_ims_enabled_bool"),
            BoolOverride("carrier_wfc_ims_provisioned_bool"),
            BoolOverride("editable_wfc_mode_bool"),
            BoolOverride("editable_wfc_roaming_mode_bool"),
        ),
    ),
    WFC_ROAMING(
        "wfc_roaming",
        title = "Wi-Fi calling while roaming",
        description = "Allows Wi-Fi calling when roaming off the home network.",
        default = true, userFacing = true,
        overrides = listOf(
            BoolOverride("carrier_default_wfc_ims_roaming_enabled_bool"),
        ),
    ),
    SS_UT(
        "ss_ut",
        title = "Supplementary services over UT",
        description = "Call settings (call waiting/forwarding) over the IMS UT interface.",
        default = true, userFacing = true,
        overrides = listOf(
            BoolOverride("carrier_supports_ss_over_ut_bool"),
        ),
    ),
    CROSS_SIM(
        "cross_sim",
        title = "Cross-SIM calling",
        description = "Use the other SIM's data connection for calls on opportunistic plans.",
        default = false, userFacing = false,
        overrides = listOf(
            BoolOverride("carrier_cross_sim_ims_available_bool"),
            BoolOverride("enable_cross_sim_calling_on_opportunistic_data_bool"),
        ),
    ),
    SHOW_IMS(
        "show_ims",
        title = "Show IMS registration status",
        description = "Show IMS registration state in phone-info / SIM status screens.",
        default = true, userFacing = false,
        overrides = listOf(
            BoolOverride("show_ims_registration_status_bool"),
        ),
    ),
    ALLOW_APN(
        "allow_apn",
        title = "Allow adding APNs",
        description = "Allow manual APN entry in mobile network settings.",
        default = false, userFacing = false,
        overrides = listOf(
            BoolOverride("allow_adding_apns_bool"),
        ),
    ),
    COSMETIC_DATA_RAT_ICON(
        "cosmetic_data_rat_icon",
        title = "Always show data generation icon",
        description = "Keep the 4G/5G icon visible next to signal bars at all times.",
        default = false, userFacing = true, category = FeatureCategory.COSMETIC,
        overrides = listOf(
            BoolOverride("always_show_data_rat_icon_bool"),
        ),
    ),
    COSMETIC_4G_FOR_LTE(
        "cosmetic_4g_for_lte",
        title = "Show \"4G\" instead of \"LTE\"",
        description = "Replaces LTE with 4G in the status bar.",
        default = false, userFacing = true, category = FeatureCategory.COSMETIC,
        exclusiveGroup = "lte_label",
        overrides = listOf(
            BoolOverride("show_4g_for_lte_data_icon_bool"),
        ),
    ),
    COSMETIC_4GLTE_FOR_LTE(
        "cosmetic_4glte_for_lte",
        title = "Show \"4G+\" instead of \"LTE\"",
        description = "Replaces LTE with 4G+ in the status bar.",
        default = false, userFacing = true, category = FeatureCategory.COSMETIC,
        exclusiveGroup = "lte_label",
        overrides = listOf(
            BoolOverride("show_4glte_for_lte_data_icon_bool"),
        ),
    ),
    COSMETIC_VOWIFI_ICON(
        "cosmetic_vowifi_icon",
        title = "Show Wi-Fi calling icon in status bar",
        description = "Status-bar VoWiFi icon and carrier label format.",
        default = false, userFacing = true, category = FeatureCategory.COSMETIC,
        overrides = listOf(
            BoolOverride("show_wifi_calling_icon_in_status_bar_bool"),
            IntChoice("wfc_spn_format_idx_int", default = 4, offValue = 0),
        ),
    ),
    ;

    /** Carrier-config key read back to display this feature's effective state. */
    val effectiveKey: String get() = overrides.first().key

    /** The user-selectable int override of this feature, if any. */
    val intChoice: IntChoice? get() = overrides.filterIsInstance<IntChoice>().firstOrNull()

    /** Other features that must turn off when this one turns on. */
    val exclusiveSiblings: List<Feature>
        get() = if (exclusiveGroup == null) emptyList()
        else entries.filter { it != this && it.exclusiveGroup == exclusiveGroup }

    companion object {
        /** Features rendered as toggles, in display order. */
        val displayed: List<Feature> get() = entries.filter { it.userFacing }

        fun byKey(key: String): Feature? = entries.firstOrNull { it.key == key }
    }
}

/** One CarrierConfigManager entry a [Feature] drives; each variant owns its value type. */
sealed interface Override {
    val key: String

    /** Value to write for the feature's [enabled] state and optional user [user] value. */
    fun value(enabled: Boolean, user: CfgValue?): CfgValue

    /** Non-null for user-editable overrides: the persisted default used until changed. */
    val editableDefault: CfgValue? get() = null
}

/**
 * Boolean key derived from the toggle. [inverted] stores the negated value (for `hide_*` keys),
 * [const] stores a fixed value regardless of the toggle.
 */
data class BoolOverride(
    override val key: String,
    val inverted: Boolean = false,
    val const: Boolean? = null,
) : Override {
    override fun value(enabled: Boolean, user: CfgValue?): CfgValue =
        CfgValue.Bool(const ?: (enabled != inverted))
}

/** User-selectable integer key (only editable while its parent feature is on). */
data class IntChoice(
    override val key: String,
    val default: Int,
    val offValue: Int,
) : Override {
    override val editableDefault: CfgValue get() = CfgValue.IntVal(default)

    override fun value(enabled: Boolean, user: CfgValue?): CfgValue =
        CfgValue.IntVal(if (enabled) (user as? CfgValue.IntVal)?.v ?: default else offValue)
}
