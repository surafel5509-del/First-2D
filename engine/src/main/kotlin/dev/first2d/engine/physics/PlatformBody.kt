package dev.first2d.engine.physics

import dev.first2d.engine.core.Box
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.Transform
import dev.first2d.engine.scene.World
import dev.first2d.engine.tile.TileMap

fun Box.overlaps(other: Box) = x < other.right && right > other.x && y < other.bottom && bottom > other.y

/** Kinematic player. Sprite rotation is independent of the collision rectangle. */
class PlatformBody(
    private var spawn: Transform,
    platforms: List<Box>,
    private val world: World = World(),
    tiles: TileMap = TileMap(),
    blocks: List<Box> = emptyList(),
    moving: List<GameObject> = emptyList(),
) {
    private val ledges = MovingLedges(moving)
    private val implicitFloor = platforms.isEmpty() && moving.isEmpty() && !tiles.hasCollision
    private val field = if (world.topDown) CollisionField(platforms, tiles, blocks, ledges.current, overhead = true)
        else CollisionField(platforms, tiles, blocks)
    private var time = 0.0
    var respawns = 0
        private set
    fun checkpoint() { spawn = transform }
    fun respawn() {
        transform = spawn; velocityY = 0f; grace = 0f; bufferedJump = 0f; grounded = false
        respawns++
    }
    var transform = spawn
        private set
    var jumped = false
        private set
    var grounded = false
        private set
    private var velocityY = 0f
    private var grace = 0f
    private var bufferedJump = 0f

    fun bounce() {
        velocityY = -720f
        grace = 0f; bufferedJump = 0f; grounded = false
    }

    /** Top-down input uses the same sweeps. Normalization prevents the diagonal speed bonus. */
    private fun walk(horizontal: Int, vertical: Int, dt: Float) {
        val stride = dt * world.speed * if (horizontal != 0 && vertical != 0) .70710678f else 1f
        val rect = transform.bounds
        val dx = field.horizontal(rect, horizontal * stride)
        val x = (transform.x + dx).coerceIn(rect.w / 2, world.width - rect.w / 2)
        val dy = field.vertical(rect.translate(x - transform.x, 0f), vertical * stride, includePlatforms = false)
        val y = (transform.y + dy).coerceIn(rect.h / 2, world.height - rect.h / 2)
        transform = transform.copy(x = x, y = y)
        grounded = true
    }

    fun step(axis: Int, jump: Boolean, dt: Float, vertical: Int = 0) {
        jumped = false
        time += dt
        if (world.topDown) {
            ledges.advance(time, transform.bounds, false)
            return walk(axis, vertical, dt)
        }
        bufferedJump = if (jump) .12f else bufferedJump - dt
        if (bufferedJump > 0 && grace > 0) {
            jumped = true
            velocityY = -world.jump.toFloat()
            grace = 0f
            bufferedJump = 0f
        }
        val halfW = transform.width / 2
        val halfH = transform.height / 2
        val bounds = transform.bounds
        val carry = ledges.advance(time, bounds, grounded && !jumped)
        val dx = field.horizontal(bounds, axis * world.speed * dt + carry)
        val x = (transform.x + dx).coerceIn(halfW, world.bounds.w - halfW)
        velocityY = (velocityY + world.gravity * dt).coerceAtMost(1800f)
        val dy = velocityY * dt
        val shifted = bounds.translate(x - transform.x, 0f)
        val lift = if (velocityY >= 0) ledges.landing(shifted, dy) else null
        val actual = field.vertical(shifted, lift ?: dy)
        var y = transform.y + actual
        grounded = (lift != null || actual < dy) && dy >= 0f
        if (actual != dy || grounded) velocityY = 0f
        if (y < halfH) { y = halfH; velocityY = 0f }
        // An otherwise empty project still has a walkable floor for testing a single character.
        if (implicitFloor && y >= world.height - halfH) { y = world.height - halfH; grounded = true }
        if (grounded) { velocityY = 0f; grace = .09f } else grace -= dt
        if (y - halfH > world.height) respawn() else transform = transform.copy(x = x, y = y)
    }
}
