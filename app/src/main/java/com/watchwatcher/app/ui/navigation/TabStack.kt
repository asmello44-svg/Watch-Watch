package com.watchwatcher.app.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.watchwatcher.app.ui.common.LocalTabInView
import kotlin.math.sign

/**
 * The tabs, side by side, each with its own screens and history.
 *
 * A tab is built the first time it's opened and then kept, so switching back to it only slides it
 * into view. (Rebuilding a whole screen at every switch made each switch stall: all that work landed
 * in the switch's first frame.) A tab opened for the first time is built, out of sight, before it
 * starts to move, so its slide plays from the start.
 *
 * Only the tab in view, and during a switch the one leaving, are placed: the others aren't drawn,
 * can't be touched, are hidden from accessibility services and give up the keyboard focus. Their dialogs and menus close
 * ([LocalTabInView]) and come back with the tab. Their screens are paused too (their
 * lifecycle stays at CREATED): they stop following data until shown again, and can't take the Back
 * button.
 */
@Composable
internal fun TabStack(
    selected: TopLevel,
    modifier: Modifier = Modifier,
    content: @Composable (TopLevel) -> Unit,
) {
    var built by rememberSaveable(stateSaver = TabSetSaver) { mutableStateOf(setOf(selected)) }
    // The tab in view (or sliding in) and, during a switch, the one sliding out.
    var front by remember { mutableStateOf(selected) }
    var leaving by remember { mutableStateOf<TopLevel?>(null) }
    var step by remember { mutableIntStateOf(1) }
    val progress = remember { Animatable(1f) }

    val parent = LocalLifecycleOwner.current.lifecycle
    val owners = remember(parent) { TopLevel.entries.associateWith { TabLifecycleOwner(parent) } }
    DisposableEffect(owners) { onDispose { owners.values.forEach { it.dispose() } } }
    // The leaving tab is paused straight away: it can't take a Back press meant for the new one.
    SideEffect { owners.forEach { (tab, owner) -> owner.active = tab == selected || tab == front } }

    LaunchedEffect(selected) {
        if (selected == front) return@LaunchedEffect
        if (selected == leaving) {
            // Back to the tab still sliding out: the same two screens turn round from where they are.
            leaving = front
            front = selected
            step = -step
            progress.snapTo(1f - progress.value)
            progress.animateTo(1f, tween(ScreenMotion.TAB_MS, easing = ScreenMotion.TabEasing))
            leaving = null
            return@LaunchedEffect
        }
        if (selected !in built) {
            built = built + selected
            // The new tab is built and laid out, unseen, in the next frame; it starts moving after.
            withFrameNanos {}
            withFrameNanos {}
        }
        step = (selected.ordinal - front.ordinal).sign
        leaving = front
        front = selected
        progress.snapTo(0f)
        progress.animateTo(1f, tween(ScreenMotion.TAB_MS, easing = ScreenMotion.TabEasing))
        leaving = null
    }

    Layout(
        modifier = modifier,
        content = {
            for (tab in TopLevel.entries) {
                if (tab in built) {
                    key(tab) {
                        val shown = tab == front || tab == leaving
                        Box(Modifier.layoutId(tab).then(if (shown) Modifier else Modifier.clearAndSetSemantics {}).releaseFocusWhenHidden(tab != front)) {
                            CompositionLocalProvider(
                                LocalLifecycleOwner provides owners.getValue(tab),
                                LocalTabInView provides (tab == front),
                            ) { content(tab) }
                        }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        // Every built tab is measured, so a tab coming back is already laid out.
        val placeables = measurables.map { it.layoutId as TopLevel to it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val width = constraints.maxWidth.toFloat()
            // Moving to a tab further along the bar, the screens travel towards the start side.
            val towardsStart = if (layoutDirection == LayoutDirection.Ltr) -1f else 1f
            val travel = if (step > 0) towardsStart else -towardsStart
            for ((tab, placeable) in placeables) {
                when (tab) {
                    front -> placeable.placeWithLayer(0, 0) { translationX = -travel * width * (1f - progress.value) }
                    leaving -> placeable.placeWithLayer(0, 0) { translationX = travel * width * progress.value }
                    else -> Unit
                }
            }
        }
    }
}

private val TabSetSaver = listSaver<Set<TopLevel>, String>(
    save = { tabs -> tabs.map { it.name } },
    restore = { names -> names.mapNotNull { name -> TopLevel.entries.firstOrNull { it.name == name } }.toSet() },
)

/**
 * A tab's lifecycle: the app's own while the tab is [active], at most CREATED while it's out of view.
 * Screens collecting data "with lifecycle" stop while paused, and Navigation turns off a paused tab's
 * Back handling (it only handles Back while STARTED).
 */
internal class TabLifecycleOwner(private val parent: Lifecycle) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    private val observer = LifecycleEventObserver { _, _ -> update() }

    var active: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                update()
            }
        }

    init {
        parent.addObserver(observer)
    }

    private fun update() {
        val current = registry.currentState
        if (current == Lifecycle.State.DESTROYED) return
        val outer = parent.currentState
        val target = when {
            outer == Lifecycle.State.DESTROYED -> if (current == Lifecycle.State.INITIALIZED) return else outer
            active -> outer
            else -> minOf(outer, Lifecycle.State.CREATED)
        }
        registry.currentState = target
    }

    fun dispose() = parent.removeObserver(observer)
}
