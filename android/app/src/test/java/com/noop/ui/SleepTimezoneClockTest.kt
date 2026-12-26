package com.noop.ui

import com.noop.analytics.LocalClock
import com.noop.analytics.ZoneEntry
import com.noop.analytics.ZoneTimeline
import com.noop.data.SleepSession
import com.noop.ingest.HealthConnectImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * RS-8-06 unit tests: bedtime & wake times must render, bucket, average, and score consistency in
 * the local wall-clock time of where the user slept that night — never shifted by later travel.
 */
class SleepTimezoneClockTest {

    private fun ts(isoLocal: String, zone: ZoneId): Long =
        LocalDateTime.parse(isoLocal).atZone(zone).toEpochSecond()

    private fun session(
        onsetLocal: String,
        wakeLocal: String,
        recordedIn: ZoneId,
        storedZoneId: String? = recordedIn.id,
        deviceId: String = "my-whoop",
    ): SleepSession = SleepSession(
        deviceId = deviceId,
        startTs = ts(onsetLocal, recordedIn),
        endTs = ts(wakeLocal, recordedIn),
        zoneId = storedZoneId,
    )

    @Test fun `no zone change preserves wall clock bed and wake`() {
        val london = ZoneId.of("Europe/London")
        val s = session("2026-01-10T22:00:00", "2026-01-11T06:00:00", london)
        val resolved = resolveSleepZone(s, deviceZone = london)
        assertEquals(london, resolved)
        assertEquals("22:00", clockTimeLabel(s.startTs, is24h = true, zone = resolved))
        assertEquals("06:00", clockTimeLabel(s.endTs, is24h = true, zone = resolved))
    }

    @Test fun `trip east from UTC+1 to UTC+4 keeps prior 22-00 bedtimes at 22-00`() {
        val utcPlus1 = ZoneId.of("UTC+01:00")
        val utcPlus4 = ZoneId.of("UTC+04:00") // Dubai

        val home1 = session("2026-02-01T22:00:00", "2026-02-02T06:00:00", utcPlus1)
        val home2 = session("2026-02-02T22:00:00", "2026-02-03T06:00:00", utcPlus1)
        val trip1 = session("2026-02-03T22:00:00", "2026-02-04T06:00:00", utcPlus4)
        val trip2 = session("2026-02-04T22:00:00", "2026-02-05T06:00:00", utcPlus4)
        val sessions = listOf(home1, home2, trip1, trip2)

        // Device is now in UTC+4; without per-night zoneId, home1/home2 would display as 01:00 -> 09:00.
        assertEquals("22:00", clockTimeLabel(home1.startTs, is24h = true, zone = resolveSleepZone(home1, deviceZone = utcPlus4)))
        assertEquals("06:00", clockTimeLabel(home1.endTs, is24h = true, zone = resolveSleepZone(home1, deviceZone = utcPlus4)))

        val spans = consistencyNightSpanRecords(sessions, deviceZone = utcPlus4)
        assertEquals(4, spans.size)
        val bw = buildBedWake(spans)
        assertNotNull(bw)
        assertEquals(-120, bw!!.typicalBedMin) // 22:00 every night in local wall-clock
        assertEquals(360, bw.typicalWakeMin)   // 06:00 every night
        assertEquals(0, bw.offCount)
        assertTrue(bw.nights.all { it.bedMin == -120 && it.wakeMin == 360 })
        // Trip nights mark a timezone transition from home1/home2.
        assertFalse(bw.nights[0].isTravelNight)
        assertTrue(bw.nights[2].isTravelNight)
    }

