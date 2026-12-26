package com.noop.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R2-S2-02 & R2-S2-07: pure-JVM unit tests for the Today 2.0 widget reorder state machine and accessible reorder. */
class TodayWidgetReorderTest {

    private val order = listOf("water", "energy", "sleep", "steps")
    private val bounds = mapOf(
        "water" to WidgetBounds(0f, 0f, 180f, 62f),
        "energy" to WidgetBounds(188f, 0f, 368f, 62f),
        "sleep" to WidgetBounds(0f, 72f, 368f, 200f),
        "steps" to WidgetBounds(0f, 210f, 180f, 272f),
    )

    @Test
    fun hold450ms_promotesToDraggingWithHaptic() {
        val down = TodayWidgetReorderMachine.onPointerDown("water", 50f, 30f, nowMs = 1000L, editMode = false)
        assertTrue(down.phase is WidgetDragPhase.Holding)

        val tooEarly = TodayWidgetReorderMachine.onHoldElapsed(down.phase, nowMs = 1400L)
        assertTrue(tooEarly.phase is WidgetDragPhase.Holding)
        assertFalse(tooEarly.triggerHaptic)

        val ready = TodayWidgetReorderMachine.onHoldElapsed(down.phase, nowMs = 1450L)
        assertTrue(ready.phase is WidgetDragPhase.Dragging)
        assertTrue(ready.triggerHaptic)
        assertEquals("water", (ready.phase as WidgetDragPhase.Dragging).key)
    }

    @Test
    fun moveBeyondSlopBefore450ms_cancelsHoldToIdle() {
        val down = TodayWidgetReorderMachine.onPointerDown("water", 50f, 30f, nowMs = 1000L, editMode = false)
        val withinSlop = TodayWidgetReorderMachine.onPointerMove(
            down.phase, x = 55f, y = 34f, nowMs = 1100L, order = order,
            tileBounds = bounds, viewportTop = 0f, viewportBottom = 800f,
        )
        assertTrue(withinSlop.phase is WidgetDragPhase.Holding)

        val pastSlop = TodayWidgetReorderMachine.onPointerMove(
            withinSlop.phase, x = 60f, y = 30f, nowMs = 1200L, order = order,
            tileBounds = bounds, viewportTop = 0f, viewportBottom = 800f,
        )
        assertEquals(WidgetDragPhase.Idle, pastSlop.phase)
    }

    @Test
    fun editModeOrSetupOpen_blocksDragPickup() {
        val editDown = TodayWidgetReorderMachine.onPointerDown("water", 50f, 30f, nowMs = 1000L, editMode = true)
        assertEquals(WidgetDragPhase.Idle, editDown.phase)

        val setupDown = TodayWidgetReorderMachine.onPointerDown(
            "water", 50f, 30f, nowMs = 1000L, editMode = false, setupOpen = true,
        )
        assertEquals(WidgetDragPhase.Idle, setupDown.phase)
    }

