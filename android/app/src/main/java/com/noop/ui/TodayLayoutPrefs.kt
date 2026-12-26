package com.noop.ui

import android.content.Context
import androidx.annotation.StringRes
import com.noop.R

// MARK: - Reorderable Today sections (#today-layout)
//
// The Today screen's sections — the Charge/Effort/Rest hero, the Start-session entry, Synthesis, Key
// Metrics, Workouts, Heart Rate, Recovery Vitals, Your Cards — rendered in one fixed order. This lets the
// user REORDER or HIDE them, with the default being the original order so nothing changes for anyone who
// never customizes Today. Display-only — no metric is computed or stored differently; this only decides
// which already-built sections render and in what sequence.
//
// Stored as a single comma-joined string of section keys in SharedPreferences ("today.sectionOrder"), the
// same mechanism KeyMetricPrefs/DashboardCards use. Mirrors the macOS TodayLayoutPrefs.swift +
// @AppStorage("today.sectionOrder"). Every known section stays in the order registry: unknown tokens are
// dropped, and missing known sections are inserted at their default positions. Explicit reversible
// visibility lives separately in "today.hiddenSections", byte-identical to the Apple-platform key.

/**
 * One reorderable Today section. The [raw] is the stable persisted identifier — keep it byte-identical to
 * the macOS `TodaySection` enum so a backup/restore reads the same layout on either OS.
 */
enum class TodaySection(val raw: String, @StringRes val titleRes: Int) {
    HERO("hero", R.string.today_section_hero),
    LIVE_SESSION("liveSession", R.string.today_section_live_session),
    SYNTHESIS("synthesis", R.string.today_section_synthesis),
    KEY_METRICS("keyMetrics", R.string.today_section_key_metrics),
    WORKOUTS("workouts", R.string.today_section_workouts),
    HEART_RATE("heartRate", R.string.today_section_heart_rate),
    RECOVERY_VITALS("recoveryVitals", R.string.today_section_recovery_vitals),
    YOUR_CARDS("yourCards", R.string.today_section_your_cards),
    MENSTRUAL_CYCLE("menstrualCycle", R.string.today_section_menstrual_cycle),
    JOURNAL("journal", R.string.today_section_journal),

    /** Cards hosted from the Trends / Sleep tabs (#today-hosted-cards). Renders the [HostedCardPrefs]
     *  selection in order; empty (and effectively invisible) until the user adds a card in Customise.
     *  Appended LAST so [decodeOrder]'s back-fill lands it predictably for existing saved orders. */
    ADDED_CARDS("addedCards", R.string.today_section_added_cards);

    companion object {
        fun fromRaw(raw: String?): TodaySection? = entries.firstOrNull { it.raw == raw }

        /** The default section order when the layout isn't customised: Main.dc.html's (B2-1b: Heart Rate above Activities;
         *  a saved order keeps its own). Originally hard-coded with Activities first. The
         *  journal widget (#656) is last by default, where it was first added, above the data-sources card. */
        val defaultOrder: List<TodaySection> = listOf(
            HERO, LIVE_SESSION, SYNTHESIS, KEY_METRICS, HEART_RATE, WORKOUTS, RECOVERY_VITALS, YOUR_CARDS,
            MENSTRUAL_CYCLE, JOURNAL, ADDED_CARDS,
        )

        /** Sections the Noop Ridge Today (phase 1) does not draw: Your cards, the journal widget and (R9b) Recovery
         *  vitals, which the design removed from Today ("Recovery vitals removed from Today"; HRV, resting HR and
         *  respiratory rate are Key Metrics tiles). They stay in the enum and in saved orders so a later phase can
         *  bring them back where they were; the layout editor simply does not offer them. */
        val notOnToday: Set<TodaySection> = setOf(YOUR_CARDS, JOURNAL, RECOVERY_VITALS)
    }
}

/**
 * Display-only persistence for the Today section order and explicit hidden set. Every known section remains
 * in the order registry, while visibility is stored separately so hiding stays reversible.
 * SharedPreferences isn't reactive, so Today reads this into remembered state and refreshes it after save.
 * Mirrors the Apple-platform TodayLayoutPrefs.
 */
object TodayLayoutPrefs {
    private const val KEY_ORDER = "today.sectionOrder"
    private const val KEY_HIDDEN = "today.hiddenSections"

    /** Every known section in display order (saved order first, then any newly-added section appended). */
    fun order(context: Context): List<TodaySection> =
        decodeOrder(NoopPrefs.of(context).getString(KEY_ORDER, null))

