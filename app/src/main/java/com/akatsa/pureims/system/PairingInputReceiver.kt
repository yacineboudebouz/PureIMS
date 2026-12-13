package com.akatsa.pureims.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.akatsa.pureims.adb.PairingCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives the code typed into the PureIMS pairing notification's inline field.
 *
 * The whole point: the user never leaves the Settings pairing dialog. They pull down the
 * shade, type the code into the notification, and pairing happens in the background;
 * the result is posted back as a notification and forwarded to the UI via
 * [PairingCoordinator.events].
 */
class PairingInputReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_PAIR_CODE) return
        val results = RemoteInput.getResultsFromIntent(intent)
        val code = results?.getCharSequence(KEY_PAIRING_CODE)?.toString().orEmpty()
        if (code.isBlank()) return

        val appContext = context.applicationContext
        Log.d(TAG, "Pairing code received from notification (${code.length} chars)")

        val pendingResult = goAsync()
        scope.launch {
            try {
                val outcome = PairingCoordinator.pairWithCode(appContext, code)
                NotificationController(appContext).showPairingResult(
                    success = outcome.success,
                    detail = outcome.message,
                )
            } catch (e: Exception) {
                Log.e(TAG, "Notification pairing crashed", e)
                NotificationController(appContext).showPairingResult(
                    success = false,
                    detail = "Pairing failed unexpectedly. Open PureIMS and use Pair device.",
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAIR_CODE = "com.akatsa.pureims.action.PAIR_CODE"
        const val KEY_PAIRING_CODE = "pairing_code"
        private const val TAG = "PairingInput"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
