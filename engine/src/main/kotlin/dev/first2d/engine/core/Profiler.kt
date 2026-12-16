package dev.first2d.engine.core

/**
 * Fixed-budget CPU accounting for the simulation. Sections are named once, samples never allocate,
 * and the last [HISTORY] frame costs are kept for the debugger's graph. Readings come from the
 * monotonic clock, so profiling only happens on the host thread while the game runs.
 */
class Profiler {
    private class Section {
        var last = 0L
        var total = 0L
        var peak = 0L
        var calls = 0L
    }

    data class Entry(val name: String, val lastMs: Float, val meanMs: Float, val peakMs: Float, val share: Float)

    private val sections = LinkedHashMap<String, Section>()
    private val costs = FloatArray(HISTORY)
    private var next = 0
    private var filling = 0L
    var frames = 0L
        private set
    /** Nanoseconds spent in measured sections during the most recent frame. */
    var frameNanos = 0L
        private set

    inline fun <T> measure(name: String, block: () -> T): T {
        val started = System.nanoTime()
        try { return block() } finally { record(name, System.nanoTime() - started) }
    }

    fun record(name: String, nanos: Long) {
        val section = sections[name] ?: if (sections.size >= MAX_SECTIONS) return else Section().also { sections[name] = it }
        section.last = nanos
        section.total += nanos
        section.calls++
        if (nanos > section.peak) section.peak = nanos
        filling += nanos
    }

    fun beginFrame() { filling = 0L }

    fun endFrame() {
        frameNanos = filling
        costs[next] = filling / 1_000_000f
        next = (next + 1) % costs.size
        frames++
    }

    /** Oldest to newest frame costs in milliseconds. Shorter histories return the most recent frames. */
    fun history(length: Int = HISTORY): FloatArray {
        val size = length.coerceIn(0, HISTORY)
        val out = FloatArray(size)
        val available = if (frames < HISTORY) frames.toInt() else HISTORY
        for (i in 0 until size) {
            val index = available - size + i
            out[i] = if (index < 0) 0f else costs[(next - available + index + costs.size * 2) % costs.size]
        }
        return out
    }

    /** Sections in first-use order with their share of the last frame's measured time. */
    fun entries(): List<Entry> {
        val total = sections.values.sumOf { it.total }
        return sections.map { (name, s) ->
            Entry(name, s.last / 1_000_000f, if (s.calls == 0L) 0f else s.total / s.calls / 1_000_000f,
                s.peak / 1_000_000f, if (frameNanos == 0L) 0f else s.last.toFloat() / frameNanos)
        }
    }

    /** Section with the largest share of the last frame, or null before anything was measured. */
    fun hottest(): Entry? = entries().filter { it.lastMs > 0f }.maxByOrNull { it.lastMs }

    fun reset() {
        sections.values.forEach { it.last = 0; it.total = 0; it.peak = 0; it.calls = 0 }
        costs.fill(0f); next = 0; frames = 0; frameNanos = 0; filling = 0
    }

    companion object {
        const val HISTORY = 120
        const val MAX_SECTIONS = 24
    }
}
