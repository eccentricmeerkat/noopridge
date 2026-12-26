package com.noop.notif

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [BatteryAlertPolicy], covering RS-6-01 low-battery threshold (< 15%),
 * hysteresis (> 20% or charging == true re-arm), charging suppression, unknown state, and
 * full-charge alerts.
 */
class BatteryAlertPolicyTest {

    /** 1. Threshold check: 16% and 15% do not fire; 14% (< 15%) fires once. */
    @Test
    fun thresholdStrictlyBelowFifteen() {
        assertFalse(BatteryAlertPolicy.isLow(pct = 16, connected = true, charging = false))
        assertFalse(BatteryAlertPolicy.isLow(pct = 15, connected = true, charging = false))
        assertTrue(BatteryAlertPolicy.isLow(pct = 14, connected = true, charging = false))

        val at16 = BatteryAlertPolicy.evaluate(pct = 16, charging = false, lowAlerted = false, fullAlerted = false)
        assertFalse(at16.fireLow)
        assertFalse(at16.newLowAlerted)

        val at15 = BatteryAlertPolicy.evaluate(pct = 15, charging = false, lowAlerted = false, fullAlerted = false)
        assertFalse(at15.fireLow)
        assertFalse(at15.newLowAlerted)

        val at14 = BatteryAlertPolicy.evaluate(pct = 14, charging = false, lowAlerted = false, fullAlerted = false)
        assertTrue(at14.fireLow)
        assertTrue(at14.newLowAlerted)
    }

    /** 2. Hysteresis: 14 -> 13 -> 12 does not re-fire; bouncing to 20% stays disarmed. */
    @Test
    fun dischargeDropDoesNotRefireAndTwentyDoesNotRearm() {
        val at14 = BatteryAlertPolicy.evaluate(pct = 14, charging = false, lowAlerted = false, fullAlerted = false)
        assertTrue(at14.fireLow)
        assertTrue(at14.newLowAlerted)

        val at13 = BatteryAlertPolicy.evaluate(pct = 13, charging = false, lowAlerted = at14.newLowAlerted, fullAlerted = false)
        assertFalse(at13.fireLow)
        assertTrue(at13.newLowAlerted)

        val at12 = BatteryAlertPolicy.evaluate(pct = 12, charging = false, lowAlerted = at13.newLowAlerted, fullAlerted = false)
        assertFalse(at12.fireLow)
        assertTrue(at12.newLowAlerted)

        // 20% is not strictly > 20%, so the latch remains disarmed until > 20% or charging.
        val at20 = BatteryAlertPolicy.evaluate(pct = 20, charging = false, lowAlerted = at12.newLowAlerted, fullAlerted = false)
        assertFalse(at20.fireLow)
        assertTrue(at20.newLowAlerted)

        val backTo14 = BatteryAlertPolicy.evaluate(pct = 14, charging = false, lowAlerted = at20.newLowAlerted, fullAlerted = false)
        assertFalse(backTo14.fireLow)
    }

    /** 3. Rising strictly above 20% (> 20%) re-arms, then dropping below 15% fires again. */
    @Test
    fun aboveTwentyRearmsThenBelowFifteenFiresAgain() {
        val fired = BatteryAlertPolicy.evaluate(pct = 14, charging = false, lowAlerted = false, fullAlerted = false)
        assertTrue(fired.fireLow)

        val rearmed = BatteryAlertPolicy.evaluate(pct = 21, charging = false, lowAlerted = fired.newLowAlerted, fullAlerted = false)
        assertFalse(rearmed.fireLow)
        assertFalse(rearmed.newLowAlerted)

        val refired = BatteryAlertPolicy.evaluate(pct = 14, charging = false, lowAlerted = rearmed.newLowAlerted, fullAlerted = false)
        assertTrue(refired.fireLow)
        assertTrue(refired.newLowAlerted)
    }

    /** 4. Charging at 10% suppresses low alert AND re-arms so the next discharge below 15% fires. */
    @Test
    fun chargingAtTenNoNotificationAndRearms() {
        assertFalse(BatteryAlertPolicy.isLow(pct = 10, connected = true, charging = true))

        val uncharged14 = BatteryAlertPolicy.evaluate(pct = 14, charging = false, lowAlerted = false, fullAlerted = false)
        assertTrue(uncharged14.fireLow)

        val charging10 = BatteryAlertPolicy.evaluate(pct = 10, charging = true, lowAlerted = uncharged14.newLowAlerted, fullAlerted = false)
        assertFalse(charging10.fireLow)
        assertFalse(charging10.newLowAlerted)

        val unplugged10 = BatteryAlertPolicy.evaluate(pct = 10, charging = false, lowAlerted = charging10.newLowAlerted, fullAlerted = false)
        assertTrue(unplugged10.fireLow)
        assertTrue(unplugged10.newLowAlerted)
    }

    /** 5. Unknown battery value (null pct or disconnected) produces no warning and no state change. */
    @Test
    fun unknownBatteryProducesNoWarning() {
        assertFalse(BatteryAlertPolicy.isLow(pct = null, connected = true, charging = false))
        assertFalse(BatteryAlertPolicy.isLow(pct = 10, connected = false, charging = false))

        val d = BatteryAlertPolicy.evaluate(pct = null, charging = null, lowAlerted = false, fullAlerted = false)
        assertFalse(d.fireLow)
        assertFalse(d.fireFull)
        assertFalse(d.clearFull)
        assertFalse(d.newLowAlerted)
        assertFalse(d.newFullAlerted)
    }

    /** 6. Full fires once at 100; stays armed until pct drops below 100, then 100 again re-fires. */
    @Test
    fun fullFiresOncePerChargeCycle() {
        val first = BatteryAlertPolicy.evaluate(pct = 100, charging = null, lowAlerted = false, fullAlerted = false)
        assertTrue(first.fireFull)
        assertTrue(first.newFullAlerted)

        val again = BatteryAlertPolicy.evaluate(pct = 100, charging = null, lowAlerted = false, fullAlerted = true)
        assertFalse(again.fireFull)
        assertTrue(again.newFullAlerted)

        val dropped = BatteryAlertPolicy.evaluate(pct = 97, charging = null, lowAlerted = false, fullAlerted = true)
        assertFalse(dropped.fireFull)
        assertFalse(dropped.newFullAlerted)

        val refired = BatteryAlertPolicy.evaluate(pct = 100, charging = null, lowAlerted = false, fullAlerted = dropped.newFullAlerted)
        assertTrue(refired.fireFull)
    }

    /** 7. Dropping below 100 while the full alert stands signals clearFull exactly once. */
    @Test
    fun dropBelowFullClearsStaleFullNote() {
        val drop = BatteryAlertPolicy.evaluate(pct = 99, charging = null, lowAlerted = false, fullAlerted = true)
        assertTrue(drop.clearFull)
        assertFalse(drop.fireFull)
        assertFalse(drop.fireLow)
        assertFalse(drop.newFullAlerted)

        val next = BatteryAlertPolicy.evaluate(pct = 90, charging = null, lowAlerted = drop.newLowAlerted, fullAlerted = drop.newFullAlerted)
        assertFalse(next.clearFull)
    }
}
