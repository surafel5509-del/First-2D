package dev.first2d.engine.core

import dev.first2d.engine.animation.Motion
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.audio.GameAudio
import dev.first2d.engine.input.*
import dev.first2d.engine.effects.*
import dev.first2d.engine.physics.PlatformBody
import dev.first2d.engine.physics.overlaps
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*

/** Runs only runtime state. No editor mutation, file access, Android dependency or rendering side effects. */
class Game(private val scenes: List<Scene>, private val startIndex: Int, private val audio: GameAudio? = null) {
    enum class Status { RUNNING, PAUSED, COMPLETE, ERROR }
    private val clock = FixedStep(::step)
    val particles = Particles()
    private var emitters = emptyList<GameObject>()
    val meter = FrameMeter()
    var timeDivisor = 1
        private set
    var ticks = 0L
        private set
    fun cycleSpeed() { timeDivisor = if (timeDivisor == 4) 1 else timeDivisor * 2 }
    val input = GameInput()
    var index = startIndex
        private set
    val scene get() = scenes[index]
    var status = Status.RUNNING
        private set
    var error: String? = null
        private set
    var objects = emptyList<GameObject>()
        private set
    private lateinit var logic: VisualScript
    private lateinit var graph: SignalGraph
    private var luaScript: LuaScriptRuntime? = null
    private val scriptTransforms = mutableMapOf<String, Transform>()
    private val scriptLogs = ArrayDeque<String>()
    private val shells = mutableListOf<TankShell>()
    private val deadEnemies = mutableSetOf<String>()
    private var tankCooldown = 0f
    private val enemyFireTimers = mutableMapOf<String, Float>()
    private var tankFacing = 90f
    private var tankInvulnerability = 0f
    var tankLives = 3
        private set
    val tankKills get() = deadEnemies.size
    val tankEnemies get() = objects.count { it.role == Role.HAZARD }
    val luaLog: List<String> get() = scriptLogs.toList()
    private val inactive = mutableSetOf<String>()
    private val walls = mutableListOf<Box>()
    private var targets = emptyMap<String, GameObject>()
    private var body: PlatformBody? = null
    private var hero: GameObject? = null
    private var sensors = emptyList<GameObject>()
    private val contacts = mutableSetOf<String>()
    val respawns get() = body?.respawns ?: 0
    val grounded get() = body?.grounded == true
    var checkpoint: String? = null
        private set
    var notice = ""
        private set
    private var noticeUntil = 0.0
    val window get() = scene.world.window(body?.transform?.bounds?.center ?: scene.world.bounds.center)
    var seconds = 0.0
        private set
    var motion: Motion? = null
        private set
    var motionSeconds = 0.0
        private set
    private val collected = mutableSetOf<String>()
    val score get() = collected.size
    var total = 0
        private set
    var needsGems = false
        private set

    init { restart() }

