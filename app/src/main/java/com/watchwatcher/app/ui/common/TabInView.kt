package com.watchwatcher.app.ui.common

import androidx.compose.runtime.compositionLocalOf

/**
 * False while the tab a screen belongs to is out of view. Tabs stay built when you switch away, and
 * dialogs, sheets and menus are windows of their own, drawn wherever their tab is: they check this
 * so that one opened on a tab doesn't stay up over the next (say, after a notification switches tab).
 * They come back when their tab does.
 */
val LocalTabInView = compositionLocalOf { true }
