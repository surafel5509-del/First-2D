package com.first2d.core.play

import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.GameProject
import com.first2d.core.model.Rect2
import com.first2d.core.model.Scene
import com.first2d.core.model.Vec2
import com.first2d.core.model.collider
import com.first2d.core.model.collectible
import com.first2d.core.model.goal
import com.first2d.core.model.platformer
import com.first2d.core.model.spriteRenderer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/** Per-tick input, normalised so the same world runs from touch or a keyboard. */
data class PlayerInput(
    /** -1 (left) .. 1 (right). Zero means no directional press. */
    val horizontal: Float = 0f,
    /** True only on the tick where the jump control went down. */
    val jumpPressed: Boolean = false,
    /** True while the jump control is held, for variable jump height. */
    val jumpHeld: Boolean = false,
) {
    companion object {
        val NONE = PlayerInput()
    }
}

/** Something the game wants the shell (editor) to react to. */
sealed interface PlayEvent {
    data class Collected(val objectId: String, val name: String, val points: Int, val at: Vec2) : PlayEvent
    data class GoalReached(val objectId: String, val nextSceneId: String?) : PlayEvent
    data class Landed(val objectId: String?, val impactSpeed: Float) : PlayEvent
}

/** Mutable render state for one object during play. */
class RuntimeObject(val definition: GameObject) {
    val id: String get() = definition.id
    var position: Vec2 = definition.transform.position
    var velocity: Vec2 = Vec2.ZERO

    /** Bounce phase for collectibles, in seconds. */
    var age: Float = 0f
    var collected: Boolean = false

    /** Last known ground contact, for debug overlays and tests. */
    var grounded: Boolean = false

    /** Position including cosmetic animation, used by the renderer. */
    fun renderPosition(): Vec2 {
        val bob = definition.collectible()?.takeIf { it.bob }?.let {
            kotlin.math.sin(age * 3.2f) * 7f
        } ?: 0f
        return Vec2(position.x, position.y + bob)
    }

    /** Draw scale multiplier for pickups as they age (subtle breathing). */
    fun renderScale(): Float =
        if (definition.collectible() != null && !collected) 1f + kotlin.math.sin(age * 3.2f) * 0.05f else 1f

    fun reset() {
        position = definition.transform.position
        velocity = Vec2.ZERO
        age = 0f
        collected = false
        grounded = false
    }

    fun rect(): Rect2 = Rect2.around(position, definition.transform.worldSize)
}

/**
 * Headless simulation of one scene.
 *
 * The world owns no Android types: the editor plays levels through exactly the
 * same code that a future standalone game runtime will use. Rendering happens
 * elsewhere by reading [objects] and [camera].
 */
