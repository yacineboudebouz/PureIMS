package com.akatsa.pureims.boot

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.akatsa.pureims.adb.AdbController
import com.akatsa.pureims.adb.AdbDiscovery
import com.akatsa.pureims.adb.AdbEndpoint
import com.akatsa.pureims.adb.ApplyMode
import com.akatsa.pureims.data.SettingsRepository
import com.akatsa.pureims.domain.BrokerContract
import com.akatsa.pureims.system.WirelessDebugging
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * Reconnects to the phone's own Wireless Debugging endpoint after boot and re-applies the
 * saved per-SIM overrides. Retries (via WorkManager backoff) until Wi-Fi is up, adbd is
 * publishing a connect port, and our persisted ADB key is authorized.
 *
 * Note for Chinese ROMs: aggressive battery/background-kill policies can delay or block
 * WorkManager after boot. The README documents the autostart/battery-unrestricted steps.
 */
class ReapplyWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val settings = SettingsRepository(applicationContext)
        if (settings.bootSlots().isEmpty()) return Result.success()

        // On Android < 14 the detached broker force-stops this process; WorkManager would
        // treat that as a failure and reschedule forever. Fire at most once per boot.
        val detached = ApplyMode.detached
        if (detached && settings.bootApplyAlreadyFired()) {
            Log.d(TAG, "Boot re-apply already dispatched this boot; skipping")
            return Result.success()
        }

        // Wireless Debugging is Wi-Fi/LAN only and the CONNECTED constraint also passes on
        // cellular, so bail out cheaply (and let WorkManager retry) until on Wi-Fi.
        if (!isWifiConnected()) {
            Log.d(TAG, "Not on Wi-Fi yet; will retry")
            return Result.retry()
        }

        val discovery = AdbDiscovery(applicationContext)
        val adb = AdbController(applicationContext)

        var port = discoverConnectPort(discovery)
        if (port == null) {
            // adbd sometimes stays stopped after boot even though wireless debugging is on.
            if (WirelessDebugging.recover(applicationContext)) {
                Log.d(TAG, "Recovered wireless debugging; re-discovering")
                port = discoverConnectPort(discovery)
            }
        }
        if (port == null) {
            Log.d(TAG, "No connect endpoint within window; will retry")
            return Result.retry()
        }
        if (!adb.isAuthorized(port)) {
            Log.d(TAG, "ADB not authorized on port $port; will retry")
            return Result.retry()
        }

        if (detached) {
            settings.markBootApplyFired()
            adb.runApply(port, BrokerContract.SLOT_ALL_BOOT, clear = false, notify = true)
            return Result.success()
        }
        return adb.runApply(port, BrokerContract.SLOT_ALL_BOOT, clear = false, notify = true)
            .fold(
                onSuccess = { Result.success() },
                onFailure = {
                    Log.d(TAG, "Boot re-apply failed; will retry", it)
                    Result.retry()
                },
            )
    }

    private suspend fun discoverConnectPort(discovery: AdbDiscovery): Int? =
        withTimeoutOrNull(DISCOVERY_WINDOW_MS.milliseconds) {
            discovery.discover().filterIsInstance<AdbEndpoint.Connect>().first().port
        }

    private fun isWifiConnected(): Boolean {
        val manager = applicationContext.getSystemService(ConnectivityManager::class.java)
            ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    companion object {
        const val WORK_NAME = "reapply_on_boot"
        private const val TAG = "ReapplyWorker"
        private const val DISCOVERY_WINDOW_MS = 20_000L
    }
}
