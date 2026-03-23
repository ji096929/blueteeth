package com.example.myapplication.ble

import android.bluetooth.BluetoothDevice
import org.json.JSONObject
import java.util.UUID

val provisioningServiceUuid: UUID = UUID.fromString("8d7f2000-2f5f-4b2b-9f90-1e4e62f02a10")
val wifiCredentialsCharacteristicUuid: UUID =
    UUID.fromString("8d7f2001-2f5f-4b2b-9f90-1e4e62f02a10")
val provisionStatusCharacteristicUuid: UUID =
    UUID.fromString("8d7f2002-2f5f-4b2b-9f90-1e4e62f02a10")
val cccdUuid: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

data class ScannedDevice(
    val name: String,
    val address: String,
    val device: BluetoothDevice,
    val rssi: Int
)

data class ProvisionRequest(
    val ssid: String,
    val password: String,
    val requestId: String
) {
    fun toPayload(): ByteArray {
        val json = JSONObject()
            .put("ssid", ssid)
            .put("password", password)
            .put("request_id", requestId)
        return json.toString().toByteArray(Charsets.UTF_8)
    }
}

data class ProvisionStatus(
    val state: String,
    val ssid: String? = null,
    val ip: String? = null,
    val reason: String? = null,
    val requestId: String? = null,
    val raw: String
) {
    companion object {
        fun parse(raw: String): Result<ProvisionStatus> {
            return runCatching {
                val json = JSONObject(raw)
                ProvisionStatus(
                    state = json.getString("state"),
                    ssid = json.optString("ssid").ifBlank { null },
                    ip = json.optString("ip").ifBlank { null },
                    reason = json.optString("reason").ifBlank { null },
                    requestId = json.optString("request_id").ifBlank { null },
                    raw = raw
                )
            }
        }
    }
}

data class BleDebugSnapshot(
    val stage: String = "idle",
    val lastMessage: String = "Waiting for BLE activity",
    val logLines: List<String> = emptyList()
)
