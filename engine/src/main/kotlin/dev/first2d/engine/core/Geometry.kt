package dev.first2d.engine.core

import kotlin.math.max
import kotlin.math.min

data class Point(val x: Float, val y: Float) {
    operator fun plus(by: Point) = Point(x + by.x, y + by.y)
    operator fun minus(by: Point) = Point(x - by.x, y - by.y)
    operator fun times(factor: Float) = Point(x * factor, y * factor)
}

data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val cx get() = x + w / 2
    val cy get() = y + h / 2
    val center get() = Point(cx, cy)

    fun inset(dx: Float, dy: Float = dx) = Box(x + dx, y + dy, w - 2 * dx, h - 2 * dy)
    fun translate(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy)
    fun centered(width: Float, height: Float = width) = Box(cx - width / 2, cy - height / 2, width, height)
    operator fun contains(p: Point) = p.x >= x && p.x < right && p.y >= y && p.y < bottom

    fun intersect(other: Box): Box {
        val left = max(x, other.x)
        val top = max(y, other.y)
        return Box(left, top, min(right, other.right) - left, min(bottom, other.bottom) - top)
    }

    /** Largest centered sub-rectangle with the given width / height ratio. */
    fun fit(aspect: Float): Box = if (w > h * aspect) centered(h * aspect, h) else centered(w, w / aspect)
}
