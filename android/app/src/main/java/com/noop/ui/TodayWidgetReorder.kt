package com.noop.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

// MARK: - Today 2.0 widget grid reorder state machine (R2-S2-02, R2-S2-07, TodayWidgets.dc.html)
//
// Pure Kotlin, plain-JVM testable state machine matching `TodayWidgets.dc.html`:
// - 450 ms long-press to pick up a widget (cancelled if pointer moves > 6 px before pickup)
// - Drag tracking (dx, dy) relative to the picked-up tile
// - Hit-test swap with 15% edge inset and 140 ms swap cooldown to prevent oscillation
// - Edge auto-scroll within 90 px of viewport top/bottom (ramping up to 14 px/frame ≈ 840 px/s)
// - Disabled while in Edit mode (library open) or setup dialog open
// - Non-gesture accessible reorder alternative (moveUp / moveDown) for TalkBack & Edit mode
// - Reduced-motion fallback policy

/** Axis-aligned rectangle in viewport coordinates, plain Kotlin so unit tests need no Android UI. */
data class WidgetBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    /** True when ([x], [y]) sits inside the inner (1 - 2 * [insetFraction]) core of this tile. */
    fun containsInset(x: Float, y: Float, insetFraction: Float): Boolean {
        val dx = width * insetFraction
        val dy = height * insetFraction
        return x > left + dx && x < right - dx && y > top + dy && y < bottom - dy
    }
}

/** Snapshot of the widget reorder gesture state machine. */
sealed interface WidgetDragPhase {
    data object Idle : WidgetDragPhase

    data class Holding(
        val key: String,
        val startX: Float,
        val startY: Float,
        val currentX: Float,
        val currentY: Float,
        val startedAtMs: Long,
    ) : WidgetDragPhase

    data class Dragging(
        val key: String,
        val startX: Float,
        val startY: Float,
        val currentX: Float,
        val currentY: Float,
        val dx: Float,
        val dy: Float,
        val lastSwapAtMs: Long,
        val autoScrollPxPerSec: Float,
    ) : WidgetDragPhase
}

/** Output of a state-machine step, separating pure state transitions from UI side effects. */
data class WidgetDragStep(
    val phase: WidgetDragPhase,
    val reorderedKeys: List<String>? = null,
    val triggerHaptic: Boolean = false,
)

/**
 * Pure reorder gesture state machine for the Today 2.0 widget grid (`TodayWidgets.dc.html` lines 355–399).
 */
object TodayWidgetReorderMachine {
    const val HOLD_DURATION_MS = 450L
    const val MOVE_CANCEL_SLOP_PX = 6f
    const val SWAP_COOLDOWN_MS = 140L
    const val HIT_INSET_FRACTION = 0.15f
    const val AUTO_SCROLL_EDGE_ZONE_PX = 90f
    /** Matches `TodayWidgets.dc.html`: up to 14 px per 16 ms frame (875 px/s). */
    const val AUTO_SCROLL_MAX_PX_PER_SEC = 875f

    /** Pointer down on widget [key]. Ignored when [editMode] or [setupOpen] is true. */
    fun onPointerDown(
        key: String,
        x: Float,
        y: Float,
        nowMs: Long,
        editMode: Boolean,
        setupOpen: Boolean = false,
    ): WidgetDragStep {
        if (editMode || setupOpen) return WidgetDragStep(WidgetDragPhase.Idle)
        return WidgetDragStep(
            WidgetDragPhase.Holding(
                key = key,
                startX = x,
                startY = y,
                currentX = x,
                currentY = y,
                startedAtMs = nowMs,
            ),
        )
    }

    /** Called when [HOLD_DURATION_MS] elapses while still holding the same pointer. */
    fun onHoldElapsed(phase: WidgetDragPhase, nowMs: Long): WidgetDragStep {
        val h = phase as? WidgetDragPhase.Holding ?: return WidgetDragStep(phase)
        if (nowMs - h.startedAtMs < HOLD_DURATION_MS) return WidgetDragStep(phase)
        return WidgetDragStep(
            phase = WidgetDragPhase.Dragging(
                key = h.key,
                startX = h.startX,
                startY = h.startY,
                currentX = h.currentX,
                currentY = h.currentY,
                dx = 0f,
                dy = 0f,
                lastSwapAtMs = 0L,
                autoScrollPxPerSec = 0f,
            ),
            triggerHaptic = true,
        )
    }

