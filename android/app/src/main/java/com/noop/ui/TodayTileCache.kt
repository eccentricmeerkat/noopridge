package com.noop.ui

import com.noop.data.HrBucket
import com.noop.data.SleepSession
import com.noop.data.WorkoutRow
import java.time.LocalDate

/** What Today's heart-rate card last drew for [day]. */
internal data class HrCardData(
    val day: LocalDate,
    val buckets: List<HrBucket>,
    val sleep: SleepSession?,
    val naps: List<SleepSession>,
    val workouts: List<WorkoutRow>,
)

/** The last values Today's Key Metrics drew, held on the ViewModel so a new Today screen starts from them. */
internal class TodayTileCache {
    /** The card sits in a lazy list: without this, scrolling it off screen lost the curve until it loaded again. */
    var heartRate: HrCardData? = null
    var weightKg: Double? = null
    var calories: Map<String, Double> = emptyMap()
    var stepsSpark: List<Double> = emptyList()
    var catalog: Map<String, List<SeriesPoint>> = emptyMap()
    val importedSteps = mutableMapOf<String, Int?>()

    /** RS-12a: the Today widgets' extra readings, so the grid opens on its last figures. */
    var widgetExtras = TodayWidgetsExtras()
    val estimatedSteps = mutableMapOf<String, Int?>()
}
