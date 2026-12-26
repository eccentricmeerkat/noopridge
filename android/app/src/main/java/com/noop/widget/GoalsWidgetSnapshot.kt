package com.noop.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.noop.analytics.GoalEngine
import com.noop.data.GoalRow
import com.noop.ui.UnitFormatter
import com.noop.ui.UnitSystem
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Compact display row for one goal inside the Android Home Screen [GoalsGlanceWidget] (`R2-S11-04`).
 * Pre-formatted so Glance never queries Room or runs analytics on the UI thread.
 */
data class GoalWidgetItem(
    val id: String,
    val title: String,
    val metricKey: String,
    val kind: String,
    val countLabel: String,
    val statusLabel: String,
    val progressFraction: Float,
    val met: Boolean,
    val hasData: Boolean,
    /** 0xAARRGGBB accent colour matching Ridge tokens. */
    val accentArgb: Long,
)

/**
 * Snapshot of active weekly & monthly goals persisted to SharedPreferences (`noop_widget`)
 * so [GoalsGlanceWidget] renders reliably after process death and under battery saver.
 */
data class GoalsWidgetSnapshot(
    val items: List<GoalWidgetItem> = emptyList(),
    val activeCount: Int = 0,
    val onTrackCount: Int = 0,
    val weeklyCount: Int = 0,
    val weeklyOnTrack: Int = 0,
    val monthlyCount: Int = 0,
    val monthlyOnTrack: Int = 0,
    val paused: Boolean = false,
    val updatedAtMs: Long = 0L,
) {
    val isEmpty: Boolean get() = activeCount == 0 && items.isEmpty()
}

/**
 * SharedPreferences persistence + battery-saver-friendly Glance push coordinator for
 * [GoalsGlanceWidget] (`R2-S11-04`, `R2-S11-05`).
 *
 * Design invariants:
 *  - Never queries Room inside Glance `provideGlance`; Glance only reads SharedPreferences.
 *  - Persists before checking placed widget instances so a newly-added widget renders immediately.
 *  - Skips `updateAll` when no `GoalsGlanceWidget` is placed OR when the visible fingerprint and
 *    theme have not changed since the last push (zero unnecessary binder wakeups under battery saver).
 */
object GoalsWidgetSnapshotStore {
    private const val FILE = "noop_widget"
    private const val KEY_SNAPSHOT = "goalsSnapshotJson"
    private const val KEY_UPDATED_AT = "goalsUpdatedAtMs"
    private const val MAX_ITEMS = 4

    @Volatile
    private var lastPushedKey: String? = null

    /** Build a [GoalsWidgetSnapshot] from evaluated [GoalEngine.GoalProgress] rows (pure, JVM-testable). */
    fun fromProgress(
        progressList: List<GoalEngine.GoalProgress>,
        paused: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        bodyUnit: UnitSystem = UnitSystem.METRIC,
        distanceUnit: UnitSystem = UnitSystem.METRIC,
    ): GoalsWidgetSnapshot {
        val active = progressList.filter { it.goal.status != GoalRow.STATUS_ARCHIVED }
        val weekly = active.filter { it.goal.kind == GoalRow.KIND_WEEKLY }
        val monthly = active.filter { it.goal.kind == GoalRow.KIND_MONTHLY }
        val onTrackAll = active.count { isOnTrackOrReached(it.status) }
        val weeklyOnTrack = weekly.count { isOnTrackOrReached(it.status) }
        val monthlyOnTrack = monthly.count { isOnTrackOrReached(it.status) }

        // Prioritize active weekly goals first, then monthly, then long-term, preserving sortOrder.
        val prioritized = active
            .sortedWith(
                compareBy<GoalEngine.GoalProgress>(
                    { kindPriority(it.goal.kind) },
                    { it.goal.status == GoalRow.STATUS_PAUSED },
                    { it.goal.sortOrder },
                    { it.goal.createdAt },
                ),
            )
            .take(MAX_ITEMS)
            .map { p ->
                GoalWidgetItem(
                    id = p.goal.id,
                    title = p.goal.title,
                    metricKey = p.goal.metricKey,
                    kind = p.goal.kind,
                    countLabel = formatWidgetCount(p, bodyUnit, distanceUnit),
                    statusLabel = p.status.label,
                    progressFraction = p.progressFraction.coerceIn(0f, 1f),
                    met = p.met,
                    hasData = p.hasData,
                    accentArgb = accentArgbForMetric(p.goal.metricKey),
                )
            }

        return GoalsWidgetSnapshot(
            items = prioritized,
            activeCount = active.size,
            onTrackCount = onTrackAll,
            weeklyCount = weekly.size,
            weeklyOnTrack = weeklyOnTrack,
            monthlyCount = monthly.size,
            monthlyOnTrack = monthlyOnTrack,
            paused = paused,
            updatedAtMs = nowMs,
        )
    }

