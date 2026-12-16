package dev.kingdomsofwar.world

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Smooth kingdom/battle camera supporting inertia drag-panning, pinch/wheel zoom,
 * eased focus transitions, bounds clamping, and micro screen-shake on explosions.
 */
class MapCamera {
    var focus = Point(KingdomMap.WORLD_W / 2f, KingdomMap.WORLD_H / 2f)
        private set
    var zoom = 1.0f
        private set
    var targetFocus = focus
        private set
    var targetZoom = zoom
        private set
    private var velocity = Point(0f, 0f)
    private var shakeStrength = 0f
    private var shakeTimer = 0f
    private var shakeOffset = Point(0f, 0f)

    var viewport = Box(0f, 0f, 1120f, 630f)

    val effectiveScale: Float
        get() = max(viewport.w / KingdomMap.WORLD_W, viewport.h / KingdomMap.WORLD_H) * zoom

    val minZoom: Float = 0.72f
    val maxZoom: Float = 2.4f

    fun snapTo(world: Point, newZoom: Float = zoom) {
        targetZoom = newZoom.coerceIn(minZoom, maxZoom)
        zoom = targetZoom
        targetFocus = clamp(world, zoom)
        focus = targetFocus
        velocity = Point(0f, 0f)
    }

    fun panTo(world: Point, newZoom: Float? = null) {
        if (newZoom != null) targetZoom = newZoom.coerceIn(minZoom, maxZoom)
        targetFocus = clamp(world, targetZoom)
        velocity = Point(0f, 0f)
    }

    fun panByScreen(dx: Float, dy: Float) {
        val s = effectiveScale.coerceAtLeast(0.01f)
        val delta = Point(-dx / s, -dy / s)
        focus = clamp(focus + delta, zoom)
        targetFocus = focus
        velocity = Point(delta.x * 18f, delta.y * 18f)
    }

    fun zoomAt(screenPivot: Point, factor: Float) {
        if (!factor.isFinite() || factor <= 0f) return
        val before = screenToWorld(screenPivot)
        targetZoom = (targetZoom * factor).coerceIn(minZoom, maxZoom)
        zoom = targetZoom
        val after = screenToWorld(screenPivot)
        focus = clamp(focus + (before - after), zoom)
        targetFocus = focus
        velocity = Point(0f, 0f)
    }

    fun shake(amount: Float) {
        shakeStrength = max(shakeStrength, amount.coerceIn(0f, 14f))
    }

    fun step(dt: Float) {
        val clampedDt = dt.coerceIn(0f, 0.05f)
        val ease = (clampedDt * 9f).coerceIn(0f, 1f)
        zoom += (targetZoom - zoom) * ease
        if (kotlin.math.hypot(velocity.x, velocity.y) > 1.5f) {
            targetFocus = clamp(targetFocus + velocity * clampedDt, zoom)
            focus = targetFocus
            val damp = (1f - clampedDt * 6.5f).coerceIn(0f, 1f)
            velocity *= damp
        } else {
            focus = clamp(Point(
                focus.x + (targetFocus.x - focus.x) * ease,
                focus.y + (targetFocus.y - focus.y) * ease,
            ), zoom)
        }
        if (shakeStrength > 0.1f) {
            shakeTimer += clampedDt * 52f
            shakeOffset = Point(sin(shakeTimer) * shakeStrength, cos(shakeTimer * 1.3f) * shakeStrength)
            shakeStrength *= (1f - clampedDt * 8.5f).coerceIn(0f, 1f)
        } else {
            shakeStrength = 0f
            shakeOffset = Point(0f, 0f)
        }
    }

    private fun clamp(p: Point, z: Float): Point {
        val s = max(viewport.w / KingdomMap.WORLD_W, viewport.h / KingdomMap.WORLD_H) * z
        val halfW = min(KingdomMap.WORLD_W / 2f, viewport.w / (2f * s))
        val halfH = min(KingdomMap.WORLD_H / 2f, viewport.h / (2f * s))
        return Point(
            p.x.coerceIn(halfW, KingdomMap.WORLD_W - halfW),
            p.y.coerceIn(halfH, KingdomMap.WORLD_H - halfH),
        )
    }

    fun worldToScreen(world: Point): Point {
        val s = effectiveScale
        return Point(
            viewport.cx + (world.x - focus.x) * s + shakeOffset.x,
            viewport.cy + (world.y - focus.y) * s + shakeOffset.y,
        )
    }

    fun screenToWorld(screen: Point): Point {
        val s = effectiveScale.coerceAtLeast(0.01f)
        return Point(
            focus.x + (screen.x - viewport.cx - shakeOffset.x) / s,
            focus.y + (screen.y - viewport.cy - shakeOffset.y) / s,
        )
    }

    fun worldRectToScreen(wx: Float, wy: Float, ww: Float, wh: Float): Box {
        val p = worldToScreen(Point(wx, wy))
        val s = effectiveScale
        return Box(p.x, p.y, ww * s, wh * s)
    }
}
