package com.akatsa.pureims.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.Locale

/** Recognized OEM families, including the Chinese ROMs where VoLTE toggles are commonly hidden. */
enum class Oem(val label: String) {
    GOOGLE("Google / Pixel"),
    SAMSUNG("Samsung (One UI)"),
    XIAOMI("Xiaomi / Redmi / POCO (HyperOS / MIUI)"),
    OPPO("OPPO / Realme / OnePlus (ColorOS / OxygenOS)"),
    VIVO("vivo / iQOO (Funtouch / OriginOS)"),
    HONOR("Honor (MagicOS)"),
    HUAWEI("Huawei (EMUI / HarmonyOS)"),
    OTHER("Other Android"),
}

/**
 * OEM-aware help: where Wireless Debugging lives on this phone, plus deep links into
 * developer options, mobile-network settings and the classic phone-testing screen.
 */
object DeviceGuide {

    fun currentOem(): Oem {
        val brand = (Build.BRAND + " " + Build.MANUFACTURER).lowercase(Locale.ROOT)
        return when {
            "google" in brand || "pixel" in brand -> Oem.GOOGLE
            "samsung" in brand -> Oem.SAMSUNG
            "xiaomi" in brand || "redmi" in brand || "poco" in brand -> Oem.XIAOMI
            "oppo" in brand || "realme" in brand || "oneplus" in brand -> Oem.OPPO
            "vivo" in brand || "iqoo" in brand -> Oem.VIVO
            "honor" in brand -> Oem.HONOR
            "huawei" in brand -> Oem.HUAWEI
            else -> Oem.OTHER
        }
    }

    fun deviceSummary(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    /**
     * Step-by-step Wireless Debugging locations per OEM. Chinese ROMs are the main
     * audience: VoLTE/VoWiFi toggles there are often hidden by carrier config, which is
     * exactly what PureIMS overrides — but first the user must reach Wireless Debugging.
     */
    fun wirelessDebuggingSteps(oem: Oem = currentOem()): List<String> {
        val common = listOf(
            "Stay connected to Wi-Fi (Wireless Debugging only works over Wi-Fi/LAN).",
            "Keep Wireless Debugging ON after pairing — it is the connection PureIMS uses.",
        )
        val specific = when (oem) {
            Oem.GOOGLE -> listOf(
                "Open Settings → System → Developer options.",
                "Turn on \"Wireless debugging\", then tap it again to open \"Pair device with pairing code\".",
            )
            Oem.SAMSUNG -> listOf(
                "Open Settings → Developer options.",
                "Turn on \"Wireless debugging\", then tap it to open \"Pair device with pairing code\".",
            )
            Oem.XIAOMI -> listOf(
                "Open Settings → Additional settings → Developer options.",
                "Turn on \"Wireless debugging\", then tap \"Pair device with pairing code\".",
                "On HyperOS, also allow \"Install via USB\" is NOT needed — only Wireless debugging matters here.",
                "If pairing times out, toggle Wireless debugging off/on once and retry.",
            )
            Oem.OPPO -> listOf(
                "Open Settings → System settings → Developer options.",
                "Turn on \"Wireless debugging\", then tap it to open \"Pair device with pairing code\".",
                "ColorOS may ask to confirm with your lock-screen PIN before showing the code — that is normal.",
            )
            Oem.VIVO -> listOf(
                "Open Settings → System → Developer options (on OriginOS: Settings → System management → Developer options).",
                "Turn on \"Wireless debugging\", then tap it to open \"Pair device with pairing code\".",
            )
            Oem.HONOR -> listOf(
                "Open Settings → System & updates → Developer options.",
                "Turn on \"Wireless debugging\", then tap it to open \"Pair device with pairing code\".",
            )
            Oem.HUAWEI -> listOf(
                "Open Settings → System & updates → Developer options.",
                "If \"Wireless debugging\" is missing on your build, use USB debugging from a PC once to pair (same ADB pairing flow), or update to a build that exposes it.",
                "PureIMS cannot enable a Wireless Debugging feature the firmware does not ship.",
            )
            Oem.OTHER -> listOf(
                "Open Settings → Developer options (enable Developer options first: tap \"Build number\" 7 times in About phone).",
                "Turn on \"Wireless debugging\", then tap it to open \"Pair device with pairing code\".",
            )
        }
        return specific + common
    }

    /** Whether Developer options are currently enabled (readable system setting). */
    fun developerOptionsEnabled(context: Context): Boolean =
        runCatching {
            Settings.Global.getInt(
                context.applicationContext.contentResolver,
                "development_settings_enabled", 0
            ) == 1
        }.getOrDefault(false)

    /** How to unlock Developer options on this OEM (tap Build number 7 times). */
    fun buildNumberHint(oem: Oem = currentOem()): String = when (oem) {
        Oem.XIAOMI -> "Settings \u2192 About phone \u2192 tap 'HyperOS version' (older MIUI: 'MIUI version') 7 times."
        Oem.OPPO -> "Settings \u2192 About device \u2192 tap 'Version number' 7 times."
        Oem.VIVO -> "Settings \u2192 About phone \u2192 tap 'Software version' 7 times."
        Oem.SAMSUNG -> "Settings \u2192 About phone \u2192 tap 'Build number' 7 times, then confirm with your PIN."
        Oem.HONOR, Oem.HUAWEI -> "Settings \u2192 About phone \u2192 tap 'Build number' 7 times."
        else -> "Settings \u2192 About phone \u2192 tap 'Build number' 7 times."
    }

    /**
     * Best-effort direct intents to the Wireless Debugging screen. Component names differ
     * per Android version/OEM, so callers should try each and fall back to Developer options.
     */
    fun wirelessDebuggingIntents(): List<Intent> = listOf(
        Intent().setComponent(
            ComponentName(
                "com.android.settings",
                "com.android.settings.development.WifiDebuggingActivity",
            )
        ),
        Intent().setComponent(
            ComponentName(
                "com.android.settings",
                "com.android.settings.development.WirelessDebuggingActivity",
            )
        ),
    ).map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    /** Opens Developer Options; falls back to the main Settings screen if unavailable. */
    fun developerOptionsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Opens the mobile-network / SIM settings best-effort. Component names differ per OEM,
     * so we hand back a chain of candidate intents for the caller to try in order.
     */
    fun simSettingsIntents(): List<Intent> = listOf(
        Intent("com.android.settings.Settings\$SimStatusActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        Intent(Settings.ACTION_WIRELESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    /**
     * Classic `*#*#4636#*#*` phone-testing screen (Phone info → IMS/VoLTE provisioned toggles).
     * Stock dialer handles this on most AOSP/Pixel builds; several Chinese ROMs restrict it,
     * hence this is only a manual fallback — PureIMS itself does not depend on it.
     */
    fun phoneTestingIntent(): Intent =
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:%23%23%234636%23%23%23"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** App-details screen, where the user can disable battery optimization / allow autostart. */
    fun appDetailsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