    /**
     * Stable content fingerprint excluding [GoalsWidgetSnapshot.updatedAtMs].
     * Used to suppress redundant Glance binder updates when nothing visible changed.
     */
    fun fingerprint(snap: GoalsWidgetSnapshot): String = buildString {
        append(snap.activeCount).append('|')
        append(snap.onTrackCount).append('|')
        append(snap.weeklyCount).append('|')
        append(snap.weeklyOnTrack).append('|')
        append(snap.monthlyCount).append('|')
        append(snap.monthlyOnTrack).append('|')
        append(snap.paused)
        for (it in snap.items) {
            append(';').append(it.id)
            append(':').append(it.title)
            append(':').append(it.countLabel)
            append(':').append(it.statusLabel)
            append(':').append((it.progressFraction * 100f).roundToInt())
            append(':').append(it.met)
            append(':').append(it.accentArgb)
        }
    }

    /** Serialize [snap] to a compact JSON string (pure, JVM-testable). */
    fun encode(snap: GoalsWidgetSnapshot): String {
        val root = JSONObject()
        root.put("activeCount", snap.activeCount)
        root.put("onTrackCount", snap.onTrackCount)
        root.put("weeklyCount", snap.weeklyCount)
        root.put("weeklyOnTrack", snap.weeklyOnTrack)
        root.put("monthlyCount", snap.monthlyCount)
        root.put("monthlyOnTrack", snap.monthlyOnTrack)
        root.put("paused", snap.paused)
        root.put("updatedAtMs", snap.updatedAtMs)
        val arr = JSONArray()
        for (item in snap.items) {
            val o = JSONObject()
            o.put("id", item.id)
            o.put("title", item.title)
            o.put("metricKey", item.metricKey)
            o.put("kind", item.kind)
            o.put("countLabel", item.countLabel)
            o.put("statusLabel", item.statusLabel)
            o.put("progress", item.progressFraction.toDouble())
            o.put("met", item.met)
            o.put("hasData", item.hasData)
            o.put("accent", item.accentArgb)
            arr.put(o)
        }
        root.put("items", arr)
        return root.toString()
    }

