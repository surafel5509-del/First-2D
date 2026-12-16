package dev.first2d.engine.render

import dev.first2d.engine.core.Point
import dev.first2d.engine.core.Polygon
import kotlin.math.PI
import kotlin.math.atan2

/**
 * Point-light shadows as pure geometry. A convex caster that does not contain the light casts an
 * umbra: the quad spanned by its two silhouette vertices and their projections onto the light's
 * reach. The platform cuts these polygons out of the light before compositing it.
 */
object Shadows {
    const val MAX_CASTERS = 32

    /** Shadow polygon in the same space as [light] and [caster], or null when the caster casts nothing. */
    fun umbra(light: Point, reach: Float, caster: Polygon): Polygon? {
        if (caster.size < 3 || reach <= 0f) return null
        // Unwrap the angle of every vertex around the light. For a convex shape the sequence has
        // one rise and one fall; its extremes are the silhouette vertices.
        var previous = atan2(caster[0].y - light.y, caster[0].x - light.x)
        var low = previous; var high = previous
        var iLow = 0; var iHigh = 0
        for (i in 1 until caster.size) {
            var angle = atan2(caster[i].y - light.y, caster[i].x - light.x)
            while (angle - previous > PI) angle -= (2 * PI).toFloat()
            while (angle - previous < -PI) angle += (2 * PI).toFloat()
            if (angle < low) { low = angle; iLow = i }
            if (angle > high) { high = angle; iHigh = i }
            previous = angle
        }
        // The light is inside, or the shape wraps more than a half turn: nothing meaningful to cast.
        if (high - low >= PI.toFloat() - 1e-4f) return null
        val a = caster[iLow]; val b = caster[iHigh]
        val da = a - light; val db = b - light
        val la = da.length; val lb = db.length
        if (la < 1e-3f || lb < 1e-3f) return null
        return listOf(a, b, light + db * (reach / lb), light + da * (reach / la))
    }

    /** Shadows for every caster that is near enough to matter. The nearest [limit] casters win. */
    fun cast(light: Point, reach: Float, casters: List<Polygon>, bounds: List<dev.first2d.engine.core.Box>, limit: Int = MAX_CASTERS): List<Polygon> {
        val out = ArrayList<Polygon>(minOf(casters.size, limit))
        for (i in casters.indices) {
            if (out.size >= limit) break
            val box = bounds[i]
            // Cheap reject: the caster's bounds must touch the light's circle.
            val dx = light.x - light.x.coerceIn(box.x, box.right)
            val dy = light.y - light.y.coerceIn(box.y, box.bottom)
            if (dx * dx + dy * dy > reach * reach) continue
            Shadows.umbra(light, reach, casters[i])?.let { out += it }
        }
        return out
    }
}
