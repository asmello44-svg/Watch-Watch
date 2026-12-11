package com.watchwatcher.app.ui.navigation

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder

/*
 * A screen navigates only while it's the screen on top. Once a tap has opened a watch, the list
 * underneath is still drawn while the watch slides in, but it's no longer on top, so a second tap on
 * the same card can't open the watch twice. Likewise a second tap on a back arrow, on a screen that's
 * already closing, can't go back a second screen (or past a tab's first screen, which would leave the
 * window empty).
 *
 * This doesn't depend on whether the screen is resumed: a save, delete or import that finishes while
 * the app is in the background still moves on to the next screen, so coming back doesn't show a form
 * whose work is already done. Tab switches, notifications and keyboard commands don't go through
 * here: they always act.
 */

/** Opens [route] over [from]'s screen, if [from] is still the screen on top. */
internal fun NavHostController.push(from: NavBackStackEntry, route: Any, builder: NavOptionsBuilder.() -> Unit = {}) {
    if (currentBackStackEntry?.id == from.id) navigate(route, builder)
}

/** Closes [from]'s screen, if it's still on top and isn't a tab's first screen. */
internal fun NavHostController.goBack(from: NavBackStackEntry) {
    if (currentBackStackEntry?.id == from.id && previousBackStackEntry != null) popBackStack()
}