    /** Persist the section order. */
    fun setOrder(context: Context, sections: List<TodaySection>) {
        NoopPrefs.of(context).edit().putString(KEY_ORDER, encode(sections)).apply()
    }

    /** The explicitly hidden sections in their editor order. Unset (the layout editor never saved) means
     *  [DEFAULT_HIDDEN]; a saved empty list means every section is visible. */
    fun hidden(context: Context): List<TodaySection> =
        decodeHidden(NoopPrefs.of(context).getString(KEY_HIDDEN, null) ?: DEFAULT_HIDDEN)

    /** Sections hidden until the wearer shows them in the layout editor. Since the glass Today redesign the
     *  Start session entry starts hidden on Android; once the editor saves, its list is used as-is, so the
     *  default never overrides a choice. Android-only: the Apple twin keeps every section visible. */
    const val DEFAULT_HIDDEN = "liveSession"

    /** Persist the explicit reversible hidden list. */
    fun setHidden(context: Context, sections: List<TodaySection>) {
        NoopPrefs.of(context).edit().putString(KEY_HIDDEN, encodeHidden(sections)).apply()
    }

    /** Encode an ordered list of sections into the stored comma-joined string. */
    fun encode(sections: List<TodaySection>): String = sections.joinToString(",") { it.raw }

    fun encodeHidden(sections: List<TodaySection>): String = sections.joinToString(",") { it.raw }

    /**
     * Decode the stored string into the FULL ordered section list. An empty/unset string yields the
     * default order. Unknown tokens are ignored, duplicates collapsed, and any known section missing from
     * the saved order is INSERTED at its default-order position relative to the saved sections (before the
     * first saved section that follows it in the default order; appended when none does) — so every
     * section always renders, and one added in a later app version surfaces where users expect it instead
     * of teleporting to the bottom of an existing saved order (the hero joined the set after the first cut).
     */
    fun decodeOrder(raw: String?): List<TodaySection> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return TodaySection.defaultOrder
        val saved = ArrayList<TodaySection>()
        trimmed.split(",").forEach { token ->
            TodaySection.fromRaw(token.trim())?.let { if (it !in saved) saved.add(it) }
        }
        if (saved.isEmpty()) return TodaySection.defaultOrder
        // Iterate entries (not defaultOrder) so a future enum case accidentally left out of defaultOrder
        // can never be silently hidden; a section without a default index sorts after everything. Twin of
        // the Swift decodeOrder's degraded path; defaultOrder covering every entry is pinned by the tests.
        fun defIdx(s: TodaySection): Int =
            TodaySection.defaultOrder.indexOf(s).let { if (it == -1) TodaySection.defaultOrder.size else it }
        for (missing in TodaySection.entries) {
            if (missing in saved) continue
            val insertAt = saved.indexOfFirst { defIdx(it) > defIdx(missing) }
            if (insertAt == -1) saved.add(missing) else saved.add(insertAt, missing)
        }
        return saved
    }

    /**
     * Decode only explicitly hidden sections. Unknown tokens are ignored and duplicates collapsed. Missing
     * entries stay visible, so a section added by a future release automatically surfaces.
     */
    fun decodeHidden(raw: String?): List<TodaySection> {
        val hidden = LinkedHashSet<TodaySection>()
        raw?.split(",")?.forEach { token -> TodaySection.fromRaw(token.trim())?.let(hidden::add) }
        return hidden.toList()
    }

    /** The full saved order filtered by the explicit hidden set. */
    fun visibleOrder(orderRaw: String?, hiddenRaw: String?): List<TodaySection> {
        val hidden = decodeHidden(hiddenRaw).toSet()
        return decodeOrder(orderRaw).filterNot { it in hidden }
    }
}

// MARK: - Today 2.0 in-app widget grid persistence (R2-S2-01, D2-04, TodayWidgets.dc.html)

/**
 * Tile sizing on the Today 2.0 2-column widget grid (`TodayWidgets.dc.html`):
 * - [PILL_1X1]: 1 column, 62 dp high.
 * - [TALL_1X2]: 1 column, 134 dp high (spans 2 pill rows + 10 dp gap when not editing).
 * - [WIDE_2X1]: full 2-column width.
 * - [DETAIL_2X2]: full 2-column width, expanded detail (2×2 achievement target).
 */
