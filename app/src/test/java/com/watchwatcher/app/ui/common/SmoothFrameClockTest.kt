package com.watchwatcher.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Animation time that carries on after a slow frame instead of jumping ahead. */
class SmoothFrameClockTest {
    private val ms = 1_000_000L

    /** Hands out one frame time per frame, as Choreographer would. */
    private class ScriptedClock(private val frameTimesNanos: List<Long>) : MonotonicFrameClock {
        var frames = 0
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
            onFrame(frameTimesNanos.getOrElse(frames++) { frameTimesNanos.last() + (frames - frameTimesNanos.size) * 16_000_000L })
    }

    @Test
    fun `frames at the normal pace pass through unchanged`() {
        val clock = SmoothFrameClock(ScriptedClock(emptyList()))
        assertEquals(1_000 * ms, clock.smooth(1_000 * ms))
        assertEquals(1_016 * ms, clock.smooth(1_016 * ms))
        // One dropped frame (33 ms) is still real time.
        assertEquals(1_049 * ms, clock.smooth(1_049 * ms))
    }

    @Test
    fun `a slow frame moves animations on by a few frames, not by all of it`() {
        val clock = SmoothFrameClock(ScriptedClock(emptyList()))
        clock.smooth(1_000 * ms)
        // Building a screen held this frame up for 300 ms.
        assertEquals(1_000 * ms + SmoothFrameClock.DEFAULT_MAX_STEP_NANOS, clock.smooth(1_300 * ms))
        // ...after which time runs normally again.
        assertEquals(1_000 * ms + SmoothFrameClock.DEFAULT_MAX_STEP_NANOS + 16 * ms, clock.smooth(1_316 * ms))
    }

    @Test
    fun `every animation in one frame sees the same time, and time never runs backwards`() {
        val clock = SmoothFrameClock(ScriptedClock(emptyList()))
        clock.smooth(1_000 * ms)
        val t = clock.smooth(1_016 * ms)
        assertEquals(t, clock.smooth(1_016 * ms))
        assertEquals(t, clock.smooth(1_010 * ms))
        assertTrue(clock.smooth(1_032 * ms) > t)
    }

    @Test
    fun `a screen change slides on from where it was after the frame that built the new screen`() {
        // A 320 ms slide whose second frame came 250 ms late, as when a whole screen is built in it.
        fun progressAfterSlowFrame(clock: MonotonicFrameClock): Float = runBlocking(clock) {
            val slide = Animatable(0f)
            var afterSlowFrame = -1f
            var frame = 0
            slide.animateTo(1f, tween(320, easing = LinearEasing)) {
                frame++
                if (frame == 2) afterSlowFrame = value
            }
            afterSlowFrame
        }
        val times = listOf(1_000 * ms, 1_266 * ms) + (1..30).map { 1_266 * ms + it * 16 * ms }

        val plain = progressAfterSlowFrame(ScriptedClock(times))
        val smooth = progressAfterSlowFrame(SmoothFrameClock(ScriptedClock(times)))

        assertTrue("without it the slide jumps most of the way: $plain", plain > 0.75f)
        assertTrue("with it the slide carries on: $smooth", smooth < 0.2f)
    }
}
