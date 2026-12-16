package dev.first2d.engine.core

/** Decouple simulation time from display refresh. Drop excess time instead of catching up after a stall. */
class FixedStep(private val update: (Float) -> Unit) {
    private var previous: Long? = null
    private var remaining = 0L

    fun reset() { previous = null; remaining = 0 }
    /** Fraction of the next fixed step already elapsed; hosts interpolate rendering with it. */
    val alpha: Float get() = if (previous == null) 1f else remaining / 1_000_000_000f
    fun frame(nowNanos: Long, divisor: Int = 1) {
        require(divisor in 1..4)
        val last = previous
        if (last != null && nowNanos <= last) return
        previous = nowNanos
        if (last == null) return
        // Accumulate fractions of a tick as integers; no rounding drift at 60/90/120 Hz.
        remaining += (nowNanos - last).coerceAtMost(100_000_000L) * HZ / divisor
        while (remaining >= 1_000_000_000L) {
            remaining -= 1_000_000_000L
            update(1f / HZ)
        }
    }

    private companion object { const val HZ = 120 }
}
