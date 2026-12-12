package io.first2d.assets

import io.first2d.engine.Animator
import io.first2d.engine.Clip
import io.first2d.engine.Frame

/** Sprite-sheet slicing: fixed grids plus automatic detection of empty gutters. */
object Slicing {
    /**
     * Uniform grid. Frame origins are chosen so that a sheet with a margin or padding still
     * lands on whole pixels and never reads outside the image.
     */
    fun grid(width: Int, height: Int, columns: Int, rows: Int,
             marginX: Int = 0, marginY: Int = 0, spacingX: Int = 0, spacingY: Int = 0): List<Frame> {
        require(width > 0 && height > 0) { "Image has no pixels" }
        require(columns in 1..4096 && rows in 1..4096) { "Grid must be 1..4096 cells per axis" }
        val cellW = (width - marginX * 2 - spacingX * (columns - 1)) / columns
        val cellH = (height - marginY * 2 - spacingY * (rows - 1)) / rows
        require(cellW > 0 && cellH > 0) { "Grid cell is empty; reduce rows or columns" }
        val frames = ArrayList<Frame>(columns * rows)
        for (r in 0 until rows) for (c in 0 until columns) {
            frames.add(Frame("frame_${r}_$c", marginX + c * (cellW + spacingX), marginY + r * (cellH + spacingY), cellW, cellH))
        }
        return frames
    }

    /**
     * Automatic detection. A column or row is a cut line when every pixel is fully transparent,
     * which is the common layout for exported sprite strips.
     */
    fun automatic(width: Int, height: Int, alpha: (Int, Int) -> Int, minSize: Int = 4): List<Frame> {
        val columns = runs(width) { x -> (0 until height).all { alpha(x, it) == 0 } }
        val rows = runs(height) { y -> (0 until width).all { alpha(it, y) == 0 } }
        val xs = columns.filter { it.second - it.first + 1 >= minSize }
        val ys = rows.filter { it.second - it.first + 1 >= minSize }
        if (xs.isEmpty() || ys.isEmpty() || (xs.size == 1 && xs[0].first == 0 && xs[0].second == width - 1 &&
                ys.size == 1 && ys[0].first == 0 && ys[0].second == height - 1)) {
            return emptyList()
        }
        val frames = ArrayList<Frame>(xs.size * ys.size)
        for (y in ys) for (x in xs) frames.add(Frame("frame_${y.first}_${x.first}", x.first, y.first, x.second - x.first + 1, y.second - y.first + 1))
        return frames
    }

    private fun runs(size: Int, blank: (Int) -> Boolean): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var start = -1
        for (i in 0 until size) {
            if (blank(i)) { if (start >= 0) { out.add(start to i - 1); start = -1 } }
            else if (start < 0) start = i
        }
        if (start >= 0) out.add(start to size - 1)
        return out
    }

    /** Frames from columns of unequal width, as produced by packed strips. */
    fun names(frames: List<Frame>, prefix: String): List<Frame> {
        frames.forEachIndexed { i, frame -> frame.name = "%s_%d".format(prefix, i) }
        return frames
    }

    fun clip(name: String, frames: List<Frame>, fps: Float = 8f, loop: Boolean = true) = Clip(name).apply {
        this.frames = ArrayList(frames)
        this.fps = fps
        this.loop = loop
    }

    fun animator(clips: List<Clip>) = Animator().apply { this.clips = ArrayList(clips) }
}
