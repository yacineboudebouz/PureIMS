package com.akatsa.pureims.adb

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.flyfishxu.kadb.Kadb
import com.akatsa.pureims.domain.BrokerContract
import com.akatsa.pureims.domain.SlotQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/** Which broker execution mode the current Android version needs. */
object ApplyMode {
    /**
     * Android 14+ supports `am instrument --no-restart`, which attaches to the running app
     * process (synchronous, UI survives). Before that, instrumentation force-stops the app,
     * so the broker is fired detached and reports via notification.
     */
    val detached: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
}

/**
 * Wraps every loopback ADB operation. The phone's own Wireless Debugging daemon is reached at
 * 127.0.0.1 — no PC, no Shizuku, no root — and grants shell identity to the broker
 * instrumentation and to the `app_process` status tool.
 */
class AdbController(context: Context) {

    private val appContext = context.applicationContext
    private val packageName: String = appContext.packageName

    /** True when the persisted ADB key is already authorized by adbd on [port]. */
    suspend fun isAuthorized(port: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Kadb.create(HOST, port, AUTH_TIMEOUT_MS, AUTH_TIMEOUT_MS).use { kadb ->
                kadb.shell("echo 1").exitCode == 0
            }
        }.onFailure { Log.d(TAG, "Authorization check failed: ${it.message}") }
            .getOrDefault(false)
    }

    /** Pairs this app's ADB key with the device using the 6-digit code from the system dialog. */
    suspend fun pair(port: Int, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { Kadb.pair(HOST, port, code.trim(), "PureIMS") }
    }

    /**
     * Self-grants the development permissions the app needs from shell: `WRITE_SECURE_SETTINGS`
     * (to recover wireless-adbd after reboot) and `READ_PHONE_STATE` (SIM presence).
     * No-ops for permissions already held.
     */
    suspend fun grantPermissionsIfNeeded(port: Int) {
        val missing = GRANTABLE_PERMISSIONS.filterNot(::hasPermission)
        if (missing.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                Kadb.create(HOST, port, AUTH_TIMEOUT_MS, AUTH_TIMEOUT_MS).use { kadb ->
                    missing.forEach { permission ->
                        val response = kadb.shell("pm grant $packageName $permission")
                        if (response.exitCode != 0) {
                            Log.w(TAG, "pm grant $permission failed: ${response.output.trim()}")
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "Failed to self-grant permissions", it) }
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Runs the broker instrumentation for one slot ([slot]), all boot slots ([BrokerContract.SLOT_ALL_BOOT]),
     * or to clear overrides ([clear]).
     */
    suspend fun runApply(port: Int, slot: Int, clear: Boolean, notify: Boolean): Result<Unit> =
        if (ApplyMode.detached) {
            runApplyDetached(port, slot, clear)
        } else {
            runApplyAttached(port, slot, clear, notify)
        }

    private suspend fun runApplyAttached(
        port: Int, slot: Int, clear: Boolean, notify: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            Kadb.create(HOST, port, CONNECT_TIMEOUT_MS, APPLY_TIMEOUT_MS).use { kadb ->
                val target = "$packageName/$packageName.broker.BrokerInstrumentation"
                val command = "am instrument -w --no-restart" +
                    " -e ${BrokerContract.ARG_CLEAR} $clear" +
                    " -e ${BrokerContract.ARG_SLOT} $slot" +
                    " -e ${BrokerContract.ARG_NOTIFY} $notify" +
                    " $target"
                val response = kadb.shell(command)
                check(response.exitCode == 0) {
                    "Exit code ${response.exitCode}: ${response.output}"
                }
                // `am instrument` exits 0 even when the run itself failed; surface that too.
                check(!response.output.contains("INSTRUMENTATION_FAILED")) {
                    response.output.trim()
                }
            }
        }.onFailure { Log.e(TAG, "Attached apply failed", it) }
    }

    private suspend fun runApplyDetached(port: Int, slot: Int, clear: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                Kadb.create(HOST, port, CONNECT_TIMEOUT_MS, CONNECT_TIMEOUT_MS).use { kadb ->
                    val target = "$packageName/$packageName.broker.BrokerInstrumentation"
                    val command = "nohup am instrument -w" +
                        " -e ${BrokerContract.ARG_CLEAR} $clear" +
                        " -e ${BrokerContract.ARG_SLOT} $slot" +
                        " -e ${BrokerContract.ARG_NOTIFY} true" +
                        " $target > /dev/null 2>&1 &"
                    val response = kadb.shell(command)
                    check(response.exitCode == 0) {
                        "Exit code ${response.exitCode}: ${response.output}"
                    }
                }
            }
        }.onFailure { Log.e(TAG, "Detached apply failed", it) }

    /** One-shot status read for every SIM slot (registration + effective carrier config). */
    suspend fun queryStatus(port: Int): List<SlotQuery> = withContext(Dispatchers.IO) {
        runCatching {
            Kadb.create(HOST, port, POLL_TIMEOUT_MS, POLL_TIMEOUT_MS).use { kadb ->
                queryOnce(kadb)
            }
        }.onFailure { Log.d(TAG, "Status query failed: ${it.message}") }
            .getOrDefault(emptyList())
    }

    /**
     * Continuously polls IMS status over a single reused ADB connection and reports each
     * slot. Loops until canceled; pauses (without dropping the connection) while [isPaused].
     */
    suspend fun pollStatus(
        port: Int,
        isPaused: () -> Boolean,
        onResult: (SlotQuery) -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            var kadb: Kadb? = null
            try {
                while (true) {
                    currentCoroutineContext().ensureActive()
                    if (isPaused()) {
                        delay(PAUSE_INTERVAL_MS.milliseconds)
                        continue
                    }
                    try {
                        val connection = kadb ?: Kadb.create(HOST, port, POLL_TIMEOUT_MS, POLL_TIMEOUT_MS)
                            .also { kadb = it }
                        queryOnce(connection).forEach(onResult)
                    } catch (e: Exception) {
                        Log.d(TAG, "IMS poll error: ${e.message}")
                        runCatching { kadb?.close() }
                        kadb = null
                    }
                    delay(POLL_INTERVAL_MS.milliseconds)
                }
            } finally {
                runCatching { kadb?.close() }
            }
        }
    }

    private fun queryOnce(kadb: Kadb): List<SlotQuery> {
        val pathResponse = kadb.shell("pm path $packageName")
        if (pathResponse.exitCode != 0) return emptyList()
        val apkPath = pathResponse.output.trim().substringAfter("package:")
        if (apkPath.isEmpty()) return emptyList()

        val query = "export CLASSPATH=$apkPath; app_process /system/bin $packageName.telephony.ImsQueryTool"
        val queryResponse = kadb.shell(query)
        if (queryResponse.exitCode != 0) return emptyList()

        return BrokerContract.decodeQuery(queryResponse.output)
    }

    companion object {
        private const val TAG = "AdbController"
        private const val HOST = "127.0.0.1"

        private val GRANTABLE_PERMISSIONS = listOf(
            Manifest.permission.WRITE_SECURE_SETTINGS,
            Manifest.permission.READ_PHONE_STATE,
        )

        private const val AUTH_TIMEOUT_MS = 3_000
        private const val POLL_TIMEOUT_MS = 5_000
        private const val CONNECT_TIMEOUT_MS = 10_000

        /** Must outlast applying config + IMS reset inside the broker. */
        private const val APPLY_TIMEOUT_MS = 90_000

        private const val POLL_INTERVAL_MS = 4_000L
        private const val PAUSE_INTERVAL_MS = 1_000L
    }
}
