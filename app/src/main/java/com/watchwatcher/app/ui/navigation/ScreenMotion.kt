package com.watchwatcher.app.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph
import androidx.navigation.NavDestination.Companion.hasRoute
import kotlin.math.sign

/**
 * Which tab each screen belongs to. A tab keeps its own history and can reopen on a watch page or
 * another inner screen, so a screen's route alone can't say whether a change is a tab switch. Only
 * the open tab's history is on the back stack, and it starts with that tab's first screen, so every
 * screen on it belongs to the tab of the first one: a search opened from Wanted ("Add to Wanted") is
 * part of Wanted, not the Search tab.
 *
 * Built from the screen on top and the one under it (Navigation's public API), as screens open.
 */
internal class TabOwners {
    private data class Owner(val tab: TopLevel, val rootDestination: Int)

    // Most recently seen last; only the latest few are kept, enough for both sides of any switch.
    private val owners = LinkedHashMap<String, Owner>()

    /**
     * Notes the tab of [current], the screen on top, given [previous], the screen under it (null when
     * [current] is a tab's first screen). A screen opened on top of another belongs to that one's tab.
     */
    fun record(current: NavBackStackEntry?, previous: NavBackStackEntry?) {
        if (current == null || current.destination is NavGraph) return
        val owner = if (previous == null) {
            Owner(tabOfRoute(current) ?: return, current.destination.id)
        } else {
            owners[previous.id] ?: Owner(tabOfRoute(previous) ?: return, previous.destination.id).also { put(previous.id, it) }
        }
        put(current.id, owner)
    }

    /** The tab [entry] was last seen on, or null if it hasn't been recorded. */
    fun ownerOf(entry: NavBackStackEntry): TopLevel? = owners[entry.id]?.tab

    /** The destination of the first screen of [entry]'s tab, or null if it hasn't been recorded. */
    fun rootDestinationOf(entry: NavBackStackEntry): Int? = owners[entry.id]?.rootDestination

    private fun put(id: String, owner: Owner) {
        owners.remove(id)
        owners[id] = owner
        val extra = owners.size - REMEMBERED
        if (extra > 0) owners.keys.take(extra).forEach { owners.remove(it) }
    }

    private fun tabOfRoute(entry: NavBackStackEntry): TopLevel? =
        TopLevel.entries.firstOrNull { entry.destination.hasRoute(it.route::class) }

    private companion object {
        const val REMEMBERED = 64
    }
}

/**
 * Screen changes, after Material motion.
 *
 * - Between tabs, the two screens move side by side like pages, towards the side of the tab being
 *   opened (so swiping and tapping the bar look the same). Both stay fully drawn: a fade-through here
 *   left a moment where both were nearly transparent and the page blinked.
 * - A screen opened on top of a tab (a watch, a tracker, settings) slides in from the side over the
 *   one below, which moves back a little, and Back slides it away again. The screens don't fade:
 *   cross-fading them drew both half-transparent on top of each other for a moment.
 *
 * (Navigation's own default is a 700 ms crossfade that shows both screens at once.)
 */
internal class ScreenMotion(private val tabs: TabOwners) {

    /** +1 or -1 for a switch to a tab further along or back along the bar; null within a tab. */
    private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabStep(): Int? {
        val a = tabs.ownerOf(initialState)
        val b = tabs.ownerOf(targetState)
        if (a != null && b != null) return if (a == b) null else (b.ordinal - a.ordinal).sign
        // Not recorded yet (e.g. right after the app was restored): only two tabs' first screens
        // meeting can be told apart by route.
        if (a != null || b != null) return null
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

    private fun towards(step: Int) = if (step > 0) SlideDirection.Start else SlideDirection.End

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        tabStep()?.let { tabIn(it) } ?: slideIntoContainer(SlideDirection.Start, tween(PUSH_MS, easing = emphasizedDecelerate))
    }

    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        tabStep()?.let { tabOut(it) }
            ?: slideOutOfContainer(SlideDirection.Start, tween(PUSH_MS, easing = emphasizedDecelerate)) { it / 4 }
    }

    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        tabStep()?.let { tabIn(it) }
            ?: slideIntoContainer(SlideDirection.End, tween(POP_MS, easing = emphasizedDecelerate)) { it / 4 }
    }

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        tabStep()?.let { tabOut(it) } ?: slideOutOfContainer(SlideDirection.End, tween(POP_MS, easing = emphasizedDecelerate))
    }

    companion object {
        /** How long a tab switch takes; a swipe finishes its own movement on the same curve. */
        const val TAB_MS = 320
        val TabEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f) // Material's emphasized curve

        private val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
        private const val PUSH_MS = 350
        private const val POP_MS = 300

        private val tabRoutes = TopLevel.entries.map { it.route::class }
        private fun NavBackStackEntry.tabIndex() = tabRoutes.indexOfFirst { destination.hasRoute(it) }
    }
}
