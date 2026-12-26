package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RS-12h + RS-14 #3: verifies the single Ridge Metrics registry, guide-page coverage,
 * "What it means" directionality (higher/lower/baseline), search, and `#kinds` route.
 */
class Rs12hRidgeMetricsTest {

    private val directionalityPattern = Regex(
        """higher|lower|closer to|neither higher nor lower|steadier|inside your own normal""",
        RegexOption.IGNORE_CASE,
    )

    @Test
    fun registryHasSixGroupsWithCoreFirstAndThirtyNineMetrics() {
        assertEquals(
            listOf("Core Metrics", "Sleep", "Recovery and vitals", "Effort and training", "Fitness and age", "Food, drink and mind"),
            RidgeMetricGroup.entries.map { it.canonicalTitle },
        )
        assertEquals(39, RidgeMetricsRegistry.entries.size)
        // Unique keys and unique GuideScores across the 39 entries.
        assertEquals(39, RidgeMetricsRegistry.entries.map { it.key }.toSet().size)
        assertEquals(39, RidgeMetricsRegistry.entries.map { it.guideScore }.toSet().size)
        // RS-12h rule: Vitality stays off the 39-metric board list (its GuideScore.VITALITY still works).
        assertTrue(RidgeMetricsRegistry.entries.none { it.guideScore == GuideScore.VITALITY })
    }

    @Test
    fun everyRegistryEntryHasCompleteGuidePage() {
        for (entry in RidgeMetricsRegistry.entries) {
            val guide = guideContent(entry.guideScore)
            assertEquals("GuideScore mismatch for ${entry.key}", entry.guideScore, guide.score)
            assertTrue("Blank title for ${entry.key}", guide.title.isNotBlank())
            assertTrue("Blank scale for ${entry.key}", guide.scale.isNotBlank())
            assertTrue("Blank intro for ${entry.key}", guide.intro.isNotBlank())
            assertTrue("Blank measures for ${entry.key}", guide.measures.isNotBlank())
            assertTrue("Blank captured for ${entry.key}", guide.captured.isNotBlank())
            assertTrue("Blank means for ${entry.key}", guide.means.isNotBlank())
            assertTrue("Blank note for ${entry.key}", guide.note.isNotBlank())
            assertTrue("Empty inputs for ${entry.key}", guide.inputs.isNotEmpty())
        }
    }

    @Test
    fun everyRegistryEntryAndEveryInsightsMetricHasWhatItMeansWithDirectionality() {
        for (entry in RidgeMetricsRegistry.entries) {
            assertTrue("Blank summary for ${entry.key}", entry.summary.isNotBlank())
            assertTrue("Blank whatItMeans for ${entry.key}", entry.whatItMeans.isNotBlank())
            assertTrue(
                "Missing higher/lower directionality in whatItMeans for ${entry.key}: ${entry.whatItMeans}",
                directionalityPattern.containsMatchIn(entry.whatItMeans),
            )
        }
        // RS-14 #3: every Insights catalog entry gets a "What it means" with directionality from the registry.
        for (cat in MetricCatalog.entries) {
            val about = exploreAboutText(cat.key)
            assertNotNull("Missing Insights 'What it means' for MetricCatalog key '${cat.key}'", about)
            assertTrue(
                "Missing directionality in Insights 'What it means' for '${cat.key}': $about",
                directionalityPattern.containsMatchIn(about!!),
            )
        }
    }

    @Test
    fun searchMatchesNameSummaryDescriptionKeywordsAndSubscript() {
        assertEquals(39, RidgeMetricsRegistry.search("").size)
        assertEquals(39, RidgeMetricsRegistry.search("   ").size)

        val vo2Hits = RidgeMetricsRegistry.search("vo2")
        assertTrue(vo2Hits.any { it.key == "vo2" })
        assertTrue(vo2Hits.any { it.key == "fitage" })

        val respHits = RidgeMetricsRegistry.search("respiratory")
        assertTrue(respHits.any { it.key == "resp" })

        val strapHits = RidgeMetricsRegistry.search("strap")
        assertTrue(strapHits.any { it.key == "hr" })
        assertTrue(strapHits.any { it.key == "steps" })

        val emptyHits = RidgeMetricsRegistry.search("zzzznotametric")
        assertTrue(emptyHits.isEmpty())
    }

    @Test
    fun kindsRouteAndLabelsResolveCleanly() {
        assertEquals("ridge_metrics", ridgeMetricsRoute(openKinds = false))
        assertEquals(RIDGE_METRICS_KINDS_ROUTE, ridgeMetricsRoute(openKinds = true))
        assertEquals(Destination.RidgeMetrics, Destination.forRoute("ridge_metrics"))
        assertEquals(Destination.RidgeMetrics, Destination.forRoute(RIDGE_METRICS_KINDS_ROUTE))
        assertEquals(4, MetricDataTag.entries.size)
        assertEquals(
            listOf("Strap", "Imported", "Derived", "Ridge Formula"),
            MetricDataTag.entries.map { it.displayName },
        )
    }
}
