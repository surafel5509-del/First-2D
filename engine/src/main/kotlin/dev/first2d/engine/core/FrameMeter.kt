package dev.first2d.engine.core

/** Actual host frame intervals, not the simulation's fixed update rate. No allocations on sample. */
class FrameMeter {
    private val samples = FloatArray(60)
    private var previous: Long? = null
    private var next = 0
    private var sum = 0f
    var size = 0
        private set
    val meanMs get() = if (size == 0) 0f else sum / size
    val fps get() = if (meanMs <= 0f) 0f else 1000f / meanMs
    fun read(index: Int) = samples[(next - size + index + samples.size) % samples.size]
    fun reset() { previous = null; next = 0; size = 0; sum = 0f }
    fun sample(now: Long) {
        val last = previous
        if (last != null && last >= now) return
        previous = now
        if (last == null) return
        if (size == samples.size) sum -= samples[next] else size++
        samples[next] = (now - last) / 1_000_000f
        sum += samples[next]
        next = (next + 1) % samples.size
    }
}