enum class TodayWidgetSize(val raw: String) {
    PILL_1X1("s11"),
    TALL_1X2("tall"),
    WIDE_2X1("s12"),
    DETAIL_2X2("s22");

    val isWide: Boolean get() = this == WIDE_2X1 || this == DETAIL_2X2
    val isTall: Boolean get() = this == TALL_1X2

    companion object {
        fun fromRaw(raw: String?): TodayWidgetSize? = entries.firstOrNull { it.raw == raw }
    }
}

/** RS-12b: the four sections of the widget library, in the order the sheet shows them. */
enum class TodayWidgetSection(@StringRes val titleRes: Int) {
    SMALL(R.string.widgets_section_small),
    TALL(R.string.widgets_section_tall),
    WIDE(R.string.widgets_section_wide),
    LARGE(R.string.widgets_section_large),
}

/**
 * All in-app widgets from `TodayWidgets.dc.html`. Each has a stable wire [raw] id matching the board's
 * keys (`water`, `energy`, `cafpill`, `cafact`, `steppill`, `mindpill`, `m_stack`, ..., `achT`).
 *
 * [idPrefix] set: the widget can be placed more than once, each with its own id (`k1`, `k2`). Null: placed once, id = [raw].
 */
enum class TodayWidgetType(
    val raw: String,
    val defaultSize: TodayWidgetSize,
    @StringRes val titleRes: Int,
    val idPrefix: String? = null,
) {
    WATER("water", TodayWidgetSize.PILL_1X1, R.string.widget_water),
    ENERGY("energy", TodayWidgetSize.PILL_1X1, R.string.widget_energy),
    CAFFEINE_PILL("cafpill", TodayWidgetSize.PILL_1X1, R.string.widget_caffeine),
    CAFFEINE_ACTIVE("cafact", TodayWidgetSize.PILL_1X1, R.string.widget_caffeine_active),
    STEPS_PILL("steppill", TodayWidgetSize.PILL_1X1, R.string.widget_steps),
    MIND_PILL("mindpill", TodayWidgetSize.PILL_1X1, R.string.widget_mindful),
    SUPPLEMENTS("m_stack", TodayWidgetSize.PILL_1X1, R.string.widget_supplements),
    BEDTIME("m_bedtime", TodayWidgetSize.PILL_1X1, R.string.widget_bedtime),
    BODY_AGE("m_bodyage", TodayWidgetSize.PILL_1X1, R.string.widget_body_age),
    WEIGHT("m_weight", TodayWidgetSize.PILL_1X1, R.string.widget_weight),
    STRAP_BATTERY("m_battery", TodayWidgetSize.PILL_1X1, R.string.widget_battery),
    CALORIES("calories", TodayWidgetSize.WIDE_2X1, R.string.widget_calories),
    // Two rings, eaten and burned today, as the Food page shows them as bars. Not in the RS-12b library.
    ENERGY_RINGS("enrings", TodayWidgetSize.DETAIL_2X2, R.string.widget_energy_rings),
    // RS-11f (C10): daily targets, laid out like the calories widget. The two zone targets are not in the RS-12b library.
    EFFORT_TARGET("efftgt", TodayWidgetSize.WIDE_2X1, R.string.widget_effort),
    ZONE2_TARGET("z2tgt", TodayWidgetSize.WIDE_2X1, R.string.widget_zone2),
    ZONE45_TARGET("z45tgt", TodayWidgetSize.WIDE_2X1, R.string.widget_zone45),
    SLEEP("sleep", TodayWidgetSize.WIDE_2X1, R.string.widget_last_night),
    GOALS("goals", TodayWidgetSize.WIDE_2X1, R.string.widget_goals),
    WEEKLY_GOALS("gweek", TodayWidgetSize.WIDE_2X1, R.string.widget_weekly_goals),
    MONTHLY_GOALS("gmonth", TodayWidgetSize.WIDE_2X1, R.string.widget_monthly_goals),
    GET_YOUNGER("gyoung", TodayWidgetSize.WIDE_2X1, R.string.widget_get_younger),
    ACHIEVEMENT_TARGET("achT", TodayWidgetSize.PILL_1X1, R.string.widget_achievement, idPrefix = "a"),
    TARGETS("targets", TodayWidgetSize.WIDE_2X1, R.string.widget_targets),
    HEAT_DAY("m_heat", TodayWidgetSize.PILL_1X1, R.string.widget_heat_day),

    // RS-12a: the new board widgets.
    BURNED("burn", TodayWidgetSize.PILL_1X1, R.string.widget_burned),
    KG_LIFTED("m_kglift", TodayWidgetSize.PILL_1X1, R.string.widget_kg_lifted),
    BEDTIME_COUNTDOWN("m_bedin", TodayWidgetSize.PILL_1X1, R.string.widget_bedtime_countdown),
    ANY_METRIC("kpi", TodayWidgetSize.PILL_1X1, R.string.widget_any_metric, idPrefix = "k"),
    WATER_GLASS("t_water", TodayWidgetSize.TALL_1X2, R.string.widget_water_glass),
    WEEK("week", TodayWidgetSize.TALL_1X2, R.string.widget_week, idPrefix = "w"),
    MUSCLE_LOAD("t_muscle", TodayWidgetSize.TALL_1X2, R.string.widget_muscle_load),
    CAFFEINE_CURVE("t_caf", TodayWidgetSize.TALL_1X2, R.string.widget_caffeine_curve),
    ENERGY_BARS("t_energy", TodayWidgetSize.TALL_1X2, R.string.widget_energy_bars),
    BURN_UP("burnup", TodayWidgetSize.WIDE_2X1, R.string.widget_burn_up, idPrefix = "u"),
    BURNED_TARGET("tburn", TodayWidgetSize.WIDE_2X1, R.string.widget_burned_target),
    STEPS_TARGET("tsteps", TodayWidgetSize.WIDE_2X1, R.string.widget_steps_target),
    LIMIT("limit", TodayWidgetSize.WIDE_2X1, R.string.widget_limit, idPrefix = "l"),
    DETOX("detox", TodayWidgetSize.DETAIL_2X2, R.string.widget_detox, idPrefix = "x");

    /** The sizes this widget can be placed at; anything else stored for it reads as [defaultSize]. */
    val sizes: Set<TodayWidgetSize>
        get() = when (this) {
            ACHIEVEMENT_TARGET -> setOf(TodayWidgetSize.PILL_1X1, TodayWidgetSize.WIDE_2X1, TodayWidgetSize.DETAIL_2X2)
            DETOX -> setOf(TodayWidgetSize.TALL_1X2, TodayWidgetSize.DETAIL_2X2)
            else -> setOf(defaultSize)
        }

    companion object {
        fun fromRaw(raw: String?): TodayWidgetType? = entries.firstOrNull { it.raw == raw }

        /**
         * The library (`TodayWidgets.dc.html` `LSEC`): four sections, each in the board's order. [ENERGY_RINGS],
         * [ZONE2_TARGET] and [ZONE45_TARGET] are absent on purpose: ones already placed keep working, new ones aren't offered.
         */
        val library: List<Pair<TodayWidgetSection, List<Pair<TodayWidgetType, TodayWidgetSize>>>> = listOf(
            TodayWidgetSection.SMALL to listOf(
                WATER, STEPS_PILL, BURNED, ENERGY, CAFFEINE_PILL, CAFFEINE_ACTIVE, MIND_PILL, KG_LIFTED, BEDTIME_COUNTDOWN,
                BEDTIME, SUPPLEMENTS, WEIGHT, BODY_AGE, STRAP_BATTERY, HEAT_DAY, ANY_METRIC, ACHIEVEMENT_TARGET,
            ).map { it to TodayWidgetSize.PILL_1X1 },
            TodayWidgetSection.TALL to listOf(
                DETOX, WATER_GLASS, WEEK, MUSCLE_LOAD, CAFFEINE_CURVE, ENERGY_BARS,
            ).map { it to TodayWidgetSize.TALL_1X2 },
            TodayWidgetSection.WIDE to listOf(
                BURN_UP, EFFORT_TARGET, CALORIES, BURNED_TARGET, STEPS_TARGET, LIMIT, ACHIEVEMENT_TARGET, SLEEP, GOALS,
            ).map { it to TodayWidgetSize.WIDE_2X1 },
            TodayWidgetSection.LARGE to listOf(
                DETOX to TodayWidgetSize.DETAIL_2X2,
                TARGETS to TARGETS.defaultSize,
                WEEKLY_GOALS to WEEKLY_GOALS.defaultSize,
                MONTHLY_GOALS to MONTHLY_GOALS.defaultSize,
                GET_YOUNGER to GET_YOUNGER.defaultSize,
                ACHIEVEMENT_TARGET to TodayWidgetSize.DETAIL_2X2,
            ),
        )
    }
}

