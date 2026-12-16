package dev.first2d.engine.scene

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point

/**
 * Runtime camera authoring. Defaults reproduce the original always-centred window: a zero dead zone
 * re-centres on every step, no look-ahead, no smoothing and 1x zoom.
 */
data class CameraSettings(
    /** Margin the target may move in before the camera follows. Zero tracks continuously. */
    val deadZoneWidth: Int = 0,
    val deadZoneHeight: Int = 0,
    /** Units the view leads ahead of the target in its facing direction. */
    val lookAhead: Int = 0,
    /** 0 snaps; higher values ease the view towards its target with a longer time constant. */
    val smoothing: Float = 0f,
    /** Magnification of the 960 x 540 window. */
    val zoom: Float = 1f,
) {
    init {
        require(deadZoneWidth in 0..800 && deadZoneHeight in 0..440) { "Dead zone must be 0–800 by 0–440." }
        require(lookAhead in 0..480) { "Look-ahead must be 0–480." }
        require(smoothing in 0f..0.95f && smoothing.isFinite()) { "Smoothing must be 0–0.95." }
        require(zoom in .5f..3f && zoom.isFinite()) { "Zoom must be 0.5–3." }
    }
}

/** Rigid-body simulation defaults for a scene. Bodies exist only on objects carrying a Rigid body behaviour. */
data class PhysicsSettings(
    val gravityX: Int = 0,
    /** Null selects the genre default: weightless top-down scenes and 980 for platformers. */
    val gravityY: Int? = null,
) {
    init { require(gravityX in -2000..2000 && (gravityY == null || gravityY in -2000..2000)) { "Gravity must be -2000–2000." } }
    fun gravity(topDown: Boolean) = Point(gravityX.toFloat(), (gravityY ?: if (topDown) 0 else 980).toFloat())
}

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
    val camera: CameraSettings = CameraSettings(),
    /** Point lights are blocked by platforms and walls. */
    val shadows: Boolean = false,
    val physics: PhysicsSettings = PhysicsSettings(),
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
