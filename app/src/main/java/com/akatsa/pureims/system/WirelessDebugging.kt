package com.akatsa.pureims.system

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Reads/recovers the Wireless Debugging switch.
 *
 * Needed because on some devices (seen on Pixels and some Chinese ROMs) the
 * `adb_wifi_enabled` setting stays `1` across reboot but `adbd` never restarts,
 * so no connect port is ever published. Toggling the setting off/on re-runs the
 * framework enable path. This requires the shell-granted `WRITE_SECURE_SETTINGS`.
 */
object WirelessDebugging {

    /** Whether we may write the global adb_wifi_enabled setting. */
    fun canToggle(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    fun isEnabled(context: Context): Boolean =
        runCatching {
            Settings.Global.getInt(
                context.applicationContext.contentResolver, ADB_WIFI_ENABLED, 0
            ) == 1
        }.getOrDefault(false)

    /**
     * Restarts wireless adbd by toggling the setting. Only attempted when wireless
     * debugging is enabled by the user — never forces it on by itself.
     */
    suspend fun recover(context: Context): Boolean {
        if (!canToggle(context) || !isEnabled(context)) return false
        return runCatching {
            val resolver = context.applicationContext.contentResolver
            Settings.Global.putInt(resolver, ADB_WIFI_ENABLED, 0)
            delay(TOGGLE_DELAY_MS.milliseconds)
            Settings.Global.putInt(resolver, ADB_WIFI_ENABLED, 1)
            true
        }.getOrDefault(false)
    }

    private const val ADB_WIFI_ENABLED = "adb_wifi_enabled"
    private const val TOGGLE_DELAY_MS = 1_000L
}