/** One placed widget on the user's Today 2.0 grid. */
data class TodayWidgetPlacement(
    val id: String,
    val type: TodayWidgetType,
    val size: TodayWidgetSize = type.defaultSize,
    val badgeId: String? = null,
    val targetKeys: List<String>? = null,
    /** RS-12a (v3): what a pick-your-own widget shows, by [CONFIG_METRIC], [CONFIG_LIMIT] and the detox keys. */
    val config: Map<String, String> = emptyMap(),
) {
    companion object {
        const val CONFIG_METRIC = "metric"
        const val CONFIG_LIMIT = "limit"
        const val CONFIG_KIND = "kind"
        const val CONFIG_LENGTH = "length"
        const val CONFIG_START_DAY = "startDay"
    }
}

/**
 * Versioned Today 2.0 widget layout (`today.widgetLayoutV2`), whitelisted in [com.noop.data.BackupSettingsCodec].
 * Carries [version] (3 since RS-12a, which added [TodayWidgetPlacement.config]) so later changes can evolve without losing
 * user layouts, while keeping the v1 keys (`today.sectionOrder`, `today.hiddenSections`, `today.hostedCards`) untouched and restorable.
 */
data class TodayWidgetLayoutV2(
    val version: Int = CURRENT_VERSION,
    val widgets: List<TodayWidgetPlacement> = emptyList(),
) {
    companion object {
        const val CURRENT_VERSION = 3
    }

    /** An id not used by any placed widget: the type's raw id, or the next free number behind its prefix. */
    fun nextId(type: TodayWidgetType): String {
        val prefix = type.idPrefix ?: return type.raw
        val used = widgets.mapTo(HashSet()) { it.id }
        return generateSequence(1) { it + 1 }.map { "$prefix$it" }.first { it !in used }
    }
}

