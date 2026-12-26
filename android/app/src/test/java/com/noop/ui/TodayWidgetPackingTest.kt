package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TodayWidgetPackingTest {
    private fun spot(column: Int, y: Int) = WidgetSpot(column, y)

    @Test fun aPillGoesUnderTheShorterColumnBesideATallTile() {
        val packed = packWidgets(listOf(false, false, false), listOf(64, 140, 64), gap = 12)
        assertEquals(listOf(spot(0, 0), spot(1, 0), spot(0, 76)), packed.spots)
        assertEquals(140, packed.height)
    }

    @Test fun aLaterPillFillsTheSpaceAWideCardLeft() {
        val packed = packWidgets(listOf(false, true, false), listOf(64, 100, 64), gap = 12)
        assertEquals(listOf(spot(0, 0), spot(0, 76), spot(1, 0)), packed.spots)
        assertEquals(176, packed.height)
    }

    @Test fun nothingPlacedNeedsNoHeight() {
        assertEquals(0, packWidgets(emptyList(), emptyList(), gap = 12).height)
    }

    @Test fun aPillDraggedUnderItsNeighbourLandsThereAndStays() {
        val grid = WidgetGridGeometry().apply {
            width = 412
            columnGap = 12
            rowGap = 12
            heights.putAll(mapOf("water" to 64, "sleep" to 140, "steps" to 64))
        }
        // Held over the space under "steps", which is in the left column beside the tall sleep tile.
        val moved = orderNearest(listOf("water", "sleep", "steps"), "water", x = 100f, y = 108f, grid = grid)
        assertEquals(listOf("steps", "sleep", "water"), moved)
        assertEquals(moved, orderNearest(moved, "water", x = 100f, y = 108f, grid = grid))
    }
}
