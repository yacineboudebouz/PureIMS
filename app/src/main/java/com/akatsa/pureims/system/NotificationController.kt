package com.akatsa.pureims.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.akatsa.pureims.MainActivity
import com.akatsa.pureims.R
import com.akatsa.pureims.telephony.SubscriptionSlot

/** Posts the detached-mode (Android < 14) apply result, where the UI process was restarted. */
class NotificationController(private val context: Context) {

    private val manager =
        context.getSystemService(NotificationManager::class.java)

    fun showApplyResult(cleared: Boolean, subs: List<SubscriptionSlot>, registered: Map<Int, Boolean>) {
        if (manager == null) return
        ensureChannel()

        val title = if (cleared) "Carrier defaults restored" else "IMS settings applied"
        val body = if (subs.isEmpty()) {
            "No active SIM was found to act on."
        } else {
            subs.joinToString(separator = "\n") { sub ->
                val state = if (registered[sub.slot] == true) "IMS registered" else "IMS not registered (yet)"
                "SIM ${sub.slot + 1}: $state"
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pureims)
            .setContentTitle(title)
            .setContentText(body.replace("\n", " · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    /**
     * Persistent setup notification with an inline pairing-code field (RemoteInput, like a
     * chat reply). Lets the user type the 6-digit Wireless Debugging code straight from the
     * notification shade while the system pairing dialog is still open in Settings — no
     * app-switching. Tapping the notification body opens PureIMS as a fallback.
     */
    fun showPairingPrompt(pairingPort: Int?) {
        if (manager == null) return
        ensurePairingChannel()

        val remoteInput = RemoteInput.Builder(PairingInputReceiver.KEY_PAIRING_CODE)
            .setLabel("6-digit pairing code")
            .build()
        val inputIntent = Intent(context, PairingInputReceiver::class.java).apply {
            action = PairingInputReceiver.ACTION_PAIR_CODE
        }
        val inputPendingIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_PAIRING_CODE,
            inputIntent,
            // FLAG_MUTABLE is required so the system can attach the RemoteInput results.
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val enterCodeAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_edit,
            "Enter code",
            inputPendingIntent,
        ).addRemoteInput(remoteInput).build()

        val openAppIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val body = if (pairingPort != null) {
            "Pairing screen detected. Type the 6-digit code shown in Settings right here — " +
                "no need to leave Settings."
        } else {
            "Open Wireless debugging \u2192 Pair device with pairing code in Settings, then " +
                "type its 6-digit code here."
        }

        val notification = NotificationCompat.Builder(context, PAIRING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pureims)
            .setContentTitle("PureIMS: enter pairing code")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(enterCodeAction)
            .build()
        runCatching { manager.notify(PAIRING_PROMPT_ID, notification) }
    }

    fun showPairingResult(success: Boolean, detail: String) {
        if (manager == null) return
        ensurePairingChannel()
        val openAppIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN_APP,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, PAIRING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pureims)
            .setContentTitle(if (success) "PureIMS paired" else "Pairing failed")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()
        runCatching { manager.notify(PAIRING_RESULT_ID, notification) }
    }

    fun cancelPairingPrompt() {
        runCatching { manager?.cancel(PAIRING_PROMPT_ID) }
    }

    private fun ensurePairingChannel() {
        if (manager.getNotificationChannel(PAIRING_CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                PAIRING_CHANNEL_ID,
                "Wireless Debugging pairing",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Inline pairing-code entry while Settings shows the pairing dialog"
                setShowBadge(false)
            }
        )
    }

    private fun ensureChannel() {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Apply results",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Reports the outcome of carrier-config applies" }
        )
    }

    companion object {
        private const val CHANNEL_ID = "ims_apply_results"
        private const val NOTIFICATION_ID = 1001
        private const val PAIRING_CHANNEL_ID = "wireless_pairing"
        private const val PAIRING_PROMPT_ID = 1002
        private const val PAIRING_RESULT_ID = 1003
        private const val REQUEST_PAIRING_CODE = 2001
        private const val REQUEST_OPEN_APP = 2002
    }
}