    /**
     * Pointer movement during [Holding] or [Dragging].
     * - While [Holding]: cancels to [Idle] if travel exceeds [MOVE_CANCEL_SLOP_PX].
     * - While [Dragging]: updates offset, calculates edge auto-scroll velocity, and swaps [order] when
     *   the pointer enters another widget's inset bounds after [SWAP_COOLDOWN_MS].
     */
    fun onPointerMove(
        phase: WidgetDragPhase,
        x: Float,
        y: Float,
        nowMs: Long,
        order: List<String>,
        tileBounds: Map<String, WidgetBounds>,
        viewportTop: Float,
        viewportBottom: Float,
        reorder: ((key: String, x: Float, y: Float) -> List<String>)? = null,
    ): WidgetDragStep = when (phase) {
        WidgetDragPhase.Idle -> WidgetDragStep(WidgetDragPhase.Idle)
        is WidgetDragPhase.Holding -> {
            if (abs(x - phase.startX) > MOVE_CANCEL_SLOP_PX || abs(y - phase.startY) > MOVE_CANCEL_SLOP_PX) {
                WidgetDragStep(WidgetDragPhase.Idle)
            } else {
                WidgetDragStep(phase.copy(currentX = x, currentY = y))
            }
        }
        is WidgetDragPhase.Dragging -> {
            val scrollV = autoScrollVelocity(y, viewportTop, viewportBottom)
            var nextOrder: List<String>? = null
            var lastSwap = phase.lastSwapAtMs
            if (nowMs - phase.lastSwapAtMs >= SWAP_COOLDOWN_MS) {
                val swapped = if (reorder != null) {
                    reorder(phase.key, x, y)
                } else {
                    val hitKey = tileBounds.entries.firstOrNull { (k, bounds) ->
                        k != phase.key && k in order && bounds.containsInset(x, y, HIT_INSET_FRACTION)
                    }?.key
                    if (hitKey != null) moveWidgetToTarget(order, phase.key, hitKey) else order
                }
                if (swapped != order) {
                    nextOrder = swapped
                    lastSwap = nowMs
                }
            }
            WidgetDragStep(
                phase = phase.copy(
                    currentX = x,
                    currentY = y,
                    dx = x - phase.startX,
                    dy = y - phase.startY,
                    lastSwapAtMs = lastSwap,
                    autoScrollPxPerSec = scrollV,
                ),
                reorderedKeys = nextOrder,
                triggerHaptic = nextOrder != null,
            )
        }
    }

    /** Pointer released or gesture cancelled: cleanly returns to [WidgetDragPhase.Idle]. */
    fun onPointerEnd(phase: WidgetDragPhase): WidgetDragStep = WidgetDragStep(WidgetDragPhase.Idle)

    /** Compute edge auto-scroll speed (px/sec): negative near top, positive near bottom, 0 in middle. */
    fun autoScrollVelocity(
        pointerY: Float,
        viewportTop: Float,
        viewportBottom: Float,
        edgeZonePx: Float = AUTO_SCROLL_EDGE_ZONE_PX,
        maxPxPerSec: Float = AUTO_SCROLL_MAX_PX_PER_SEC,
    ): Float {
        if (viewportBottom <= viewportTop || edgeZonePx <= 0f) return 0f
        return when {
            pointerY < viewportTop + edgeZonePx -> {
                val frac = min(1f, ((viewportTop + edgeZonePx) - pointerY) / edgeZonePx).coerceAtLeast(0f)
                -ceil(frac * maxPxPerSec)
            }
            pointerY > viewportBottom - edgeZonePx -> {
                val frac = min(1f, (pointerY - (viewportBottom - edgeZonePx)) / edgeZonePx).coerceAtLeast(0f)
                ceil(frac * maxPxPerSec)
            }
            else -> 0f
        }
    }

    /** Move [key] to [targetKey]'s index (splice semantics matching `TodayWidgets.dc.html:386`). */
    fun moveWidgetToTarget(order: List<String>, key: String, targetKey: String): List<String> {
        val from = order.indexOf(key)
        val to = order.indexOf(targetKey)
        if (from < 0 || to < 0 || from == to) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }

    // MARK: - Accessible non-gesture reorder alternative (R2-S2-07)

    fun canMoveUp(order: List<String>, key: String): Boolean = order.indexOf(key) > 0

    fun canMoveDown(order: List<String>, key: String): Boolean {
        val idx = order.indexOf(key)
        return idx >= 0 && idx < order.lastIndex
    }

    fun moveWidgetUp(order: List<String>, key: String): List<String> {
        val idx = order.indexOf(key)
        if (idx <= 0) return order
        return order.toMutableList().apply { add(idx - 1, removeAt(idx)) }
    }

    fun moveWidgetDown(order: List<String>, key: String): List<String> {
        val idx = order.indexOf(key)
        if (idx < 0 || idx >= order.lastIndex) return order
        return order.toMutableList().apply { add(idx + 1, removeAt(idx)) }
    }

    /** Visual drag styling under normal vs reduced-motion accessibility settings (R2-S2-07). */
    fun liftedScale(isDragged: Boolean, reduceMotion: Boolean): Float = when {
        !isDragged -> 1f
        reduceMotion -> 1f
        else -> 1.04f
    }

    fun siblingAlpha(isAnyDragging: Boolean, isDragged: Boolean): Float = when {
        !isAnyDragging || isDragged -> 1f
        else -> 0.78f
    }
}
