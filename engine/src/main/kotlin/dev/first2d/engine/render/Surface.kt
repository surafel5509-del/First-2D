package dev.first2d.engine.render

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.core.Polygon

enum class Weight(val value: Int) { NORMAL(480), MEDIUM(650), BOLD(750) }
enum class Align { LEFT, CENTER, RIGHT }
enum class Fit { STRETCH, CONTAIN, COVER }

/**
 * One light for the composite pass in logical units. [shadows] are polygons to cut out of the disc,
 * already in the same space as [center]; a caster that contains its own light casts nothing.
 *
 * A light illuminates rather than paints. Over its disc it thins the scene's darkness in proportion to
 * [reach], then lays its own colour over the same pixels in proportion to [tint], so whatever the light is
 * attached to stays visible inside it.
 */
data class LightStamp(
    val center: Point,
    val radius: Float,
    val color: Int,
    val intensity: Float,
    val shadows: List<Polygon> = emptyList(),
) {
    init { require(radius > 0f && radius.isFinite() && intensity in 0f..1f) }

    /** Share of the darkness removed where the distance from the light is [t] of its radius; 0 outside the disc. */
    fun reach(t: Float): Float = if (t < 0f || t >= 1f) 0f else intensity * (1f - t)

    /** Share of the scene replaced by the light's colour at the same point; never more than [TINT]. */
    fun tint(t: Float): Float = TINT * reach(t)

    companion object {
        /** How much of its colour a light at full intensity lays over the scene at its centre. */
        const val TINT = .35f
    }
}

/** Platform boundary. All coordinates are logical units; colors are packed sRGB ARGB. */
interface Surface {
    fun save()
    fun scale(factor: Float)
    fun restore()
    fun clip(box: Box, radius: Float = 0f)
    fun rotate(degrees: Float, cx: Float, cy: Float)
    fun rect(box: Box, color: Int, radius: Float = 0f, stroke: Float = 0f)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, stroke: Float = 1f)
    /** Filled simple polygon; fewer than three points draws nothing. */
    fun polygon(points: Polygon, color: Int)
    /** Polygon outline, closed back to its first point. */
    fun outline(points: Polygon, color: Int, stroke: Float = 1f)
    fun fade(box: Box, left: Int, right: Int)
    fun textWidth(text: String, size: Float, weight: Weight = Weight.NORMAL): Float
    fun text(text: String, x: Float, cy: Float, size: Float, color: Int,
             weight: Weight = Weight.NORMAL, align: Align = Align.LEFT)

    fun imageBounds(key: String): Box?
    fun blit(key: String, source: Box, dest: Box, opacity: Float, tint: Int?, smooth: Boolean)

    /**
     * Darken [area] to [ambient] brightness, then let every [LightStamp] thin that darkness and tint the
     * scene it reaches, as [LightStamp.reach] and [LightStamp.tint] describe. Each result is
     * `scene * (1 - darkness) * (1 - tint) + tint * color`, composited once over what is already drawn.
     */
    fun lightOverlay(area: Box, ambient: Float, lights: List<LightStamp>) = Unit
}

inline fun Surface.clipped(box: Box, radius: Float = 0f, draw: () -> Unit) {
    save()
    clip(box, radius)
    try { draw() } finally { restore() }
}

fun Surface.image(
    key: String, dest: Box, fit: Fit = Fit.STRETCH, opacity: Float = 1f,
    tint: Int? = null, smooth: Boolean = true, source: Box? = null,
) {
    if (dest.w <= 0f || dest.h <= 0f || opacity <= 0f) return
    val src = source ?: imageBounds(key) ?: return
    val crop = if (fit == Fit.COVER) src.fit(dest.w / dest.h) else src
    val target = if (fit == Fit.CONTAIN) dest.fit(src.w / src.h) else dest
    blit(key, crop, target, opacity, tint, smooth)
}

/** Draw [text] into at most [width] logical units, ending with an ellipsis when it does not fit. */
fun Surface.fitted(text: String, width: Float, size: Float, weight: Weight = Weight.NORMAL): String {
    if (width <= 0f || textWidth(text, size, weight) <= width) return text
    var end = text.length - 1
    while (end > 0 && textWidth(text.take(end) + "…", size, weight) > width) end--
    return text.take(end) + "…"
}