    /** Deserialize a JSON string back into [GoalsWidgetSnapshot]; returns empty on malformed input. */
    fun decode(raw: String?): GoalsWidgetSnapshot {
        if (raw.isNullOrBlank()) return GoalsWidgetSnapshot()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("items") ?: JSONArray()
            val items = ArrayList<GoalWidgetItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                items.add(
                    GoalWidgetItem(
                        id = o.optString("id", ""),
                        title = o.optString("title", ""),
                        metricKey = o.optString("metricKey", ""),
                        kind = o.optString("kind", GoalRow.KIND_WEEKLY),
                        countLabel = o.optString("countLabel", "—"),
                        statusLabel = o.optString("statusLabel", ""),
                        progressFraction = o.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                        met = o.optBoolean("met", false),
                        hasData = o.optBoolean("hasData", false),
                        accentArgb = o.optLong("accent", 0xFF59ECAA),
                    ),
                )
            }
            GoalsWidgetSnapshot(
                items = items,
                activeCount = root.optInt("activeCount", items.size),
                onTrackCount = root.optInt("onTrackCount", 0),
                weeklyCount = root.optInt("weeklyCount", 0),
                weeklyOnTrack = root.optInt("weeklyOnTrack", 0),
                monthlyCount = root.optInt("monthlyCount", 0),
                monthlyOnTrack = root.optInt("monthlyOnTrack", 0),
                paused = root.optBoolean("paused", false),
                updatedAtMs = root.optLong("updatedAtMs", 0L),
            )
        }.getOrDefault(GoalsWidgetSnapshot())
    }

    /** Persist snapshot synchronously to SharedPreferences. */
    fun save(context: Context, snap: GoalsWidgetSnapshot) {
        val app = context.applicationContext
        app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SNAPSHOT, encode(snap))
            .putLong(KEY_UPDATED_AT, snap.updatedAtMs)
            .apply()
    }

    /** Read the last persisted snapshot synchronously (safe in Glance `provideGlance`). */
    fun load(context: Context): GoalsWidgetSnapshot {
        val app = context.applicationContext
        val raw = app.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_SNAPSHOT, null)
        return decode(raw)
    }

    /**
     * Save [snap] and notify placed [GoalsGlanceWidget] instances if visible content or theme changed.
     * Safe to call from any coroutine; catches Glance IPC failures quietly.
     */
    suspend fun push(context: Context, snap: GoalsWidgetSnapshot, force: Boolean = false) {
        val app = context.applicationContext
        save(app, snap)

        val ids = runCatching {
            GlanceAppWidgetManager(app).getGlanceIds(GoalsGlanceWidget::class.java)
        }.getOrDefault(emptyList())
        if (ids.isEmpty()) return

        val dark = WidgetTheme.isDark(app)
        val key = "${fingerprint(snap)}|$dark"
        if (!force && key == lastPushedKey) return

        runCatching {
            GoalsGlanceWidget().updateAll(app)
            lastPushedKey = key
        }
    }

    private fun isOnTrackOrReached(status: GoalEngine.PaceStatus): Boolean =
        status == GoalEngine.PaceStatus.REACHED || status == GoalEngine.PaceStatus.ON_TRACK

    private fun kindPriority(kind: String): Int = when (kind) {
        GoalRow.KIND_WEEKLY -> 0
        GoalRow.KIND_MONTHLY -> 1
        else -> 2
    }

    internal fun accentArgbForMetric(metricKey: String): Long = when (metricKey) {
        GoalEngine.METRIC_SLEEP_NIGHTS_7H, GoalEngine.METRIC_SLEEP_REGULARITY -> 0xFF7B84F0
        GoalEngine.METRIC_WORKOUTS_COUNT, GoalEngine.METRIC_ACTIVE_MINUTES,
        GoalEngine.METRIC_STRENGTH_SESSIONS, GoalEngine.METRIC_DISTANCE_KM,
        GoalEngine.METRIC_EFFORT_TARGET_DAYS -> 0xFF6BA1FD
        GoalEngine.METRIC_MINDFUL_MINUTES, GoalEngine.METRIC_STRESS_AVG -> 0xFF5FE6C3
        GoalEngine.METRIC_HYDRATION_ML -> 0xFF79C7F5
        GoalEngine.METRIC_STEPS_DAILY -> 0xFFA6DC7E
        GoalEngine.METRIC_ZONE2_MINUTES, GoalEngine.METRIC_RESTING_HR, GoalEngine.METRIC_VO2_MAX -> 0xFFFF8198
        GoalEngine.METRIC_REST_DAYS -> 0xFFE8B84F
        else -> 0xFF59ECAA
    }

    internal fun formatWidgetCount(
        progress: GoalEngine.GoalProgress,
        bodyUnit: UnitSystem,
        distanceUnit: UnitSystem,
    ): String {
        val g = progress.goal
        val v = progress.value
        if (!progress.hasData || v == null) return "—"
        return when (g.metricKey) {
            GoalEngine.METRIC_WEIGHT ->
                "${UnitFormatter.massFromKilograms(v, bodyUnit)} / ${UnitFormatter.massFromKilograms(g.target, bodyUnit)}"
            GoalEngine.METRIC_DISTANCE_KM ->
                "${UnitFormatter.distanceFromKilometers(v, distanceUnit)} / ${UnitFormatter.distanceFromKilometers(g.target, distanceUnit)}"
            GoalEngine.METRIC_ACTIVE_MINUTES, GoalEngine.METRIC_ZONE2_MINUTES ->
                "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)}m"
            GoalEngine.METRIC_MINDFUL_MINUTES ->
                if (g.unit.equals("days", ignoreCase = true)) {
                    "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)}"
                } else {
                    "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)}m"
                }
            GoalEngine.METRIC_RESTING_HR -> "${v.roundToInt()}/${g.target.roundToInt()} bpm"
            GoalEngine.METRIC_SLEEP_REGULARITY -> "${v.roundToInt()}%"
            else -> "${GoalEngine.formatCompactNumber(v)}/${GoalEngine.formatCompactNumber(g.target)}"
        }
    }
}
