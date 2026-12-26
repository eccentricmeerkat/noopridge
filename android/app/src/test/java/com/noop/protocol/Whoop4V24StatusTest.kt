package com.noop.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** RS-10: the WHOOP 4.0 v24 field moves and status fields, on a captured frame (offsets are frame-absolute). */
class Whoop4V24StatusTest {

    private val captured: ByteArray by lazy {
        val json = org.json.JSONObject(
            Whoop4V24StatusTest::class.java.getResource("/decoder_oracle.json")!!.readText(),
        )
        val hex = Regex("aa[0-9a-f]{206}").findAll(json.toString())
            .map { it.value }.first { it.substring(10, 12) == "18" }
        ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    @Test fun temperatureIsReadAt76AndTheMislabelledFieldsAreNot() {
        val p = decodeHistorical(captured, DeviceFamily.WHOOP4)!!
        assertEquals(297, p["skin_temp_raw"])
        assertNull(p["spo2_red"])
        assertNull(p["spo2_ir"])
        assertNull(p["resp_rate_raw"])
    }

    @Test fun statusFieldsDecode() {
        val p = decodeHistorical(captured, DeviceFamily.WHOOP4)!!
        assertEquals(255, p["beat_confidence"])
        assertEquals(listOf(0x40, 0x09, 0x01, 0x0c, 0x02, 0x0c), p["optical_control"])
        assertEquals(0, p["activity_state"])
        assertEquals(15, p["motion_byte"])
        assertEquals(708L, p["step_like_counter"])
        assertNull("no value under this record's drive codes", p["percent_like_value"])
    }
}
