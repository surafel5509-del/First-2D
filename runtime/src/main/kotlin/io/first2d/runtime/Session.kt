package io.first2d.runtime

import kotlin.math.floor

import io.first2d.engine.*
import io.first2d.project.Tween
import io.first2d.engine.halfWidth
import io.first2d.engine.halfHeight
import io.first2d.physics.PhysicsWorld
import io.first2d.project.Codec
import io.first2d.scripting.ScriptApi
import io.first2d.scripting.ScriptHost
import io.first2d.scripting.Scripts
import io.first2d.systems.Mover
import io.first2d.systems.Particles
import io.first2d.systems.Space
import io.first2d.engine.PIXELS_PER_METRE
import io.first2d.engine.halfWidth
import io.first2d.engine.halfHeight
import kotlin.math.floor

/** Audio and file access come from the host so preview, tests and export share one session. */
interface SessionHost {
    fun asset(path: String): String?
    fun playSound(path: String, loop: Boolean, volume: Float): Long
    fun stopSound(id: Long)
    fun playMusic(path: String, loop: Boolean, volume: Float, fade: Float): Boolean = false
    /** The mix lives in the project document and may change while playing. */
    fun setMix(mix: Mix) = Unit
    /**
     * Durable progress for scripts. The default is a process-lifetime store so Play and tests
     * work without a filesystem; a shipped game supplies [Save].
     */
    fun save(): io.first2d.scripting.Save = defaultSave
}

private val defaultSave = io.first2d.scripting.Save()

/**
 * A playing scene never points back into mutable authoring data. Systems are created per
 * world and the clock owns the step, so Play, tests and exported games behave identically.
 */
