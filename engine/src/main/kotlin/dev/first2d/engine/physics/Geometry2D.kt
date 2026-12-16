package dev.first2d.engine.physics

import dev.first2d.engine.core.Point
import kotlin.math.*

/** Exact result returned by raycasts against boxes, circles, and convex polygons. */
data class RayHit2D(
    val bodyId: String,
    val point: Point,
    val normal: Point,
    val distance: Float,
    val fraction: Float,
)

/** Trigger / Area2D overlap event emitted each physics step. */
enum class TriggerPhase { ENTER, STAY, EXIT }
data class TriggerEvent2D(val areaId: String, val otherId: String, val phase: TriggerPhase)

/** Convex polygon collision math (SAT) and raycast intersection utilities. */
object Geometry2D {
    fun dot(a: Point, b: Point): Float = a.x * b.x + a.y * b.y
    fun cross(a: Point, b: Point): Float = a.x * b.y - a.y * b.x
    fun length(v: Point): Float = hypot(v.x, v.y)
    fun normalize(v: Point): Point {
        val len = length(v)
        return if (len > 1e-6f) Point(v.x / len, v.y / len) else Point(1f, 0f)
    }

    /** Convert an axis-aligned box centered at `center` into 4 CCW vertices. */
    fun boxVertices(center: Point, halfW: Float, halfH: Float): List<Point> = listOf(
        Point(center.x - halfW, center.y - halfH),
        Point(center.x + halfW, center.y - halfH),
        Point(center.x + halfW, center.y + halfH),
        Point(center.x - halfW, center.y + halfH),
    )

    /** Returns (normal from A toward B, penetration depth) if convex polygons overlap, else null. */
    fun satOverlap(polyA: List<Point>, polyB: List<Point>): Pair<Point, Float>? {
        if (polyA.size < 3 || polyB.size < 3) return null
        var minOverlap = Float.MAX_VALUE
        var bestNormal = Point(1f, 0f)

        fun testAxes(verts: List<Point>): Boolean {
            for (i in verts.indices) {
                val p1 = verts[i]
                val p2 = verts[(i + 1) % verts.size]
                val edge = p2 - p1
                val axis = normalize(Point(-edge.y, edge.x))
                val (minA, maxA) = project(polyA, axis)
                val (minB, maxB) = project(polyB, axis)
                val overlap = min(maxA, maxB) - max(minA, minB)
                if (overlap <= 0f) return false
                if (overlap < minOverlap) {
                    minOverlap = overlap
                    bestNormal = axis
                }
            }
            return true
        }

        if (!testAxes(polyA) || !testAxes(polyB)) return null

        val cA = centroid(polyA)
        val cB = centroid(polyB)
        if (dot(cB - cA, bestNormal) < 0f) bestNormal = bestNormal * -1f
        return bestNormal to minOverlap
    }

    fun centroid(verts: List<Point>): Point {
        var sx = 0f; var sy = 0f
        for (v in verts) { sx += v.x; sy += v.y }
        return Point(sx / verts.size, sy / verts.size)
    }

    private fun project(verts: List<Point>, axis: Point): Pair<Float, Float> {
        var mn = dot(verts[0], axis)
        var mx = mn
        for (i in 1 until verts.size) {
            val p = dot(verts[i], axis)
            if (p < mn) mn = p
            if (p > mx) mx = p
        }
        return mn to mx
    }

    /** Ray vs axis-aligned box. Returns (fraction 0..1, hit normal) or null. */
    fun raycastBox(origin: Point, delta: Point, minX: Float, minY: Float, maxX: Float, maxY: Float): Pair<Float, Point>? {
        var tMin = 0f
        var tMax = 1f
        var hitNormal = Point(0f, -1f)

        // X slab
        if (abs(delta.x) < 1e-6f) {
            if (origin.x < minX || origin.x > maxX) return null
        } else {
            val inv = 1f / delta.x
            var t1 = (minX - origin.x) * inv
            var t2 = (maxX - origin.x) * inv
            var n = Point(-1f, 0f)
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp; n = Point(1f, 0f) }
            if (t1 > tMin) { tMin = t1; hitNormal = n }
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        // Y slab
        if (abs(delta.y) < 1e-6f) {
            if (origin.y < minY || origin.y > maxY) return null
        } else {
            val inv = 1f / delta.y
            var t1 = (minY - origin.y) * inv
            var t2 = (maxY - origin.y) * inv
            var n = Point(0f, -1f)
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp; n = Point(0f, 1f) }
            if (t1 > tMin) { tMin = t1; hitNormal = n }
            tMax = min(tMax, t2)
            if (tMin > tMax) return null
        }

        return if (tMin in 0f..1f) tMin to hitNormal else null
    }

    /** Ray vs circle. Returns (fraction 0..1, hit normal) or null. */
    fun raycastCircle(origin: Point, delta: Point, center: Point, radius: Float): Pair<Float, Point>? {
        val m = origin - center
        val a = dot(delta, delta)
        if (a < 1e-6f) return null
        val b = 2f * dot(m, delta)
        val c = dot(m, m) - radius * radius
        val disc = b * b - 4f * a * c
        if (disc < 0f) return null
        val t = (-b - sqrt(disc)) / (2f * a)
        if (t !in 0f..1f) return null
        val hit = origin + delta * t
        return t to normalize(hit - center)
    }

    /** Ray vs convex polygon edges. Returns (fraction 0..1, hit normal) or null. */
    fun raycastPolygon(origin: Point, delta: Point, verts: List<Point>): Pair<Float, Point>? {
        if (verts.size < 3) return null
        var bestT = Float.MAX_VALUE
        var bestN: Point? = null
        for (i in verts.indices) {
            val a = verts[i]
            val b = verts[(i + 1) % verts.size]
            val seg = b - a
            val denom = cross(delta, seg)
            if (abs(denom) < 1e-6f) continue
            val t = cross(a - origin, seg) / denom
            val u = cross(a - origin, delta) / denom
            if (t in 0f..1f && u in 0f..1f && t < bestT) {
                bestT = t
                var n = normalize(Point(seg.y, -seg.x))
                if (dot(n, delta) > 0f) n = n * -1f
                bestN = n
            }
        }
        return bestN?.let { bestT to it }
    }
}