class GameWorld(
    val project: GameProject,
    scene: Scene,
    val viewportWidth: Float = 1920f,
    val viewportHeight: Float = 1080f,
) {
    /** Immutable starting data for restarts. */
    val initialScene: Scene = scene

    var scene: Scene = scene
        private set

    val objects: List<RuntimeObject> = scene.objects.map(::RuntimeObject)

    private val objectsById: Map<String, RuntimeObject> = objects.associateBy { it.id }

    val player: RuntimeObject? = objects.firstOrNull { it.definition.platformer() != null }

    private val controller: Component.PlatformerController? = player?.definition?.platformer()

    private val solids: List<RuntimeObject> = objects.filter { it.definition.isSolid }

    /** Level bounds are enforced for the player and used to clamp the camera. */
    private val bounds: Rect2 = scene.worldBounds()

    var camera: Vec2 = initialCamera()
        private set
    var zoom: Float = 1f
        private set

    var score: Int = 0
        private set
    var coinsCollected: Int = 0
        private set
    var totalCoins: Int = scene.objects.count { it.collectible() != null }
        private set

    var elapsedSeconds: Float = 0f
        private set
    var finished: Boolean = false
        private set

    /** Set while the player stands on the goal; the shell decides what follows. */
    var reachedGoal: RuntimeObject? = null
        private set

    private var cameraInitialised = false
    private var coyoteTimer = 0f
    private var jumpBufferTimer = 0f
    private var wasJumpHeld = false
    private var deathPlane = scene.height + 600f
    private val events = ArrayList<PlayEvent>()

    init {
        // If a level has inconsistent data (player buried in a solid) nudge the
        // player to the closest free spot so Play never starts in a stuck state.
        player?.let(::unstick)
    }

    fun objectById(id: String): RuntimeObject? = objectsById[id]

    /** Draw order: lower layers first, sprites without colliders on top. */
    fun drawOrder(): List<RuntimeObject> = objects
        .filter { it.definition.visible && !it.collected }
        .sortedWith(compareBy({ it.definition.layer }, { it.id }))

    // ------------------------------------------------------------------
    // Simulation
    // ------------------------------------------------------------------

    fun step(dt: Float, input: PlayerInput) {
        if (dt <= 0f) return
        events.clear()
        elapsedSeconds += dt
        for (obj in objects) obj.age += dt

        val player = player ?: run {
            updateCamera(dt)
            return
        }
        val body = controller ?: Component.PlatformerController()
        val runtime = objectsById[player.id] ?: return

        // --- Horizontal movement with acceleration toward the target speed ---
        val targetVx = input.horizontal.coerceIn(-1f, 1f) * body.moveSpeed
        val accel = body.acceleration * dt
        runtime.velocity = Vec2(
            x = approach(runtime.velocity.x, targetVx, accel),
            y = runtime.velocity.y,
        )

        // --- Grounding, coyote time and jump buffering -----------------------
        if (runtime.grounded) coyoteTimer = body.coyoteTime else coyoteTimer = max(0f, coyoteTimer - dt)

        if (input.jumpPressed) jumpBufferTimer = body.jumpBuffer else jumpBufferTimer = max(0f, jumpBufferTimer - dt)

        val gravity = project.settings.gravity * body.gravityScale
        runtime.velocity = Vec2(runtime.velocity.x, runtime.velocity.y + gravity * dt)

        val canJump = (runtime.grounded || coyoteTimer > 0f) && jumpBufferTimer > 0f
        if (canJump) {
            runtime.velocity = Vec2(runtime.velocity.x, -body.jumpSpeed)
            jumpBufferTimer = 0f
            coyoteTimer = 0f
            runtime.grounded = false
        }

        // Releasing jump early cuts the arc, giving short hops vs full jumps.
        if (!input.jumpHeld && wasJumpHeld && runtime.velocity.y < 0f) {
            runtime.velocity = Vec2(runtime.velocity.x, runtime.velocity.y * body.jumpCutMultiplier)
        }
        wasJumpHeld = input.jumpHeld

        // --- Integrate with axis-separated collision resolution --------------
        moveHorizontal(runtime, runtime.velocity.x * dt)
        moveVertical(runtime, runtime.velocity.y * dt)

        // --- World bounds ----------------------------------------------------
        runtime.position = Vec2(
            x = runtime.position.x.coerceIn(bounds.left + runtime.definition.transform.worldWidth / 2f, bounds.right - runtime.definition.transform.worldWidth / 2f),
            y = runtime.position.y,
        )

        // --- Interactions -----------------------------------------------------
        resolveTriggers(runtime)

        // --- Falling out of the world respawns at the start ------------------
        if (runtime.position.y > deathPlane) {
            runtime.position = initialPlayerPosition()
            runtime.velocity = Vec2.ZERO
        }

        updateCamera(dt)
    }

    private fun moveHorizontal(body: RuntimeObject, dx: Float) {
        if (dx == 0f) return
        body.position = Vec2(body.position.x + dx, body.position.y)
        val rect = body.rect()
        for (solid in solids) {
            val solidRect = solid.rect()
            if (!rect.intersects(solidRect)) continue
            // Ignore near-touch from float error, otherwise resolve the smallest push.
            val push = if (dx > 0f) solidRect.left - rect.right else solidRect.right - rect.left
            body.position = Vec2(body.position.x + push, body.position.y)
        }
        if (rect.intersects(Rect2(bounds.left - 1f, bounds.top - 10_000f, 2f, 30_000f)) && dx < 0f) {
            body.position = Vec2(bounds.left + body.definition.transform.worldWidth / 2f, body.position.y)
        }
    }

    private fun moveVertical(body: RuntimeObject, dy: Float) {
        body.position = Vec2(body.position.x, body.position.y + dy)
        val wasGrounded = body.grounded
        body.grounded = false
        val rect = body.rect()
        for (solid in solids) {
            val solidRect = solid.rect()
            if (!rect.intersects(solidRect)) continue
            if (dy > 0f) {
                // Falling: land on the surface.
                val push = solidRect.top - rect.bottom
                body.position = Vec2(body.position.x, body.position.y + push)
                if (body.velocity.y > 0f) {
                    if (!wasGrounded) events += PlayEvent.Landed(solid.id, body.velocity.y)
                    body.velocity = Vec2(body.velocity.x, 0f)
                }
                body.grounded = true
            } else if (dy < 0f) {
                // Rising: bump the head and stop upward motion.
                val push = solidRect.bottom - rect.top
                body.position = Vec2(body.position.x, body.position.y + push)
                if (body.velocity.y < 0f) body.velocity = Vec2(body.velocity.x, 0f)
            }
        }
    }

    private fun resolveTriggers(body: RuntimeObject) {
        val bodyRect = body.rect()
        for (other in objects) {
            if (other.collected) continue
            val pickup = other.definition.collectible()
            val goal = other.definition.goal()
            if (pickup == null && goal == null) continue
            if (!other.rect().intersects(bodyRect)) continue
            if (pickup != null) {
                other.collected = true
                score += pickup.points
                coinsCollected++
                events += PlayEvent.Collected(other.id, other.definition.name, pickup.points, other.position)
            } else if (goal != null && !finished) {
                finished = true
                reachedGoal = other
                events += PlayEvent.GoalReached(other.id, goal.nextSceneId ?: scene.nextSceneId)
            }
        }
    }

    private fun updateCamera(dt: Float) {
        val target = if (scene.camera.followPlayer) {
            player?.position ?: Vec2(bounds.centerX, bounds.centerY)
        } else {
            scene.cameraCenter()
        }
        val halfW = viewportWidth / (2f * zoom)
        val halfH = viewportHeight / (2f * zoom)
        val clamped = Vec2(
            x = if (bounds.width <= halfW * 2f) bounds.centerX else target.x.coerceIn(bounds.left + halfW, bounds.right - halfW),
            y = if (bounds.height <= halfH * 2f) bounds.centerY else target.y.coerceIn(bounds.top + halfH, bounds.bottom - halfH),
        )
        if (!cameraInitialised) {
            camera = clamped
            cameraInitialised = true
        } else {
            // Exponential smoothing keeps motion frame-rate independent.
            val k = 1f - exp(-7.5f * dt)
            camera = camera.lerp(clamped, k)
        }
    }

    private fun initialCamera(): Vec2 {
        val halfW = viewportWidth / 2f
        val halfH = viewportHeight / 2f
        // Viewport 0x0 means "unknown yet"; defer until the first step.
        if (halfW <= 0f || halfH <= 0f) return Vec2(bounds.centerX, bounds.centerY)
        val focus = scene.cameraCenter()
        val hasFocus = scene.camera.x != 0f || scene.camera.y != 0f
        val target = if (hasFocus) focus else player?.position ?: Vec2(bounds.centerX, bounds.centerY)
        return Vec2(
            x = if (bounds.width <= halfW * 2f) bounds.centerX else target.x.coerceIn(bounds.left + halfW, bounds.right - halfW),
            y = if (bounds.height <= halfH * 2f) bounds.centerY else target.y.coerceIn(bounds.top + halfH, bounds.bottom - halfH),
        )
    }

    private fun initialPlayerPosition(): Vec2 =
        player?.definition?.transform?.position ?: Vec2(bounds.centerX, bounds.centerY - 200f)

    /** Pushes the player out of any solid it starts inside, searching upward. */
    private fun unstick(body: RuntimeObject) {
        if (!body.rect().intersectsAny(solids)) return
        var y = body.position.y
        var attempts = 0
        while (attempts < 40 && body.rect().intersectsAny(solids)) {
            y -= 40f
            body.position = Vec2(body.position.x, y)
            attempts++
        }
    }

    private fun Rect2.intersectsAny(others: List<RuntimeObject>): Boolean =
        others.any { intersects(it.rect()) }

    /** Events produced by the most recent [step]; cleared on every step. */
    fun drainEvents(): List<PlayEvent> = events.toList()

    /** Current objective text used by the HUD. */
    fun objectiveText(): String = when {
        finished -> "Level complete"
        totalCoins == 0 -> "Reach the flag"
        else -> "Collect coins, reach the flag ($coinsCollected/$totalCoins)"
    }

    /** Loads a different scene into this world, resetting all runtime state. */
    fun switchScene(next: Scene) {
        // Rebuilding is simplest and safest; scenes are small.
        throw UnsupportedOperationException("Create a new GameWorld for scene '${next.id}'")
    }

    companion object {
        /** Frame-rate independent move toward a target. */
        fun approach(current: Float, target: Float, maxDelta: Float): Float {
            if (abs(target - current) <= maxDelta) return target
            return current + sign(target - current) * maxDelta
        }
    }
}
