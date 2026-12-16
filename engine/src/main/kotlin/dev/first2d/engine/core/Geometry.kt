package dev.first2d.engine.core

import kotlin.math.max
import kotlin.math.min

/** Two-component vector in authoring units. Y grows downwards, so positive rotation turns clockwise on screen. */
data class Point(val x: Float, val y: Float) {
    operator fun plus(by: Point) = Point(x + by.x, y + by.y)
    operator fun minus(by: Point) = Point(x - by.x, y - by.y)
    operator fun times(factor: Float) = Point(x * factor, y * factor)
    operator fun div(factor: Float) = Point(x / factor, y / factor)
    operator fun unaryMinus() = Point(-x, -y)
    override fun toString() = "($x, $y)"

    val lengthSquared get() = x * x + y * y
    val length get() = kotlin.math.sqrt(lengthSquared)
    val isFinite get() = x.isFinite() && y.isFinite()
    fun dot(other: Point) = x * other.x + y * other.y
    fun distanceTo(other: Point) = (this - other).length
    fun lerp(to: Point, t: Float) = this + (to - this) * t

    /** Rotate clockwise on screen, matching Transform.rotation and Canvas.rotate. */
    fun rotated(degrees: Float): Point {
        val radians = Math.toRadians(degrees.toDouble())
        val cos = kotlin.math.cos(radians).toFloat()
        val sin = kotlin.math.sin(radians).toFloat()
        return Point(x * cos - y * sin, x * sin + y * cos)
    }

    companion object {
        val ZERO = Point(0f, 0f)
        fun distance(a: Point, b: Point) = a.distanceTo(b)
    }
}

data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val cx get() = x + w / 2
    val cy get() = y + h / 2
    val center get() = Point(cx, cy)
    val area get() = w * h
    val isEmpty get() = w <= 0f || h <= 0f

    fun inset(dx: Float, dy: Float = dx) = Box(x + dx, y + dy, w - 2 * dx, h - 2 * dy)
    fun translate(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy)
    fun translate(by: Point) = copy(x = x + by.x, y = y + by.y)
    fun resized(width: Float, height: Float = width) = copy(w = width, h = height)
    fun centered(width: Float, height: Float = width) = Box(cx - width / 2, cy - height / 2, width, height)
    operator fun contains(p: Point) = p.x >= x && p.x < right && p.y >= y && p.y < bottom
    operator fun contains(other: Box) = other.x >= x && other.right <= right && other.y >= y && other.bottom <= bottom
    fun intersects(other: Box) = x < other.right && right > other.x && y < other.bottom && bottom > other.y

    fun intersect(other: Box): Box {
        val left = max(x, other.x)
        val top = max(y, other.y)
        return Box(left, top, min(right, other.right) - left, min(bottom, other.bottom) - top)
    }

    /** Smallest box containing both. Empty boxes are ignored. */
    fun union(other: Box): Box {
        if (isEmpty) return other
        if (other.isEmpty) return this
        val left = min(x, other.x); val top = min(y, other.y)
        val r = max(right, other.right); val b = max(bottom, other.bottom)
        return Box(left, top, r - left, b - top)
    }

    fun lerp(to: Box, t: Float) = Box(x + (to.x - x) * t, y + (to.y - y) * t, w + (to.w - w) * t, h + (to.h - h) * t)

    /** Largest centered sub-rectangle with the given width / height ratio. */
    fun fit(aspect: Float): Box = if (w > h * aspect) centered(h * aspect, h) else centered(w, w / aspect)

    /** Conservative axis-aligned bounds of the rectangle after a clockwise rotation about its center. */
    fun rotatedBounds(degrees: Float): Box {
        val radians = Math.toRadians(degrees.toDouble())
        val cos = kotlin.math.abs(kotlin.math.cos(radians)).toFloat()
        val sin = kotlin.math.abs(kotlin.math.sin(radians)).toFloat()
        val width = w * cos + h * sin
        val height = w * sin + h * cos
        return centered(width, height)
    }
}

/** Closed polygon in world units; vertices are ordered clockwise on screen. */
typealias Polygon = List<Point>

val Polygon.bounds: Box
    get() {
        var left = Float.MAX_VALUE; var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
        for (p in this) {
            if (p.x < left) left = p.x; if (p.y < top) top = p.y
            if (p.x > right) right = p.x; if (p.y > bottom) bottom = p.y
        }
        return if (size == 0) Box(0f, 0f, 0f, 0f) else Box(left, top, right - left, bottom - top)
    }

/**
 * Whether the polygon encloses [point]. Named apart from `Collection.contains`, which a caller writing
 * `polygon.contains(point)` would otherwise get: exact membership of the vertex list.
 */
fun Polygon.encloses(point: Point): Boolean {
    if (size < 3) return false
    var inside = false
    var j = lastIndex
    for (i in indices) {
        val a = this[i]; val b = this[j]
        if ((a.y > point.y) != (b.y > point.y) &&
            point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}