    @Test fun `trip west from UTC+1 to UTC-5 keeps wall clock bed and wake`() {
        val utcPlus1 = ZoneId.of("UTC+01:00")
        val utcMinus5 = ZoneId.of("UTC-05:00")

        val home = session("2026-03-01T23:00:00", "2026-03-02T07:00:00", utcPlus1)
        val trip = session("2026-03-02T23:00:00", "2026-03-03T07:00:00", utcMinus5)

        val homeZone = resolveSleepZone(home, deviceZone = utcMinus5)
        assertEquals("23:00", clockTimeLabel(home.startTs, is24h = true, zone = homeZone))
        assertEquals("07:00", clockTimeLabel(home.endTs, is24h = true, zone = homeZone))
        assertEquals("2026-03-02", localDayString(home.endTs, homeZone))
        assertEquals("2026-03-03", localDayString(trip.endTs, resolveSleepZone(trip, deviceZone = utcMinus5)))
    }

    @Test fun `DST change preserves local wall clock across spring forward and fall back`() {
        val london = ZoneId.of("Europe/London")
        // Winter (GMT, UTC+0) vs Summer (BST, UTC+1)
        val winter = session("2026-01-15T22:30:00", "2026-01-16T06:30:00", london)
        val summer = session("2026-07-15T22:30:00", "2026-07-16T06:30:00", london)

        // Device viewing from London in July must still show winter night as 22:30..06:30.
        assertEquals("22:30", clockTimeLabel(winter.startTs, is24h = true, zone = resolveSleepZone(winter, deviceZone = london)))
        assertEquals("06:30", clockTimeLabel(winter.endTs, is24h = true, zone = resolveSleepZone(winter, deviceZone = london)))
        assertEquals("22:30", clockTimeLabel(summer.startTs, is24h = true, zone = resolveSleepZone(summer, deviceZone = london)))
        assertEquals("06:30", clockTimeLabel(summer.endTs, is24h = true, zone = resolveSleepZone(summer, deviceZone = london)))

        // DST transition night itself (2026-03-28 22:30 GMT -> 2026-03-29 06:30 BST).
        val dstNightStart = Instant.parse("2026-03-28T22:30:00Z")
        val dstNightEnd = Instant.parse("2026-03-29T05:30:00Z") // 06:30 BST
        val hcZoneId = HealthConnectImporter.hcSleepZoneId(
            startTime = dstNightStart,
            endTime = dstNightEnd,
            startOffset = ZoneOffset.UTC,
            endOffset = ZoneOffset.ofHours(1),
            fallbackZone = london,
        )
        assertEquals("Europe/London", hcZoneId)
        val dstSession = SleepSession(
            deviceId = "hc",
            startTs = dstNightStart.epochSecond,
            endTs = dstNightEnd.epochSecond,
            zoneId = hcZoneId,
        )
        val resolved = resolveSleepZone(dstSession, deviceZone = ZoneId.of("UTC"))
        assertEquals("22:30", clockTimeLabel(dstSession.startTs, is24h = true, zone = resolved))
        assertEquals("06:30", clockTimeLabel(dstSession.endTs, is24h = true, zone = resolved))
    }

    @Test fun `legacy record without zoneId uses source clock before device fallback`() {
        val utcPlus1 = ZoneId.of("UTC+01:00")
        val utcPlus4 = ZoneId.of("UTC+04:00")
        val legacy = session(
            onsetLocal = "2026-02-01T22:00:00",
            wakeLocal = "2026-02-02T06:00:00",
            recordedIn = utcPlus1,
            storedZoneId = null,
        )

        val sourceClock: LocalClock = ZoneTimeline(
            entries = listOf(ZoneEntry(fromTs = 0L, zoneId = utcPlus1.id)),
            fallback = utcPlus4,
        )
        val resolvedFromSource = resolveSleepZone(legacy, sourceClock = sourceClock, deviceZone = utcPlus4)
        assertEquals(utcPlus1, resolvedFromSource)
        assertEquals("22:00", clockTimeLabel(legacy.startTs, is24h = true, zone = resolvedFromSource))

        // Without source clock, falls back to device timezone.
        val resolvedDevice = resolveSleepZone(legacy, sourceClock = null, deviceZone = utcPlus4)
        assertEquals(utcPlus4, resolvedDevice)
    }