    private fun load(i: Int) {
        index = i
        seconds = 0.0; motion = null; motionSeconds = 0.0
        logic = VisualScript(scene.script)
        graph = SignalGraph(scene)
        objects = scene.drawOrder().filter { it.visible || it.role.switchable }
        targets = objects.associateBy { it.id }
        scriptTransforms.clear(); scriptLogs.clear(); luaScript = null
        shells.clear(); deadEnemies.clear(); enemyFireTimers.clear(); tankCooldown = 0f; tankFacing = 90f; tankInvulnerability = 0f; tankLives = 3
        inactive.clear()
        for (obj in objects) if (!obj.visible) inactive += obj.id
        refreshWalls()
        particles.clear()
        emitters = objects.filter { it.components.emission != Emission.NONE }
        collected.clear(); contacts.clear(); checkpoint = null; notice = ""; noticeUntil = 0.0
        val sensorRoles = setOf(Role.GOAL, Role.PICKUP, Role.SPRING, Role.BEACON, Role.HAZARD)
        sensors = objects.filter { it.role in sensorRoles }
        needsGems = false
        total = objects.count { it.role == Role.PICKUP }
        if (scenes.size > 1) message("${i + 1} / ${scenes.size}   ·   ${scene.name}")
        val player = objects.singleOrNull { it.role == Role.PLAYER }
        hero = player
        error = when {
            player == null -> "Add one visible Player or set an object's role to Player."
            player.transform.width > scene.world.bounds.w || player.transform.height > scene.world.bounds.h -> "Make the Player smaller than the scene."
            else -> scene.signalError(scenes)
        }
        body = if (error == null && player != null) PlatformBody(player.transform,
            objects.filter { it.role == Role.SOLID && !it.moves }.map { it.sensor() }, scene.world, scene.tiles,
            walls,
            objects.filter { it.role == Role.SOLID && it.moves }) else null
        status = if (error == null) Status.RUNNING else Status.ERROR
        if (status == Status.RUNNING && scene.luaScript.isNotBlank()) {
            try {
                luaScript = LuaScriptRuntime(scene.luaScript, object : LuaGameApi {
                    override fun position(id: String): Point? {
                        if (id == hero?.id) return body?.transform?.let { Point(it.x, it.y) }
                        return targets[id]?.transform?.let { scriptTransforms[id] ?: it }?.let { Point(it.x, it.y) }
                    }
                    override fun setPosition(id: String, x: Float, y: Float): Boolean {
                        val obj = targets[id] ?: return false
                        if (obj.role == Role.PLAYER || x !in 0f..scene.world.bounds.w || y !in 0f..scene.world.bounds.h) return false
                        scriptTransforms[id] = (scriptTransforms[id] ?: obj.transform).copy(x = x, y = y)
                        return true
                    }
                    override fun setVisible(id: String, visible: Boolean): Boolean {
                        val obj = targets[id] ?: return false
                        if (obj.role == Role.PLAYER) return false
                        if (visible) inactive.remove(id) else inactive.add(id)
                        if (obj.role == Role.BLOCK) refreshWalls()
                        return true
                    }
                    override fun message(text: String) = this@Game.message(text)
                    override fun log(text: String) {
                        if (scriptLogs.size == 64) scriptLogs.removeFirst()
                        scriptLogs.addLast(text)
                    }
                    override fun isInputHeld(action: String): Boolean = when (action.lowercase()) {
                        "left" -> input.held(Button.LEFT)
                        "right" -> input.held(Button.RIGHT)
                        "up" -> input.held(Button.UP)
                        "down" -> input.held(Button.DOWN)
                        "jump" -> input.held(Button.JUMP)
                        "fire" -> input.held(Button.FIRE)
                        else -> false
                    }
                    override fun emitParticles(kind: String, x: Float, y: Float, count: Int): Boolean {
                        val em = Emission.entries.firstOrNull { it.name.equals(kind, true) } ?: return false
                        particles.emit(Box(x - 4f, y - 4f, 8f, 8f), em, count, burst = em == Emission.EXPLOSION)
                        return true
                    }
                    override fun playSound(cue: String): Boolean {
                        val c = Cue.entries.firstOrNull { it.name.equals(cue, true) && it != Cue.NONE } ?: return false
                        audio?.trigger(c)
                        return true
                    }
                    override fun score(): Int = this@Game.score
                    override fun total(): Int = this@Game.total
                    override fun elapsedSeconds(): Float = seconds.toFloat()
                    override fun switchScene(name: String): Boolean {
                        val targetIdx = scenes.indexOfFirst { it.name.equals(name, true) }
                        if (targetIdx < 0) return false
                        load(targetIdx)
                        return true
                    }
                    override fun findObject(query: String): String? =
                        objects.firstOrNull { it.name.equals(query, true) || it.role.name.equals(query, true) }?.id
                    override fun raycast(x1: Float, y1: Float, x2: Float, y2: Float): Map<String, Any>? {
                        val origin = Point(x1, y1)
                        val delta = Point(x2 - x1, y2 - y1)
                        var bestT = Float.MAX_VALUE
                        var bestId: String? = null
                        for (obj in objects) {
                            if (obj.id in inactive || obj.role !in setOf(Role.SOLID, Role.BLOCK, Role.HAZARD)) continue
                            val b = (scriptTransforms[obj.id] ?: obj.transform).bounds
                            val hit = dev.first2d.engine.physics.Geometry2D.raycastBox(origin, delta, b.x, b.y, b.right, b.bottom)
                            if (hit != null && hit.first < bestT) {
                                bestT = hit.first
                                bestId = obj.id
                            }
                        }
                        val id = bestId ?: return null
                        val pt = origin + delta * bestT
                        val dist = kotlin.math.hypot(pt.x - origin.x, pt.y - origin.y)
                        return mapOf("id" to id, "x" to pt.x, "y" to pt.y, "dist" to dist)
                    }
                })
                val result = luaScript!!.start()
                if (!result.success) { error = "Lua on_start: ${result.error}"; status = Status.ERROR; body = null }
            } catch (failure: Throwable) {
                error = "Lua compile: ${failure.message?.lineSequence()?.firstOrNull()?.take(180) ?: "invalid script"}"
                status = Status.ERROR; body = null
            }
        }
    }