    @Test
    fun dragIntoTargetInset_swapsAndRespects140msCooldown() {
        val down = TodayWidgetReorderMachine.onPointerDown("water", 50f, 30f, nowMs = 1000L, editMode = false)
        val dragging = TodayWidgetReorderMachine.onHoldElapsed(down.phase, nowMs = 1450L).phase

        // Edge of "energy" (inside outer 15% margin) must NOT swap
        val edgeMove = TodayWidgetReorderMachine.onPointerMove(
            dragging, x = 195f, y = 30f, nowMs = 1500L, order = order,
            tileBounds = bounds, viewportTop = 0f, viewportBottom = 800f,
        )
        assertNull(edgeMove.reorderedKeys)

        // Centre of "energy" swaps
        val swap1 = TodayWidgetReorderMachine.onPointerMove(
            edgeMove.phase, x = 270f, y = 30f, nowMs = 1600L, order = order,
            tileBounds = bounds, viewportTop = 0f, viewportBottom = 800f,
        )
        assertEquals(listOf("energy", "water", "sleep", "steps"), swap1.reorderedKeys)
        assertTrue(swap1.triggerHaptic)

        // Immediate move onto "sleep" within 140 ms cooldown must NOT swap yet
        val cooldown = TodayWidgetReorderMachine.onPointerMove(
            swap1.phase, x = 150f, y = 130f, nowMs = 1700L, order = swap1.reorderedKeys!!,
            tileBounds = bounds, viewportTop = 0f, viewportBottom = 800f,
        )
        assertNull(cooldown.reorderedKeys)

        // After 140 ms cooldown, moving onto "sleep" swaps
        val swap2 = TodayWidgetReorderMachine.onPointerMove(
            cooldown.phase, x = 150f, y = 130f, nowMs = 1750L, order = swap1.reorderedKeys!!,
            tileBounds = bounds, viewportTop = 0f, viewportBottom = 800f,
        )
        assertEquals(listOf("energy", "sleep", "water", "steps"), swap2.reorderedKeys)
    }

    @Test
    fun autoScrollVelocity_triggersNearTopAndBottomEdgesOnly() {
        val topV = TodayWidgetReorderMachine.autoScrollVelocity(pointerY = 20f, viewportTop = 0f, viewportBottom = 800f)
        assertTrue("near top should scroll up (negative)", topV < 0f)

        val midV = TodayWidgetReorderMachine.autoScrollVelocity(pointerY = 400f, viewportTop = 0f, viewportBottom = 800f)
        assertEquals(0f, midV, 0.001f)

        val botV = TodayWidgetReorderMachine.autoScrollVelocity(pointerY = 780f, viewportTop = 0f, viewportBottom = 800f)
        assertTrue("near bottom should scroll down (positive)", botV > 0f)
    }

    @Test
    fun pointerEnd_resetsToIdle() {
        val down = TodayWidgetReorderMachine.onPointerDown("water", 50f, 30f, nowMs = 1000L, editMode = false)
        val dragging = TodayWidgetReorderMachine.onHoldElapsed(down.phase, nowMs = 1450L).phase
        assertEquals(WidgetDragPhase.Idle, TodayWidgetReorderMachine.onPointerEnd(dragging).phase)
    }

    @Test
    fun accessibleMoveUpAndDown_respectBoundaries() {
        assertFalse(TodayWidgetReorderMachine.canMoveUp(order, "water"))
        assertTrue(TodayWidgetReorderMachine.canMoveDown(order, "water"))
        assertTrue(TodayWidgetReorderMachine.canMoveUp(order, "steps"))
        assertFalse(TodayWidgetReorderMachine.canMoveDown(order, "steps"))

        assertEquals(listOf("energy", "water", "sleep", "steps"), TodayWidgetReorderMachine.moveWidgetDown(order, "water"))
        assertEquals(listOf("water", "energy", "steps", "sleep"), TodayWidgetReorderMachine.moveWidgetUp(order, "steps"))
        assertEquals(order, TodayWidgetReorderMachine.moveWidgetUp(order, "water"))
        assertEquals(order, TodayWidgetReorderMachine.moveWidgetDown(order, "steps"))
    }

    @Test
    fun reducedMotion_suppressesLiftScaleWhileKeepingSiblingDimming() {
        assertEquals(1.04f, TodayWidgetReorderMachine.liftedScale(isDragged = true, reduceMotion = false), 0.001f)
        assertEquals(1.0f, TodayWidgetReorderMachine.liftedScale(isDragged = true, reduceMotion = true), 0.001f)
        assertEquals(0.78f, TodayWidgetReorderMachine.siblingAlpha(isAnyDragging = true, isDragged = false), 0.001f)
        assertEquals(1.0f, TodayWidgetReorderMachine.siblingAlpha(isAnyDragging = true, isDragged = true), 0.001f)
    }
}
