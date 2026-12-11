package com.watchwatcher.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import kotlin.math.sign

/**
 * Which tab each screen belongs to. A tab keeps its own history and can reopen on a watch page or
 * another inner screen, so a screen's route alone can't say whether a change is a tab switch.
 * Each tab's history starts with that tab's first screen, so everything above it belongs to it.
 */
internal class TabOwners {
    private val owners = HashMap<String, TopLevel>()

    /** Notes the tab of every screen in [backStack]; a screen keeps the tab it was first seen in. */
    fun record(backStack: List<NavBackStackEntry>) {
        var tab: TopLevel? = null
        for (entry in backStack) {
            TopLevel.entries.firstOrNull { entry.destination.hasRoute(it.route::class) }?.let { tab = it }
            tab?.let { owners.putIfAbsent(entry.id, it) }
        }
    }

    /** +1 or -1 when [to] is on a tab further along or back along the bar from [from]; null within a tab or when unknown. */
    fun step(from: NavBackStackEntry, to: NavBackStackEntry): Int? {
        val a = owners[from.id] ?: return null
        val b = owners[to.id] ?: return null
        return if (a == b) null else (b.ordinal - a.ordinal).sign
    }
}

/**
 * Screen changes, after Material motion.
 *
 * - Between tabs, the two screens move side by side like pages, towards the side of the tab being
 *   opened (so swiping and tapping the bar look the same). Both stay fully drawn: a fade-through here
 *   left a moment where both were nearly transparent and the page blinked.
 * - Screens opened on top of a tab (a watch, a tracker, settings) slide in a little and fade, and back.
 *
 * (Navigation's own default is a 700 ms crossfade that shows both screens at once.)
 */
internal class ScreenMotion(private val tabs: TabOwners) {

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabStep(): Int? {
        tabs.step(initialState, targetState)?.let { return it }
        // Two tabs' first screens meeting without a record, e.g. after the app was restored.
        val from = initialState.tabIndex()
        val to = targetState.tabIndex()
        return if (from < 0 || to < 0 || from == to) null else (to - from).sign
    }

    // Both screens use the same curve and travel a full width, so they stay edge to edge. Start and
    // End follow the layout direction, as the bar does.
    private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabIn(step: Int): EnterTransition =
        slideIntoContainer(towards(step), tween(TAB_MS, easing = TabEasing))

    private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabOut(step: Int): ExitTransition =
        slideOutOfContainer(towards(step), tween(TAB_MS, easing = TabEasing))

    private fun towards(step: Int) =
        if (step > 0) AnimatedContentTransitionScope.SlideDirection.Start else AnimatedContentTransitionScope.SlideDirection.End

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        tabStep()?.let { tabIn(it) }
            ?: (slideInHorizontally(tween(SLIDE_MS, easing = emphasizedDecelerate)) { it / 10 } +
                fadeIn(tween(FADE_IN_MS, delayMillis = 30, easing = LinearOutSlowInEasing)))
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        tabStep()?.let { tabOut(it) }
            ?: (slideOutHorizontally(tween(SLIDE_MS, easing = emphasizedAccelerate)) { -it / 10 } + fadeThroughOut)
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        tabStep()?.let { tabIn(it) }
            ?: (slideInHorizontally(tween(SLIDE_MS, easing = emphasizedDecelerate)) { -it / 10 } +
                fadeIn(tween(FADE_IN_MS, delayMillis = 30, easing = LinearOutSlowInEasing)))
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        tabStep()?.let { tabOut(it) }
            ?: (slideOutHorizontally(tween(SLIDE_MS, easing = emphasizedAccelerate)) { it / 10 } + fadeThroughOut)
    }

    companion object {
        /** How long a tab switch takes; a swipe finishes its own movement on the same curve. */
        const val TAB_MS = 320
        val TabEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f) // Material's emphasized curve

        private val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
        private val emphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
        private const val SLIDE_MS = 300
        private const val FADE_IN_MS = 210
        private const val FADE_OUT_MS = 90
        private val fadeThroughOut: ExitTransition = fadeOut(tween(FADE_OUT_MS, easing = FastOutLinearInEasing))

        private val tabRoutes = TopLevel.entries.map { it.route::class }
        private fun NavBackStackEntry.tabIndex() = tabRoutes.indexOfFirst { destination.hasRoute(it) }
    }
}
