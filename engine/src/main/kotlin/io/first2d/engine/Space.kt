package io.first2d.engine

/**
 * The physics surface scripts and gameplay systems use. Both the built-in AABB mover and Box2D
 * implement it, so a project can add rigid bodies without changing scripts.
 */
interface Bodies {
    fun velocityX(id: Int): Float
    fun velocityY(id: Int): Float
    fun setVelocity(id: Int, vx: Float, vy: Float)
    fun teleport(id: Int, x: Float, y: Float)
    /** Offset vector from the entity centre. Returns the blocking entity ID, or zero. */
    fun raycast(id: Int, dx: Float, dy: Float): Int
    fun depth(id: Int): Int
    fun maxDepth(id: Int): Float
}

class Hit(var id: Int = 0, var x: Float = 0f, var y: Float = 0f, var nx: Float = 0f, var ny: Float = 0f)

/** Mutable results are reused to keep the fixed update free of allocations. */
interface TriggerListener {
    fun trigger(self: Entity, other: Entity, began: Boolean)
}

fun Entity.halfWidth(): Float = (body?.width ?: sprite?.width ?: 64f) * .5f
fun Entity.halfHeight(): Float = (body?.height ?: sprite?.height ?: 64f) * .5f
