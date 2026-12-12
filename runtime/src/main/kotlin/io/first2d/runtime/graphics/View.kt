package io.first2d.runtime.graphics

import io.first2d.engine.World
import kotlin.math.min
import kotlin.math.roundToInt

/** Screen and world both use bottom-left coordinates. Screen values are in GL backbuffer pixels. */
class View {
    var x = 0
    var y = 0
    var width = 1
    var height = 1
    var centerX = 0f
    var centerY = 0f
    var units = 1f // world units per pixel
    val worldWidth get() = width * units
    val worldHeight get() = height * units
    val left get() = centerX - worldWidth / 2
    val bottom get() = centerY - worldHeight / 2
    val right get() = centerX + worldWidth / 2
    val top get() = centerY + worldHeight / 2

    fun set(x: Int, y: Int, w: Int, h: Int): View {
        this.x = x; this.y = y
        width = w.coerceAtLeast(1); height = h.coerceAtLeast(1)
        return this
    }

    /** Fit, don't stretch, the design rectangle into the current screen bounds. */
    fun game(world: World): View {
        val active = world.camera()
        val camera = active?.camera
        val target = camera?.let { world[it.follow]?.transform }
        centerX = (active?.transform?.x ?: 0f) + (target?.x ?: 0f)
        centerY = (active?.transform?.y ?: 0f) + (target?.y ?: 0f)
        val scale = min(width / world.scene.viewWidth, height / world.scene.viewHeight)
        val w = (world.scene.viewWidth * scale).roundToInt()
        val h = (world.scene.viewHeight * scale).roundToInt()
        units = (camera?.zoom ?: 1f) / scale
        return set(x + (width - w) / 2, y + (height - h) / 2, w, h)
    }

    fun worldX(px: Float) = left + (px - x) * units
    fun worldY(py: Float) = bottom + (py - y) * units
    fun screenX(wx: Float) = x + (wx - left) / units
    fun screenY(wy: Float) = y + (wy - bottom) / units
    fun contains(px: Float, py: Float) = px >= x && py >= y && px < x + width && py < y + height
    fun visible(cx: Float, cy: Float, radius: Float) =
        cx + radius >= left && cx - radius <= right && cy + radius >= bottom && cy - radius <= top
}
