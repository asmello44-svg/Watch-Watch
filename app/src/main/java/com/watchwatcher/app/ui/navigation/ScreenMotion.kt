package com.watchwatcher.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.navigation.NavBackStackEntry
import androidx.navigationevent.NavigationEvent

/**
 * Screen changes, after Material motion.
 *
 * - Between tabs (see [TabStack]), the two screens move side by side like pages, towards the side of
 *   the tab being opened. A swipe moves them with the finger and finishes the move from there.
 * - A screen opened on top of a tab (a watch, a tracker, settings) slides in from the side over the
 *   one below, which moves back a little, and Back slides it away again, following the finger when
 *   Back is a swipe from the screen's edge. The screens don't fade: cross-fading drew both
 *   half-transparent on top of each other for a moment.
 *
 * (Navigation's own default is a 700 ms crossfade that shows both screens at once.)
 */
internal object ScreenMotion {
    /** How long a tab switch takes. */
    const val TAB_MS = 320
    val TabEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f) // Material's emphasized curve

    /**
     * How tabs finish a swipe, or ease back from one that didn't go through: carrying on from the
     * finger's speed and settling without a bounce, as a pager does.
     */
    val swipeSettle: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

    private val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private const val PUSH_MS = 350
    private const val POP_MS = 300

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(SlideDirection.Start, tween(PUSH_MS, easing = emphasizedDecelerate))
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(SlideDirection.Start, tween(PUSH_MS, easing = emphasizedDecelerate)) { it / 4 }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        slideIntoContainer(SlideDirection.End, tween(POP_MS, easing = emphasizedDecelerate)) { it / 4 }
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        slideOutOfContainer(SlideDirection.End, tween(POP_MS, easing = emphasizedDecelerate))
    }

    /*
     * Back by swiping in from the edge of the screen (Android's predictive back). The same slide as
     * the Back button, following the gesture: the screen moves the way the finger goes, the one below
     * drifts back into place, and letting go finishes the slide from there (or a cancelled gesture
     * slides it back). Evenly paced, so the screen keeps step with the finger rather than racing ahead.
     *
     * (Left unset, Navigation shrinks the screen to 70% while the finger moves and, once the finger
     * lifts, has nothing left to animate: the shrunken screen sat still, then vanished.)
     */
    val predictivePopEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { edge ->
        slideIntoContainer(gestureDirection(edge), tween(POP_MS, easing = LinearEasing)) { it / 4 }
    }

    val predictivePopExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { edge ->
        slideOutOfContainer(gestureDirection(edge), tween(POP_MS, easing = LinearEasing))
    }

    /** The way a back swipe moves: away from the edge it started at (a swipe from the right goes left). */
    private fun gestureDirection(edge: Int): SlideDirection = when (edge) {
        NavigationEvent.EDGE_LEFT -> SlideDirection.Right
        NavigationEvent.EDGE_RIGHT -> SlideDirection.Left
        else -> SlideDirection.End
    }
}
