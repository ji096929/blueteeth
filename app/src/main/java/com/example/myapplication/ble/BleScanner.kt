package com.example.myapplication.ble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BleScanner(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val bluetoothManager =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val devicesFlow = MutableStateFlow<List<ScannedDevice>>(emptyList())
    private var stopJob: Job? = null
    private var scanner: BluetoothLeScanner? = null

    val devices: StateFlow<List<ScannedDevice>> = devicesFlow

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val bluetoothDevice = result.device ?: return
            val deviceName = bluetoothDevice.name ?: result.scanRecord?.deviceName ?: "Unknown"
            if (!deviceName.startsWith("glzn-") && deviceName == "Unknown") {
                return
            }
            val item = ScannedDevice(
                name = deviceName,
                address = bluetoothDevice.address ?: "Unknown MAC",
                device = bluetoothDevice,
                rssi = result.rssi
            )
            devicesFlow.value = (devicesFlow.value + item)
                .distinctBy { it.address }
                .sortedByDescending { it.rssi }
        }

        override fun onScanFailed(errorCode: Int) {
            stopScan()
        }
    }

    fun isBluetoothEnabled(): Boolean = bluetoothManager.adapter?.isEnabled == true

    fun hasPermissions(): Boolean {
        val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_SCAN
            permissions += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            permissions += Manifest.permission.BLUETOOTH
            permissions += Manifest.permission.BLUETOOTH_ADMIN
        }
        return permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun startScan(timeoutMillis: Long = 12_000L): Boolean {
        val adapter = bluetoothManager.adapter ?: return false
        if (!adapter.isEnabled || !hasPermissions()) return false

        val filters = listOf(
            ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(provisioningServiceUuid))
                .build()
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        devicesFlow.value = emptyList()
        scanner = adapter.bluetoothLeScanner
        scanner?.startScan(filters, settings, callback)
        stopJob?.cancel()
        stopJob = scope.launch {
            delay(timeoutMillis)
            stopScan()
        }
        return true
    }

    fun stopScan() {
        runCatching { scanner?.stopScan(callback) }
        stopJob?.cancel()
        stopJob = null
    }
}
