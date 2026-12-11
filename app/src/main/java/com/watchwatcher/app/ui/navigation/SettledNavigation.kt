package com.watchwatcher.app.ui.navigation

import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder

/*
 * Taps on a screen only count while that screen is settled. While a screen slides in or out, its
 * back stack entry isn't RESUMED yet, so a second tap on the same card can't open the watch twice,
 * and a double tap on a top bar's back arrow can't go back two screens (or past a tab's first
 * screen, which would leave the window empty). Tab switches, notifications and keyboard commands
 * don't go through here: they always act.
 */

internal fun NavHostController.isSettled(): Boolean =
    currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) != false

/** Opens [route] on top of the current screen, unless a screen change is still under way. */
internal fun NavHostController.push(route: Any, builder: NavOptionsBuilder.() -> Unit = {}) {
    if (isSettled()) navigate(route, builder)
}

/** Closes the current screen, unless a screen change is under way or it's a tab's first screen. */
internal fun NavHostController.goBack() {
    if (isSettled() && previousBackStackEntry != null) popBackStack()
}
