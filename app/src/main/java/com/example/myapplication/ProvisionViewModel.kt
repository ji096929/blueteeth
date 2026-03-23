package com.example.myapplication

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.myapplication.ble.BleConnectionState
import com.example.myapplication.ble.BleDebugSnapshot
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
import kotlinx.coroutines.launch
import java.util.UUID

data class WifiNetwork(
    val ssid: String,
    val level: Int,
    val isCurrent: Boolean = false
)

data class ProvisionUiState(
    val devices: List<ScannedDevice> = emptyList(),
    val selectedDevice: ScannedDevice? = null,
    val connectionState: BleConnectionState = BleConnectionState.Disconnected,
    val status: ProvisionStatus? = null,
    val ssid: String = "",
    val password: String = "",
    val isScanning: Boolean = false,
    val isProvisioning: Boolean = false,
    val bleDebug: BleDebugSnapshot = BleDebugSnapshot(),
    val permissionMessage: String? = null,
    val errorMessage: String? = null,
    val lastSuccessfulSsid: String? = null,
    val availableWifiNetworks: List<WifiNetwork> = emptyList()
)

class ProvisionViewModel(application: Application) : AndroidViewModel(application) {
    private val scanner = BleScanner(application, viewModelScope)
    private val client = BleProvisionClient(application, viewModelScope)
    private val wifiManager = application.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val preferences =
        application.getSharedPreferences("glzn_provision", Application.MODE_PRIVATE)
    private val ssidFlow = MutableStateFlow(preferences.getString("last_ssid", "") ?: "")
    private val passwordFlow = MutableStateFlow("")
    private val selectedDeviceFlow = MutableStateFlow<ScannedDevice?>(null)
    private val isScanningFlow = MutableStateFlow(false)
    private val isProvisioningFlow = MutableStateFlow(false)
    private val permissionMessageFlow = MutableStateFlow<String?>(null)
    private val errorMessageFlow = MutableStateFlow<String?>(null)
    private val availableWifiNetworksFlow = MutableStateFlow<List<WifiNetwork>>(emptyList())

