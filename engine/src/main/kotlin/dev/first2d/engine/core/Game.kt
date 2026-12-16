package dev.first2d.engine.core

import dev.first2d.engine.animation.Ease
import dev.first2d.engine.animation.Motion
import dev.first2d.engine.animation.Tweens
import dev.first2d.engine.ai.Chasers
import dev.first2d.engine.ai.NavGrid
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.audio.GameAudio
import dev.first2d.engine.core.Game.Host
import dev.first2d.engine.effects.Emission
import dev.first2d.engine.effects.Particles
import dev.first2d.engine.input.Button
import dev.first2d.engine.input.GameInput
import dev.first2d.engine.physics.PlatformBody
import dev.first2d.engine.physics.RigidBodies
import dev.first2d.engine.physics.overlaps
import dev.first2d.engine.render.CameraRig
import dev.first2d.engine.render.DynamicLight
import dev.first2d.engine.save.SaveData
import dev.first2d.engine.save.SaveStore
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*

/**
 * Runs only runtime state. No editor mutation, file access, Android dependency or rendering side
 * effects. The fixed step drives independent systems in a fixed order: scripts, pursuit, rigid
 * bodies, the player controller, combat, tweens, effects, sensors, signals and the camera. Each
 * system publishes poses; [displayed] composes them with the parent hierarchy for rendering.
 */