/**
 * Pure codec + SharedPreferences store for [TodayWidgetLayoutV2].
 */
object TodayWidgetLayoutPrefs {
    /** Canonical key — whitelisted in [com.noop.data.BackupSettingsCodec.WHITELIST]. */
    const val KEY_WIDGET_LAYOUT_V2 = "today.widgetLayoutV2"

    private const val KEY_V1_ORDER = "today.sectionOrder"
    private const val KEY_V1_HIDDEN = "today.hiddenSections"
    private const val KEY_V1_HOSTED = "today.hostedCards"

    /** Load the v2 widget layout, migrating from v1 prefs on first read without deleting v1 keys. */
    fun load(context: Context): TodayWidgetLayoutV2 {
        val prefs = NoopPrefs.of(context)
        val raw = prefs.getString(KEY_WIDGET_LAYOUT_V2, null)
        if (raw != null) return decode(raw)
        val migrated = migrateFromV1(
            v1OrderRaw = prefs.getString(KEY_V1_ORDER, null),
            v1HiddenRaw = prefs.getString(KEY_V1_HIDDEN, null),
            v1HostedRaw = prefs.getString(KEY_V1_HOSTED, null),
            hydrationEnabled = NoopPrefs.hydrationTracking(context),
        )
        // Only persist migrated v2 if v1 state existed; fresh installs stay clean until user edits.
        if (migrated.widgets.isNotEmpty()) {
            save(context, migrated)
        }
        return migrated
    }

    /** Persist the v2 widget layout. Never touches v1 keys so the old layout remains restorable. */
    fun save(context: Context, layout: TodayWidgetLayoutV2) {
        NoopPrefs.of(context).edit()
            .putString(KEY_WIDGET_LAYOUT_V2, encode(layout))
            .apply()
    }