    private val wifiScanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                updateWifiList()
            }
        }
    }

    init {
        // 注册WiFi扫描结果接收器
        val intentFilter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        application.registerReceiver(wifiScanReceiver, intentFilter)
    }

    val uiState: StateFlow<ProvisionUiState> = combine(
        scanner.devices,
        client.connectionState,
        client.provisionStatus,
        client.debugState,
        ssidFlow,
        passwordFlow,
        selectedDeviceFlow,
        isScanningFlow,
        isProvisioningFlow,
        permissionMessageFlow,
        errorMessageFlow,
        availableWifiNetworksFlow
    ) { values ->
        val devices = values[0] as List<ScannedDevice>
        val connectionState = values[1] as BleConnectionState
        val status = values[2] as ProvisionStatus?
        val bleDebug = values[3] as BleDebugSnapshot
        val ssid = values[4] as String
        val password = values[5] as String
        val selectedDevice = values[6] as ScannedDevice?
        val isScanning = values[7] as Boolean
        val isProvisioning = values[8] as Boolean
        val permissionMessage = values[9] as String?
        val errorMessage = values[10] as String?
        val availableWifiNetworks = values[11] as List<WifiNetwork>

        if (status?.state == "connected" && !status.ssid.isNullOrBlank()) {
            preferences.edit().putString("last_ssid", status.ssid).apply()
        }

        // 对设备列表排序，glzn开头的排在前面
        val sortedDevices = devices.sortedWith(compareByDescending<ScannedDevice> {
            it.name.startsWith("glzn", ignoreCase = true)
        }.thenByDescending { it.rssi })

        ProvisionUiState(
            devices = sortedDevices,
            selectedDevice = selectedDevice,
            connectionState = connectionState,
            status = status,
            ssid = ssid,
            password = password,
            isScanning = isScanning,
            isProvisioning = isProvisioning,
            bleDebug = bleDebug,
            permissionMessage = permissionMessage,
            errorMessage = errorMessage.takeUnless { connectionState is BleConnectionState.Error },
            lastSuccessfulSsid = preferences.getString("last_ssid", null),
            availableWifiNetworks = availableWifiNetworks
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProvisionUiState(lastSuccessfulSsid = preferences.getString("last_ssid", null))
    )

    fun startScan() {
        if (!scanner.hasPermissions()) {
            permissionMessageFlow.value = "Bluetooth permissions are required before scanning."
            refreshWifiNetworks()
            return
        }
        if (!scanner.isBluetoothEnabled()) {
            permissionMessageFlow.value = "Turn on Bluetooth on the phone, then scan again."
            refreshWifiNetworks()
            return
        }
        permissionMessageFlow.value = null
        errorMessageFlow.value = null
        isScanningFlow.value = scanner.startScan()
        if (!isScanningFlow.value) {
            errorMessageFlow.value = "Unable to start BLE scan."
        } else {
            // 5秒后自动停止扫描
            viewModelScope.launch {
                kotlinx.coroutines.delay(5000)
                stopScan()
            }
        }
        // 同时扫描WiFi网络
        refreshWifiNetworks()
    }

    fun refreshWifiNetworks() {
        try {
            // 先获取当前连接的WiFi
            val wifiInfo = wifiManager.connectionInfo
            val currentSsid = wifiInfo?.ssid?.removeSurrounding("\"")
            val currentNetworks = mutableListOf<WifiNetwork>()
            if (!currentSsid.isNullOrBlank() && currentSsid != "<unknown ssid>") {
                currentNetworks.add(WifiNetwork(ssid = currentSsid, level = 4, isCurrent = true))
            }

            // 尝试触发WiFi扫描（Android 10+有限制）
            @Suppress("DEPRECATION")
            val scanStarted = wifiManager.startScan()

            // 获取缓存的扫描结果
            @Suppress("DEPRECATION")
            val scanResults = wifiManager.scanResults
            val scannedNetworks = scanResults
                .mapNotNull { result ->
                    val ssid = result.SSID?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    WifiNetwork(
                        ssid = ssid,
                        level = WifiManager.calculateSignalLevel(result.level, 5),
                        isCurrent = ssid == currentSsid
                    )
                }
                .groupBy { it.ssid }
                .map { (_, items) -> items.maxBy { it.level } }

            // 合并当前连接的和扫描到的WiFi
            val allNetworks = (currentNetworks + scannedNetworks)
                .groupBy { it.ssid }
                .map { (_, items) ->
                    val strongest = items.maxBy { it.level }
                    strongest.copy(isCurrent = items.any { it.isCurrent })
                }
                .sortedWith(
                    compareByDescending<WifiNetwork> { it.isCurrent }
                        .thenByDescending { it.level }
                        .thenBy { it.ssid.lowercase() }
                )

            if (allNetworks.isNotEmpty()) {
                availableWifiNetworksFlow.value = allNetworks
            }
        } catch (e: Exception) {
            // 如果扫描失败，至少尝试获取当前连接的WiFi
            try {
                val wifiInfo = wifiManager.connectionInfo
                val currentSsid = wifiInfo?.ssid?.removeSurrounding("\"")
                if (!currentSsid.isNullOrBlank() && currentSsid != "<unknown ssid>") {
                    availableWifiNetworksFlow.value = listOf(
                        WifiNetwork(ssid = currentSsid, level = 4, isCurrent = true)
                    )
                }
            } catch (e2: Exception) {
                // 完全失败，保持空列表
            }
        }
    }

    private fun updateWifiList() {
        try {
            @Suppress("DEPRECATION")
            val scanResults = wifiManager.scanResults

            // 获取当前连接的WiFi
            val wifiInfo = wifiManager.connectionInfo
            val currentSsid = wifiInfo?.ssid?.removeSurrounding("\"")
            val currentNetworks = mutableListOf<WifiNetwork>()
            if (!currentSsid.isNullOrBlank() && currentSsid != "<unknown ssid>") {
                currentNetworks.add(WifiNetwork(ssid = currentSsid, level = 4, isCurrent = true))
            }

            val scannedNetworks = scanResults
                .mapNotNull { result ->
                    val ssid = result.SSID?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    WifiNetwork(
                        ssid = ssid,
                        level = WifiManager.calculateSignalLevel(result.level, 5),
                        isCurrent = ssid == currentSsid
                    )
                }
                .groupBy { it.ssid }
                .map { (_, items) -> items.maxBy { it.level } }

            val allNetworks = (currentNetworks + scannedNetworks)
                .groupBy { it.ssid }
                .map { (_, items) ->
                    val strongest = items.maxBy { it.level }
                    strongest.copy(isCurrent = items.any { it.isCurrent })
                }
                .sortedWith(
                    compareByDescending<WifiNetwork> { it.isCurrent }
                        .thenByDescending { it.level }
                        .thenBy { it.ssid.lowercase() }
                )

            if (allNetworks.isNotEmpty()) {
                availableWifiNetworksFlow.value = allNetworks
            }
        } catch (e: Exception) {
            // 忽略错误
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
        passwordFlow.value = loadSavedPassword(value)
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
        savePassword(ssid, passwordFlow.value)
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

    private fun passwordKey(ssid: String): String = "pwd_$ssid"

    private fun loadSavedPassword(ssid: String): String {
        if (ssid.isBlank()) return ""
        return preferences.getString(passwordKey(ssid), "") ?: ""
    }

    private fun savePassword(ssid: String, password: String) {
        if (ssid.isBlank()) return
        preferences.edit().putString(passwordKey(ssid), password).apply()
    }

    override fun onCleared() {
        scanner.stopScan()
        client.disconnect()
        try {
            getApplication<Application>().unregisterReceiver(wifiScanReceiver)
        } catch (e: Exception) {
            // 忽略
        }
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
