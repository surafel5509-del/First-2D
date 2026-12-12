package com.first2d.core.play

import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.GameProject
import com.first2d.core.model.Rect2
import com.first2d.core.model.Scene
import com.first2d.core.model.Vec2
import com.first2d.core.model.animator
import com.first2d.core.model.checkpoint
import com.first2d.core.model.collider
import com.first2d.core.model.collectible
import com.first2d.core.model.enemy
import com.first2d.core.model.goal
import com.first2d.core.model.hazard
import com.first2d.core.model.logic
import com.first2d.core.model.mover
import com.first2d.core.model.platformer
import com.first2d.core.model.spriteRenderer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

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

    /** The player touched a hazard, an enemy, or fell out of the world. */
    data class PlayerHurt(val cause: String, val at: Vec2) : PlayEvent

    /** A stompable enemy was defeated from above. */
    data class EnemyDefeated(val objectId: String, val name: String, val at: Vec2) : PlayEvent

    /** The player reached a checkpoint; [respawnPoint] is where a death returns to. */
    data class CheckpointReached(val objectId: String, val label: String, val respawnPoint: Vec2) : PlayEvent

    /** A visual-logic rule fired. */
    data class LogicTriggered(val objectId: String, val trigger: String, val rule: String) : PlayEvent

    /** The level's time limit ran out. */
    data class TimeUp(val seconds: Float) : PlayEvent
}

/**
 * Mutable render/behaviour state for one object during play.
 *
 * Objects keep their immutable [definition]; everything that changes while the
 * game runs lives here. That split is what lets the editor restart a level by
 * simply throwing the runtime objects away.
 */
class RuntimeObject(val definition: GameObject) {
    val id: String get() = definition.id
    var position: Vec2 = definition.transform.position
    var velocity: Vec2 = Vec2.ZERO

    /** Seconds since the level started; drives bob and animation phases. */
    var age: Float = 0f
    var collected: Boolean = false

    /** Last known ground contact, for debug overlays and tests. */
    var grounded: Boolean = false

    /** False while a logic rule has switched the object off. */
    var enabled: Boolean = true

    /** Set for enemies defeated this run. */
    var defeated: Boolean = false

    /** Set for checkpoints already activated. */
    var activated: Boolean = false

    /** Patrol anchor and direction for enemies. */
    var patrolAnchor: Vec2 = definition.transform.position
    var patrolDirection: Int = 1

    /** Logic triggers that have already fired (rules run once per run). */
    val firedTriggers: MutableSet<String> = HashSet()

    /** Render offset used by movers so physics and drawing agree. */
    var visualOffset: Vec2 = Vec2.ZERO

    /** Position including cosmetic animation, used by the renderer. */
    fun renderPosition(): Vec2 {
        val bob = definition.collectible()?.takeIf { it.bob }?.let {
            sin(age * 3.2f) * 7f
        } ?: 0f
        return Vec2(position.x, position.y + bob)
    }

    /** Draw scale multiplier for pickups as they age (subtle breathing). */
    fun renderScale(): Float =
        if (definition.collectible() != null && !collected) 1f + sin(age * 3.2f) * 0.05f else 1f

    /** Sprite frame for this tick, honouring the animator's playback mode. */
    fun animationFrame(): Int = definition.animator()?.frameAt(age) ?: 0

    fun reset() {
        position = definition.transform.position
        velocity = Vec2.ZERO
        age = 0f
        collected = false
        grounded = false
        enabled = true
        defeated = false
        activated = false
        patrolAnchor = definition.transform.position
        patrolDirection = 1
        firedTriggers.clear()
        visualOffset = Vec2.ZERO
    }

    fun rect(): Rect2 = Rect2.around(position, definition.transform.worldSize)

    fun rectAt(p: Vec2): Rect2 = Rect2.around(p, definition.transform.worldSize)
}

