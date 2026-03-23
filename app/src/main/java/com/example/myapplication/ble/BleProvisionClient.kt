package com.example.myapplication.ble

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface BleConnectionState {
    data object Disconnected : BleConnectionState
    data object Connecting : BleConnectionState
    data class Connected(val name: String, val address: String) : BleConnectionState
    data class Error(val message: String) : BleConnectionState
}

class BleProvisionClient(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val connectionStateFlow =
        MutableStateFlow<BleConnectionState>(BleConnectionState.Disconnected)
    private val statusFlow = MutableStateFlow<ProvisionStatus?>(null)
    private val debugFlow = MutableStateFlow(BleDebugSnapshot())
    private var gatt: BluetoothGatt? = null
    private var credentialsCharacteristic: BluetoothGattCharacteristic? = null
    private var statusCharacteristic: BluetoothGattCharacteristic? = null
    private var currentRequestId: String? = null
    private var connectTimeoutJob: Job? = null
    private var provisionTimeoutJob: Job? = null
    private var onReady: (() -> Unit)? = null

    val connectionState: StateFlow<BleConnectionState> = connectionStateFlow
    val provisionStatus: StateFlow<ProvisionStatus?> = statusFlow
    val debugState: StateFlow<BleDebugSnapshot> = debugFlow

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            pushDebug("connection-state", "status=$status newState=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    fail("BLE connection failed: $status")
                    gatt.close()
                    return
                }
                connectTimeoutJob?.cancel()
                connectionStateFlow.value = BleConnectionState.Connected(
                    name = gatt.device.name ?: "glzn-device",
                    address = gatt.device.address ?: "Unknown MAC"
                )
                pushDebug("connected", "Connected to ${gatt.device.address ?: "Unknown MAC"}; discovering services")
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connectTimeoutJob?.cancel()
                provisionTimeoutJob?.cancel()
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    pushDebug("disconnect-error", "Disconnected with status=$status")
                }
                connectionStateFlow.value = BleConnectionState.Disconnected
                pushDebug("disconnected", "Disconnected from device")
                credentialsCharacteristic = null
                statusCharacteristic = null
                this@BleProvisionClient.gatt?.close()
                this@BleProvisionClient.gatt = null
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                fail("Service discovery failed")
                return
            }
            pushDebug("services-discovered", "Services discovered; looking up provisioning UUIDs")
            val service = gatt.getService(provisioningServiceUuid)
            credentialsCharacteristic = service?.getCharacteristic(wifiCredentialsCharacteristicUuid)
            statusCharacteristic = service?.getCharacteristic(provisionStatusCharacteristicUuid)
            if (credentialsCharacteristic == null || statusCharacteristic == null) {
                fail("Provisioning service incomplete on device")
                return
            }
            pushDebug(
                "characteristics-ready",
                "Found service and characteristics: write=${credentialsCharacteristic?.uuid}, status=${statusCharacteristic?.uuid}"
            )
            enableStatusNotification(gatt)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            if (descriptor.uuid == cccdUuid && status == BluetoothGatt.GATT_SUCCESS) {
                pushDebug("notifications-enabled", "Status notifications enabled")
                onReady?.invoke()
                onReady = null
            } else if (status != BluetoothGatt.GATT_SUCCESS) {
                fail("Unable to enable status notifications")
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (characteristic.uuid == provisionStatusCharacteristicUuid) {
                pushDebug("status-notify", "Received status notification (${value.size} bytes)")
                handleStatusPayload(value)
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                characteristic.uuid == provisionStatusCharacteristicUuid
            ) {
                handleStatusPayload(characteristic.value ?: byteArrayOf())
            }
        }

        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS &&
                characteristic.uuid == provisionStatusCharacteristicUuid
            ) {
                handleStatusPayload(value)
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU &&
                status == BluetoothGatt.GATT_SUCCESS &&
                characteristic.uuid == provisionStatusCharacteristicUuid
            ) {
                handleStatusPayload(characteristic.value ?: byteArrayOf())
            }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                pushDebug("write-fallback", "Default write failed with status=$status; retrying without response")
                writeWithoutResponse()
            } else {
                pushDebug("write-success", "Credentials write acknowledged by device")
                scheduleProvisionTimeout()
            }
        }
    }

    fun connect(device: ScannedDevice, onReady: () -> Unit) {
        if (!hasConnectPermission()) {
            fail("Bluetooth permission missing")
            return
        }
        disconnect()
        connectionStateFlow.value = BleConnectionState.Connecting
        pushDebug("connecting", "Connecting to ${device.name} (${device.address})")
        this.onReady = onReady
        gatt = device.device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        connectTimeoutJob = scope.launch {
            delay(10_000L)
            if (connectionStateFlow.value is BleConnectionState.Connecting) {
                fail("Connection timeout")
                disconnect()
            }
        }
    }

    fun writeCredentials(request: ProvisionRequest): Result<Unit> {
        val characteristic = credentialsCharacteristic
            ?: return Result.failure(IllegalStateException("Credentials characteristic unavailable"))
        currentRequestId = request.requestId
        val payload = request.toPayload()
        pushDebug(
            "writing",
            "Writing ${payload.size} bytes to ${characteristic.uuid} with request_id=${request.requestId}"
        )
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        val accepted = gatt?.writeCharacteristicCompat(characteristic, payload) == true
        return if (accepted) {
            scheduleProvisionTimeout()
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("Write request rejected by Android BLE stack"))
        }
    }

    fun disconnect() {
        provisionTimeoutJob?.cancel()
        connectTimeoutJob?.cancel()
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        credentialsCharacteristic = null
        statusCharacteristic = null
        if (connectionStateFlow.value !is BleConnectionState.Error) {
            connectionStateFlow.value = BleConnectionState.Disconnected
        }
    }

    fun refreshStatus() {
        val characteristic = statusCharacteristic ?: return
        pushDebug("refresh-status", "Reading status from ${characteristic.uuid}")
        gatt?.readCharacteristicCompat(characteristic)
    }

    private fun enableStatusNotification(gatt: BluetoothGatt) {
        val characteristic = statusCharacteristic ?: run {
            fail("Status characteristic unavailable")
            return
        }
        if (!gatt.setCharacteristicNotification(characteristic, true)) {
            fail("setCharacteristicNotification failed")
            return
        }
        val descriptor = characteristic.getDescriptor(cccdUuid)
        if (descriptor == null) {
            fail("CCCD descriptor missing")
            return
        }
        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        pushDebug("enabling-notifications", "Writing CCCD for ${characteristic.uuid}")
        val success = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = value
            @Suppress("DEPRECATION")
            gatt.writeDescriptor(descriptor)
        }
        if (!success) {
            fail("Descriptor write rejected")
        }
    }

    private fun handleStatusPayload(value: ByteArray) {
        val raw = value.toString(Charsets.UTF_8)
        pushDebug("status-payload", raw)
        val status = ProvisionStatus.parse(raw).getOrElse {
            statusFlow.value = ProvisionStatus(
                state = "failed",
                reason = "Invalid JSON: ${it.message}",
                raw = raw
            )
            return
        }
        if (status.requestId == null || currentRequestId == null || status.requestId == currentRequestId) {
            statusFlow.value = status
        }
        if (status.state == "connected" || status.state == "failed") {
            provisionTimeoutJob?.cancel()
        }
    }

    private fun scheduleProvisionTimeout() {
        provisionTimeoutJob?.cancel()
        provisionTimeoutJob = scope.launch {
            delay(30_000L)
            refreshStatus()
            delay(2_000L)
            if (statusFlow.value?.state !in setOf("connected", "failed")) {
                statusFlow.value = ProvisionStatus(
                    state = "failed",
                    reason = "App-side timeout waiting for device response",
                    raw = ""
                )
                pushDebug("timeout", "No terminal status returned after credentials write")
            }
        }
    }

    private fun writeWithoutResponse() {
        val characteristic = credentialsCharacteristic ?: return
        val payload = requestPayload(characteristic) ?: return
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        pushDebug("writing-no-response", "Retrying write to ${characteristic.uuid} without response")
        val success = gatt?.writeCharacteristicCompat(characteristic, payload) == true
        if (!success) {
            fail("Credential write failed")
        }
    }

    private fun requestPayload(characteristic: BluetoothGattCharacteristic): ByteArray? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            characteristic.value
        } else {
            @Suppress("DEPRECATION")
            characteristic.value
        }
    }

    private fun fail(message: String) {
        pushDebug("error", message)
        connectionStateFlow.value = BleConnectionState.Error(message)
    }

    private fun pushDebug(stage: String, message: String) {
        val entry = "${stage.uppercase()}: $message"
        val current = debugFlow.value
        debugFlow.value = current.copy(
            stage = stage,
            lastMessage = message,
            logLines = (listOf(entry) + current.logLines).take(12)
        )
    }

    private fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}

private fun BluetoothGatt.writeCharacteristicCompat(
    characteristic: BluetoothGattCharacteristic,
    value: ByteArray
): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        writeCharacteristic(characteristic, value, characteristic.writeType) ==
            BluetoothStatusCodes.SUCCESS
    } else {
        @Suppress("DEPRECATION")
        characteristic.value = value
        @Suppress("DEPRECATION")
        writeCharacteristic(characteristic)
    }
}

private fun BluetoothGatt.readCharacteristicCompat(
    characteristic: BluetoothGattCharacteristic
): Boolean {
    @Suppress("DEPRECATION")
    return readCharacteristic(characteristic)
}