class Game(
    private val scenes: List<Scene>,
    private val startIndex: Int,
    private val audio: GameAudio? = null,
    saved: String? = null,
) {
    enum class Status { RUNNING, PAUSED, COMPLETE, ERROR }

    /** Callbacks the tank combat system needs from its host. */
    internal interface Host {
        val scene: Scene
        fun poseOf(obj: GameObject): Transform
        fun move(id: String, transform: Transform)
        fun isActive(id: String): Boolean
        fun markDead(id: String)
        fun player(): Transform?
        fun respawnPlayer()
        fun clearContacts()
        fun message(text: String, duration: Double = 1.25)
        fun explode(box: Box, amount: Int)
        fun destroyed()
        fun blocked(box: Box): Boolean
    }

    private val clock = FixedStep(::step)
    val particles = Particles()
    private var emitters = emptyList<GameObject>()
    private var objectLights = emptyList<GameObject>()
    val meter = FrameMeter()
    /** Per-system step cost, reset on restart, for the debugger. */
    val profiler = Profiler()
    /** Script-created tweens. Cleared on every scene load. */
    val tweens = Tweens()
    /** Persistent key-value store. Survives scene loads and restarts; hosts persist [saved]. */
    val save = SaveStore(decodeSaved(saved))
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
    /** Script-created clones of authored objects for the current scene. */
    var instances = emptyList<GameObject>()
        private set
    private var instanceSerial = 0
    private lateinit var logic: VisualScript
    private lateinit var graph: SignalGraph
    private var luaScript: LuaScriptRuntime? = null
    private var pathNav: NavGrid? = null
    private val scriptTransforms = mutableMapOf<String, Transform>()
    /** Size factor and opacity a finished tween left on screen; absent until one finishes. Cleared with [scriptTransforms]. */
    private val scriptScale = mutableMapOf<String, Float>()
    private val scriptOpacity = mutableMapOf<String, Float>()
    private val scriptLogs = ArrayDeque<String>()
    private val inactive = mutableSetOf<String>()
    /** Static walls followed by dynamic rigid bodies; refreshed in place for the player's sweeps. */
    private val obstacles = mutableListOf<Box>()
    private var wallCount = 0
    private var targets = emptyMap<String, GameObject>()
    private var body: PlatformBody? = null
    private var hero: GameObject? = null
    private var sensors = emptyList<GameObject>()
    private val contacts = mutableSetOf<String>()
    private lateinit var rigid: RigidBodies
    private var chasers: Chasers? = null
    private val host = object : Host {
        override val scene get() = this@Game.scene
        override fun poseOf(obj: GameObject) = localPose(obj, 1f)
        override fun move(id: String, transform: Transform) { scriptTransforms[id] = transform }
        override fun isActive(id: String) = id !in inactive && id !in collected
        override fun markDead(id: String) { contacts.remove(id); collected -= id }
        override fun player() = body?.transform
        override fun respawnPlayer() { body?.respawn(); contacts.clear() }
        override fun clearContacts() { contacts.clear() }
        override fun message(text: String, duration: Double) = this@Game.message(text, duration)
        override fun explode(box: Box, amount: Int) { particles.emit(box, Emission.SPARKS, amount, burst = true) }
        override fun destroyed() { fail("Tank destroyed") }
        override fun blocked(box: Box) = blockedByWalls(box)
    }

    private val luaApi = object : LuaGameApi {
        // Simulated bodies answer from the solver itself, so a value written in one call reads back in the next.
        override fun position(id: String): Point? {
            val obj = targets[id] ?: return null
            return if (obj.simulated) rigid.body(id)?.position ?: poseOf(obj).position else poseOf(obj).position
        }
        override fun setPosition(id: String, x: Float, y: Float): Boolean {
            val obj = targets[id] ?: return false
            if (obj.role == Role.PLAYER || x !in scene.world.bounds.x..scene.world.bounds.right || y !in scene.world.bounds.y..scene.world.bounds.bottom) return false
            if (obj.simulated) { rigid.body(id)?.let { it.position = Point(x, y); it.wake() }; return true }
            scriptTransforms[id] = (scriptTransforms[id] ?: obj.transform).copy(x = x, y = y)
            return true
        }
        override fun setVisible(id: String, visible: Boolean): Boolean {
            val obj = targets[id] ?: return false
            if (obj.role == Role.PLAYER) return false
            return this@Game.setVisible(obj, visible)
        }
        override fun message(text: String) = this@Game.message(text)
        override fun log(text: String) {
            if (scriptLogs.size == 64) scriptLogs.removeFirst()
            scriptLogs.addLast(text)
        }
        // Only authored objects answer: a script instance keeps its source's name and must not turn it ambiguous.
        override fun ids(name: String) = scene.objects.filter { it.name == name }.map { it.id }
        override fun rotation(id: String): Float? {
            val obj = targets[id] ?: return null
            return if (obj.simulated) rigid.body(id)?.rotationDegrees ?: localPose(obj, 1f).rotation else localPose(obj, 1f).rotation
        }
        override fun setRotation(id: String, degrees: Float): Boolean {
            val obj = targets[id] ?: return false
            if (obj.role == Role.PLAYER) return false
            if (obj.simulated) { rigid.body(id)?.setRotationDegrees(degrees); return true }
            scriptTransforms[id] = (scriptTransforms[id] ?: obj.transform).copy(rotation = normalizeRotation(degrees))
            return true
        }
        override fun velocity(id: String) = rigid.body(id)?.velocity
        override fun setVelocity(id: String, x: Float, y: Float): Boolean = rigid.body(id)?.let { it.velocity = Point(x, y); it.wake(); true } ?: false
        override fun applyForce(id: String, x: Float, y: Float): Boolean = rigid.body(id)?.let { it.force(Point(x, y)); true } ?: false
        override fun applyImpulse(id: String, x: Float, y: Float, atX: Float, atY: Float): Boolean =
            rigid.body(id)?.let { it.impulse(Point(x, y), Point(atX, atY)); true } ?: false
        override fun shakeCamera(strength: Float, seconds: Float) = camera.shake(strength, seconds)
        override fun zoomCamera(target: Float, seconds: Float) = camera.zoomTo(target, seconds)
        override fun path(from: Point, to: Point) = this@Game.path(from, to)
        override fun ray(from: Point, to: Point) = this@Game.ray(from, to)
        override fun burst(kind: String, at: Point, amount: Int) = this@Game.burst(kind, at, amount)
        override fun instantiate(sourceId: String, x: Float, y: Float) = this@Game.instantiate(sourceId, x, y)
        override fun destroy(id: String) = this@Game.destroy(id)
        override fun tween(target: String, property: Tweens.Property, from: Float, to: Float, duration: Float,
                           ease: Ease, loops: Int, yoyo: Boolean, delay: Float): Int? =
            if (targets[target]?.role == null || targets[target]!!.role == Role.PLAYER) null
            else tweens.start(target, property, from, to, duration, ease, loops, yoyo, delay)?.handle
        override fun cancelTween(handle: Int) = tweens.cancel(handle)
        override fun cancelTweens(target: String) = tweens.cancelAll(target).map { it.handle }
        // The value on screen, so a new tween continues where the last one stopped.
        override fun tweenValue(target: String, property: Tweens.Property) = when (property) {
            Tweens.Property.OPACITY -> tweens.value(target, property) ?: scriptOpacity[target] ?: targets[target]?.let { it.sprite.opacity }
            Tweens.Property.SCALE -> tweens.value(target, property) ?: scriptScale[target] ?: 1f
            else -> tweens.value(target, property)
        }
        override fun time() = seconds
        override fun score() = this@Game.score
        override fun playerPosition() = body?.transform?.position
        override fun sound(path: String, volume: Float): Boolean { audio?.play(path, volume.coerceIn(0f, 1f)); return audio != null }
        override fun saveNumber(key: String) = save.data.number(key, Float.NaN).takeIf { it.isFinite() }
        override fun saveFlag(key: String) = save.data.flag(key).takeIf { save.data.has(key) }
        override fun saveText(key: String) = save.data.text(key).takeIf { save.data.has(key) }
        override fun saveNumber(key: String, value: Float) = save.setNumber(key, value)
        override fun saveFlag(key: String, value: Boolean) = save.setFlag(key, value)
        override fun saveText(key: String, value: String) = save.setText(key, value)
        override fun saveErase(key: String) = save.erase(key)
        override fun saveHas(key: String) = save.data.has(key)
    }

    private val tank = TankCombat(host)
    lateinit var camera: CameraRig
        private set
    private var prevPlayer: Transform? = null
    private var prevSeconds = 0.0
    val respawns get() = body?.respawns ?: 0
    val grounded get() = body?.grounded == true
    var checkpoint: String? = null
        private set
    var notice = ""
        private set
    private var noticeUntil = 0.0
    val window get() = camera.view
    /** View blended between the last two steps by the render interpolation factor. */
    fun windowAt(alpha: Float) = lerpBox(camera.previous, camera.view, alpha.coerceIn(0f, 1f))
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
    val luaLog: List<String> get() = scriptLogs.toList()
    val tankLives get() = tank.lives
    val tankKills get() = tank.kills
    val tankEnemies get() = allObjects().count { it.role == Role.HAZARD }
    /** Fraction of the current fixed step already elapsed, for render interpolation. */
    val alpha get() = clock.alpha

    init { restart() }

    private fun allObjects() = if (instances.isEmpty()) objects else objects + instances

    private fun load(i: Int) {
        index = i
        seconds = 0.0; motion = null; motionSeconds = 0.0; prevSeconds = 0.0
        logic = VisualScript(scene.script)
        graph = SignalGraph(scene)
        objects = scene.drawOrder().filter { it.visible || it.role.switchable }
        instances = emptyList(); instanceSerial = 0
        targets = objects.associateBy { it.id }
        scriptTransforms.clear(); scriptScale.clear(); scriptOpacity.clear(); scriptLogs.clear(); luaScript = null; pathNav = null; tweens.clear()
        inactive.clear()
        for (obj in objects) if (!obj.visible) inactive += obj.id
        collected.clear(); contacts.clear(); checkpoint = null; notice = ""; noticeUntil = 0.0
        particles.clear()
        rigid = RigidBodies(scene)
        for (obj in objects) rigid.add(obj)
        chasers = if (scene.world.tankShooter) null else Chasers(scene, objects)
        tank.reset(objects)
        obstacles.clear(); wallCount = 0
        refreshObstacles()
        emitters = objects.filter { it.components.emission != Emission.NONE }
        objectLights = objects.filter { it.light != null }
        sensors = objects.filter { it.role in SENSOR_ROLES }
        needsGems = false
        total = objects.count { it.role == Role.PICKUP }
        camera = CameraRig(scene.world.camera, scene.world.bounds, scene.world.follow)
        if (scenes.size > 1) message("${i + 1} / ${scenes.size}   ·   ${scene.name}")
        val player = objects.singleOrNull { it.role == Role.PLAYER }
        hero = player
        error = when {
            player == null -> "Add one visible Player or set an object's role to Player."
            player.parentId != null -> "The Player must be a root object; detach it from its parent."
            player.transform.width > scene.world.bounds.w || player.transform.height > scene.world.bounds.h -> "Make the Player smaller than the scene."
            else -> scene.signalError(scenes)
        }
        body = if (error == null && player != null) PlatformBody(player.transform,
            objects.filter { it.role == Role.SOLID && !it.moves }.map { it.sensor() }, scene.world, scene.tiles,
            obstacles,
            objects.filter { it.role == Role.SOLID && it.moves }) else null
        prevPlayer = body?.transform
        camera.reset(body?.transform?.position ?: scene.world.bounds.center)
        status = if (error == null) Status.RUNNING else Status.ERROR
        if (status == Status.RUNNING && scene.luaScript.isNotBlank()) {
            try {
                luaScript = LuaScriptRuntime(scene.luaScript, luaApi)
                val result = luaScript!!.start()
                if (!result.success) { error = "Lua on_start: ${result.error}"; status = Status.ERROR; body = null }
            } catch (failure: Throwable) {
                error = "Lua compile: ${failure.message?.lineSequence()?.firstOrNull()?.take(180) ?: "invalid script"}"
                status = Status.ERROR; body = null
            }
        }
    }

    fun restart() {
        audio?.stop(); clock.reset(); meter.reset(); profiler.reset(); ticks = 0; input.clear(); load(startIndex)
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

    /** Authored objects, script instances and live projectiles in layer order without mutating the scene. */
    fun renderObjects(): List<GameObject> {
        val extra = instances.size + (if (scene.world.tankShooter) 1 else 0)
        if (extra == 0) return objects
        return objects + instances + if (scene.world.tankShooter) tank.shellObjects() else emptyList()
    }

    /**
     * The object as currently displayed, or null while hidden, collected or destroyed. [alpha]
     * blends the last two simulation steps; the default renders the latest step exactly.
     */
    fun displayed(obj: GameObject, alpha: Float = 1f): GameObject? {
        if (hidden(obj)) return null
        val pose = worldPose(obj, alpha)
        val opacity = (tweens.value(obj.id, Tweens.Property.OPACITY) ?: scriptOpacity[obj.id])?.coerceIn(0f, 1f)
        val sprite = if (opacity == null || opacity == obj.sprite.opacity) obj.sprite else obj.sprite.copy(opacity = opacity)
        if (pose == obj.transform && obj.visible && sprite == obj.sprite) return obj
        return obj.copy(transform = pose, visible = true, sprite = sprite)
    }

    /** World transform of an object at the latest step, ignoring visibility. */
    fun poseOf(obj: GameObject): Transform = worldPose(obj, 1f)

    private fun hidden(obj: GameObject): Boolean {
        if (obj.id in inactive || obj.id in collected || tank.isDead(obj.id)) return true
        var cursor = scene.parentOf(obj)
        var guard = 0
        while (cursor != null && guard++ <= MAX_HIERARCHY_DEPTH) {
            if (cursor.id in inactive || tank.isDead(cursor.id)) return true
            cursor = scene.parentOf(cursor)
        }
        return false
    }

    private fun worldPose(obj: GameObject, alpha: Float): Transform {
        var result = localPose(obj, alpha)
        var cursor = scene.parentOf(obj)
        var guard = 0
        while (cursor != null && guard++ <= MAX_HIERARCHY_DEPTH) {
            result = result.parentedBy(localPose(cursor, alpha))
            cursor = scene.parentOf(cursor)
        }
        return result
    }

    /** Pose relative to the parent: controller, solver, script, time-based motion, then tweens. */
    private fun localPose(obj: GameObject, alpha: Float): Transform {
        val base = when {
            obj.role == Role.PLAYER -> (body?.transform?.let { lerpTransform(prevPlayer ?: it, it, alpha) } ?: obj.transform)
                .let { if (scene.world.tankShooter) it.copy(rotation = tank.facing) else it.copy(rotation = obj.pose(seconds).rotation) }
            obj.id in rigid.poses -> lerpTransform(rigid.previous[obj.id] ?: rigid.poses.getValue(obj.id), rigid.poses.getValue(obj.id), alpha)
            obj.id in scriptTransforms -> scriptTransforms.getValue(obj.id)
            obj.moves || obj.components.spin != 0 -> obj.pose(prevSeconds + (seconds - prevSeconds) * alpha.coerceIn(0f, 1f))
            else -> obj.transform
        }
        val pose = Tweens.apply(tweens, obj.id, base)
        // A running scale tween is already in [pose]; a finished one keeps its factor over the authored size.
        val kept = scriptScale[obj.id] ?: return pose
        if (tweens.value(obj.id, Tweens.Property.SCALE) != null) return pose
        return pose.copy(width = (pose.width * kept).coerceIn(1f, 4096f), height = (pose.height * kept).coerceIn(1f, 4096f))
    }

    /** Lights attached to displayed objects, following their world poses. */
    fun lights(): List<DynamicLight> {
        if (objectLights.isEmpty() && instances.none { it.light != null }) return emptyList()
        val out = ArrayList<DynamicLight>(objectLights.size)
        for (obj in allObjects()) {
            val light = obj.light ?: continue
            if (light.intensity <= 0f || hidden(obj)) continue
            val pose = poseOf(obj)
            val flicker = dev.first2d.engine.render.SceneRenderer.flicker(light.flicker, obj.id.hashCode(), seconds)
            out += DynamicLight(Point(pose.x + light.dx, pose.y + light.dy), light.radius, light.color, light.intensity * (1f - flicker))
        }
        return out
    }

    /** Text behaviours on displayed objects with their world poses, for the renderer. */
    fun texts(): List<Pair<Transform, dev.first2d.engine.behaviour.Text>> {
        var out: ArrayList<Pair<Transform, dev.first2d.engine.behaviour.Text>>? = null
        for (obj in allObjects()) {
            val text = obj.text ?: continue
            if (hidden(obj)) continue
            if (out == null) out = ArrayList()
            out += poseOf(obj) to text
        }
        return out ?: emptyList()
    }

    private fun resolve(trigger: Trigger) = logic.resolve(trigger, body?.grounded == true, score >= total)

    private fun direction(effect: Effect?) = when (effect) {
        Effect.LEFT -> -1
        Effect.RIGHT -> 1
        else -> 0
    }

    private fun step(dt: Float) {
        if (status != Status.RUNNING) return
        ticks++
        val player = body ?: return
        profiler.beginFrame()
        try { simulate(dt, player) } finally { profiler.endFrame() }
    }

    private fun simulate(dt: Float, player: PlatformBody) {
        prevPlayer = player.transform
        prevSeconds = seconds
        val before = player.respawns
        profiler.measure("scripts") {
            val script = luaScript?.update(dt)
            if (script != null && !script.success) fail("Lua on_update: ${script.error}")
        }
        if (status != Status.RUNNING) return
        val left = if (input.held(Button.LEFT)) resolve(Trigger.LEFT) else null
        val right = if (input.held(Button.RIGHT)) resolve(Trigger.RIGHT) else null
        val press = if (input.takeJump()) resolve(Trigger.JUMP) else null
        if (transition(press)) return
        val axis = (direction(left) + direction(right)).coerceIn(-1, 1)
        val vertical = if (scene.world.topDown) input.vertical else 0
        val wasGrounded = player.grounded
        val startX = player.transform.x
        profiler.measure("pursuit") { chasers?.step(dt, player.transform.position, scriptTransforms) }
        profiler.measure("physics") {
            rigid.step(dt)
            syncObstacles()
        }
        profiler.measure("player") {
            player.step(axis, left == Effect.JUMP || right == Effect.JUMP || press == Effect.JUMP, dt, vertical)
            // Walking into a rigid body drags it along at the player's pace.
            if (rigid.active && axis != 0 && kotlin.math.abs(player.transform.x - startX) < kotlin.math.abs(axis * scene.world.speed * dt) - .01f)
                rigid.push(player.transform.bounds, axis, scene.world.speed * .9f)
        }
        if (before != player.respawns) { contacts.clear(); message("Respawned") }
        if (scene.world.tankShooter) profiler.measure("combat") { tank.step(dt, input.held(Button.FIRE), input.axis, input.vertical, scene.world.bounds, allObjects()) }
        if (player.jumped) audio?.trigger(Cue.JUMP)
        if (!scene.world.topDown && !wasGrounded && player.grounded) {
            val landing = resolve(Trigger.LAND)
            if (transition(landing)) return
            if (landing == Effect.BOUNCE) { player.bounce(); audio?.trigger(Cue.JUMP) }
        }
        profiler.measure("tweens") {
            tweens.advance(dt)
            val completed = tweens.completed()
            if (completed.isNotEmpty()) {
                // Finished channels keep their final value instead of snapping back to the authored pose.
                for (tween in completed) {
                    val obj = targets[tween.target] ?: continue
                    when (tween.property) {
                        Tweens.Property.OPACITY -> scriptOpacity[tween.target] = tween.value.coerceIn(0f, 1f)
                        Tweens.Property.SCALE -> scriptScale[tween.target] = tween.value.coerceIn(.05f, 20f)
                        Tweens.Property.X -> scriptTransforms[tween.target] = localPose(obj, 1f).copy(x = tween.value)
                        Tweens.Property.Y -> scriptTransforms[tween.target] = localPose(obj, 1f).copy(y = tween.value)
                        Tweens.Property.ROTATION -> scriptTransforms[tween.target] = localPose(obj, 1f).copy(rotation = normalizeRotation(tween.value))
                    }
                }
                luaScript?.completed(completed.map { it.handle })?.let { if (!it.success) fail("Lua on_tween: ${it.error}") }
            }
        }
        if (status != Status.RUNNING) return
        profiler.measure("effects") {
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
        }
        val current = when {
            !player.grounded -> Motion.JUMP
            axis != 0 || vertical != 0 -> Motion.RUN
            else -> null
        }
        motionSeconds = if (current == motion) motionSeconds + dt else 0.0
        motion = current
        if (seconds >= noticeUntil) notice = ""
        val triggerArea = checkNotNull(hero).sensor(player.transform)
        profiler.measure("sensors") { if (contacts(player, triggerArea)) return }
        if (scene.signals.isNotEmpty()) profiler.measure("signals") {
            graph.advance(prevSeconds, seconds, triggerArea, player.grounded, score >= total, ::poseOf, ::fire)
        }
        profiler.measure("camera") { camera.step(dt, player.transform.position, input.axis) }
    }

    private fun fail(message: String) { error = message; status = Status.ERROR; input.clear() }

    /** Obstacles list: static walls first, then the bounding boxes of simulated bodies. */
    private fun refreshObstacles() {
        obstacles.clear()
        for (obj in allObjects()) if (obj.role == Role.BLOCK && obj.id !in inactive) obstacles += obj.sensor()
        wallCount = obstacles.size
        if (rigid.active) {
            rigid.refreshStatics(allObjects(), inactive)
            rigid.blocks(obstacles)
        }
    }

    private fun syncObstacles() {
        if (!rigid.active) return
        while (obstacles.size > wallCount) obstacles.removeAt(obstacles.size - 1)
        rigid.blocks(obstacles)
    }

    /** Whether a moving box is stopped by a wall. Used by combat and shells. */
    private fun blockedByWalls(box: Box) = allObjects().any { it.role == Role.BLOCK && it.id !in inactive && it.transform.bounds.overlaps(box) }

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
                setVisible(obj, show)
            }
        }
        return false
    }

    /** Hidden state is one set; showing a wall also restores its collision and shadow. */
    private fun setVisible(obj: GameObject, visible: Boolean): Boolean {
        if (visible) inactive.remove(obj.id) else { inactive.add(obj.id); contacts.remove(obj.id) }
        if (obj.role == Role.BLOCK) { refreshObstacles(); chasers?.invalidate() }
        return true
    }

    private fun message(text: String, duration: Double = 1.25) {
        notice = text
        noticeUntil = seconds + duration
    }

    private fun contacts(player: PlatformBody, bounds: Box): Boolean {
        var exit = false
        for (obj in sensors) {
            if (obj.id in collected || obj.id in inactive || tank.isDead(obj.id)) continue
            if (!bounds.overlaps(obj.sensor(poseOf(obj)))) {
                if (contacts.remove(obj.id)) luaScript?.contact(obj.id, false)?.let { if (!it.success) { fail("Lua on_leave: ${it.error}"); return true } }
                continue
            }
            val entered = contacts.add(obj.id)
            if (entered) luaScript?.contact(obj.id, true)?.let { if (!it.success) { fail("Lua on_enter: ${it.error}"); return true } }
            // Check goals continuously; a pickup can unlock one while we are still touching it.
            if (obj.role == Role.GOAL) { exit = true; continue }
            if (obj.role != Role.PICKUP && !entered) continue
            if (scene.world.tankShooter && obj.role == Role.HAZARD) {
                if (tank.invulnerability > 0f) { contacts.remove(obj.id); continue }
                if (tank.contactDamage()) { fail("Tank destroyed"); return true }
                player.respawn(); contacts.clear(); message("Tank hit · $tankLives left")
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
                    particles.emit(poseOf(obj).bounds, Emission.SPARKS, 15, burst = true)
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

    /** Script instance of an authored object. The clone is visible, root-level and fully simulated. */
    fun instantiate(sourceId: String, x: Float, y: Float): String? {
        val source = scene.objectById(sourceId) ?: return null
        if (instances.size >= MAX_INSTANCES || !x.isFinite() || !y.isFinite()) return null
        if (x !in scene.world.bounds.x..scene.world.bounds.right || y !in scene.world.bounds.y..scene.world.bounds.bottom) return null
        val id = "${source.id}#${++instanceSerial}"
        val clone = source.copy(id = id, transform = source.transform.copy(x = x, y = y), parentId = null, visible = true)
        instances = instances + clone
        targets = targets + (id to clone)
        if (clone.role in SENSOR_ROLES) sensors = sensors + clone
        if (clone.role == Role.PICKUP) total++
        if (clone.components.emission != Emission.NONE) emitters = emitters + clone
        if (clone.light != null) objectLights = objectLights + clone
        if (clone.simulated) { rigid.add(clone); rigid.refreshStatics(allObjects(), inactive); syncObstacles() }
        if (clone.role == Role.BLOCK) { refreshObstacles(); chasers?.invalidate() }
        if (clone.role == Role.HAZARD) tank.enlist(clone)
        return id
    }

    /** Removes a script instance. Authored objects are hidden with set_visible instead. */
    fun destroy(id: String): Boolean {
        val clone = instances.firstOrNull { it.id == id } ?: return false
        instances = instances.filter { it.id != id }
        targets = targets - id
        sensors = sensors.filter { it.id != id }
        emitters = emitters.filter { it.id != id }
        objectLights = objectLights.filter { it.id != id }
        collected -= id; contacts -= id; scriptTransforms -= id; scriptScale -= id; scriptOpacity -= id; inactive -= id; tweens.cancel(id)
        rigid.remove(id)
        if (clone.role == Role.PICKUP) total = (total - 1).coerceAtLeast(0)
        if (clone.role == Role.BLOCK) { refreshObstacles(); chasers?.invalidate() }
        tank.forget(id)
        return true
    }

    /** Navigation grid for the scene: shared with pursuers, otherwise built on first use. */
    fun navigation(): NavGrid? {
        chasers?.nav?.let { return it }
        if (pathNav == null) {
            val area = scene.world.bounds
            pathNav = try { NavGrid.of(scene, area, NavGrid.fittingCell(area)) } catch (_: IllegalArgumentException) { null }
        }
        return pathNav
    }

    /** Route for a ground agent between two world points, or empty when unreachable. */
    fun path(from: Point, to: Point): List<Point> = navigation()?.findPath(from, to) ?: emptyList()

    /** First rigid body or solid prop hit along a segment. */
    fun ray(from: Point, to: Point): RayReport? = rigid.raycast(from, to)?.let { RayReport(rigid.owner(it.body) ?: return null, it.point, it.normal, it.fraction) }

    fun shake(strength: Float, seconds: Float) = camera.shake(strength, seconds)
    fun zoomTo(target: Float, seconds: Float) = camera.zoomTo(target, seconds)

    /** Encoded save data for the host to persist. */
    fun saved(): String = save.snapshot()

    /** Whether the player is touching [id] right now. */
    fun touching(id: String) = id in contacts

    /** Rigid-body contacts from the last step with object IDs. */
    fun rigidContacts(): List<dev.first2d.engine.physics.Contact2D> = rigid.contacts()

    /** Simulated body count, including static geometry. */
    val bodyCount get() = rigid.bodyCount

    /** Emit a burst of particles at a world point; returns false for an unknown emission name. */
    fun burst(kind: String, at: Point, amount: Int): Boolean {
        val emission = Emission.entries.firstOrNull { it.name.lowercase() == kind.trim().lowercase() } ?: return false
        particles.emit(Box(at.x - 8f, at.y - 8f, 16f, 16f), emission, amount.coerceIn(1, 64), burst = true)
        return true
    }

    companion object {
        const val MAX_INSTANCES = 64
        private val SENSOR_ROLES = setOf(Role.GOAL, Role.PICKUP, Role.SPRING, Role.BEACON, Role.HAZARD)
        private fun decodeSaved(saved: String?): SaveData = try { saved?.let { SaveData.decode(it) } ?: SaveData.EMPTY } catch (_: IllegalArgumentException) { SaveData.EMPTY }
        private fun lerpTransform(a: Transform, b: Transform, alpha: Float): Transform {
            if (alpha >= 1f || a == b) return b
            return Transform(a.x + (b.x - a.x) * alpha, a.y + (b.y - a.y) * alpha, a.width + (b.width - a.width) * alpha,
                a.height + (b.height - a.height) * alpha, a.rotation + (b.rotation - a.rotation) * alpha)
        }
        private fun lerpBox(a: Box, b: Box, alpha: Float): Box {
            if (alpha >= 1f || a == b) return b
            return Box(a.x + (b.x - a.x) * alpha, a.y + (b.y - a.y) * alpha, a.w + (b.w - a.w) * alpha, a.h + (b.h - a.h) * alpha)
        }
    }
}
