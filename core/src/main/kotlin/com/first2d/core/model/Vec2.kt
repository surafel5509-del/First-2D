package com.first2d.core.model

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Immutable 2D vector in world pixels. */
data class Vec2(val x: Float = 0f, val y: Float = 0f) {

    operator fun plus(other: Vec2) = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2) = Vec2(x - other.x, y - other.y)
    operator fun times(scale: Float) = Vec2(x * scale, y * scale)
    operator fun div(scale: Float) = Vec2(x / scale, y / scale)
    operator fun unaryMinus() = Vec2(-x, -y)

    val length: Float get() = sqrt(x * x + y * y)
    val lengthSquared: Float get() = x * x + y * y

    fun normalized(): Vec2 {
        val len = length
        return if (len < 1e-6f) ZERO else Vec2(x / len, y / len)
    }

    fun rotated(degrees: Float): Vec2 {
        if (degrees == 0f) return this
        val rad = Math.toRadians(degrees.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return Vec2(x * c - y * s, x * s + y * c)
    }

    fun lerp(to: Vec2, t: Float): Vec2 {
        val clamped = t.coerceIn(0f, 1f)
        return Vec2(x + (to.x - x) * clamped, y + (to.y - y) * clamped)
    }

    fun distanceTo(other: Vec2): Float = (this - other).length

    fun angleDegrees(): Float =
        Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat()

    companion object {
        val ZERO = Vec2(0f, 0f)
        val ONE = Vec2(1f, 1f)
        val UP = Vec2(0f, -1f)
        val DOWN = Vec2(0f, 1f)
        val LEFT = Vec2(-1f, 0f)
        val RIGHT = Vec2(1f, 0f)
    }
}

/** Axis-aligned rectangle in world pixels; [x]/[y] are the top-left corner. */
data class Rect2(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    val left: Float get() = x
    val top: Float get() = y
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
    val center: Vec2 get() = Vec2(centerX, centerY)

    fun intersects(other: Rect2): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    fun intersection(other: Rect2): Rect2? {
        val l = max(left, other.left)
        val t = max(top, other.top)
        val r = min(right, other.right)
        val b = min(bottom, other.bottom)
        return if (r > l && b > t) Rect2(l, t, r - l, b - t) else null
    }

    fun contains(point: Vec2): Boolean =
        point.x >= left && point.x <= right && point.y >= top && point.y <= bottom

    fun expanded(by: Float): Rect2 =
        Rect2(x - by, y - by, width + by * 2f, height + by * 2f)

    /** Rectangle built from a center point and size, the engine's canonical form. */
    fun fromCenter(center: Vec2, size: Vec2): Rect2 =
        Rect2(center.x - size.x / 2f, center.y - size.y / 2f, size.x, size.y)

    companion object {
        val EMPTY = Rect2(0f, 0f, 0f, 0f)

        fun around(center: Vec2, size: Vec2): Rect2 =
            Rect2(center.x - size.x / 2f, center.y - size.y / 2f, size.x, size.y)
    }
}

/** Packed ARGB color used by engine data; keeps the core independent of Android. */
@JvmInline
value class F2Color(val argb: Long) {

    val alpha: Int get() = ((argb ushr 24) and 0xFF).toInt()
    val red: Int get() = ((argb ushr 16) and 0xFF).toInt()
    val green: Int get() = ((argb ushr 8) and 0xFF).toInt()
    val blue: Int get() = (argb and 0xFF).toInt()

    /** Hex string without alpha, e.g. `#FF8A3D`. */
    fun toHex(): String = "#%06X".format(argb.toInt() and 0xFFFFFF)

    fun withAlpha(alpha: Float): F2Color {
        val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        return F2Color((argb and 0x00FFFFFF) or (a.toLong() shl 24))
    }

    fun toArgbInt(): Int = argb.toInt()

    companion object {
        val TRANSPARENT = F2Color(0x00000000)
        val WHITE = F2Color(0xFFFFFFFF)
        val BLACK = F2Color(0xFF000000)

        val editorBlue = F2Color(0xFF3B82F6)
        val editorGreen = F2Color(0xFF34D399)
        val editorOrange = F2Color(0xFFF59E0B)
        val editorRed = F2Color(0xFFEF4444)

        fun rgb(r: Int, g: Int, b: Int): F2Color =
            F2Color(0xFF000000 or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())

        fun argb(a: Int, r: Int, g: Int, b: Int): F2Color =
            F2Color((a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong())

        /** Parses `#RRGGBB`, `#AARRGGBB` or `RRGGBB`; returns null when invalid. */
        fun parse(text: String?): F2Color? {
            if (text.isNullOrBlank()) return null
            val hex = text.trim().removePrefix("#")
            if (hex.length != 6 && hex.length != 8) return null
            val clean = hex.filter { it.isLetterOrDigit() }
            if (clean.length != hex.length) return null
            return try {
                val value = hex.toLong(16)
                if (hex.length == 6) F2Color(0xFF000000 or value) else F2Color(value)
            } catch (_: NumberFormatException) {
                null
            }
        }

        fun parseOr(text: String?, fallback: F2Color): F2Color = parse(text) ?: fallback
    }
}

/** Small helpers shared by scene tools. */
internal fun approxEquals(a: Float, b: Float, epsilon: Float = 0.001f): Boolean = abs(a - b) <= epsilon
