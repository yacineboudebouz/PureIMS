package com.akatsa.pureims.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.akatsa.pureims.data.SettingsRepository

/**
 * On boot, re-applies the carrier-config overrides for every slot the user opted into
 * "apply on boot". Stays completely idle when no slot opted in.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (SettingsRepository(context).bootSlots().isEmpty()) return

        val request = OneTimeWorkRequestBuilder<ReapplyWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(ReapplyWorker.WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