/**
 * Headless simulation of one scene.
 *
 * The world owns no Android types: the editor plays levels through exactly the
 * same code that the standalone game runtime uses. Rendering happens elsewhere
 * by reading [objects], [particles] and [camera].
 *
 * Features: acceleration platforming with coyote time and jump buffering,
 * axis-separated collision, walker and flyer enemies with stomp/defeat rules,
 * hazards, respawn checkpoints, kinematic movers that carry the player, sprite
 * animation, visual-logic rules, lives, an optional time limit and a small
 * particle system for feedback.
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

    /** Solids are recomputed over time because logic can disable them. */
    private fun solids(): List<RuntimeObject> =
        objects.filter { it.definition.isSolid && it.enabled }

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

    /** Lives left; reaching zero ends the run as a loss. */
    var lives: Int = project.settings.lives.coerceAtLeast(0)
        private set

    /** True when the run ended because the player ran out of lives or time. */
    var gameOver: Boolean = false
        private set

    var deaths: Int = 0
        private set

    var enemiesDefeated: Int = 0
        private set

    /** Most recent checkpoint respawn point. */
    var respawnPoint: Vec2 = initialPlayerPosition()
        private set

    /** Short-lived visual feedback (coins, stomps, deaths). */
    val particles: MutableList<Particle> = ArrayList()

    private var cameraInitialised = false
    private var coyoteTimer = 0f
    private var jumpBufferTimer = 0f
    private var wasJumpHeld = false
    private var invulnerableTimer = 0f
    private val deathPlane = scene.height + 600f
    private val events = ArrayList<PlayEvent>()

    init {
        // If a level has inconsistent data (player buried in a solid) nudge the
        // player to the closest free spot so Play never starts in a stuck state.
        player?.let(::unstick)
    }

    fun objectById(id: String): RuntimeObject? = objectsById[id]

    /** Draw order: lower layers first, sprites without colliders on top. */
    fun drawOrder(): List<RuntimeObject> = objects
        .filter { it.definition.visible && !it.collected && it.enabled && !it.defeated }
        .sortedWith(compareBy({ it.definition.layer }, { it.id }))

    val timeRemaining: Float
        get() {
            val limit = project.settings.levelTimeLimit
            return if (limit <= 0f) -1f else (limit - elapsedSeconds).coerceAtLeast(0f)
        }

    // ------------------------------------------------------------------
    // Simulation
    // ------------------------------------------------------------------

    fun step(dt: Float, input: PlayerInput) {
        if (dt <= 0f || finished || gameOver) return
        events.clear()
        elapsedSeconds += dt
        for (obj in objects) obj.age += dt
        stepParticles(dt)

        val player = player ?: run {
            updateCamera(dt)
            return
        }
        val body = controller ?: Component.PlatformerController()
        val runtime = objectsById[player.id] ?: return

        if (invulnerableTimer > 0f) invulnerableTimer = max(0f, invulnerableTimer - dt)

        stepMovers(dt)
        stepEnemies(dt, runtime)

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
        val solidList = solids()
        moveHorizontal(runtime, runtime.velocity.x * dt, solidList)
        moveVertical(runtime, runtime.velocity.y * dt, solidList)

        // --- World bounds ----------------------------------------------------
        runtime.position = Vec2(
            x = runtime.position.x.coerceIn(
                bounds.left + runtime.definition.transform.worldWidth / 2f,
                bounds.right - runtime.definition.transform.worldWidth / 2f,
            ),
            y = runtime.position.y,
        )

        // --- Interactions -----------------------------------------------------
        resolveTriggers(runtime)
        resolveHazards(runtime)
        evaluateRules()

        // --- Falling out of the world costs a life and respawns --------------
        if (runtime.position.y > deathPlane) {
            hurt("Fell out of the world", Vec2(runtime.position.x, deathPlane - 100f))
        }

        // --- Time limit ---------------------------------------------------------
        val limit = project.settings.levelTimeLimit
        if (limit > 0f && elapsedSeconds >= limit && !finished) {
            events += PlayEvent.TimeUp(elapsedSeconds)
            gameOver = true
        }

        updateCamera(dt)
    }

    // ------------------------------------------------------------------
    // Movers
    // ------------------------------------------------------------------

    private fun stepMovers(dt: Float) {
        for (obj in objects) {
            val mover = obj.definition.mover() ?: continue
            if (!obj.enabled) continue
            val previous = obj.position
            val cycle = 2f * (mover.durationSeconds + mover.pauseSeconds)
            var t = (obj.age + mover.startOffset.coerceIn(0f, cycle)) % cycle
            val distance: Float = when {
                t < mover.durationSeconds -> easeInOut(t / mover.durationSeconds)
                t < mover.durationSeconds + mover.pauseSeconds -> 1f
                t < 2f * mover.durationSeconds + mover.pauseSeconds -> {
                    t -= mover.durationSeconds + mover.pauseSeconds
                    1f - easeInOut(t / mover.durationSeconds)
                }
                else -> 0f
            }
            obj.position = Vec2(
                obj.patrolAnchor.x + mover.dx * distance,
                obj.patrolAnchor.y + mover.dy * distance,
            )
            val delta = obj.position - previous
            if (delta.lengthSquared > 0f) {
                obj.visualOffset = delta
                // A solid lift carries the player standing on it.
                val p = player
                if (p != null && obj.definition.isSolid && p.grounded) {
                    val feet = p.position.y + p.definition.transform.worldHeight / 2f
                    val top = obj.position.y - obj.definition.transform.worldHeight / 2f
                    val horizontalOverlap =
                        abs(p.position.x - obj.position.x) <
                            (p.definition.transform.worldWidth + obj.definition.transform.worldWidth) / 2f - 4f
                    if (horizontalOverlap && abs(feet - top) < 10f) {
                        p.position = Vec2(p.position.x + delta.x, p.position.y + delta.y)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Enemies
    // ------------------------------------------------------------------

    private fun stepEnemies(dt: Float, playerBody: RuntimeObject) {
        val solidList = solids()
        for (obj in objects) {
            val enemy = obj.definition.enemy() ?: continue
            if (!obj.enabled || obj.defeated) continue
            if (enemy.flying) {
                // Flyers hover on a sine path around their anchor.
                val phase = obj.age * 1.6f
                obj.position = Vec2(
                    obj.patrolAnchor.x + sin(phase) * enemy.patrolWidth / 2f,
                    obj.patrolAnchor.y + sin(phase * 2f) * enemy.patrolHeight / 2f,
                )
            } else {
                // Walkers patrol and turn at walls and at the patrol edge.
                obj.velocity = Vec2(enemy.speed * obj.patrolDirection, obj.velocity.y)
                obj.velocity = Vec2(
                    obj.velocity.x,
                    obj.velocity.y + project.settings.gravity * enemy.gravityScale * dt,
                )
                val before = obj.position
                moveHorizontal(obj, obj.velocity.x * dt, solidList, isPlayer = false)
                moveVertical(obj, obj.velocity.y * dt, solidList, isPlayer = false)
                val hitWall = abs(obj.position.x - before.x) < abs(obj.velocity.x * dt) * 0.5f &&
                    obj.velocity.x != 0f
                val leftEdge = obj.position.x - obj.patrolAnchor.x
                if (hitWall || abs(leftEdge) > enemy.patrolWidth / 2f) {
                    obj.patrolDirection = -obj.patrolDirection
                }
            }
            // Contact with the player: stomp from above, otherwise hurt.
            if (!invulnerable(playerBody) && obj.rect().intersects(playerBody.rect())) {
                val playerFeet = playerBody.position.y + playerBody.definition.transform.worldHeight / 2f
                val enemyTop = obj.position.y - obj.definition.transform.worldHeight / 2f
                if (enemy.stompable && playerBody.velocity.y > 60f && playerFeet <= enemyTop + 28f) {
                    obj.defeated = true
                    enemiesDefeated++
                    playerBody.velocity = Vec2(playerBody.velocity.x, -(controller?.jumpSpeed ?: 1180f) * 0.55f)
                    burst(obj.position, PARTICLE_STOMP, 10)
                    events += PlayEvent.EnemyDefeated(obj.id, obj.definition.name, obj.position)
                } else if (enemy.damage > 0) {
                    hurt("Hit ${obj.definition.name}", obj.position)
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Collision
    // ------------------------------------------------------------------

    private fun moveHorizontal(body: RuntimeObject, dx: Float, solidList: List<RuntimeObject>, isPlayer: Boolean = true) {
        if (dx == 0f) return
        body.position = Vec2(body.position.x + dx, body.position.y)
        val rect = body.rect()
        for (solid in solidList) {
            val solidRect = solid.rect()
            if (!rect.intersects(solidRect)) continue
            // Ignore near-touch from float error, otherwise resolve the smallest push.
            val push = if (dx > 0f) solidRect.left - rect.right else solidRect.right - rect.left
            body.position = Vec2(body.position.x + push, body.position.y)
        }
        if (isPlayer && rect.intersects(Rect2(bounds.left - 1f, bounds.top - 10_000f, 2f, 30_000f)) && dx < 0f) {
            body.position = Vec2(bounds.left + body.definition.transform.worldWidth / 2f, body.position.y)
        }
    }

    private fun moveVertical(body: RuntimeObject, dy: Float, solidList: List<RuntimeObject>, isPlayer: Boolean = true) {
        body.position = Vec2(body.position.x, body.position.y + dy)
        val wasGrounded = body.grounded
        body.grounded = false
        val rect = body.rect()
        for (solid in solidList) {
            val solidRect = solid.rect()
            if (!rect.intersects(solidRect)) continue
            if (dy > 0f) {
                // Falling: land on the surface.
                val push = solidRect.top - rect.bottom
                body.position = Vec2(body.position.x, body.position.y + push)
                if (body.velocity.y > 0f) {
                    if (!wasGrounded && isPlayer) events += PlayEvent.Landed(solid.id, body.velocity.y)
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

    // ------------------------------------------------------------------
    // Interactions
    // ------------------------------------------------------------------

    private fun resolveTriggers(body: RuntimeObject) {
        val bodyRect = body.rect()
        for (other in objects) {
            if (other.collected || !other.enabled) continue
            val pickup = other.definition.collectible()
            val goal = other.definition.goal()
            val checkpoint = other.definition.checkpoint()
            if (pickup == null && goal == null && checkpoint == null) continue
            if (!other.rect().intersects(bodyRect)) continue
            when {
                pickup != null -> {
                    other.collected = true
                    score += pickup.points
                    coinsCollected++
                    burst(other.position, PARTICLE_PICKUP, 8)
                    events += PlayEvent.Collected(other.id, other.definition.name, pickup.points, other.position)
                }
                checkpoint != null && !other.activated -> {
                    other.activated = true
                    respawnPoint = Vec2(other.position.x, other.position.y - other.definition.transform.worldHeight * 0.25f)
                    burst(other.position, PARTICLE_CHECKPOINT, 12)
                    events += PlayEvent.CheckpointReached(other.id, checkpoint.label, respawnPoint)
                }
                goal != null && !finished -> {
                    finished = true
                    reachedGoal = other
                    events += PlayEvent.GoalReached(other.id, goal.nextSceneId ?: scene.nextSceneId)
                }
            }
        }
    }

    private fun resolveHazards(body: RuntimeObject) {
        if (invulnerable(body)) return
        for (other in objects) {
            val hazard = other.definition.hazard() ?: continue
            if (!other.enabled || other.defeated) continue
            if (other.rect().intersects(body.rect())) {
                hurt("Touched ${other.definition.name}", other.position)
            }
        }
    }

    /**
     * Visual logic: evaluate every rule whose trigger has fired and apply its
     * action to the target object. Rules run once per run, which keeps
     * behaviour predictable (a gate does not flip on/off every frame).
     */
    private fun evaluateRules() {
        for (owner in objects) {
            val logic = owner.definition.logic() ?: continue
            if (!owner.enabled) continue
            for ((index, rule) in logic.rules.withIndex()) {
                val key = "$index:${rule.trigger}"
                if (key in owner.firedTriggers) continue
                if (!triggerActive(rule)) continue
                owner.firedTriggers += key
                val target = rule.targetObjectId?.let { objectsById[it] }
                if (target != null) {
                    when (rule.action) {
                        Component.LogicRule.ACTION_ENABLE -> target.enabled = true
                        Component.LogicRule.ACTION_DISABLE -> target.enabled = false
                        Component.LogicRule.ACTION_TOGGLE -> target.enabled = !target.enabled
                    }
                    if (!target.enabled) target.velocity = Vec2.ZERO
                }
                events += PlayEvent.LogicTriggered(owner.id, rule.trigger, rule.action)
            }
        }
    }

    /** Pure predicate used by [evaluateRules] and testable on its own. */
    private fun triggerActive(rule: Component.LogicRule): Boolean {
        val trigger = rule.trigger
        return when (trigger) {
        Component.LogicRule.TRIGGER_COINS -> totalCoins > 0 && coinsCollected >= rule.threshold.coerceAtLeast(1)
        Component.LogicRule.TRIGGER_START -> elapsedSeconds > 0f
        Component.LogicRule.TRIGGER_COINS -> totalCoins > 0 && coinsCollected >= totalCoins
        Component.LogicRule.TRIGGER_ALL_COINS -> totalCoins > 0 && coinsCollected >= totalCoins
        Component.LogicRule.TRIGGER_CHECKPOINT -> objects.any { it.activated }
        Component.LogicRule.TRIGGER_GOAL -> finished
        else -> false
        }
    }

    private fun invulnerable(body: RuntimeObject): Boolean =
        invulnerableTimer > 0f || body.id != player?.id

    /** Applies damage: loses a life, respawns or ends the run. */
    private fun hurt(cause: String, at: Vec2) {
        val p = player ?: return
        if (invulnerableTimer > 0f) return
        deaths++
        burst(p.position, PARTICLE_HURT, 14)
        events += PlayEvent.PlayerHurt(cause, at)
        if (project.settings.lives > 0 && lives > 0) lives--
        if (project.settings.lives > 0 && lives <= 0) {
            gameOver = true
            return
        }
        p.position = respawnPoint
        p.velocity = Vec2.ZERO
        p.grounded = false
        invulnerableTimer = 1.2f
        playerBodyReset()
    }

    private fun playerBodyReset() {
        wasJumpHeld = false
        jumpBufferTimer = 0f
        coyoteTimer = 0f
    }

    // ------------------------------------------------------------------
    // Particles
    // ------------------------------------------------------------------

    private fun burst(at: Vec2, color: Int, count: Int) {
        for (i in 0 until count) {
            val angle = (i.toFloat() / count) * (Math.PI.toFloat() * 2f) + (i % 3) * 0.4f
            val speed = 90f + (i % 5) * 45f
            particles += Particle(
                position = at,
                velocity = Vec2(cos(angle) * speed, sin(angle) * speed - 80f),
                age = 0f,
                life = 0.45f + (i % 4) * 0.08f,
                color = color,
                size = 5f + (i % 3) * 3f,
            )
        }
        if (particles.size > 240) particles.subList(0, particles.size - 240).clear()
    }

    private fun stepParticles(dt: Float) {
        val iterator = particles.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            p.age += dt
            if (p.age >= p.life) {
                iterator.remove()
                continue
            }
            p.position = p.position + p.velocity * dt
            p.velocity = Vec2(p.velocity.x, p.velocity.y + project.settings.gravity * 0.35f * dt)
        }
    }

    // ------------------------------------------------------------------
    // Camera
    // ------------------------------------------------------------------

    private fun updateCamera(dt: Float) {
        val cam = scene.camera
        zoom = cam.zoom.coerceIn(cam.minZoom.coerceAtLeast(0.05f), cam.maxZoom.coerceAtLeast(cam.minZoom))
        val halfW = viewportWidth / (2f * zoom)
        val halfH = viewportHeight / (2f * zoom)

        // Look ahead in the direction of travel: the camera leads the player so
        // there is more room to see what is coming than what was left behind.
        val facing = player?.velocity?.x?.let { if (abs(it) > 20f) sign(it) else 0f } ?: 0f
        val focus = player?.let { Vec2(it.position.x + facing * cam.lookAheadX, it.position.y + cam.lookAheadY) }
            ?: scene.cameraCenter()

        var desiredX = if (cam.followPlayer) focus.x else scene.cameraCenter().x
        var desiredY = if (cam.followPlayer) focus.y else scene.cameraCenter().y

        // Deadzone: keep the camera still while the focus stays inside a box
        // around the current position; only move once the edge is crossed.
        if (cam.deadzoneX > 0f) {
            desiredX = when {
                desiredX > camera.x + cam.deadzoneX -> desiredX - cam.deadzoneX
                desiredX < camera.x - cam.deadzoneX -> desiredX + cam.deadzoneX
                else -> camera.x
            }
        }
        if (cam.deadzoneY > 0f) {
            desiredY = when {
                desiredY > camera.y + cam.deadzoneY -> desiredY - cam.deadzoneY
                desiredY < camera.y - cam.deadzoneY -> desiredY + cam.deadzoneY
                else -> camera.y
            }
        }

        val clamped = Vec2(
            x = if (bounds.width <= halfW * 2f) bounds.centerX else desiredX.coerceIn(bounds.left + halfW, bounds.right - halfW),
            y = if (bounds.height <= halfH * 2f) bounds.centerY else desiredY.coerceIn(bounds.top + halfH, bounds.bottom - halfH),
        )
        if (!cameraInitialised) {
            camera = clamped
            cameraInitialised = true
        } else {
            // Timing-based smoothing keeps motion frame-rate independent.
            val smooth = cam.smoothTime.coerceIn(0f, 2f)
            val k = if (smooth <= 0f) 1f else 1f - exp(-dt / max(smooth / 3f, 0.001f))
            camera = camera.lerp(clamped, k.coerceIn(0f, 1f))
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
        val solidList = solids()
        if (!body.rect().intersectsAny(solidList)) return
        var y = body.position.y
        var attempts = 0
        while (attempts < 40 && body.rect().intersectsAny(solidList)) {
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
        gameOver -> "Game over"
        finished -> "Level complete"
        totalCoins == 0 -> "Reach the flag"
        else -> "Collect coins, reach the flag ($coinsCollected/$totalCoins)"
    }

    /** Restores the player to the last checkpoint without a life cost. */
    fun revive() {
        val p = player ?: return
        p.position = respawnPoint
        p.velocity = Vec2.ZERO
        invulnerableTimer = 1.2f
    }

    companion object {
        /** Frame-rate independent move toward a target. */
        fun approach(current: Float, target: Float, maxDelta: Float): Float {
            if (abs(target - current) <= maxDelta) return target
            return current + sign(target - current) * maxDelta
        }

        /** Smoothstep easing used by movers. */
        fun easeInOut(t: Float): Float {
            val x = t.coerceIn(0f, 1f)
            return x * x * (3f - 2f * x)
        }

        const val PARTICLE_PICKUP = 0xFFFFD45C.toInt()
        const val PARTICLE_STOMP = 0xFF7CF2A8.toInt()
        const val PARTICLE_HURT = 0xFFFF6B6B.toInt()
        const val PARTICLE_CHECKPOINT = 0xFF7FD3FF.toInt()
    }
}

/** One short-lived visual particle; rendering only, no gameplay effect. */
class Particle(
    var position: Vec2,
    var velocity: Vec2,
    var age: Float,
    val life: Float,
    val color: Int,
    val size: Float,
) {
    val progress: Float get() = (age / life).coerceIn(0f, 1f)
    val alpha: Int get() = ((1f - progress) * 255f).toInt().coerceIn(0, 255)

    fun renderPosition(): Vec2 = position
}
