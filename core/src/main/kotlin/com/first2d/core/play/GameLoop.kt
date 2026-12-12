package com.first2d.core.play

import kotlin.math.max
import kotlin.math.min

/**
 * Fixed-timestep game loop with interpolated rendering.
 *
 * Physics and gameplay run at a fixed [fixedStepSeconds] so behaviour is
 * identical regardless of device frame rate; rendering receives an interpolation
 * alpha. A single frame can never simulate more than [maxFrameSeconds], which
 * prevents the classic "phone stalls for two seconds, player teleports through
 * walls" bug after a heavy editor action.
 */
class GameLoop(
    val fixedStepSeconds: Float = 1f / 60f,
    val maxFrameSeconds: Float = 0.1f,
) {
    var accumulator: Float = 0f
        private set
    var totalSimulatedSeconds: Float = 0f
        private set
    var totalTicks: Long = 0L
        private set

    /** Interpolation factor between the last two fixed steps, in [0, 1). */
    val alpha: Float get() = (accumulator / fixedStepSeconds).coerceIn(0f, 1f)

    /**
     * Feeds [deltaSeconds] of wall-clock time and invokes [step] once per fixed
     * tick. Returns the number of steps executed this frame.
     */
    fun advance(deltaSeconds: Float, step: () -> Unit): Int {
        if (deltaSeconds <= 0f) return 0
        accumulator += min(deltaSeconds, maxFrameSeconds)
        var steps = 0
        while (accumulator >= fixedStepSeconds) {
            accumulator -= fixedStepSeconds
            totalSimulatedSeconds += fixedStepSeconds
            totalTicks++
            step()
            steps++
        }
        return steps
    }

    /** Clears accumulated time, e.g. when returning from a paused state. */
    fun reset() {
        accumulator = 0f
        totalSimulatedSeconds = 0f
        totalTicks = 0L
    }

    /** Drops partial time after a pause so resuming never fast-forwards. */
    fun dropPartialStep() {
        accumulator = 0f
    }

    fun secondsToTicks(seconds: Float): Long = max(1L, (seconds / fixedStepSeconds).toLong())
}