class Session(private val source: Project, start: Int = source.start,
              private val host: SessionHost? = null, private val report: (String) -> Unit = {}) : GameSystem {
    val controls = Controls()
    val clock = FixedClock()
    var index = start
        private set
    var world: World = World(source.scenes[start])
        private set
    private var requested: Int? = null
    private var mover: Mover? = null
    private var physics: PhysicsWorld? = null
    private var boxed = false
    private val scripts = Scripts(object : ScriptHost {
        override fun api(entity: Entity) = SessionApi(entity)
        override fun report(message: String) { this@Session.report(message) }
    })
    private val sounds = HashMap<Int, Long>()
    private val sceneMap = HashMap<Int, Entity>()
    val particles = Particles()

    /** Seconds of simulated time since this session started. Scripts read it through `time()`. */
    var elapsed = 0f
        private set
    /** Entity id the active camera follows, or 0. Set from a script through `follow()`. */
    var followId = 0
        private set
    /** Remaining camera shake, in pixels and seconds. */
    var shakeAmplitude = 0f
        private set
    var shakeLeft = 0f
        private set
    /** Global simulation rate. 0 pauses the world without pausing the app. */
    var timeScale = 1f
        private set

    /** Emission is simulation state, so it advances on the fixed tick with everything else. */
    private fun emit(dt: Float) {
        val list = world.drawOrder
        for (i in list.indices) {
            val e = list[i]
            val emitter = e.emitter ?: continue
            if (!e.enabled) continue
            particles.emit(e.id, e.transform.x, e.transform.y, emitter, dt)
        }
        particles.step(dt) { world[it]?.emitter }
    }

    private inner class SessionApi(private val self: Entity) : ScriptApi {
        override fun entity() = self
        override fun held(action: String) = controls.held(action)
        override fun pressed(action: String) = controls.justPressed(action)
        override fun face(direction: Int) {
            if (direction != 0) self.transform.scaleX = if (direction < 0) -kotlin.math.abs(self.transform.scaleX) else kotlin.math.abs(self.transform.scaleX)
        }
        override fun x() = self.transform.x
        override fun y() = self.transform.y
        override fun setPosition(x: Float, y: Float) {
            bodies()?.teleport(self.id, x, y); self.transform.x = x; self.transform.y = y
        }
        override fun velocityX() = bodies()?.velocityX(self.id) ?: 0f
        override fun velocityY() = bodies()?.velocityY(self.id) ?: 0f
        override fun velocity(vx: Float, vy: Float) { bodies()?.setVelocity(self.id, vx, vy) }
        override fun ray(dx: Float, dy: Float) = bodies()?.raycast(self.id, dx, dy) ?: 0
        override fun grounded(): Boolean {
            val p = physics
            if (p != null) {
                // A short downward probe under the feet is exact for both shapes and tiles.
                return p.raycast(self.id, 0f, -(self.halfHeight() + 8f)) != 0
            }
            return mover?.grounded(self.id) == true
        }
        override fun play(file: String): Boolean = playSound(file)
        override fun name(id: Int) = world[id]?.name.orEmpty()
        override fun destroy(id: Int) {
            val e = world[id] ?: return
            if (e.locked) return
            e.enabled = false; world.reindex(); physics?.rebuild(world.scene)
        }
        override fun scene(name: String) = changeScene(name)
        override fun event(name: String, value: String) { world.events.emit(GameEvent(name, self.id, 0, value)) }
        override fun text(id: Int, value: String) { world[id]?.widget?.text = value.take(200) }
        override fun spawn(name: String, x: Float, y: Float) = spawnPrefab(name, x, y)
        override fun score(id: Int, value: Float) { world[id]?.widget?.value = value.coerceIn(0f, 1f) }
        override fun log(message: String) { report(message.take(300)) }
        override fun save(key: String, value: Any) { host?.save()?.any(key, value) }
        override fun load(key: String): Any? = host?.save()?.any(key)
        override fun erase(key: String) { host?.save()?.remove(key) }
        override fun currentWorld(): World = world
        override fun time() = elapsed
        override fun burst(id: Int, amount: Int): Boolean {
            val e = world[id] ?: return false
            val emitter = e.emitter ?: return false
            particles.burst(id, e.transform.x, e.transform.y, emitter,
                amount.takeIf { it >= 0 } ?: emitter.burst)
            return true
        }
        override fun setPlaying(id: Int, playing: Boolean): Boolean {
            val emitter = world[id]?.emitter ?: return false
            emitter.playing = playing
            return true
        }
        override fun follow(id: Int) { followId = if (world[id] == null) 0 else id }
        override fun shake(amplitude: Float, duration: Float) {
            shakeAmplitude = amplitude.coerceIn(0f, 64f)
            shakeLeft = duration.coerceIn(0f, 10f)
        }
        override fun setTimeScale(scale: Float) { timeScale = scale.coerceIn(0f, 8f) }
    }

    private fun bodies(): Bodies? = physics ?: mover

    /** Read-only velocity for the debugger; the same source scripts use. */
    fun velocityX(id: Int) = (physics ?: mover)?.velocityX(id) ?: 0f
    fun velocityY(id: Int) = (physics ?: mover)?.velocityY(id) ?: 0f

    /** Body data of the live scene is authoritative for debugging. */
    val bodiesNow: Bodies? get() = physics ?: mover

    private fun load(i: Int): World {
        val copy = Codec.read(Scene::class.java, Codec.encode(source.scenes[i]))
        // Prefab definitions are data for scripts, not objects that live in the world. Cache them
        // before resolve() removes them: it mutates this very list.
        cachePrefabs(copy.entities)
        Prefabs.resolve(copy)
        val built = World(copy)
        sceneMap.clear(); copy.entities.forEach { sceneMap[it.id] = it }
        return built
    }

    private var spawnsThisTick = 0

    /**
     * Instantiates a prefab from the running scene. Spawns are queued and applied after the
     * systems have run, so a script never mutates the body list in the middle of a step, and the
     * per-tick budget keeps a looping spawn from allocating without bound.
     */
    private fun spawnPrefab(name: String, x: Float, y: Float): Int {
        if (spawnsThisTick >= Prefabs.LIMIT) {
            report("Spawn budget reached; '$name' was not created")
            return 0
        }
        val definition = prefabs[name.lowercase()] ?: run {
            report("No prefab named '$name'")
            return 0
        }
        spawnsThisTick++
        val prefab = Prefabs.instantiate(world.scene, definition, x, y)
        sceneMap[prefab.id] = prefab
        // The body copy joins the physics world on the next step; scripts see it immediately.
        world.reindex()
        return prefab.id
    }

    /** Definitions are cached per scene load so a spawn does not scan every entity. */
    private val prefabs = HashMap<String, Entity>()

    private fun cachePrefabs(entities: List<Entity>) {
        prefabs.clear()
        for (e in entities) if (Prefabs.isPrefab(e)) prefabs[Prefabs.key(e).lowercase()] = e
    }

    fun playSound(file: String): Boolean {
        val h = host ?: return false
        return h.playSound(file, false, 1f) != 0L
    }

    fun changeScene(name: String) {
        val next = source.scenes.indexOfFirst { it.name == name }
        if (next < 0) report("No scene named $name"); else requested = next
    }

    /** Rebuild systems for the current world and attach scripts referenced by it. */
    private fun prepare() {
        val w = world
        // A new world means a new scene or a restart: stale particles would drift in from the
        // old one. Emitters that ask to be pre-warmed are then filled to a steady state.
        particles.clear()
        for (e in w.scene.entities) {
            val emitter = e.emitter ?: continue
            if (!e.enabled || emitter.prewarm <= 0f) continue
            particles.prewarm(e.id, e.transform.x, e.transform.y, emitter)
        }
        host?.setMix(source.mix)
        for (sound in sounds.values) host?.stopSound(sound)
        sounds.clear(); scripts.clear()
        physics?.close(); physics = null
        boxed = isBox2D()
        mover = if (boxed) null else Mover { self, other, began -> collision(self.id, other.id, began) }.apply {
            gravity = w.scene.gravity * PIXELS_PER_METRE
        }
        physics = if (boxed) PhysicsWorld(w.scene) { self, other, began -> collision(self.id, other.id, began) } else null
        for (e in w.scene.entities) {
            if (e.script.isEmpty() || !e.enabled) continue
            val text = host?.asset(e.script) ?: continue
            scripts.attach(e, e.script, text)
        }
        for (e in w.scene.entities) {
            val sound = e.sound ?: continue
            if (sound.file.isEmpty() || !sound.autoPlay) continue
            if (sound.bus == Bus.MUSIC) {
                val h = host ?: continue
                if (h.playMusic(sound.file, sound.loop, sound.volume, sound.fadeIn)) sounds[e.id] = 1L
                continue
            }
            val id = host?.playSound(sound.file, sound.loop, sound.volume) ?: 0L
            if (id != 0L) sounds[e.id] = id
        }
    }

    init {
        world = load(start)
        prepare()
    }

    private fun isBox2D() = world.scene.entities.any { it.enabled && it.body?.motion == Motion.DYNAMIC && it.joint != null }

    private fun collision(id: Int, other: Int, began: Boolean) {
        if (id == other) return
        scripts.collision(id, other, began)
        world.events.emit(GameEvent("collision", id, other, began.toString()))
    }

    override fun update(dt: Float) {
        // Slow motion and hit-stop scale every system, not just the scripts.
        val scaled = dt * timeScale.coerceIn(0f, 8f)
        elapsed += scaled
        if (shakeLeft > 0f) shakeLeft = (shakeLeft - dt).coerceAtLeast(0f)
        if (shakeLeft == 0f) shakeAmplitude = 0f
        advance(scaled)
    }

    /** The simulation step itself, already scaled by [timeScale]. */
    private fun advance(dt: Float) {
        requested?.let {
            world = load(it); index = it; controls.reset(); requested = null
            prepare()
        }
        spawnsThisTick = 0
        val m = mover
        if (m != null) m.step(world, dt)
        val p = physics
        if (p != null) {
            p.step(dt); p.syncTo(world.scene.entities)
            sceneMap.clear(); world.scene.entities.forEach { sceneMap[it.id] = it }
            p.dispatch(sceneMap)
        }
        val list = world.drawOrder
        for (i in list.indices) {
            val e = list[i]
            if (e.enabled && e.script.isNotEmpty()) scripts.update(e.id, dt)
        }
        for (e in world.scene.entities) {
            val a = e.animation ?: continue
            if (!e.enabled) continue
            if (a.playing) a.elapsed += dt
            val clip = a.clip ?: continue
            // Keyframes and sprite frames share one clock; a keyed clip wraps on its duration.
            if (clip.keys.isNotEmpty()) {
                val span = Tween.duration(clip)
                if (a.elapsed >= span) {
                    a.elapsed -= span * floor(a.elapsed / span)
                    if (!clip.loop) a.playing = false
                }
            }
            val count = clip.frames.size
            if (count == 0) continue
            if (!a.playing && !clip.loop) continue
            val step = 1f / clip.fps
            while (a.elapsed >= step) {
                a.elapsed -= step
                a.frame++
                if (a.frame >= count) {
                    if (clip.loop) a.frame = 0 else { a.frame = count - 1; a.playing = false }
                }
                val event = clip.frames[a.frame].event
                if (event.isNotEmpty()) {
                    scripts.event(e.id, event)
                    world.events.emit(GameEvent("animation", e.id, 0, event))
                }
            }
        }
        emit(dt)
        controls.finishTick()
    }


}
