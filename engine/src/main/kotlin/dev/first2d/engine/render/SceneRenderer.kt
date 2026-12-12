package dev.first2d.engine.render

import dev.first2d.engine.animation.Motion
import dev.first2d.engine.core.Box
import dev.first2d.engine.scene.*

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

    fun lighting(s: Surface, camera: Camera2D, scene: Scene) {
        if (scene.ambientLight >= 1f && scene.lights.isEmpty()) return
        val stamps = scene.lights.asSequence().filter { it.intensity > 0f }
            .map { LightStamp(camera.screen(dev.first2d.engine.core.Point(it.x, it.y)), it.radius * camera.scale, it.color, it.intensity) }
            .toList()
        s.lightOverlay(camera.screen(scene.world.bounds), scene.ambientLight, stamps)
    }

    fun drawObject(s: Surface, camera: Camera2D, obj: GameObject, seconds: Double = 0.0, motion: Motion? = null): Boolean {
        if (!obj.visible || !camera.sees(obj.transform)) return true
        val bounds = camera.screen(obj.transform.bounds)
        val key = resolveImage(obj.sprite.key)
        val source = key?.let(s::imageBounds)
        if (key == null || source == null) {
            s.rect(bounds, 0xffff45ad.toInt())
            return false
        }
        val angle = obj.transform.rotation
        if (angle != 0f) { s.save(); s.rotate(angle, bounds.cx, bounds.cy) }
        val frame = obj.sprite.animation?.frame(source, seconds, motion) ?: source
        s.image(key, bounds, opacity = obj.sprite.opacity, smooth = false, source = frame)
        if (angle != 0f) s.restore()
        return true
    }
}