    @Test fun `health connect zone offset helper falls back to end or start offset and null when missing`() {
        val t0 = Instant.parse("2026-05-01T22:00:00Z")
        val t1 = Instant.parse("2026-05-02T06:00:00Z")
        val tokyo = ZoneId.of("Asia/Tokyo")

        assertEquals(
            "+02:00",
            HealthConnectImporter.hcSleepZoneId(t0, t1, ZoneOffset.ofHours(2), ZoneOffset.ofHours(2), tokyo),
        )
        assertEquals(
            "-05:00",
            HealthConnectImporter.hcSleepZoneId(t0, t1, null, ZoneOffset.ofHours(-5), tokyo),
        )
        assertEquals(
            null,
            HealthConnectImporter.hcSleepZoneId(t0, t1, null, null, tokyo),
        )
    }

    @Test fun `midnight wrap averages 22-00 and 02-00 to midnight rather than midday`() {
        val utc = ZoneId.of("UTC")
        // 22:00 -> -120 min, 02:00 -> +120 min; mean is 0 (00:00), NOT 12:00 (720)!
        val n1 = NightSpan(ts("2026-04-01T22:00:00", utc), ts("2026-04-02T06:00:00", utc), utc)
        val n2 = NightSpan(ts("2026-04-03T02:00:00", utc), ts("2026-04-03T10:00:00", utc), utc)
        val n3 = NightSpan(ts("2026-04-03T22:00:00", utc), ts("2026-04-04T06:00:00", utc), utc)
        val n4 = NightSpan(ts("2026-04-05T02:00:00", utc), ts("2026-04-05T10:00:00", utc), utc)
        val bw = buildBedWake(listOf(n1, n2, n3, n4))
        assertNotNull(bw)
        assertEquals(0, bw!!.typicalBedMin) // 00:00, never 12:00
        assertEquals(480, bw.typicalWakeMin) // 08:00
    }

    @Test fun `regularity and consistency stay stable across travel when local schedule stays constant`() {
        val home = ZoneId.of("UTC+01:00")
        val east = ZoneId.of("UTC+04:00")
        val west = ZoneId.of("UTC-05:00")

        val sessions = listOf(
            session("2026-05-01T22:30:00", "2026-05-02T06:30:00", home),
            session("2026-05-02T22:30:00", "2026-05-03T06:30:00", home),
            session("2026-05-03T22:30:00", "2026-05-04T06:30:00", east),
            session("2026-05-04T22:30:00", "2026-05-05T06:30:00", east),
            session("2026-05-05T22:30:00", "2026-05-06T06:30:00", west),
        )

        val metric = consistencySeriesPerNight(sessions, habitualMidsleepSec = null, deviceZone = east)
        assertEquals(3, metric.series.size) // nights 1-2 have <3 in window; nights 3-5 all score 100%
        for (score in metric.series) {
            assertEquals("Each night should stay 100% consistent across timezones", 100.0, score, 0.01)
        }
        assertEquals(100.0, metric.latest!!, 0.01)
    }

    @Test fun `nap classification uses night zoneId rather than current device zone`() {
        val tokyo = ZoneId.of("Asia/Tokyo") // UTC+9

        // 3.5-hour sleep starting 02:00 Tokyo time (17:00 UTC — afternoon in Europe!).
        // With stored zoneId = Asia/Tokyo, 02:00 is overnight (NOT afternoon nap).
        val shortOvernightInTokyo = session("2026-01-10T02:00:00", "2026-01-10T05:30:00", tokyo)
        assertFalse(shortOvernightInTokyo.isNapShaped)

        // Afternoon nap in Tokyo (14:00..15:00 local) is still nap-shaped.
        val afternoonNapInTokyo = session("2026-01-10T14:00:00", "2026-01-10T15:00:00", tokyo)
        assertTrue(afternoonNapInTokyo.isNapShaped)
    }
}
