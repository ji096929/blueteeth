package com.example.myapplication

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.myapplication.ble.BleConnectionState
import com.example.myapplication.ble.BleProvisionClient
import com.example.myapplication.ble.BleScanner
import com.example.myapplication.ble.ProvisionRequest
import com.example.myapplication.ble.ProvisionStatus
import com.example.myapplication.ble.ScannedDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.util.UUID

data class ProvisionUiState(
    val devices: List<ScannedDevice> = emptyList(),
    val selectedDevice: ScannedDevice? = null,
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val status: ProvisionStatus? = null,
    val ssid: String = "",
    val password: String = "",
    val isScanning: Boolean = false,
    val isProvisioning: Boolean = false,
    val permissionMessage: String? = null,
    val errorMessage: String? = null,
    val lastSuccessfulSsid: String? = null
)

class ProvisionViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = BleScanner(application, viewModelScope)
    private val client = BleProvisionClient(application, viewModelScope)
    private val preferences =
        application.getSharedPreferences("glzn_provision", Application.MODE_PRIVATE)
    private val ssidFlow = MutableStateFlow(preferences.getString("last_ssid", "") ?: "")
    private val passwordFlow = MutableStateFlow("")
    private val selectedDeviceFlow = MutableStateFlow<ScannedDevice?>(null)
    private val isScanningFlow = MutableStateFlow(false)
    private val isProvisioningFlow = MutableStateFlow(false)
    private val permissionMessageFlow = MutableStateFlow<String?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ProvisionUiState> = combine(
        scanner.devices,
        client.connectionState,
        client.provisionStatus,
        ssidFlow,
        passwordFlow,
        selectedDeviceFlow,
        isScanningFlow,
        isProvisioningFlow,
        permissionMessageFlow,
        errorMessageFlow
    ) { values ->
        val devices = values[0] as List<ScannedDevice>
        val connectionState = values[1] as BleConnectionState
        val status = values[2] as ProvisionStatus?
        val ssid = values[3] as String
        val password = values[4] as String
        val selectedDevice = values[5] as ScannedDevice?
        val isScanning = values[6] as Boolean
        val isProvisioning = values[7] as Boolean
        val permissionMessage = values[8] as String?
        val errorMessage = values[9] as String?

        if (status?.state == "connected" && !status.ssid.isNullOrBlank()) {
            preferences.edit().putString("last_ssid", status.ssid).apply()
        }

        ProvisionUiState(
            devices = devices,
            selectedDevice = selectedDevice,
            connectionState = connectionState,
            status = status,
            ssid = ssid,
            password = password,
            isScanning = isScanning,
            isProvisioning = isProvisioning,
            permissionMessage = permissionMessage,
            errorMessage = errorMessage.takeUnless { connectionState is BleConnectionState.Error },
            lastSuccessfulSsid = preferences.getString("last_ssid", null)
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProvisionUiState(lastSuccessfulSsid = preferences.getString("last_ssid", null))
    )

    fun startScan() {
        if (!scanner.hasPermissions()) {
            permissionMessageFlow.value = "Bluetooth permissions are required before scanning."
            return
        }
        if (!scanner.isBluetoothEnabled()) {
            permissionMessageFlow.value = "Turn on Bluetooth on the phone, then scan again."
            return
        }
        permissionMessageFlow.value = null
        errorMessageFlow.value = null
        isScanningFlow.value = scanner.startScan()
        if (!isScanningFlow.value) {
            errorMessageFlow.value = "Unable to start BLE scan."
        }
    }

    fun stopScan() {
        scanner.stopScan()
        isScanningFlow.value = false
    }

    fun selectDevice(device: ScannedDevice) {
        selectedDeviceFlow.value = device
        errorMessageFlow.value = null
        client.connect(device) {
            errorMessageFlow.value = null
        }
    }

    fun updateSsid(value: String) {
        ssidFlow.value = value
    }

    fun updatePassword(value: String) {
        passwordFlow.value = value
    }

    fun clearError() {
        errorMessageFlow.value = null
    }

    fun submitProvision() {
        if (selectedDeviceFlow.value == null) {
            errorMessageFlow.value = "Select a BLE device first."
            return
        }
        val ssid = ssidFlow.value.trim()
        if (ssid.isEmpty()) {
            errorMessageFlow.value = "SSID cannot be empty."
            return
        }
        if (client.connectionState.value !is BleConnectionState.Connected) {
            errorMessageFlow.value = "Device is not connected yet."
            return
        }
        val request = ProvisionRequest(
            ssid = ssid,
            password = passwordFlow.value,
            requestId = UUID.randomUUID().toString()
        )
        isProvisioningFlow.value = true
        errorMessageFlow.value = null
        val result = client.writeCredentials(request)
        if (result.isFailure) {
            isProvisioningFlow.value = false
            errorMessageFlow.value = result.exceptionOrNull()?.message ?: "Write failed"
        }
    }

    fun onStatusConsumed(status: ProvisionStatus?) {
        if (status?.state in setOf("connected", "failed")) {
            isProvisioningFlow.value = false
        }
    }

    override fun onCleared() {
        scanner.stopScan()
        client.disconnect()
        super.onCleared()
    }

    class Factory(
        private val application: Application
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ProvisionViewModel(application) as T
        }
    }
}
