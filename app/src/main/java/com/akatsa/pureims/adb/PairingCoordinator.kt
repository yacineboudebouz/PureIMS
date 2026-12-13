package com.akatsa.pureims.adb

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Outcome of a pairing attempt, delivered to the UI whatever entry point started it. */
data class PairingOutcome(val success: Boolean, val message: String)

/**
 * Single pairing path shared by the in-app dialog and the notification's inline code field.
 *
 * The notification entry point ([com.akatsa.pureims.system.PairingInputReceiver]) runs while
 * the user is still inside Settings, so this coordinator discovers the pairing port itself
 * (one-shot mDNS) instead of relying on UI state, then performs the kadb pairing and
 * broadcasts the outcome on [events] for the ViewModel to react to (connect + start polling).
 */
object PairingCoordinator {

    private val _events = MutableSharedFlow<PairingOutcome>(extraBufferCapacity = 4)

    /** Pairing outcomes from any entry point (dialog or notification). */
    val events: SharedFlow<PairingOutcome> = _events

    /**
     * Pairs using a code typed by the user. Discovers the pairing port fresh (the system
     * pairing dialog must be open in Settings for adbd to advertise it).
     */
    suspend fun pairWithCode(context: Context, code: String): PairingOutcome {
        val cleanCode = code.trim()
        if (cleanCode.isEmpty()) {
            return PairingOutcome(false, "No code was entered.")
        }
        val appContext = context.applicationContext
        val pairingPort = discoverPairingPort(appContext)
            ?: return PairingOutcome(
                false,
                "Pairing port not found. Keep the system pairing dialog open in Settings " +
                    "(Wireless debugging \\u2192 Pair device with pairing code) and try again.",
            )

        val result = AdbController(appContext).pair(pairingPort, cleanCode)
        val outcome = result.fold(
            onSuccess = {
                PairingOutcome(true, "Paired with Wireless Debugging.")
            },
            onFailure = {
                Log.w(TAG, "Notification pairing failed", it)
                PairingOutcome(
                    false,
                    "Pairing failed (${it.message ?: "bad code?"}). Check the 6-digit code " +
                        "and keep the system pairing dialog open, then try again.",
                )
            },
        )
        _events.tryEmit(outcome)
        return outcome
    }

    private suspend fun discoverPairingPort(context: Context): Int? =
        withTimeoutOrNull(PORT_DISCOVERY_TIMEOUT_SECONDS.seconds) {
            AdbDiscovery(context).discover()
                .filterIsInstance<AdbEndpoint.Pairing>()
                .first().port
        }

    private const val TAG = "PairingCoordinator"
    private val PORT_DISCOVERY_TIMEOUT_SECONDS = 20
}