    /**
     * Pure v1 → v2 migration (R2-S2-01).
     * - Fresh users (all v1 keys null/empty and hydration off): empty widget list (per `TodayWidgets.dc.html`:
     *   "Every widget is off until you add it.").
     * - Upgraders with v1 hosted cards or hydration enabled: seed matching v2 widgets (deduplicated) while
     *   leaving all v1 section order / hidden prefs intact.
     */
    fun migrateFromV1(
        v1OrderRaw: String?,
        v1HiddenRaw: String?,
        v1HostedRaw: String?,
        hydrationEnabled: Boolean = false,
    ): TodayWidgetLayoutV2 {
        val placements = ArrayList<TodayWidgetPlacement>()
        val seen = HashSet<String>()
        fun addType(type: TodayWidgetType) {
            if (seen.add(type.raw)) {
                placements.add(TodayWidgetPlacement(id = type.raw, type = type, size = type.defaultSize))
            }
        }
        if (hydrationEnabled) {
            addType(TodayWidgetType.WATER)
        }
        if (!v1HostedRaw.isNullOrBlank()) {
            runCatching {
                val arr = org.json.JSONArray(v1HostedRaw)
                for (i in 0 until arr.length()) {
                    val token = arr.optString(i, "")
                    when {
                        token.startsWith("sleep.") -> addType(TodayWidgetType.SLEEP)
                        token.contains("steps", ignoreCase = true) -> addType(TodayWidgetType.STEPS_PILL)
                        token.contains("calorie", ignoreCase = true) -> addType(TodayWidgetType.CALORIES)
                    }
                }
            }
        }
        // Preserve v1 section order / hidden awareness (no-op if empty, never discards v1).
        @Suppress("UNUSED_VARIABLE") val preservedOrder = TodayLayoutPrefs.decodeOrder(v1OrderRaw)
        @Suppress("UNUSED_VARIABLE") val preservedHidden = TodayLayoutPrefs.decodeHidden(v1HiddenRaw)
        return TodayWidgetLayoutV2(version = TodayWidgetLayoutV2.CURRENT_VERSION, widgets = placements)
    }

    /** Encode [layout] to compact JSON with an explicit `version` field. */
    fun encode(layout: TodayWidgetLayoutV2): String {
        val root = org.json.JSONObject()
        root.put("version", layout.version)
        val arr = org.json.JSONArray()
        for (w in layout.widgets) {
            val obj = org.json.JSONObject()
            obj.put("id", w.id)
            obj.put("type", w.type.raw)
            obj.put("size", w.size.raw)
            if (w.badgeId != null) obj.put("badgeId", w.badgeId)
            if (w.targetKeys != null) {
                val tArr = org.json.JSONArray()
                w.targetKeys.forEach { tArr.put(it) }
                obj.put("targetKeys", tArr)
            }
            if (w.config.isNotEmpty()) {
                val cObj = org.json.JSONObject()
                w.config.toSortedMap().forEach { (k, v) -> cObj.put(k, v) }
                obj.put("config", cObj)
            }
            arr.put(obj)
        }
        root.put("widgets", arr)
        return root.toString()
    }

    /**
     * Decode JSON into [TodayWidgetLayoutV2]. Unknown widget types and malformed entries are skipped safely.
     *
     * A layout older than v3 comes back as v3, in the same order. Its "Energy balance" widget showed calories burned, which
     * is now a widget of its own, so it becomes [TodayWidgetType.BURNED] and goes on showing the same number.
     */
    fun decode(raw: String?): TodayWidgetLayoutV2 {
        if (raw.isNullOrBlank()) return TodayWidgetLayoutV2()
        return runCatching {
            val root = org.json.JSONObject(raw)
            val version = root.optInt("version", TodayWidgetLayoutV2.CURRENT_VERSION)
                .coerceAtLeast(1)
            val arr = root.optJSONArray("widgets") ?: return TodayWidgetLayoutV2(version = version)
            val out = ArrayList<TodayWidgetPlacement>(arr.length())
            val seenIds = HashSet<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val stored = TodayWidgetType.fromRaw(obj.optString("type", "")) ?: continue
                val type = if (version < 3 && stored == TodayWidgetType.ENERGY) TodayWidgetType.BURNED else stored
                val id = if (type != stored) type.raw else obj.optString("id", "").ifBlank { type.raw }
                if (!seenIds.add(id)) continue
                val size = TodayWidgetSize.fromRaw(obj.optString("size", ""))?.takeIf { it in type.sizes } ?: type.defaultSize
                val badgeId = obj.optString("badgeId", "").takeIf { it.isNotEmpty() }
                val targetKeys = obj.optJSONArray("targetKeys")?.let { tArr ->
                    (0 until tArr.length()).mapNotNull { j -> tArr.optString(j, "").takeIf { it.isNotEmpty() } }
                }
                val config = obj.optJSONObject("config")?.let { c ->
                    c.keys().asSequence().associateWith { k -> c.optString(k, "") }.filterValues { it.isNotEmpty() }
                }.orEmpty()
                out.add(TodayWidgetPlacement(id, type, size, badgeId, targetKeys, config))
            }
            TodayWidgetLayoutV2(version = version.coerceAtLeast(TodayWidgetLayoutV2.CURRENT_VERSION), widgets = out)
        }.getOrDefault(TodayWidgetLayoutV2())
    }
}
