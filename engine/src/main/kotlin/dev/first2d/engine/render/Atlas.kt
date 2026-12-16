package dev.first2d.engine.render

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.Layer

/** Named sprite region inside a packed texture atlas sheet. */
data class AtlasRegion(val name: String, val rect: Box)

class TextureAtlas(val sheetKey: String, regions: List<AtlasRegion>) {
    private val map = regions.associateBy { it.name }
    val size get() = map.size
    operator fun get(name: String): AtlasRegion? = map[name]
    fun names(): Set<String> = map.keys
}

/** Layer- and Z-index-sorted draw command batcher minimizing redundant image lookups. */
class RenderQueue {
    data class DrawCmd(
        val key: String,
        val source: Box,
        val dest: Box,
        val layer: Layer,
        val zIndex: Int,
        val opacity: Float = 1f,
        val rotationDeg: Float = 0f,
        val tint: Int? = null,
        val smooth: Boolean = true,
    )

    private val commands = ArrayList<DrawCmd>(128)
    val count get() = commands.size

    fun clear() = commands.clear()

    fun submit(cmd: DrawCmd) {
        if (cmd.opacity > 0f && cmd.dest.w > 0f && cmd.dest.h > 0f) commands += cmd
    }

    fun flush(surface: Surface) {
        if (commands.isEmpty()) return
        commands.sortWith(compareBy({ it.layer.ordinal }, { it.zIndex }, { it.key }))
        for (c in commands) {
            if (c.rotationDeg != 0f) {
                surface.save()
                surface.rotate(c.rotationDeg, c.dest.cx, c.dest.cy)
                surface.blit(c.key, c.source, c.dest, c.opacity, c.tint, c.smooth)
                surface.restore()
            } else {
                surface.blit(c.key, c.source, c.dest, c.opacity, c.tint, c.smooth)
            }
        }
        commands.clear()
    }
}

/** Multi-camera rig supporting named cameras, smooth follow, zoom, and screen shake. */
class CameraRig {
    private val cameras = linkedMapOf<String, Camera2D>()
    var activeName: String = "main"
        private set
    val active: Camera2D get() = cameras.getOrPut(activeName) { Camera2D() }
    var shakeStrength = 0f
        private set
    private var shakeSeed = 0f

    init { cameras["main"] = Camera2D() }

    fun register(name: String, camera: Camera2D = Camera2D()): Camera2D {
        cameras[name] = camera
        return camera
    }

    fun switchTo(name: String): Boolean {
        if (name !in cameras) return false
        activeName = name
        return true
    }

    fun names(): Set<String> = cameras.keys

    fun shake(amount: Float) {
        shakeStrength = maxOf(shakeStrength, amount.coerceAtLeast(0f))
    }

    fun step(dt: Float, target: Point? = null, smooth: Float = 8f) {
        if (target != null) {
            val cur = active.visible.center
            val t = (dt * smooth).coerceIn(0f, 1f)
            active.centerOn(Point(cur.x + (target.x - cur.x) * t, cur.y + (target.y - cur.y) * t))
        }
        if (shakeStrength > 0.1f) {
            shakeSeed += dt * 47f
            val ox = kotlin.math.sin(shakeSeed) * shakeStrength
            val oy = kotlin.math.cos(shakeSeed * 1.3f) * shakeStrength
            active.centerOn(active.visible.center + Point(ox, oy))
            shakeStrength = (shakeStrength - dt * 28f).coerceAtLeast(0f)
        } else shakeStrength = 0f
    }
}
