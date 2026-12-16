package dev.first2d.engine.render

import dev.first2d.engine.animation.Motion
import dev.first2d.engine.behaviour.Text
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.core.Polygon
import dev.first2d.engine.scene.*
import kotlin.math.cos
import kotlin.math.sin

/** A light that moves with an object during play, already resolved to world space by the host. */
data class DynamicLight(val center: Point, val radius: Float, val color: Int, val intensity: Float)

/** Convex shadow casters in world space with their bounds, gathered once per frame by the host. */
class CasterSet(val polygons: List<Polygon>, val bounds: List<Box>) {
    companion object {
        val EMPTY = CasterSet(emptyList(), emptyList())
        val CASTERS = setOf(Role.SOLID, Role.BLOCK)

        /** Solid platforms and walls among the displayed objects, nearest [around] first, capped for the pass. */
        fun of(objects: List<GameObject>, around: Point? = null, limit: Int = Shadows.MAX_CASTERS): CasterSet {
            val candidates = objects.asSequence().filter { it.visible && it.role in CASTERS && it.transform.width <= 1024f }
            val ordered = if (around == null) candidates.toList() else candidates.toList()
                .sortedBy { it.transform.position.distanceTo(around) }
            val chosen = if (ordered.size > limit) ordered.take(limit) else ordered
            return CasterSet(chosen.map { it.transform.corners() }, chosen.map { it.transform.bounds })
        }
    }
}

/** Does not know about the editor, filesystem, activity or game clock. */
class SceneRenderer(internal val resolveImage: (String) -> String?) {
    fun background(s: Surface, stage: Box, backdrop: Backdrop) {
        s.rect(stage, 0xff242832.toInt())
        backdrop.image?.let { s.image(it, stage, Fit.COVER) }
    }

    /** The extra crop shifts more slowly than the terrain, without sampling past an image edge. */
    fun sky(s: Surface, dest: Box, scene: Scene, window: Box) {
        val world = scene.world.bounds
        val key = scene.backdrop.image
        if (window == world || key == null) return background(s, dest, scene.backdrop)
        s.rect(dest, 0xff242832.toInt())
        val src = s.imageBounds(key)?.fit(dest.w / dest.h) ?: return
        val dx = src.w * .12f
        val dy = src.h * .12f
        val offsetX = if (world.w > window.w) dx * window.x / (world.w - window.w) else dx / 2
        val offsetY = if (world.h > window.h) dy * window.y / (world.h - window.h) else dy / 2
        s.image(key, dest, source = Box(src.x + offsetX, src.y + offsetY, src.w - dx, src.h - dy))
    }

    /**
     * Darkness, authored scene lights and [dynamic] object lights. With world shadows enabled, every
     * solid platform and wall inside a light's reach casts an umbra polygon that the platform cuts out.
     */
    fun lighting(s: Surface, camera: Camera2D, scene: Scene, dynamic: List<DynamicLight> = emptyList(), casters: CasterSet = CasterSet.EMPTY) {
        val total = scene.lights.size + dynamic.size
        if (scene.ambientLight >= 1f && total == 0) return
        val visible = camera.visible
        val shadowed = scene.world.shadows && casters.polygons.isNotEmpty()
        val stamps = ArrayList<LightStamp>(total)
        for (light in scene.lights) {
            if (light.intensity <= 0f) continue
            val at = Point(light.x, light.y)
            if (!touches(visible, at, light.radius)) continue
            stamps += stamp(camera, at, light.radius, light.color, light.intensity, if (shadowed) casters else null)
        }
        for (light in dynamic) {
            if (light.intensity <= 0f || !touches(visible, light.center, light.radius)) continue
            stamps += stamp(camera, light.center, light.radius, light.color, light.intensity, if (shadowed) casters else null)
        }
        s.lightOverlay(camera.screen(scene.world.bounds), scene.ambientLight, stamps)
    }

    private fun touches(area: Box, at: Point, radius: Float): Boolean =
        at.x + radius >= area.x && at.x - radius <= area.right && at.y + radius >= area.y && at.y - radius <= area.bottom

    private fun stamp(camera: Camera2D, at: Point, radius: Float, color: Int, intensity: Float, casters: CasterSet?): LightStamp {
        val shadows = if (casters == null) emptyList() else Shadows.cast(at, radius, casters.polygons, casters.bounds)
            .map { polygon -> polygon.map { camera.screen(it) } }
        return LightStamp(camera.screen(at), radius * camera.scale, color, intensity, shadows)
    }

    /** Draws [obj] at [at] when given (its world pose), otherwise at its own transform. */
    fun drawObject(s: Surface, camera: Camera2D, obj: GameObject, seconds: Double = 0.0, motion: Motion? = null,
                   at: Transform? = null): Boolean {
        val pose = at ?: obj.transform
        if (!obj.visible || !camera.sees(pose)) return true
        val bounds = camera.screen(pose.bounds)
        val key = resolveImage(obj.sprite.key)
        val source = key?.let(s::imageBounds)
        if (key == null || source == null) {
            s.rect(bounds, 0xffff45ad.toInt())
            return false
        }
        val angle = pose.rotation
        if (angle != 0f) { s.save(); s.rotate(angle, bounds.cx, bounds.cy) }
        val frame = obj.sprite.animation?.frame(source, seconds, motion) ?: source
        s.image(key, bounds, opacity = obj.sprite.opacity, smooth = false, source = frame)
        if (angle != 0f) s.restore()
        return true
    }

    /** Text behaviour at its object's world pose: upright, offset by the authored distance, truncated to width. */
    fun drawText(s: Surface, camera: Camera2D, pose: Transform, text: Text, opacity: Float = 1f) {
        if (!text.value.isEmpty() && text.size * camera.scale < 3f) return
        val size = text.size * camera.scale
        val anchor = camera.screen(Point(pose.x + text.dx, pose.y + text.dy))
        val color = if (opacity >= 1f) text.color else (text.color and 0x00ffffff) or (((text.color ushr 24) * opacity).toInt().coerceIn(0, 255) shl 24)
        val value = if (text.width > 0f) s.fitted(text.value, text.width * camera.scale, size, text.weight) else text.value
        s.text(value, anchor.x, anchor.y, size, color, text.weight, text.align)
    }

    /** Gizmo: soft disc outline for a light's reach. */
    fun lightGizmo(s: Surface, camera: Camera2D, at: Point, radius: Float, color: Int) {
        val c = camera.screen(at)
        val r = radius * camera.scale
        val ring = ArrayList<Point>(GIZMO_SEGMENTS)
        for (i in 0 until GIZMO_SEGMENTS) {
            val a = i * 2 * Math.PI.toFloat() / GIZMO_SEGMENTS
            ring += Point(c.x + cos(a) * r, c.y + sin(a) * r)
        }
        s.outline(ring, color, 1.25f)
    }

    companion object {
        const val GIZMO_SEGMENTS = 48

        /** Deterministic flicker in [0, 1]: smooth, bounded and reproducible for recordings. */
        fun flicker(amount: Float, seed: Int, seconds: Double): Float {
            if (amount <= 0f) return 0f
            val t = seconds.toFloat()
            val a = sin(t * 9.7f + seed * 1.618f) * .5f + sin(t * 23.3f + seed * .73f) * .3f + sin(t * 41.1f + seed) * .2f
            return (a * .5f + .5f) * amount
        }
    }
}
