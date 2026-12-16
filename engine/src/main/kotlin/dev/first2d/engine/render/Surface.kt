package dev.first2d.engine.render

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point

enum class Weight(val value: Int) { NORMAL(480), MEDIUM(650), BOLD(750) }
enum class Align { LEFT, CENTER, RIGHT }
enum class Fit { STRETCH, CONTAIN, COVER }

data class LightStamp(val center: Point, val radius: Float, val color: Int, val intensity: Float) {
    init { require(radius > 0f && radius.isFinite() && intensity in 0f..1f) }
}

/** Platform boundary. All coordinates are logical units; colors are packed sRGB ARGB. */
interface Surface {
    fun save()
    fun scale(factor: Float)
    fun restore()
    fun clip(box: Box, radius: Float = 0f)
    fun rotate(degrees: Float, cx: Float, cy: Float)
    fun rect(box: Box, color: Int, radius: Float = 0f, stroke: Float = 0f)
    fun oval(box: Box, color: Int, stroke: Float = 0f) = rect(box, color, minOf(box.w, box.h) / 2f, stroke)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, stroke: Float = 1f)
    fun fade(box: Box, left: Int, right: Int)
    fun textWidth(text: String, size: Float, weight: Weight = Weight.NORMAL): Float
    fun text(text: String, x: Float, cy: Float, size: Float, color: Int,
             weight: Weight = Weight.NORMAL, align: Align = Align.LEFT)

    fun imageBounds(key: String): Box?
    fun blit(key: String, source: Box, dest: Box, opacity: Float, tint: Int?, smooth: Boolean)

    /** Composite a scene-wide darkness layer and colored, soft-edged point lights over the scene. */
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
    if (dest.w <= 0 || dest.h <= 0 || opacity <= 0) return
    val src = source ?: imageBounds(key) ?: return
    val crop = if (fit == Fit.COVER) src.fit(dest.w / dest.h) else src
    val target = if (fit == Fit.CONTAIN) dest.fit(src.w / src.h) else dest
    blit(key, crop, target, opacity, tint, smooth)
}
