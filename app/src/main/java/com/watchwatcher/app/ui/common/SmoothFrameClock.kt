package com.watchwatcher.app.ui.common

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.WindowRecomposerFactory
import androidx.compose.ui.platform.WindowRecomposerPolicy
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer

/**
 * Animation time that never jumps.
 *
 * Compose animations move by the time between two frames. When one frame takes long, typically the
 * first frame of a screen change, where the whole new screen is built, the next frame's time has
 * moved on by all of it, and a 300 ms slide that waited 200 ms for that frame shows its last third
 * only: the screen seems to freeze and then jump. (Android's own View animations make up for a slow
 * first frame; Compose's don't.)
 *
 * This clock gives animations at most [maxStepNanos] per frame, so after a slow frame they carry on
 * from where they were. Frames at the screen's normal pace, including the odd dropped one, pass
 * through unchanged. Only the frame time animations see is changed: frames come when they come.
 */
internal class SmoothFrameClock(
    private val inner: MonotonicFrameClock,
    private val maxStepNanos: Long = DEFAULT_MAX_STEP_NANOS,
) : MonotonicFrameClock {

    // Frames are delivered on the UI thread, one after another, so no locking is needed.
    private var lastFrame = UNSET
    private var smoothed = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        inner.withFrameNanos { onFrame(smooth(it)) }

    /** The animation time for the frame at [frameTimeNanos]; the same for every caller in one frame. */
    internal fun smooth(frameTimeNanos: Long): Long {
        if (lastFrame == UNSET) {
            lastFrame = frameTimeNanos
            smoothed = frameTimeNanos
        } else if (frameTimeNanos != lastFrame) {
            smoothed += (frameTimeNanos - lastFrame).coerceIn(0L, maxStepNanos)
            lastFrame = frameTimeNanos
        }
        return smoothed
    }

    companion object {
        /** About three frames at 60 Hz: one or two dropped frames still keep real time. */
        const val DEFAULT_MAX_STEP_NANOS = 48_000_000L
        private const val UNSET = Long.MIN_VALUE

        /**
         * Gives every window of the app a [SmoothFrameClock]. Everything else about the window's
         * composition is Compose's default: it follows the window's lifecycle and the system's
         * animation speed setting, including "Remove animations".
         */
        @OptIn(InternalComposeUiApi::class)
        fun install() {
            WindowRecomposerPolicy.setFactory(
                WindowRecomposerFactory { root ->
                    val ui = AndroidUiDispatcher.CurrentThread
                    val clock = SmoothFrameClock(checkNotNull(ui[MonotonicFrameClock]))
                    root.createLifecycleAwareWindowRecomposer(ui + clock)
                },
            )
        }
    }
}
