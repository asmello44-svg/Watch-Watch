package com.watchwatcher.app.ui.navigation

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.LocalOwnersProvider
import com.watchwatcher.app.ui.common.LocalTabInView
import kotlinx.coroutines.flow.first

/**
 * Keeps a tab's first screen (Collection, Wanted, Search...) built while screens are open over it.
 *
 * Navigation builds a screen while it's in view and drops it once another one covers it, so Back from
 * a watch page rebuilt the whole list in the first frame of the slide back: the screen froze, then
 * jumped. Instead, the first screen is built and kept by [TabRootLayer], beneath the tab's NavHost.
 * In the NavHost it's a [Slot] that paints the kept screen's picture: wherever Navigation moves that
 * slot (on its own, shifting back under a screen sliding in or out, or following a Back gesture) the
 * first screen moves exactly like any other screen. Touches reach the kept screen itself, which sits
 * where the slot rests.
 *
 * Once covered, the screen isn't placed (so not drawn), can't be touched, is hidden from
 * accessibility services and gives up the keyboard focus; like any covered screen it's paused (its
 * lifecycle drops to CREATED), so it stops following data until it's uncovered.
 */
@Stable
internal class TabRoot {
    /** How many slots the NavHost has composed; the first screen shows while there's one. */
    private var slots by mutableIntStateOf(0)

    val showing: Boolean get() = slots > 0

    /** The first screen's picture, painted by the slot. */
    internal var picture by mutableStateOf<GraphicsLayer?>(null)

    /** Stands in for the first screen in the NavHost, and paints it. */
    @Composable
    fun Slot() {
        DisposableEffect(this) {
            slots++
            onDispose { slots-- }
        }
        Spacer(Modifier.fillMaxSize().drawBehind { picture?.takeUnless { it.isReleased }?.let { drawLayer(it) } })
    }
}

/** Draws [entry]'s screen, the tab's first, wherever [root]'s slot shows. */
@Composable
internal fun TabRootLayer(root: TabRoot, entry: NavBackStackEntry, content: @Composable () -> Unit) {
    val holder = rememberSaveableStateHolder()
    val showing = root.showing
    val picture = rememberGraphicsLayer()
    DisposableEffect(root, picture) {
        root.picture = picture
        onDispose { if (root.picture === picture) root.picture = null }
    }
    Layout(
        content = {
            // Its dialogs and menus close while it's covered, and come back with it.
            CompositionLocalProvider(LocalTabInView provides (LocalTabInView.current && showing)) {
                entry.LocalOwnersProvider(holder, content)
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .zIndex(-1f)
            // Drawn into the picture the slot paints, not here: the slot is where Navigation moves it.
            .drawWithContent { picture.record { this@drawWithContent.drawContent() } }
            .then(if (showing) Modifier else Modifier.clearAndSetSemantics {})
            .releaseFocusWhenHidden(!showing),
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            if (root.showing) placeables.forEach { it.place(0, 0) }
        }
    }
}

/**
 * Takes the keyboard focus away from content going out of view (a covered screen, a tab out of view),
 * so typing on a keyboard doesn't edit a field nobody can see.
 */
@Composable
internal fun Modifier.releaseFocusWhenHidden(hidden: Boolean): Modifier {
    val focus = LocalFocusManager.current
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(hidden) {
        if (hidden) {
            snapshotFlow { inside }.first { it }
            focus.clearFocus(force = true)
        }
    }
    return onFocusChanged { inside = it.hasFocus }
}
