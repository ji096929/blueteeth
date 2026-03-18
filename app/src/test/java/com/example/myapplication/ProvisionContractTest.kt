package com.example.myapplication

import com.example.myapplication.ble.ProvisionRequest
import com.example.myapplication.ble.ProvisionStatus
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProvisionContractTest {

    @Test
    fun requestPayloadMatchesContract() {
        val payload = ProvisionRequest(
            ssid = "LightWheel_5G",
            password = "12345678",
            requestId = "abc"
        ).toPayload().toString(Charsets.UTF_8)

        val json = JSONObject(payload)
        assertEquals("LightWheel_5G", json.getString("ssid"))
        assertEquals("12345678", json.getString("password"))
        assertEquals("abc", json.getString("request_id"))
    }

    @Test
    fun statusParserToleratesFutureFields() {
        val raw = """
            {"state":"connected","ssid":"LightWheel_5G","ip":"192.168.1.10","future":"ok"}
        """.trimIndent()

        val status = ProvisionStatus.parse(raw).getOrThrow()

        assertEquals("connected", status.state)
        assertEquals("LightWheel_5G", status.ssid)
        assertEquals("192.168.1.10", status.ip)
    }

    @Test
    fun invalidJsonFailsParse() {
        val result = ProvisionStatus.parse("{bad json")
        assertTrue(result.isFailure)
    }
}
