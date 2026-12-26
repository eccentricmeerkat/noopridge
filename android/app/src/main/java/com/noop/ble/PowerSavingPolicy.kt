package com.noop.ble

/**
 * Pure threshold + hysteresis state machine for Power Saving (`RS-12e`).
 *
 * Prevents flapping around the battery threshold (e.g. a strap gauge oscillating between 20% and 21%
 * while discharging):
 *  - Activates when discharging and `batteryPct <= thresholdPct` (with `thresholdPct > 0`).
 *  - Once active, stays active while discharging until `batteryPct >= thresholdPct + HYSTERESIS_PCT`.
 *  - Immediately deactivates when the strap starts charging (`charging == true`) or when disabled
 *    (`thresholdPct <= 0`).
 */
object PowerSavingPolicy {

    /** Rising battery-% band above [thresholdPct] required to exit power saving while discharging. */
    const val HYSTERESIS_PCT = 5

    /** Default strap battery threshold (%) when the user has not changed it. */
    const val DEFAULT_THRESHOLD_PCT = 20

    /** Compute the next power-saving active state given [currentlyActive] and live battery state. */
    fun evaluate(
        currentlyActive: Boolean,
        batteryPct: Int,
        charging: Boolean,
        thresholdPct: Int,
    ): Boolean {
        if (thresholdPct <= 0 || charging) return false
        return if (currentlyActive) {
            batteryPct < thresholdPct + HYSTERESIS_PCT
        } else {
            batteryPct <= thresholdPct
        }
    }

    /** Compute the periodic backfill interval (ms) using the hysteresis-protected [powerSavingActive] state. */
    fun offloadIntervalMs(
        baseMs: Long,
        lowBatteryMs: Long,
        powerSavingActive: Boolean,
    ): Long = if (powerSavingActive) maxOf(baseMs, lowBatteryMs) else baseMs
}
