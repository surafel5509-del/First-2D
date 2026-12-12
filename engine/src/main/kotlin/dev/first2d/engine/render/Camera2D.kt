package dev.first2d.engine.render

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.STAGE
import dev.first2d.engine.scene.Transform
import kotlin.math.*

/** A map editor frames a whole level; a running game can frame just a tracked window of it. */
class Camera2D(var view: Box = STAGE) {
    var region: Box = STAGE
        private set
    var zoom = 1f
        private set
    var focus = STAGE.center
        private set
    val scale get() = min(view.w / region.w, view.h / region.h) * zoom
    val visible get() = Box(focus.x - view.w / (2 * scale), focus.y - view.h / (2 * scale), view.w / scale, view.h / scale)

    fun frame(rect: Box) {
        if (region == rect) return
        require(rect.w > 0 && rect.h > 0)
        region = rect
        reset()
    }
    fun screen(world: Point) = view.center + (world - focus) * scale
    fun world(screen: Point) = focus + (screen - view.center) * (1 / scale)
    fun screen(bounds: Box): Box {
        val top = screen(Point(bounds.x, bounds.y))
        return Box(top.x, top.y, bounds.w * scale, bounds.h * scale)
    }

    /** Conservative for rotated sprites, so the tips of a rotated object never disappear. */
    fun sees(transform: Transform): Boolean {
        val radius = (transform.width + transform.height) * .5f
        return abs(transform.x - focus.x) <= view.w / (2 * scale) + radius &&
            abs(transform.y - focus.y) <= view.h / (2 * scale) + radius
    }
    fun centerOn(point: Point) {
        focus = Point(point.x.coerceIn(region.x, region.right), point.y.coerceIn(region.y, region.bottom))
    }
    fun zoomAt(pivot: Point, factor: Float) {
        if (!factor.isFinite() || factor <= 0) return
        val anchor = world(pivot)
        val maximum = 8f * max(region.w / STAGE.w, region.h / STAGE.h).coerceAtLeast(1f)
        zoom = (zoom * factor).coerceIn(.4f, maximum)
        centerOn(focus + (anchor - world(pivot)))
    }
    fun reset() { zoom = 1f; focus = region.center }
}
