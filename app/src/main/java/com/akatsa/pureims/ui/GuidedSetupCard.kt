package com.akatsa.pureims.ui

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akatsa.pureims.system.DeviceGuide

/**
 * First-run guided setup: three steps, each auto-detected where Android allows it, with the
 * exact button for the *next* step highlighted. The card disappears (replaced by a compact
 * connected banner) once pairing succeeds — the full instructions stay available in Help.
 *
 * Detection:
 * 1. Developer options  → `development_settings_enabled` global setting
 * 2. Wireless debugging → `adb_wifi_enabled` global setting (+ pairing port advertised)
 * 3. Pairing            → mDNS pairing port found / ADB authorized
 */
@Composable
fun GuidedSetupCard(state: MainUiState, viewModel: MainViewModel, onPairClick: () -> Unit) {
    val context = LocalContext.current
    val oem = remember { DeviceGuide.currentOem() }
    val wirelessStep = DeviceGuide.wirelessDebuggingSteps(oem).firstOrNull()
        ?: "Turn on Wireless debugging in Developer options."

    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Set up PureIMS — one-time, 3 steps",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "No Shizuku, no root, no PC. PureIMS connects to this phone's own " +
                        "Wireless Debugging (loopback only — nothing leaves your phone). " +
                        "This card watches each step and ticks it off automatically.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // STEP 1 — Developer options
            SetupStep(
                number = 1,
                done = state.developerOptionsOn,
                title = "Enable Developer options",
                body = DeviceGuide.buildNumberHint(oem) +
                    if (state.developerOptionsOn) " Detected: ON." else " Detected: not yet.",
            ) {
                Button(
                    onClick = {
                        runCatching { context.startActivity(DeviceGuide.developerOptionsIntent()) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(
                                        IntentCompat.settingsIntent()
                                    )
                                }
                            }
                    }
                ) { Text("Open Developer options") }
            }

            // STEP 2 — Wireless debugging
            SetupStep(
                number = 2,
                done = state.wirelessDebuggingOn,
                title = "Turn on Wireless debugging (stay on Wi-Fi)",
                body = wirelessStep +
                    if (state.wirelessDebuggingOn) " Detected: ON." else " Detected: not yet — PureIMS is listening on mDNS.",
            ) {
                Button(
                    onClick = {
                        val target = DeviceGuide.wirelessDebuggingIntents()
                            .firstOrNull { it.resolveActivity(context.packageManager) != null }
                            ?: DeviceGuide.developerOptionsIntent()
                        runCatching { context.startActivity(target) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(DeviceGuide.developerOptionsIntent())
                                }
                            }
                    }
                ) { Text("Open Wireless debugging") }
            }

            // STEP 3 — Pair
            val pairingDetected = state.pairingPort != null
            SetupStep(
                number = 3,
                done = state.adbStatus == AdbStatus.CONNECTED,
                title = "Pair this app (enter the system code)",
                body = when {
                    state.adbStatus == AdbStatus.CONNECTED ->
                        "Paired on port ${state.connectPort}. Leave Wireless Debugging ON so " +
                            "PureIMS can re-apply settings after reboot."
                    pairingDetected ->
                        "Pairing screen detected (port ${state.pairingPort}). Tap below and enter " +
                            "the 6-digit code you see in Settings into the PureIMS notification " +
                            "(pull down the shade, type it there) \u2014 you never leave Settings. " +
                            "Or tap below to enter it in the app."
                    else ->
                        "In Developer options tap \"Wireless debugging\" → \"Pair device with " +
                            "pairing code\". A system dialog shows a 6-digit code — PureIMS enables " +
                            "the Pair button as soon as it detects that screen, and pops a " +
                            "notification where you can type the code without leaving Settings."
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onPairClick,
                        enabled = pairingDetected && state.busyMessage == null,
                    ) { Text("Pair device") }
                    if (!pairingDetected && state.adbStatus != AdbStatus.CONNECTED) {
                        Text(
                            "Waiting for pairing screen…",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.refreshDiag() }) { Text("Re-check steps") }
                Text(
                    "Tip (${oem.label}): full per-brand instructions are in Help at the bottom.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SetupStep(
    number: Int,
    done: Boolean,
    title: String,
    body: String,
    action: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Done",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp).padding(top = 2.dp),
            )
        } else {
            Box(Modifier.size(26.dp).padding(top = 2.dp), contentAlignment = Alignment.Center) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.onSurfaceVariant) {
                    Text(
                        text = "$number",
                        color = MaterialTheme.colorScheme.surface,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Step $number — $title",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(body, style = MaterialTheme.typography.bodySmall)
            action()
        }
    }
}

private object IntentCompat {
    fun settingsIntent() =
        android.content.Intent(Settings.ACTION_SETTINGS)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
}
