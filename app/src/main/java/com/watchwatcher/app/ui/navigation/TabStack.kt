package com.watchwatcher.app.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.watchwatcher.app.ui.common.SwipeDecision
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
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
 * A tab is built the first time it's needed and then kept, so switching back to it only slides it
 * into view. (Rebuilding a whole screen at every switch made each switch stall: all that work landed
 * in the switch's first frame.) Tabs not opened yet are built, out of sight, one at a time while the
 * app is idle, so the first visit to a tab moves as smoothly as later ones.
 *
 * Tapping the bar slides the two tabs past each other. Swiping sideways (when [swipeEnabled]) moves
 * them with the finger, the next tab coming in beside the current one; letting go finishes the move,
 * or brings the tab back, from where the finger left it and at its speed, and [onSwipeTo] reports the
 * tab a swipe opened. Carousels, chip rows and text fields inside keep their own sideways drags.
 *
 * Only the tab in view, and during a move the other one, are placed: the others aren't drawn,
 * can't be touched, are hidden from accessibility services and give up the keyboard focus. Their
 * dialogs and menus close ([LocalTabInView]) and come back with the tab. Their screens are paused too
 * (their lifecycle stays at CREATED): they stop following data until shown again, and can't take the
 * Back button.
 */
@Composable
internal fun TabStack(
    selected: TopLevel,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = false,
    onSwipeTo: (TopLevel) -> Unit = {},
    quietKey: Any? = null,
    content: @Composable (TopLevel) -> Unit,
) {
    var built by rememberSaveable(stateSaver = TabSetSaver) { mutableStateOf(setOf(selected)) }
    // The tab in view (or sliding in) and, during a switch, the one sliding out.
    var front by remember { mutableStateOf(selected) }
    var leaving by remember { mutableStateOf<TopLevel?>(null) }
    var step by remember { mutableIntStateOf(1) }
    val progress = remember { Animatable(1f) }
    // During a swipe: how far the tab in view has moved with the finger (px, + = right), and the tab
    // coming in beside it. [swiping] stays on while a swipe that didn't go through eases back.
    var swiping by remember { mutableStateOf(false) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var peek by remember { mutableStateOf<TopLevel?>(null) }
    var settle by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val currentOnSwipeTo by rememberUpdatedState(onSwipeTo)

    val parent = LocalLifecycleOwner.current.lifecycle
    val owners = remember(parent) { TopLevel.entries.associateWith { TabLifecycleOwner(parent) } }
    DisposableEffect(owners) { onDispose { owners.values.forEach { it.dispose() } } }
    // The leaving tab is paused straight away: it can't take a Back press meant for the new one.
    SideEffect { owners.forEach { (tab, owner) -> owner.active = tab == selected || tab == front } }

    LaunchedEffect(selected) {
        if (selected == front) return@LaunchedEffect
        // A tap on the bar during a swipe: the swipe gives way.
        settle?.cancel()
        swiping = false
        peek = null
        dragX = 0f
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

    // Tabs not opened yet are built one at a time, each after a quiet moment with nothing moving, so
    // the work never lands in the middle of a switch, a swipe or a scroll's first frames.
    // A touch, a switch or a screen opening (a new [quietKey]) starts the wait again; a list still
    // gliding after a flick has had its touch within the wait.
    val activity = remember { Activity() }
    val currentSelected by rememberUpdatedState(selected)
    LaunchedEffect(selected, quietKey) { activity.count++ }
    LaunchedEffect(Unit) {
        while (true) {
            val seen = activity.count
            delay(PREBUILD_PAUSE_MS)
            if (activity.count != seen || currentSelected != front || leaving != null || swiping) continue
            val next = TopLevel.entries.firstOrNull { it !in built } ?: break
            built = built + next
        }
    }
    val watchTouches = Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                activity.count++
            }
        }
    }

    // Swiping turned off mid-drag (a screen opened over the tab): the tab eases back into place.
    LaunchedEffect(swipeEnabled) {
        if (!swipeEnabled && swiping && settle?.isActive != true) {
            settle = launch {
                animate(dragX, 0f, animationSpec = ScreenMotion.swipeSettle) { x, _ -> dragX = x }
                swiping = false
                peek = null
            }
        }
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val swipe = if (!swipeEnabled) Modifier else Modifier.pointerInput(rtl) {
        val velocity = VelocityTracker()
        var dragged = 0f
        val flingPx = with(density) { FLING_DP.dp.toPx() }
        val edgePx = with(density) { EDGE_DP.dp.toPx() }
        /** The tab a drag of [px] brings in: the next one when moving towards the start side. */
        fun neighbour(px: Float): TopLevel? {
            val next = if (rtl) px > 0f else px < 0f
            return TopLevel.entries.getOrNull(front.ordinal + if (next) 1 else -1)
        }
        detectHorizontalDragGestures(
            onDragStart = {
                velocity.resetTracking()
                // Grabbing the tabs mid-move: the move ends where it is headed, and the finger takes over.
                settle?.cancel()
                if (leaving != null) scope.launch { progress.snapTo(1f) }
                leaving = null
                dragged = when {
                    !swiping -> 0f
                    peek == null -> dragX / EDGE_FOLLOW
                    else -> dragX / DRAG_FOLLOW
                }
                swiping = true
            },
            onDragEnd = {
                val width = size.width.toFloat()
                val v = velocity.calculateVelocity().x
                val dir = SwipeDecision.direction(dragged, v, width * COMMIT_FRACTION, flingPx, rtl)
                val target = peek
                if (dir != 0 && target != null && target.ordinal - front.ordinal == dir) {
                    // Through: the two tabs carry on from where the finger left them, at its speed.
                    val fraction = (abs(dragX) / width).coerceIn(0f, 1f)
                    val speed = (if (dragX < 0f) -v else v).coerceAtLeast(0f) / width
                    step = dir
                    leaving = front
                    front = target
                    built = built + target
                    swiping = false
                    peek = null
                    dragX = 0f
                    currentOnSwipeTo(target)
                    settle = scope.launch {
                        progress.snapTo(fraction)
                        progress.animateTo(1f, ScreenMotion.swipeSettle, initialVelocity = speed)
                        leaving = null
                    }
                } else {
                    settle = scope.launch {
                        animate(dragX, 0f, initialVelocity = v, animationSpec = ScreenMotion.swipeSettle) { x, _ -> dragX = x }
                        swiping = false
                        peek = null
                    }
                }
            },
            onDragCancel = {
                settle = scope.launch {
                    animate(dragX, 0f, animationSpec = ScreenMotion.swipeSettle) { x, _ -> dragX = x }
                    swiping = false
                    peek = null
                }
            },
        ) { change, dx ->
            change.consume()
            velocity.addPosition(change.uptimeMillis, change.position)
            dragged += dx
            val coming = neighbour(dragged)
            if (coming == null) {
                // Nothing beyond the first or last tab: the page gives a little, then stops.
                peek = null
                dragX = (dragged * EDGE_FOLLOW).coerceIn(-edgePx, edgePx)
            } else {
                if (coming !in built) built = built + coming
                peek = coming
                dragX = dragged * DRAG_FOLLOW
            }
        }
    }

    Layout(
        modifier = modifier.then(watchTouches).then(swipe),
        content = {
            for (tab in TopLevel.entries) {
                if (tab in built) {
                    key(tab) {
                        val shown = tab == front || tab == leaving || tab == peek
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
        // Every built tab is measured, so a tab coming into view is already laid out.
        val placeables = measurables.map { it.layoutId as TopLevel to it.measure(constraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val width = constraints.maxWidth.toFloat()
            // Moving to a tab further along the bar, the screens travel towards the start side.
            val towardsStart = if (layoutDirection == LayoutDirection.Ltr) -1f else 1f
            val travel = if (step > 0) towardsStart else -towardsStart
            for ((tab, placeable) in placeables) {
                when {
                    swiping && tab == front -> placeable.placeWithLayer(0, 0) { translationX = dragX }
                    // The tab coming in sits right beside the one in view, on the side the finger uncovers.
                    swiping && tab == peek -> placeable.placeWithLayer(0, 0) { translationX = dragX + if (dragX < 0f) width else -width }
                    tab == front -> placeable.placeWithLayer(0, 0) { translationX = -travel * width * (1f - progress.value) }
                    tab == leaving -> placeable.placeWithLayer(0, 0) { translationX = travel * width * progress.value }
                    else -> Unit
                }
            }
        }
    }
}

/** A finger drags the tabs one to one; past the first or last tab only a little, up to [EDGE_DP]. */
private const val DRAG_FOLLOW = 1f
private const val EDGE_FOLLOW = 0.15f
private const val EDGE_DP = 24
/** A slow drag goes through past this share of the width; a flick of [FLING_DP] per second always does. */
private const val COMMIT_FRACTION = 0.3f
private const val FLING_DP = 400
/** Quiet time before the next unopened tab is built. */
private const val PREBUILD_PAUSE_MS = 1_200L

/** Counts touches and screen changes; read only by the tab builder, so changes redraw nothing. */
private class Activity {
    var count = 0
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
