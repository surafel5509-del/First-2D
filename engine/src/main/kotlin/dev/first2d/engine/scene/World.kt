package dev.first2d.engine.scene

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point

/** World space is in authoring units. A tracking camera reveals one 960 x 540 window at a time. */
data class World(
    val width: Int = 960,
    val height: Int = 540,
    val follow: Boolean = true,
    val speed: Int = 318,
    val jump: Int = 680,
    val gravity: Int = 1600,
    val topDown: Boolean = false,
    val tankShooter: Boolean = false,
) {
    init {
        require(width in 960..15360 && height in 540..8640) { "World size is out of range." }
        require(speed in 30..1200 && jump in 100..1800 && gravity in 100..4800) { "Invalid controller settings." }
        require(!tankShooter || topDown) { "Tank-shooter mode requires top-down movement." }
    }
    val bounds = Box(0f, 0f, width.toFloat(), height.toFloat())
    fun window(target: Point): Box {
        if (!follow || bounds == STAGE) return bounds
        return STAGE.copy(x = (target.x - STAGE.cx).coerceIn(0f, width - STAGE.w),
            y = (target.y - STAGE.cy).coerceIn(0f, height - STAGE.h))
    }
}