    fun restart() {
        audio?.stop(); clock.reset(); meter.reset(); ticks = 0; input.clear(); load(startIndex)
        if (status == Status.RUNNING) audio?.trigger(Cue.MUSIC)
    }
    fun pause() {
        if (status == Status.RUNNING) { status = Status.PAUSED; input.clear(); clock.reset(); audio?.pause() }
    }
    fun resume() { if (status == Status.PAUSED) { status = Status.RUNNING; meter.reset(); audio?.resume() } }
    fun frame(nanos: Long) {
        if (status == Status.RUNNING) { meter.sample(nanos); clock.frame(nanos, timeDivisor) }
    }
    fun singleStep() {
        if (status != Status.PAUSED) return
        status = Status.RUNNING
        step(1f / 120)
        if (status == Status.RUNNING) status = Status.PAUSED
    }

    /** Includes short-lived projectiles in the normal layered render list without mutating the authoring scene. */
    fun renderObjects(): List<GameObject> {
        if (!scene.world.tankShooter || shells.isEmpty()) return objects
        return objects + shells.map { shell -> GameObject("Shell", shell.transform,
            dev.first2d.engine.sprite.Sprite("tank_shell"), Role.DECOR, Layer.FRONT, id = shell.id) }
    }

    /** Resolve visible runtime components for the renderer without copying the whole scene each frame. */
    fun displayed(obj: GameObject): GameObject? = when {
        obj.id in deadEnemies || obj.id in collected || obj.id in inactive -> null
        obj.role == Role.PLAYER -> obj.copy(transform = (body?.transform ?: obj.transform).copy(rotation = if (scene.world.tankShooter) tankFacing else obj.pose(seconds).rotation))
        obj.id in scriptTransforms -> obj.copy(transform = scriptTransforms.getValue(obj.id), visible = true)
        scene.world.tankShooter && obj.role == Role.HAZARD -> obj.copy(transform = scriptTransforms[obj.id] ?: obj.transform, visible = true)
        obj.moves || obj.components.spin != 0 || !obj.visible -> obj.copy(transform = obj.pose(seconds), visible = true)
        else -> obj
    }

    private fun resolve(trigger: Trigger) = logic.resolve(trigger, body?.grounded == true, score == total)

    private fun direction(effect: Effect?) = when (effect) {
        Effect.LEFT -> -1
        Effect.RIGHT -> 1
        else -> 0
    }

    private fun step(dt: Float) {
        if (status != Status.RUNNING) return
        ticks++
        val player = body ?: return
        val script = luaScript?.update(dt)
        if (script != null && !script.success) {
            error = "Lua on_update: ${script.error}"
            status = Status.ERROR; input.clear(); return
        }
        val left = if (input.held(Button.LEFT)) resolve(Trigger.LEFT) else null
        val right = if (input.held(Button.RIGHT)) resolve(Trigger.RIGHT) else null
        val press = if (input.takeJump()) resolve(Trigger.JUMP) else null
        if (transition(press)) return
        val axis = (direction(left) + direction(right)).coerceIn(-1, 1)
        val vertical = if (scene.world.topDown) input.vertical else 0
        val wasGrounded = player.grounded
        val before = player.respawns
        player.step(axis, left == Effect.JUMP || right == Effect.JUMP || press == Effect.JUMP, dt, vertical)
        if (before != player.respawns) { contacts.clear(); message("Respawned") }
        if (scene.world.tankShooter) tankCombat(dt, player.transform)
        if (player.jumped) audio?.trigger(Cue.JUMP)
        if (!scene.world.topDown && !wasGrounded && player.grounded) {
            val landing = resolve(Trigger.LAND)
            if (transition(landing)) return
            if (landing == Effect.BOUNCE) { player.bounce(); audio?.trigger(Cue.JUMP) }
        }
        particles.advance(dt)
        val next = seconds + dt
        for (obj in emitters) {
            val rate = obj.components.rate
            val births = (next * rate).toInt() - (seconds * rate).toInt()
            if (births <= 0) continue
            val box = displayed(obj)?.transform?.bounds ?: continue
            if (box.overlaps(window.inset(-80f))) particles.emit(box, obj.components.emission, births)
        }
        seconds = next
        val current = when {
            !player.grounded -> Motion.JUMP
            axis != 0 || vertical != 0 -> Motion.RUN
            else -> null
        }
        motionSeconds = if (current == motion) motionSeconds + dt else 0.0
        motion = current
        if (seconds >= noticeUntil) notice = ""
        val triggerArea = checkNotNull(hero).sensor(player.transform)
        if (contacts(player, triggerArea)) return
        if (scene.signals.isNotEmpty()) graph.advance(seconds - dt, seconds, triggerArea, player.grounded, score == total, ::fire)
    }

