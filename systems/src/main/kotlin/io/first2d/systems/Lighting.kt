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

    /**
     * Exact 2D visibility polygon for a point light among blocking segments. Rays are cast at
     * every occluder corner plus a small epsilon on each side; the nearest hit per ray becomes a
     * polygon vertex, so occluders cut true wedges out of the lit area instead of darkening it.
     * Returns the number of points written to [out] (x,y pairs), at most 3 * edges.
     */
    fun visibility(lightX: Float, lightY: Float, radius: Float, edges: FloatArray, out: FloatArray,
                   mask: Int = 0xffff, maxRays: Int = 1024): Int {
        require(edges.size % 4 == 0) { "Edges are x1,y1,x2,y2 quads" }
        if (radius <= 0f || out.size < 6) return 0
        val segments = edges.size / 4
        if (segments == 0) {
            // No occluders: a regular ring is both cheaper and smoother than one ray per corner.
            val steps = 48
            var n = 0
            for (i in 0 until steps) {
                val a = i * 2.0 * Math.PI / steps
                out[n++] = lightX + cos(a).toFloat() * radius
                out[n++] = lightY + sin(a).toFloat() * radius
            }
            return n / 2
        }
        // Two corners per segment, each casting a ray either side of its exact angle.
        val angles = FloatArray(minOf(segments * 4, maxRays))
        var count = 0
        var i = 0
        while (i < edges.size && count + 4 <= angles.size) {
            for (corner in 0..1) {
                val px = if (corner == 0) edges[i] else edges[i + 2]
                val py = if (corner == 0) edges[i + 1] else edges[i + 3]
                val base = atan2(py - lightY, px - lightX)
                angles[count++] = base - EPSILON
                angles[count++] = base + EPSILON
            }
            i += 4
        }
        angles.sort(0, count)
        var points = 0
        for (k in 0 until count) {
            val a = angles[k]
            val dx = cos(a); val dy = sin(a)
            if (mask != 0xffff && !reaches(mask, a)) continue
            var best = radius
            var e = 0
            while (e < edges.size) {
                val distance = cast(lightX, lightY, dx, dy, edges[e], edges[e + 1], edges[e + 2], edges[e + 3])
                if (distance in 0f..best) best = distance
                e += 4
            }
            // Skip duplicate angles so the polygon never contains zero-area wedges.
            if (points > 0 && out[(points - 1) * 2] == lightX + dx * best && out[(points - 1) * 2 + 1] == lightY + dy * best) continue
            if (points * 2 + 2 > out.size) break
            out[points * 2] = lightX + dx * best
            out[points * 2 + 1] = lightY + dy * best
            points++
        }
        return points
    }

    /** Ray/segment intersection distance, or negative when the ray misses the segment. */
    private fun cast(ox: Float, oy: Float, dx: Float, dy: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val ex = x2 - x1; val ey = y2 - y1
        val det = dx * ey - dy * ex
        if (kotlin.math.abs(det) < 1e-6f) return -1f
        val ox1 = x1 - ox; val oy1 = y1 - oy
        val t = (ox1 * ey - oy1 * ex) / det          // distance along the ray
        val u = (ox1 * dy - oy1 * dx) / det          // position along the segment
        if (t < 0f || u < 0f || u > 1f) return -1f
        return t
    }

    private const val EPSILON = 1e-4f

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
        // Callers budget rays and draw calls from this count, so it is a segment count.
        return n / 4
    }
}
