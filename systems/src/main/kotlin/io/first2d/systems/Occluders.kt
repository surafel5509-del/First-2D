package io.first2d.systems

import io.first2d.engine.Entity
import io.first2d.engine.TileLayer

/**
 * Builds the world-space rectangles that block light. Kept out of the renderer so the merge
 * rules can be tested without a GL context and reused by any consumer (lighting, line of sight,
 * minimap fog).
 */
object Occluders {
    /**
     * Solid tiles merged into horizontal runs: a 60-tile floor is one rectangle, not sixty, which
     * keeps shadow casting and culling cheap. Rectangles are (x, y, w, h) in world units.
     */
    fun tiles(layer: TileLayer, originX: Float, originY: Float, into: MutableList<FloatArray>) {
        if (!layer.solid) return
        val size = layer.size
        for (row in 0 until layer.rows) {
            var start = -1
            for (col in 0..layer.columns) {
                val solid = col < layer.columns && layer.cells[row * layer.columns + col] != 0
                if (solid && start < 0) start = col
                if (!solid && start >= 0) {
                    into.add(floatArrayOf(originX + start * size, originY + row * size,
                        ((col - start) * size).toFloat(), size.toFloat()))
                    start = -1
                }
            }
        }
    }

    /** A blocking body, as the axis-aligned box its transform scales to. Sensors never block. */
    fun body(e: Entity, into: MutableList<FloatArray>): Boolean {
        val body = e.body ?: return false
        if (body.sensor) return false
        val t = e.transform
        val w = body.width * kotlin.math.abs(t.scaleX)
        val h = body.height * kotlin.math.abs(t.scaleY)
        if (w <= 0f || h <= 0f) return false
        into.add(floatArrayOf(t.x - w / 2f, t.y - h / 2f, w, h))
        return true
    }

    /** Radius that bounds a rectangle, used to reject occluders outside a light's reach. */
    fun reach(r: FloatArray) = kotlin.math.hypot(r[2] / 2f, r[3] / 2f)
}
