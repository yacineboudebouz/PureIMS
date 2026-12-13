package com.akatsa.pureims.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.akatsa.pureims.adb.AdbController
import com.akatsa.pureims.adb.AdbDiscovery
import com.akatsa.pureims.adb.AdbEndpoint
import com.akatsa.pureims.adb.ApplyMode
import com.akatsa.pureims.adb.PairingCoordinator
import com.akatsa.pureims.data.SettingsRepository
import com.akatsa.pureims.domain.Feature
import com.akatsa.pureims.domain.IntChoice
import com.akatsa.pureims.domain.SlotConfig
import com.akatsa.pureims.domain.SlotQuery
import com.akatsa.pureims.system.DeviceGuide
import com.akatsa.pureims.system.NotificationController
import com.akatsa.pureims.system.WirelessDebugging
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** One present SIM as shown in the UI. */
data class SlotUi(
    val slot: Int,
    val subId: Int,
    val carrierName: String,
)

enum class AdbStatus { SEARCHING, NEEDS_PAIRING, CONNECTED }

data class MainUiState(
    val slots: List<SlotUi> = emptyList(),
    val selectedSlot: Int = 0,
    val configs: Map<Int, SlotConfig> = emptyMap(),
    val bootSlots: Set<Int> = emptySet(),
    val effective: Map<Int, SlotQuery> = emptyMap(),
    val adbStatus: AdbStatus = AdbStatus.SEARCHING,
    val connectPort: Int? = null,
    val pairingPort: Int? = null,
    val wirelessDebuggingOn: Boolean = false,
    val developerOptionsOn: Boolean = false,
    val hasPhonePermission: Boolean = false,
    val busyMessage: String? = null,
) {
    fun configFor(slot: Int): SlotConfig =
        configs[slot] ?: SlotConfig(
            enabled = Feature.entries.associateWith { it.default },
            values = emptyMap(),
        )

    fun selectedSlotUi(): SlotUi? = slots.firstOrNull { it.slot == selectedSlot }
        ?: slots.firstOrNull()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = SettingsRepository(application)
    private val adb = AdbController(application)
    private val discovery = AdbDiscovery(application)
    private val subscriptionManager =
        application.getSystemService(SubscriptionManager::class.java)

    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private var pollJob: Job? = null
    private var lastCheckedPort: Int? = null
    private var pairingInProgress = false

    init {
        refreshPermissionAndSlots()
        refreshDiag()
        startDiscovery()
        observeNotificationPairing()
    }

    /**
     * Pairing can also be completed from the notification shade (inline code field) while the
     * user stays in Settings. React to those outcomes here: on success, find the connect port
     * and authorize exactly like the in-app dialog path.
     */
    private fun observeNotificationPairing() {
        viewModelScope.launch {
            PairingCoordinator.events.collect { outcome ->
                if (!outcome.success) {
                    // Failure detail already posted as a notification by the receiver.
                    return@collect
                }
                message("Paired from notification. Connecting\u2026")
                val port = _state.value.connectPort ?: discoverConnectPortOnce()
                if (port != null) {
                    lastCheckedPort = null
                    maybeAuthorize(port)
                }
            }
        }
    }

    private suspend fun discoverConnectPortOnce(): Int? =
        withTimeoutOrNull(15.seconds) {
            discovery.discover().filterIsInstance<AdbEndpoint.Connect>().first().port
        }

    // ---- SIM / config -----------------------------------------------------

    fun onPhonePermissionResult(granted: Boolean) {
        refreshPermissionAndSlots()
        if (granted) {
            // Grant READ_PHONE_STATE self-service if the ADB shell is already paired.
            _state.value.connectPort?.let { port ->
                viewModelScope.launch { adb.grantPermissionsIfNeeded(port) }
            }
        } else {
            message("Phone permission is needed to list SIM slots. You can grant it in App settings.")
        }
    }

    fun selectSlot(slot: Int) = _state.update { it.copy(selectedSlot = slot) }

    fun setFeature(slot: Int, feature: Feature, value: Boolean) {
        repository.setFlag(slot, feature, value)
        if (value) feature.exclusiveSiblings.forEach { repository.setFlag(slot, it, false) }
        reloadConfig(slot)
    }

    fun setIntChoice(slot: Int, choice: IntChoice, value: Int) {
        repository.setIntValue(slot, choice, value)
        reloadConfig(slot)
    }

    fun setApplyOnBoot(slot: Int, enabled: Boolean) {
        repository.setApplyOnBoot(slot, enabled)
        _state.update { state ->
            state.copy(
                bootSlots = if (enabled) state.bootSlots + slot else state.bootSlots - slot
            )
        }
        message(
            if (enabled) "Apply on boot on for SIM ${slot + 1}. Keep Wireless Debugging enabled."
            else "Apply on boot off for SIM ${slot + 1}."
        )
    }

    private fun reloadConfig(slot: Int) {
        val config = repository.readConfig(slot)
        _state.update { it.copy(configs = it.configs + (slot to config)) }
    }

    private fun refreshPermissionAndSlots() {
        val granted = ContextCompat.checkSelfPermission(
            getApplication<Application>(), Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val slots = if (granted) {
            runCatching {
                subscriptionManager?.activeSubscriptionInfoList.orEmpty().map { info ->
                    SlotUi(
                        slot = info.simSlotIndex,
                        subId = info.subscriptionId,
                        carrierName = info.carrierName?.toString()
                            ?: info.displayName?.toString()
                            ?: "SIM ${info.simSlotIndex + 1}",
                    )
                }.sortedBy { it.slot }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val knownSlots = slots.map { it.slot }.ifEmpty { listOf(0, 1) }
        val configs = knownSlots.associateWith { repository.readConfig(it) }
        _state.update { state ->
            state.copy(
                hasPhonePermission = granted,
                slots = slots,
                selectedSlot = slots.firstOrNull { it.slot == state.selectedSlot }?.slot
                    ?: slots.firstOrNull()?.slot
                    ?: 0,
                configs = configs,
                bootSlots = repository.bootSlots(),
            )
        }
    }

    // ---- ADB discovery / pairing / polling --------------------------------

    private fun startDiscovery() {
        viewModelScope.launch {
            runCatching {
                discovery.discover().collect { endpoint ->
                    when (endpoint) {
                        is AdbEndpoint.Pairing -> {
                            _state.update { it.copy(pairingPort = endpoint.port) }
                            // The system pairing dialog is open: pop the shade-friendly
                            // notification so the code can be entered without leaving Settings.
                            NotificationController(getApplication()).showPairingPrompt(endpoint.port)
                        }

                        is AdbEndpoint.Connect -> {
                            _state.update { it.copy(connectPort = endpoint.port) }
                            maybeAuthorize(endpoint.port)
                        }
                    }
                }
            }.onFailure { Log.e(TAG, "Discovery failed", it) }
        }
    }

    private suspend fun maybeAuthorize(port: Int) {
        if (port == lastCheckedPort && _state.value.adbStatus == AdbStatus.CONNECTED) return
        lastCheckedPort = port
        val authorized = adb.isAuthorized(port)
        if (authorized) {
            adb.grantPermissionsIfNeeded(port)
            onConnected(port)
        } else if (!pairingInProgress) {
            _state.update { it.copy(adbStatus = AdbStatus.NEEDS_PAIRING) }
            NotificationController(getApplication())
                .showPairingPrompt(_state.value.pairingPort)
        }
    }

    fun pair(code: String) {
        val pairingPort = _state.value.pairingPort
        if (pairingPort == null) {
            message("Pairing port not found yet. Enable Wireless debugging and open \"Pair device with pairing code\", then try again.")
            return
        }
        if (code.isBlank()) {
            message("Enter the 6-digit pairing code shown by the system dialog.")
            return
        }
        pairingInProgress = true
        _state.update { it.copy(busyMessage = "Pairing…") }
        viewModelScope.launch {
            val result = adb.pair(pairingPort, code)
            pairingInProgress = false
            _state.update { it.copy(busyMessage = null) }
            result.fold(
                onSuccess = {
                    message("Paired. Connecting…")
                    // The connect port is advertised separately; re-check it now.
                    _state.value.connectPort?.let { port ->
                        lastCheckedPort = null
                        maybeAuthorize(port)
                    }
                },
                onFailure = {
                    message("Pairing failed: ${it.message ?: "check the code and try again"}")
                },
            )
        }
    }

    private fun onConnected(port: Int) {
        NotificationController(getApplication()).cancelPairingPrompt()
        if (_state.value.adbStatus == AdbStatus.CONNECTED && _state.value.connectPort == port) return
        _state.update {
            it.copy(adbStatus = AdbStatus.CONNECTED, connectPort = port, busyMessage = null)
        }
        message("Connected over Wireless Debugging.")
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            adb.pollStatus(
                port = port,
                isPaused = { _state.value.busyMessage != null },
                onResult = { query ->
                    _state.update { it.copy(effective = it.effective + (query.slot to query)) }
                },
            )
        }
    }

    fun refreshStatus() {
        val port = _state.value.connectPort
        if (port == null || _state.value.adbStatus != AdbStatus.CONNECTED) {
            message("Not connected yet. Pair Wireless Debugging first (see setup above).")
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyMessage = "Reading SIM status…") }
            val results = adb.queryStatus(port)
            _state.update { state ->
                state.copy(
                    busyMessage = null,
                    effective = state.effective + results.associateBy { it.slot },
                )
            }
            if (results.isEmpty()) {
                message("Connected, but no SIM status could be read. Is a SIM inserted?")
            }
        }
    }

    fun refreshDiag() {
        val app = getApplication<Application>()
        _state.update {
            it.copy(
                wirelessDebuggingOn = WirelessDebugging.isEnabled(app),
                developerOptionsOn = DeviceGuide.developerOptionsEnabled(app),
            )
        }
    }

    // ---- Apply / restore ----------------------------------------------------

    fun apply(slot: Int) = runBroker(slot, clear = false)

    fun restore(slot: Int) {
        repository.resetToDefaults(slot)
        reloadConfig(slot)
        runBroker(slot, clear = true)
    }

    private fun runBroker(slot: Int, clear: Boolean) {
        val port = _state.value.connectPort
        if (port == null || _state.value.adbStatus != AdbStatus.CONNECTED) {
            message("Not connected yet. Pair Wireless Debugging first (see setup above).")
            return
        }
        _state.update {
            it.copy(busyMessage = if (clear) "Restoring carrier defaults…" else "Applying to SIM ${slot + 1}…")
        }
        viewModelScope.launch {
            val notify = ApplyMode.detached
            val result = adb.runApply(port, slot, clear, notify)
            _state.update { it.copy(busyMessage = null) }
            result.fold(
                onSuccess = {
                    if (ApplyMode.detached) {
                        message("Applying in the background — this app will restart on Android < 14. Result will arrive as a notification.")
                    } else {
                        message(if (clear) "Carrier defaults restored for SIM ${slot + 1}." else "Applied to SIM ${slot + 1}. IMS is resetting…")
                        // Give IMS a moment to re-register, then refresh effective status.
                        delay(POST_APPLY_DELAY_MS)
                        val results = adb.queryStatus(port)
                        _state.update { state ->
                            state.copy(effective = state.effective + results.associateBy { it.slot })
                        }
                    }
                },
                onFailure = {
                    message("Apply failed: ${it.message ?: "unknown error"}")
                },
            )
        }
    }

    fun intChoiceValue(slot: Int, choice: IntChoice): Int =
        _state.value.configFor(slot).intValue(choice)

    fun featureValue(slot: Int, feature: Feature): Boolean =
        _state.value.configFor(slot)[feature]


    private fun message(text: String) {
        viewModelScope.launch { _messages.emit(text) }
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val POST_APPLY_DELAY_MS = 3_000L
    }
}
