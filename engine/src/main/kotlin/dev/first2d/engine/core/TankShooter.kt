package dev.first2d.engine.core

import dev.first2d.engine.scene.Transform
import kotlin.math.cos
import kotlin.math.sin

/** Small fixed-step arcade combat state. Host owns collision and presentation; no platform APIs. */
internal data class TankShell(val x: Float, val y: Float, val vx: Float, val vy: Float, val hostile: Boolean, val owner: String, val age: Float = 0f, val id: String = java.util.UUID.randomUUID().toString()) {
    fun advance(dt: Float) = copy(x = x + vx * dt, y = y + vy * dt, age = age + dt)
    val transform get() = Transform(x, y, 14f, 20f, Math.toDegrees(kotlin.math.atan2(vy.toDouble(), vx.toDouble())).toFloat() + 90f)
}

internal fun tankVelocity(rotation: Float, speed: Float): Point {
    val radians = Math.toRadians((rotation - 90f).toDouble())
    return Point(cos(radians).toFloat() * speed, sin(radians).toFloat() * speed)
}
