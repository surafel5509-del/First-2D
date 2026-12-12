package io.first2d.runtime

import com.badlogic.gdx.Gdx

/**
 * Rolling frame statistics. Ring buffers keep the hot path allocation free and only update
 * once per frame; the profiler and the editor read the results.
 */
class Stats(private val window: Int = 120) {
    private val frames = FloatArray(window)
    private var cursor = 0
    private var filled = 0
    var fps = 0f
        private set
    var frameTimeMs = 0f
        private set
    var worstMs = 0f
        private set
    var averageFps = 0f
        private set
    var dropped = 0L
    private var budget = 16.667f
    var peakEntities = 0
    var peakDraws = 0
    var peakSprites = 0

    fun setBudget(hz: Int) { budget = 1000f / hz }

    fun sample(delta: Float, entities: Int, draws: Int, sprites: Int, tiles: Int, textures: Int) {
        val ms = (delta * 1000f).coerceIn(0f, 2000f)
        frames[cursor] = ms
        cursor = (cursor + 1) % window
        if (filled < window) filled++
        frameTimeMs = ms
        if (ms > budget) dropped++
        fps = if (delta > 0f) 1f / delta else 0f
        var sum = 0f; var worst = 0f
        for (i in 0 until filled) {
            val value = frames[i]
            sum += value
            if (value > worst) worst = value
        }
        averageFps = if (sum > 0f) filled * 1000f / sum else 0f
        worstMs = worst
        if (entities > peakEntities) peakEntities = entities
        if (draws > peakDraws) peakDraws = draws
        if (sprites + tiles > peakSprites) peakSprites = sprites + tiles
        lastTextures = textures
    }

    var lastTextures = 0
        private set

    /** Rough Java heap pressure in MiB; cheap enough to read once per frame. */
    fun heapMb(): Float {
        val runtime = Runtime.getRuntime()
        return (runtime.totalMemory() - runtime.freeMemory()) / 1048576f
    }

    fun report(): String = buildString {
        append("%.0f FPS  %.1f ms  avg %.0f  worst %.1f  dropped %d  heap %.0f MiB".format(
            fps, frameTimeMs, averageFps, worstMs, dropped, heapMb()))
        append("  |  entities %d  draws %d  sprites %d  textures %d".format(
            peakEntities, peakDraws, peakSprites, lastTextures))
    }

    fun reset() { cursor = 0; filled = 0; dropped = 0; peakDraws = 0; peakSprites = 0; peakEntities = 0 }

    companion object {
        /** One frame's sample for hosts that only have the graphics clock. */
        fun quick() = Gdx.graphics.deltaTime * 1000f
    }
}
