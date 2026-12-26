package com.noop.ui

// MARK: - Today widget grid packing (two columns, no holes where a later widget fits)

/** Where one widget sits: its column (0 left, 1 right; wide widgets use 0) and its top in pixels. */
internal data class WidgetSpot(val column: Int, val y: Int)

/** Every widget's spot, in the order given, and the height the grid needs. */
internal data class WidgetPacking(val spots: List<WidgetSpot>, val height: Int)

/**
 * Places widgets in order, each narrow one in whichever column is shorter. A wide widget starts below both
 * columns; the space that leaves under the shorter one is kept for the next narrow widget that fits it.
 */
internal fun packWidgets(wide: List<Boolean>, heights: List<Int>, gap: Int): WidgetPacking {
    class Hole(val column: Int, var y: Int, var room: Int)

    val next = intArrayOf(0, 0)
    val holes = ArrayList<Hole>()
    val spots = wide.indices.map { i ->
        val height = heights[i]
        if (wide[i]) {
            val y = maxOf(next[0], next[1])
            for (column in 0..1) if (next[column] < y) holes.add(Hole(column, next[column], y - next[column]))
            next[0] = y + height + gap
            next[1] = next[0]
            WidgetSpot(0, y)
        } else {
            val hole = holes.firstOrNull { it.room >= height + gap }
            if (hole != null) {
                val spot = WidgetSpot(hole.column, hole.y)
                hole.y += height + gap
                hole.room -= height + gap
                spot
            } else {
                val column = if (next[0] <= next[1]) 0 else 1
                val spot = WidgetSpot(column, next[column])
                next[column] += height + gap
                spot
            }
        }
    }
    return WidgetPacking(spots, (maxOf(next[0], next[1]) - gap).coerceAtLeast(0))
}

/** The grid as last measured, in pixels: enough to say where any order of the widgets would put them. */
internal class WidgetGridGeometry {
    var originX = 0f
    var originY = 0f
    var width = 0
    var columnGap = 0
    var rowGap = 0
    val heights = HashMap<String, Int>()
    val wide = HashMap<String, Boolean>()
}

/**
 * The order that centres [key] nearest ([x], [y]) in grid coordinates, trying it in every position and swapped
 * with every other widget. [order] is kept unless another is strictly nearer, so each move brings the widget
 * closer to the finger and a drag cannot flip to and fro.
 */
internal fun orderNearest(order: List<String>, key: String, x: Float, y: Float, grid: WidgetGridGeometry): List<String> {
    val current = order.indexOf(key)
    if (current < 0) return order
    val rest = order - key
    val half = (grid.width - grid.columnGap) / 2
    val width = if (grid.wide[key] == true) grid.width else half
    fun distance(candidate: List<String>): Float {
        val spot = packWidgets(
            candidate.map { grid.wide[it] == true },
            candidate.map { grid.heights[it] ?: 0 },
            grid.rowGap,
        ).spots[candidate.indexOf(key)]
        val dx = (if (spot.column == 0) 0 else half + grid.columnGap) + width / 2f - x
        val dy = spot.y + (grid.heights[key] ?: 0) / 2f - y
        return dx * dx + dy * dy
    }
    val inserted = (0..rest.size).asSequence().map { index -> rest.toMutableList().apply { add(index, key) } }
    val swapped = order.indices.asSequence().map { other ->
        order.toMutableList().also {
            it[current] = order[other]
            it[other] = key
        }
    }
    var best = order
    var bestDistance = distance(order)
    for (candidate in inserted + swapped) {
        val d = distance(candidate)
        if (d < bestDistance) {
            best = candidate
            bestDistance = d
        }
    }
    return best
}
