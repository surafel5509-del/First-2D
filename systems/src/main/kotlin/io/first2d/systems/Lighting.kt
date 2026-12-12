package io.first2d.systems

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class Point(val x: Float, val y: Float)

/**
 * 2D shadow geometry. Emits a fan of triangles for each blocker edge facing away from the
 * light; pure math so it can be verified without a GL context and reused by any renderer.
 */
object Shadows {
    /** Hemisphere mask: bit n set means the light reaches octant n (45° each, starting at +X). */
    fun reaches(mask: Int, angle: Float): Boolean {
        var a = ((angle / (Math.PI * 2).toFloat()) * 8f).toInt() % 8
        if (a < 0) a += 8
        return mask and (1 shl a) != 0
    }

    /**
     * Fills [out] with corner points of quads (4 points each). Each edge that faces the light
     * is projected away from it so the union covers the shadow.
     */
    fun project(lightX: Float, lightY: Float, radius: Float, edges: FloatArray,
                out: FloatArray, mask: Int = 0xffff, maxDistance: Float = 4096f): Int {
        require(edges.size % 4 == 0) { "Edges are x1,y1,x2,y2 quads" }
        var count = 0
        val far = radius.coerceAtMost(maxDistance)
        var i = 0
        while (i < edges.size) {
            val x1 = edges[i]; val y1 = edges[i + 1]; val x2 = edges[i + 2]; val y2 = edges[i + 3]
            i += 4
            // Cull edges that face away from the light: the outside normal points away.
            val nx = y2 - y1; val ny = -(x2 - x1)
            val mx = (x1 + x2) * .5f - lightX; val my = (y1 + y2) * .5f - lightY
            if (nx * mx + ny * my > 0f) continue
            if (mask != 0xffff) {
                val angle = atan2(my, mx)
                if (!reaches(mask, angle)) continue
            }
            if (count + 8 > out.size) break
            // Project each corner to a fixed distance from the light so the shadow never exceeds
            // the light's own radius, whatever the occluder distance.
            val d1 = kotlin.math.hypot(x1 - lightX, y1 - lightY).coerceAtLeast(.001f)
            val d2 = kotlin.math.hypot(x2 - lightX, y2 - lightY).coerceAtLeast(.001f)
            val p1x = lightX + (x1 - lightX) / d1 * far; val p1y = lightY + (y1 - lightY) / d1 * far
            val p2x = lightX + (x2 - lightX) / d2 * far; val p2y = lightY + (y2 - lightY) / d2 * far
            out[count++] = x1; out[count++] = y1
            out[count++] = x2; out[count++] = y2
            out[count++] = p2x; out[count++] = p2y
            out[count++] = p1x; out[count++] = p1y
        }
        return count / 2
    }

    /** Fills a triangle fan of [segments] + 2 points for a radial light, for falloff geometry. */
    fun fan(cx: Float, cy: Float, radius: Float, segments: Int, out: FloatArray): Int {
        require(segments in 3..256)
        var n = 0
        fun put(x: Float, y: Float) { if (n + 2 <= out.size) { out[n++] = x; out[n++] = y } }
        put(cx, cy)
        for (s in 0..segments) {
            val a = (s.toFloat() / segments) * Math.PI.toFloat() * 2f
            put(cx + cos(a) * radius, cy + sin(a) * radius)
        }
        return n / 2
    }

    /** Converts axis-aligned occluder rectangles to edge quads. */
    fun rectEdges(rects: List<FloatArray>, out: FloatArray): Int {
        var n = 0
        for (r in rects) {
            val x = r[0]; val y = r[1]; val w = r[2]; val h = r[3]
            val e = floatArrayOf(x, y, x + w, y, x + w, y, x + w, y + h, x + w, y + h, x, y + h, x, y + h, x, y)
            for (v in e) if (n < out.size) out[n++] = v
        }
        return n / 4
    }
}
