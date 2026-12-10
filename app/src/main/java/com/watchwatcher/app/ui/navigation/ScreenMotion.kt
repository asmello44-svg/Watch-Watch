package com.watchwatcher.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute

/**
 * Screen changes, after Material motion: a quick fade-through between tabs, and a short
 * slide for screens opened on top of a tab (a watch, a tracker, settings) and back.
 * (Navigation's own default is a 700 ms crossfade that shows both screens at once.)
 */
internal object ScreenMotion {
    private val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private val emphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    private const val SLIDE_MS = 300
    private const val FADE_IN_MS = 210
    private const val FADE_OUT_MS = 90

    private val tabRoutes = TopLevel.entries.map { it.route::class }

    private fun NavBackStackEntry.isTab() = tabRoutes.any { destination.hasRoute(it) }

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs() =
        initialState.isTab() && targetState.isTab()

    private val fadeThroughIn: EnterTransition =
        fadeIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS, easing = LinearOutSlowInEasing)) +
            scaleIn(tween(FADE_IN_MS, delayMillis = FADE_OUT_MS, easing = LinearOutSlowInEasing), initialScale = 0.97f)

    private val fadeThroughOut: ExitTransition = fadeOut(tween(FADE_OUT_MS, easing = FastOutLinearInEasing))

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (betweenTabs()) fadeThroughIn
        else slideInHorizontally(tween(SLIDE_MS, easing = emphasizedDecelerate)) { it / 10 } +
            fadeIn(tween(FADE_IN_MS, delayMillis = 30, easing = LinearOutSlowInEasing))
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (betweenTabs()) fadeThroughOut
        else slideOutHorizontally(tween(SLIDE_MS, easing = emphasizedAccelerate)) { -it / 10 } + fadeThroughOut
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (betweenTabs()) fadeThroughIn
        else slideInHorizontally(tween(SLIDE_MS, easing = emphasizedDecelerate)) { -it / 10 } +
            fadeIn(tween(FADE_IN_MS, delayMillis = 30, easing = LinearOutSlowInEasing))
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (betweenTabs()) fadeThroughOut
        else slideOutHorizontally(tween(SLIDE_MS, easing = emphasizedAccelerate)) { it / 10 } + fadeThroughOut
    }
}
