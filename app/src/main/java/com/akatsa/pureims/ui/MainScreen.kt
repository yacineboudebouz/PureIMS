package com.akatsa.pureims.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.akatsa.pureims.domain.Feature
import com.akatsa.pureims.domain.FeatureCategory
import com.akatsa.pureims.system.DeviceGuide
import com.akatsa.pureims.system.Oem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var showPairDialog by remember { mutableStateOf(false) }
    var pairCode by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        viewModel.onPhonePermissionResult(grants[Manifest.permission.READ_PHONE_STATE] == true)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshDiag()
        if (!state.hasPhonePermission) {
            val permissions = mutableListOf(Manifest.permission.READ_PHONE_STATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions += Manifest.permission.POST_NOTIFICATIONS
            }
            permissionLauncher.launch(permissions.toTypedArray())
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                // Title only: a two-line subtitle in the app bar overlaps content
                // at large font sizes. "No Shizuku/root" is stated in the setup guide.
                title = { Text("PureIMS", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    if (state.busyMessage != null) {
                        CircularProgressIndicator(Modifier.size(22.dp).padding(2.dp))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        // Core action stays in thumb reach: applying is the whole point of the screen,
        // so it lives in a sticky bottom bar instead of under eleven toggles.
        bottomBar = {
            val slotUi = state.selectedSlotUi()
            if (slotUi != null && state.adbStatus == AdbStatus.CONNECTED) {
                ApplyActionBar(slotUi.slot, state, viewModel)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // First-run guided setup (auto-detecting checklist); compact banner once paired.
            if (state.adbStatus != AdbStatus.CONNECTED) {
                item {
                    GuidedSetupCard(state, viewModel, onPairClick = { showPairDialog = true })
                }
            } else {
                item { AdbStatusCard(state, viewModel, onPairClick = { showPairDialog = true }) }
            }

            if (state.slots.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (state.hasPhonePermission) "No active SIM detected"
                                else "Phone permission needed",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                if (state.hasPhonePermission) {
                                    "Insert a SIM (or eSIM profile) and tap Refresh. PureIMS configures carrier features per SIM slot."
                                } else {
                                    "Grant the phone permission so PureIMS can list your SIM slots. No phone numbers or identifiers leave the device."
                                },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    val permissions = mutableListOf(Manifest.permission.READ_PHONE_STATE)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissions += Manifest.permission.POST_NOTIFICATIONS
                                    }
                                    permissionLauncher.launch(permissions.toTypedArray())
                                }) { Text("Grant permission") }
                                OutlinedButton(onClick = { viewModel.refreshStatus() }) {
                                    Icon(Icons.Default.Refresh, contentDescription = null)
                                    Text(" Refresh")
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    SlotTabs(state, viewModel)
                }
                item {
                    val slotUi = state.selectedSlotUi()
                    if (slotUi != null) {
                        SlotConfigCard(slotUi.slot, state, viewModel)
                    }
                }
            }

            item { DiagnosticsCard(state) }
            item { ManualFallbackCard(context) }
            item { HelpCard() }
        }
    }

    if (showPairDialog) {
        AlertDialog(
            onDismissRequest = { showPairDialog = false },
            title = { Text("Pair Wireless Debugging") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "In Developer options, tap \"Wireless debugging\" → \"Pair device with pairing code\". " +
                            "Enter the 6-digit code from that system dialog below."
                    )
                    Text(
                        when (val port = state.pairingPort) {
                            null -> "Pairing port: waiting… (enable Wireless debugging first)"
                            else -> "Pairing port detected: $port"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = pairCode,
                        onValueChange = { pairCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("Pairing code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pairCode.length == 6 && state.busyMessage == null,
                    onClick = {
                        showPairDialog = false
                        viewModel.pair(pairCode)
                        pairCode = ""
                    },
                ) { Text("Pair") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showPairDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AdbStatusCard(state: MainUiState, viewModel: MainViewModel, onPairClick: () -> Unit) {
    val context = LocalContext.current
    val oem = remember { DeviceGuide.currentOem() }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val (icon, tint, label) = when (state.adbStatus) {
                    AdbStatus.CONNECTED -> Triple(Icons.Default.CheckCircle, MaterialTheme.colorScheme.primary, "Connected via Wireless Debugging")
                    AdbStatus.NEEDS_PAIRING -> Triple(Icons.Default.Warning, MaterialTheme.colorScheme.tertiary, "Wireless Debugging found — pairing needed")
                    AdbStatus.SEARCHING -> Triple(Icons.Default.Info, MaterialTheme.colorScheme.primary, "Searching for Wireless Debugging…")
                }
                Icon(icon, contentDescription = null, tint = tint)
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }

            if (state.adbStatus == AdbStatus.CONNECTED) {
                // Returning users need one line, not the setup essay on every launch.
                Text("Leave Wireless Debugging on. Pairing survives reboot.")
                if (state.wirelessDebuggingOn.not()) {
                    Text(
                        "Wireless Debugging currently reads OFF — turn it back on in Developer options if the connection drops.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                Text(
                    "One-time setup (${oem.label}):",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                DeviceGuide.wirelessDebuggingSteps(oem).take(4).forEachIndexed { index, step ->
                    Text("${index + 1}. $step", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Then tap Pair device and enter the 6-digit code from the system dialog.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // Stacked full-width actions: side-by-side buttons squeezed the label
            // into a wrapping circle at real text sizes (seen in device screenshots).
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.adbStatus == AdbStatus.CONNECTED) {
                    OutlinedButton(
                        onClick = { viewModel.refreshStatus() },
                        enabled = state.busyMessage == null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Text("Refresh SIM status")
                    }
                } else {
                    Button(
                        onClick = {
                            runCatching { context.startActivity(DeviceGuide.developerOptionsIntent()) }
                                .onFailure {
                                    runCatching {
                                        context.startActivity(
                                            Intent(android.provider.Settings.ACTION_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open Developer options") }
                    OutlinedButton(
                        onClick = onPairClick,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Pair device") }
                }
            }
            state.busyMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun SlotTabs(state: MainUiState, viewModel: MainViewModel) {
    TabRow(selectedTabIndex = state.slots.indexOfFirst { it.slot == state.selectedSlot }.coerceAtLeast(0)) {
        state.slots.forEach { slotUi ->
            Tab(
                selected = state.selectedSlot == slotUi.slot,
                onClick = { viewModel.selectSlot(slotUi.slot) },
                text = {
                    Text("SIM ${slotUi.slot + 1}\n${slotUi.carrierName}")
                },
            )
        }
    }
}

/** Sticky bottom action: pending-change count (desired vs applied) + the one primary action. */
@Composable
private fun ApplyActionBar(slot: Int, state: MainUiState, viewModel: MainViewModel) {
    val pending = pendingChangeCount(state, slot)
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp) {
        // Stacked layout: at large text sizes a side-by-side row crushes the status
        // text into one word per line (seen in device screenshots at font_scale 2.0).
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                when {
                    state.busyMessage != null -> state.busyMessage
                    pending != null && pending > 0 ->
                        "$pending change${if (pending == 1) "" else "s"} not applied yet"
                    else -> "Toggles write to SIM ${slot + 1} when you tap Apply"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (pending != null && pending > 0 && state.busyMessage == null)
                    MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
            )
            Button(
                onClick = { viewModel.apply(slot) },
                enabled = state.busyMessage == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.busyMessage != null) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text("Apply to SIM ${slot + 1}")
            }
        }
    }
}

/** Desired-vs-applied mismatches for displayed features; null while status is unknown. */
private fun pendingChangeCount(state: MainUiState, slot: Int): Int? {
    val query = state.effective[slot] ?: return null
    val config = state.configFor(slot)
    return Feature.displayed.count { feature ->
        val applied = query.effective[feature]
        applied != null && applied != config[feature]
    }
}

/** Four ascending signal bars: the product's status mark next to IMS registration state. */
@Composable
private fun SignalBars(registered: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        listOf(5, 8, 11, 14).forEachIndexed { index, heightDp ->
            val color = when {
                registered -> scheme.primary
                index == 0 -> scheme.error
                else -> scheme.outlineVariant
            }
            Box(
                Modifier
                    .width(3.dp)
                    .height(heightDp.dp)
                    .background(color, RoundedCornerShape(1.dp))
            )
        }
    }
}

@Composable
private fun SlotConfigCard(slot: Int, state: MainUiState, viewModel: MainViewModel) {
    val config = state.configFor(slot)
    val query = state.effective[slot]
    // Settings-style flat list instead of one giant card: hierarchy from type,
    // grouping and dividers, not containers. Apply lives in the sticky bottom bar.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Stacked header: at large text sizes title + status on one row overlap.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "SIM ${slot + 1} features",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (query != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SignalBars(query.imsRegistered)
                        Text(
                            if (query.imsRegistered) "IMS registered" else "IMS not registered",
                            color = if (query.imsRegistered) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            HorizontalDivider()
            FeatureCategory.entries.forEach { category ->
                val features = Feature.displayed.filter { it.category == category }
                if (features.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (category == FeatureCategory.IMS) "IMS / calling" else "Cosmetic",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    features.forEachIndexed { index, feature ->
                        val enabled = config[feature]
                        val effective = query?.effective?.get(feature)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(feature.title, style = MaterialTheme.typography.bodyLarge)
                                Text(feature.description, style = MaterialTheme.typography.bodySmall)
                                if (effective != null) {
                                    Text(
                                        if (effective) "Applied on phone: ON" else "Applied on phone: OFF",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (effective) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { viewModel.setFeature(slot, feature, it) },
                                enabled = state.busyMessage == null,
                            )
                        }
                        if (index < features.lastIndex) HorizontalDivider()
                        if (feature == Feature.COSMETIC_VOWIFI_ICON && enabled) {
                            val choice = feature.intChoice
                            if (choice != null) {
                                Text(
                                    "Status-bar label style",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (0..5).forEach { value ->
                                        FilterChip(
                                            selected = viewModel.intChoiceValue(slot, choice) == value,
                                            onClick = { viewModel.setIntChoice(slot, choice, value) },
                                            label = { Text("$value") },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Apply on boot", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Re-apply after reboot (needs Wireless Debugging left on + Wi-Fi).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = slot in state.bootSlots,
                    onCheckedChange = { viewModel.setApplyOnBoot(slot, it) },
                )
            }

            Spacer(Modifier.height(8.dp))
            // Apply moved to the sticky bottom bar (one primary action, always reachable).
            // Restore stays here: infrequent and destructive, so it should not share the bar.
            OutlinedButton(
                onClick = { viewModel.restore(slot) },
                enabled = state.busyMessage == null && state.adbStatus == AdbStatus.CONNECTED,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Restore carrier defaults") }
            if (state.adbStatus != AdbStatus.CONNECTED) {
                Text(
                    "Finish the setup above — Apply appears at the bottom once connected.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
    }
}

@Composable
private fun DiagnosticsCard(state: MainUiState) {
    val oem = remember { DeviceGuide.currentOem() }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Device: ${DeviceGuide.deviceSummary()}", style = MaterialTheme.typography.bodySmall)
            Text("OEM profile: ${oem.label}", style = MaterialTheme.typography.bodySmall)
            Text(
                "Wireless Debugging switch: ${if (state.wirelessDebuggingOn) "ON" else "OFF/unknown"}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "ADB: ${state.adbStatus.name.lowercase()} · connect port=${state.connectPort ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ManualFallbackCard(context: android.content.Context) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Manual alternatives (no ADB)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "If your firmware has no Wireless Debugging (some Huawei builds, Android < 11), " +
                    "you can still open the system screens below. Toggles there depend on your ROM/carrier and PureIMS cannot override carrier config without ADB.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    DeviceGuide.simSettingsIntents().firstOrNull { intent ->
                        intent.resolveActivity(context.packageManager) != null
                    }?.let { runCatching { context.startActivity(it) } }
                }) { Text("SIM settings") }
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(DeviceGuide.phoneTestingIntent()) }
                }) { Text("*#*#4636#*#*") }
            }
            OutlinedButton(onClick = {
                runCatching { context.startActivity(DeviceGuide.appDetailsIntent(context)) }
            }) { Text("App settings (battery / autostart)") }
            Text(
                "On Xiaomi/OPPO/vivo ROMs, set PureIMS battery to \"Unrestricted\" and allow autostart — otherwise apply-on-boot may be delayed by the ROM's killer.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun HelpCard() {
    val oem = remember { DeviceGuide.currentOem() }
    var expanded by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("How it works & help (${oem.label})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                OutlinedButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide" else "Show") }
            }
            if (expanded) {
                Text(
                    "PureIMS pairs with the phone's own Wireless Debugging (loopback ADB) and uses that shell identity to write carrier-config overrides per SIM — the same mechanism Pixel IMS popularized, without Shizuku or root. " +
                        "Overrides flip the device-side IMS config (VoLTE/VoNR/VoWiFi/roaming/…). Whether a feature registers still depends on your carrier provisioning IMS on the SIM.",
                    style = MaterialTheme.typography.bodySmall,
                )
                DeviceGuide.wirelessDebuggingSteps(oem).forEachIndexed { index, step ->
                    Text("${index + 1}. $step", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Apply on boot: leave Wireless Debugging ON, connect to Wi-Fi after reboot, and allow PureIMS to run in background (unrestricted battery / autostart on Chinese ROMs).",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Use at your own risk on your own device.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