    private fun tankCombat(dt: Float, player: Transform) {
        tankCooldown = (tankCooldown - dt).coerceAtLeast(0f)
        tankInvulnerability = (tankInvulnerability - dt).coerceAtLeast(0f)
        if (input.axis != 0) tankFacing = if (input.axis > 0) 90f else 270f
        else if (input.vertical != 0) tankFacing = if (input.vertical > 0) 180f else 0f
        if (input.held(Button.FIRE) && tankCooldown <= 0f && tankLives > 0) {
            val direction = tankVelocity(tankFacing, 560f)
            val startX = player.x + direction.x * .04f
            val startY = player.y + direction.y * .04f
            shells += TankShell(startX, startY, direction.x, direction.y, false, "player")
            tankCooldown = .22f
        }
        val playerCenter = Point(player.x, player.y)
        for (enemy in objects.filter { it.role == Role.HAZARD && it.id !in deadEnemies && it.id !in inactive }) {
            val at = scriptTransforms[enemy.id] ?: enemy.transform
            val dx = playerCenter.x - at.x; val dy = playerCenter.y - at.y
            val distance = kotlin.math.hypot(dx, dy)
            if (distance > 1f) {
                val speed = 54f * dt
                val moveX = dx / distance * speed; val moveY = dy / distance * speed
                val candidate = at.copy(x = (at.x + moveX).coerceIn(at.width / 2, scene.world.width - at.width / 2),
                    y = (at.y + moveY).coerceIn(at.height / 2, scene.world.height - at.height / 2))
                val blocked = objects.any { wall -> wall.role == Role.BLOCK && wall.id !in inactive && candidate.bounds.overlaps(wall.transform.bounds) }
                if (!blocked) scriptTransforms[enemy.id] = candidate
                scriptTransforms[enemy.id]?.let { scriptTransforms[enemy.id] = it.copy(rotation = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f) }
            }
            val remaining = (enemyFireTimers.getOrDefault(enemy.id, .9f) - dt)
            if (remaining <= 0f && distance > 110f) {
                val direction = tankVelocity(Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f, 330f)
                val enemyAt = scriptTransforms[enemy.id] ?: enemy.transform
                shells += TankShell(enemyAt.x + direction.x * .08f, enemyAt.y + direction.y * .08f,
                    direction.x, direction.y, true, enemy.id)
                enemyFireTimers[enemy.id] = 2.5f + (enemy.id.hashCode().ushr(1) % 9) * .14f
            } else enemyFireTimers[enemy.id] = remaining
        }
        val moved = shells.map { it.advance(dt) }
        val world = scene.world.bounds
        for (shell in moved) {
            if (shell.age > 1.7f || shell.x !in world.x..world.right || shell.y !in world.y..world.bottom) continue
            val box = shell.transform.bounds
            if (objects.any { it.role == Role.BLOCK && it.id !in inactive && it.transform.bounds.overlaps(box) }) continue
            if (!shell.hostile) {
                val target = objects.firstOrNull { it.role == Role.HAZARD && it.id !in deadEnemies && it.id !in inactive &&
                    (scriptTransforms[it.id] ?: it.transform).bounds.overlaps(box) }
                if (target != null) { deadEnemies += target.id; particles.emit(box, Emission.SPARKS, 18, burst = true); continue }
            } else if (tankInvulnerability <= 0f && body?.transform?.bounds?.overlaps(box) == true) {
                tankLives--
                if (tankLives <= 0) { status = Status.ERROR; error = "Tank destroyed"; input.clear() }
                else { body?.respawn(); contacts.clear(); tankInvulnerability = 1.2f; message("Tank hit · $tankLives left") }
                continue
            }
        }
        shells.clear()
        shells += moved.filter { shell -> shell.age <= 1.7f && shell.x in world.x..world.right && shell.y in world.y..world.bottom &&
            !objects.any { it.role == Role.BLOCK && it.id !in inactive && it.transform.bounds.overlaps(shell.transform.bounds) } &&
            !( !shell.hostile && objects.any { it.role == Role.HAZARD && it.id in deadEnemies && (scriptTransforms[it.id] ?: it.transform).bounds.overlaps(shell.transform.bounds) }) }
        if (tankEnemies > 0 && tankKills >= tankEnemies) message("All hostiles cleared · reach the base", 2.5)
    }

