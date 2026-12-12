package io.first2d.engine

/** Rendering can run faster or slower than simulation. Never catch up a whole OS pause. */
class FixedClock(val hz: Int = 60, private val maxSteps: Int = 5) {
    init { require(hz in 1..240 && maxSteps in 1..60) }
    private val step = 1.0 / hz
    private var remainder = 0.0
    var ticks = 0L
        private set
    var dropped = 0L
        private set
    var paused = false
        set(value) { field = value; remainder = 0.0 }
    val alpha get() = (remainder / step).toFloat()
    val seconds get() = ticks * step

    fun advance(elapsed: Float, system: GameSystem): Int {
        if (paused || !elapsed.isFinite() || elapsed <= 0f) return 0
        remainder += elapsed.coerceAtMost(60f)
        val due = (remainder / step).toInt()
        val count = minOf(maxSteps, due)
        dropped += due - count
        remainder -= due * step
        repeat(count) { singleStep(system) }
        return count
    }

    fun singleStep(system: GameSystem) {
        system.update(step.toFloat())
        ticks++
    }
}
