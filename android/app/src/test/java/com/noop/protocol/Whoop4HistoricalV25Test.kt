package com.noop.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WHOOP 4.0 **v25** historical layout: 84 bytes, `unix` @11, sub-seconds @15, and 25 optical samples (absolute @19,
 * 24 i16 deltas @23). No heart rate, and since RS-10 no gravity. Three real records (faklei, App 1.92).
 */
class Whoop4HistoricalV25Test {
    private fun bytes(s: String): ByteArray =
        ByteArray(s.length / 2) { ((s[it * 2].digitToInt(16) shl 4) or s[it * 2 + 1].digitToInt(16)).toByte() }

    private val records = listOf(
        "aa50000c2f1900006800007dff2a6a20430900433103007e026502ba026c022eff70f996f879fad6fd8300d6017e0267027201be00290258030e05c507f00c030ead11cb15791500d2553c9003000000d6393716",
        "aa50000c2f1900016800007eff2a6a283e0900a0ad03007a0e880698018bfff5fb61eee9f2a7fa2bfe1af5fdf618fdf0f9c2fb0804510a14046a004dffd0ff6dfdddfd670183014e071a3f9003000000587bbabf",
        "aa50000c2f1900026800007fff2a6a38390900729103003608a2fd0104850d4f1bd21aa60f080d850edb116b0f160b7d063f06ab04d5041704a4045f04f003f5ffd7ff7efe73ffa8b2333e9003010000fa54e5e9",
    ).map { bytes(it) }

    @Test fun v25DecodesTimeAndTheOpticalBurstButNoGravity() {
        for (rec in records) {
            val p = decodeHistorical(rec, DeviceFamily.WHOOP4)!!
            assertEquals(25, p["hist_version"])
            assertTrue(p["unix"] as Long > 1_781_000_000L)
            assertTrue(p["ts_subsec"] as Int in 0..32_767)
            assertEquals(24, (p["ppg_deltas"] as List<*>).size)
            assertNull("the bytes once read as gravity are optical deltas", p["gravity_x"])
            assertNull(p["heart_rate"])
        }
        val ts = records.map { decodeHistorical(it, DeviceFamily.WHOOP4)!!["unix"] as Long }
        assertEquals(listOf(ts[0], ts[0] + 1, ts[0] + 2), ts)
    }

    @Test fun v25IsKeptNotRejected() {
        assertTrue(rejectedHistoricalRecords(records, DeviceFamily.WHOOP4).isEmpty())
    }

    @Test fun v25BanksTheWaveformOnly() {
        val ref = (decodeHistorical(records[0], DeviceFamily.WHOOP4)!!["unix"] as Long).toInt()
        val streams = extractHistoricalStreams(records, deviceClockRef = ref, wallClockRef = ref)
        assertEquals(records.size, streams.ppgWaveform.size)
        assertEquals(0, streams.gravity.size)
        assertEquals(0, streams.ppgHr.size)
        assertEquals(0, streams.hr.size)
    }
}
