package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R2-S2-01: pure-JVM unit tests for Today 2.0 widget layout persistence & v1 migration. */
class TodayWidgetLayoutPrefsTest {

    @Test
    fun freshInstallMigration_startsEmpty() {
        val migrated = TodayWidgetLayoutPrefs.migrateFromV1(
            v1OrderRaw = null,
            v1HiddenRaw = null,
            v1HostedRaw = null,
            hydrationEnabled = false,
        )
        assertEquals(TodayWidgetLayoutV2.CURRENT_VERSION, migrated.version)
        assertTrue(migrated.widgets.isEmpty())
    }

    @Test
    fun upgraderMigration_mapsHostedCardsAndHydrationWithoutLosingV1() {
        val migrated = TodayWidgetLayoutPrefs.migrateFromV1(
            v1OrderRaw = "hero,synthesis,keyMetrics",
            v1HiddenRaw = "liveSession",
            v1HostedRaw = """["sleep.sleepMarks","trends.steps","trends.calories"]""",
            hydrationEnabled = true,
        )
        assertEquals(TodayWidgetLayoutV2.CURRENT_VERSION, migrated.version)
        assertEquals(
            listOf(
                TodayWidgetType.WATER,
                TodayWidgetType.SLEEP,
                TodayWidgetType.STEPS_PILL,
                TodayWidgetType.CALORIES,
            ),
            migrated.widgets.map { it.type },
        )
        // v1 decode remains intact and unaffected
        assertEquals(
            TodaySection.HERO,
            TodayLayoutPrefs.decodeOrder("hero,synthesis,keyMetrics").first(),
        )
    }

    @Test
    fun encodeDecode_roundTripsVersionOrderSizesAndConfig() {
        val original = TodayWidgetLayoutV2(
            widgets = listOf(
                TodayWidgetPlacement("water", TodayWidgetType.WATER, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("m_weight", TodayWidgetType.WEIGHT, TodayWidgetSize.PILL_1X1),
                TodayWidgetPlacement("sleep", TodayWidgetType.SLEEP, TodayWidgetSize.WIDE_2X1),
                TodayWidgetPlacement(
                    id = "a1",
                    type = TodayWidgetType.ACHIEVEMENT_TARGET,
                    size = TodayWidgetSize.DETAIL_2X2,
                    badgeId = "steps25",
                ),
                TodayWidgetPlacement(
                    id = "targets",
                    type = TodayWidgetType.TARGETS,
                    size = TodayWidgetSize.WIDE_2X1,
                    targetKeys = listOf("active", "water", "caf"),
                ),
                TodayWidgetPlacement(
                    id = "x1",
                    type = TodayWidgetType.DETOX,
                    size = TodayWidgetSize.TALL_1X2,
                    config = mapOf("kind" to "alc", "length" to "14", "startDay" to "2026-12-20"),
                ),
            ),
        )
        val encoded = TodayWidgetLayoutPrefs.encode(original)
        assertTrue(encoded.contains("\"version\":3"))
        val decoded = TodayWidgetLayoutPrefs.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun decode_skipsUnknownTypesDuplicatesAndMalformedJson() {
        val json = """
            {"version":2,"widgets":[
              {"id":"water","type":"water","size":"s11"},
              {"id":"bogus","type":"not_real","size":"s11"},
              {"id":"water","type":"water","size":"s11"},
              {"id":"sleep","type":"sleep","size":"bad_size"}
            ]}
        """.trimIndent()
        val decoded = TodayWidgetLayoutPrefs.decode(json)
        assertEquals(2, decoded.widgets.size)
        assertEquals("water", decoded.widgets[0].id)
        assertEquals(TodayWidgetSize.WIDE_2X1, decoded.widgets[1].size)

        assertEquals(TodayWidgetLayoutV2(), TodayWidgetLayoutPrefs.decode("not json"))
        assertEquals(TodayWidgetLayoutV2(), TodayWidgetLayoutPrefs.decode(null))
    }

    /** RS-12a: every v2 widget is still there, in its place, and the energy one goes on showing calories burned. */
    @Test
    fun v2LayoutLoadsIntoV3WithNothingLostOrMoved() {
        val v2Types = listOf(
            "sleep", "energy", "water", "m_stack", "m_weight", "achT", "targets", "enrings", "z2tgt", "z45tgt", "gyoung",
            "cafpill", "cafact", "steppill", "mindpill", "m_bedtime", "m_bodyage", "m_battery", "calories", "efftgt", "goals", "gweek",
            "gmonth", "m_heat",
        )
        val json = """{"version":2,"widgets":[${v2Types.joinToString(",") { """{"id":"${if (it == "achT") "a4" else it}","type":"$it","size":"tall"}""" }}]}"""
        val decoded = TodayWidgetLayoutPrefs.decode(json)
        assertEquals(3, decoded.version)
        assertEquals(v2Types.map { if (it == "energy") "burn" else it }, decoded.widgets.map { it.type.raw })
        assertEquals("a4", decoded.widgets[5].id)
        // Saved again and read back, it is the same layout: the change happens once.
        assertEquals(decoded, TodayWidgetLayoutPrefs.decode(TodayWidgetLayoutPrefs.encode(decoded)))
    }

    @Test
    fun energyBalanceAddedInV3StaysEnergyBalance() {
        val layout = TodayWidgetLayoutV2(widgets = listOf(TodayWidgetPlacement("energy", TodayWidgetType.ENERGY)))
        assertEquals(TodayWidgetType.ENERGY, TodayWidgetLayoutPrefs.decode(TodayWidgetLayoutPrefs.encode(layout)).widgets.single().type)
    }

    @Test
    fun widgetsThatRepeatGetTheirOwnIds() {
        var layout = TodayWidgetLayoutV2()
        val repeating = TodayWidgetType.entries.filter { it.idPrefix != null }
        assertEquals(6, repeating.size)
        repeat(3) {
            repeating.forEach { t ->
                layout = layout.copy(widgets = layout.widgets + newPlacement(layout.nextId(t), t, t.defaultSize, layout.widgets, TodayWidgetsData()))
            }
        }
        assertEquals(18, layout.widgets.map { it.id }.toSet().size)
        assertEquals(layout, TodayWidgetLayoutPrefs.decode(TodayWidgetLayoutPrefs.encode(layout)))
        // Removing the middle one frees its id without disturbing the others.
        val gap = layout.copy(widgets = layout.widgets.filterNot { it.id == "k2" })
        assertEquals("k2", gap.nextId(TodayWidgetType.ANY_METRIC))
        assertEquals("water", gap.nextId(TodayWidgetType.WATER))
        // Each new one starts on something the others do not show.
        assertEquals(listOf("rhr", "hrv", "recovery"), layout.widgets.filter { it.type == TodayWidgetType.ANY_METRIC }.map { it.config["metric"] })
    }

    @Test
    fun libraryOffersEveryWidgetButTheThreeRetiredOnes() {
        val offered = TodayWidgetType.library.flatMap { it.second }
        assertEquals(offered.size, offered.toSet().size)
        offered.forEach { (type, size) -> assertTrue("$type at $size", size in type.sizes) }
        assertEquals(
            setOf(TodayWidgetType.ENERGY_RINGS, TodayWidgetType.ZONE2_TARGET, TodayWidgetType.ZONE45_TARGET),
            TodayWidgetType.entries.toSet() - offered.map { it.first }.toSet(),
        )
    }
}