    private fun refreshWalls() {
        walls.clear()
        for (obj in objects) if (obj.role == Role.BLOCK && obj.id !in inactive) walls.add(obj.sensor())
    }

    private fun fire(link: Signal): Boolean {
        when (link.command) {
            Command.MESSAGE -> message(link.value, 2.5)
            Command.LOAD -> {
                val destination = scenes.indexOfFirst { it.id == link.value }
                if (destination < 0) { message("Missing destination scene"); return false }
                load(destination)
                if (status != Status.RUNNING) audio?.stop()
                return true
            }
            Command.SHOW, Command.HIDE, Command.TOGGLE -> {
                val obj = targets[link.value] ?: return false
                if (!obj.role.switchable) return false
                val show = link.command == Command.SHOW || (link.command == Command.TOGGLE && obj.id in inactive)
                if (show) inactive.remove(obj.id) else { inactive.add(obj.id); contacts.remove(obj.id) }
                if (obj.role == Role.BLOCK) refreshWalls()
            }
        }
        return false
    }

    private fun message(text: String, duration: Double = 1.25) {
        notice = text
        noticeUntil = seconds + duration
    }

    private fun contacts(player: PlatformBody, bounds: Box): Boolean {
        var exit = false
        for (obj in sensors) {
            if (obj.id in collected || obj.id in inactive || obj.id in deadEnemies) continue
            if (!bounds.overlaps(obj.sensor(obj.pose(seconds)))) {
                contacts.remove(obj.id)
                continue
            }
            // Check goals continuously; a pickup can unlock one while we are still touching it.
            if (obj.role == Role.GOAL) { exit = true; continue }
            if (obj.role != Role.PICKUP && !contacts.add(obj.id)) continue
            if (scene.world.tankShooter && obj.role == Role.HAZARD) {
                if (tankInvulnerability > 0f) { contacts.remove(obj.id); continue }
                tankLives--
                if (tankLives <= 0) { status = Status.ERROR; error = "Tank destroyed"; input.clear(); return true }
                player.respawn(); contacts.clear(); tankInvulnerability = 1.2f; message("Tank hit · $tankLives left")
                return false
            }
            val trigger = when (obj.role) {
                Role.PICKUP -> Trigger.PICKUP
                Role.HAZARD -> Trigger.HAZARD
                Role.BEACON -> Trigger.BEACON
                Role.SPRING -> Trigger.SPRING
                else -> continue
            }
            val effect = resolve(trigger)
            if (transition(effect)) return true
            when (effect) {
                Effect.COLLECT -> if (collected.add(obj.id)) {
                    particles.emit(obj.pose(seconds).bounds, Emission.SPARKS, 15, burst = true)
                    audio?.trigger(Cue.PICKUP)
                }
                Effect.SAVE -> {
                    player.checkpoint(); checkpoint = obj.id
                    particles.emit(bounds, Emission.TRAIL, 18, burst = true)
                    message("Checkpoint reached")
                }
                Effect.RESPAWN -> {
                    player.respawn(); needsGems = false; message("Respawned")
                    // No scene change: timers and touch events still observe this tick's contact.
                    return false
                }
                Effect.BOUNCE -> if (!scene.world.topDown) { player.bounce(); audio?.trigger(Cue.JUMP) }
                else -> Unit
            }
        }
        needsGems = exit && logic.gatedExit && score < total
        if (scene.world.tankShooter && exit && tankKills < tankEnemies) {
            if (notice != "Clear all hostiles first") message("Clear all hostiles first")
            return false
        }
        return exit && transition(resolve(Trigger.EXIT))
    }

    /** A transition consumes the tick. Even cyclic rules cannot recursively dispatch events. */
    private fun transition(action: Effect?): Boolean {
        when (action) {
            Effect.RESET -> load(index)
            Effect.NEXT -> {
                if (index < scenes.lastIndex) load(index + 1)
                else { status = Status.COMPLETE; input.clear() }
                if (status != Status.RUNNING) audio?.stop()
                if (status != Status.ERROR) audio?.trigger(Cue.CLEAR)
            }
            else -> return false
        }
        return true
    }
}
