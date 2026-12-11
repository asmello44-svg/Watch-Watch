package com.watchwatcher.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What a horizontal swipe asks for: the next page (+1) or the previous one (-1); 0 for neither. */
object SwipeDecision {
    /**
     * [dragPx] is how far the finger moved (negative = towards the left) and [velocityPx] how fast it was
     * going when it lifted. A quick flick counts even when short; a slow drag has to go [distancePx].
     */
    fun direction(dragPx: Float, velocityPx: Float, distancePx: Float, flingPx: Float, rtl: Boolean): Int {
        val fast = abs(velocityPx) >= flingPx
        val towardsLeft = when {
            fast && dragPx != 0f && (velocityPx < 0) != (dragPx < 0) -> return 0 // dragged, then flicked back
            fast -> velocityPx < 0
            abs(dragPx) >= distancePx -> dragPx < 0
            else -> return 0
        }
        // Swiping towards the left brings in what's to the right: the next page (mirrored right-to-left).
        val next = if (rtl) !towardsLeft else towardsLeft
        return if (next) 1 else -1
    }
}

/**
 * Lets a sideways swipe move to the next or previous page (a tab), with the content following the
 * finger a little (up to [maxShift]) so the gesture is visible. When the swipe goes through, the pull
 * eases away on [followThrough]: give it the page change's own timing, and make the page change
 * travel further than [maxShift], so both pages keep moving the way the finger went. Carousels, chip rows and text fields inside keep their
 * own sideways drags, and vertical scrolling is unaffected.
 */
fun Modifier.swipeBetweenPages(
    enabled: Boolean = true,
    canGo: (direction: Int) -> Boolean,
    onGo: (direction: Int) -> Unit,
    followThrough: AnimationSpec<Float> = spring(stiffness = Spring.StiffnessMediumLow),
    maxShift: Dp = 24.dp,
): Modifier = composed {
    val currentCanGo by rememberUpdatedState(canGo)
    val currentOnGo by rememberUpdatedState(onGo)
    val currentFollowThrough by rememberUpdatedState(followThrough)
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val distancePx = with(density) { 72.dp.toPx() }
    val flingPx = with(density) { 500.dp.toPx() }
    val maxShiftPx = with(density) { maxShift.toPx() }
    // The offset stays applied when swiping turns off, e.g. because the tab a swipe opened reopens on
    // a watch page: dropping it mid-way would make the page jump instead of easing back.
    val follow = Modifier.graphicsLayer { translationX = offset.value }
    LaunchedEffect(enabled) { if (!enabled && !offset.isRunning && offset.value != 0f) offset.animateTo(0f) }
    if (!enabled) return@composed follow
    Modifier
        .pointerInput(rtl) {
            val velocity = VelocityTracker()
            var dragged = 0f
            fun settle(spec: AnimationSpec<Float>) = scope.launch { offset.animateTo(0f, spec) }
            val springBack = spring<Float>(stiffness = Spring.StiffnessMediumLow)
            detectHorizontalDragGestures(
                onDragStart = { velocity.resetTracking(); dragged = 0f },
                onDragEnd = {
                    val dir = SwipeDecision.direction(dragged, velocity.calculateVelocity().x, distancePx, flingPx, rtl)
                    if (dir != 0 && currentCanGo(dir)) {
                        // The next page slides in on [followThrough]; easing the offset away on the same
                        // curve keeps both pages moving one way, without a bounce back first.
                        currentOnGo(dir)
                        settle(currentFollowThrough)
                    } else {
                        settle(springBack)
                    }
                },
                onDragCancel = { settle(springBack) },
            ) { change, dx ->
                change.consume()
                velocity.addPosition(change.uptimeMillis, change.position)
                dragged += dx
                val dir = SwipeDecision.direction(dragged, 0f, 0f, Float.MAX_VALUE, rtl)
                // Past the first or last page the content barely moves, so it's clear there's nothing there.
                val pull = if (dir == 0 || currentCanGo(dir)) 0.3f else 0.1f
                scope.launch { offset.snapTo((dragged * pull).coerceIn(-maxShiftPx, maxShiftPx)) }
            }
        }
        .then(follow)
}
