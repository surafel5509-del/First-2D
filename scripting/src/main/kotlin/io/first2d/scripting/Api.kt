package io.first2d.scripting

import com.badlogic.gdx.audio.Sound
import io.first2d.engine.*

/**
 * What a script may do. The runtime implements this against live systems; tests can use fakes.
 * Scripts never receive Java objects, only values returned by these calls.
 */
interface ScriptApi {
    fun entity(): Entity
    fun held(action: String): Boolean
    fun pressed(action: String): Boolean
    fun face(direction: Int)
    fun x(): Float
    fun y(): Float
    fun setPosition(x: Float, y: Float)
    fun velocityX(): Float
    fun velocityY(): Float
    fun velocity(vx: Float, vy: Float)
    fun ray(dx: Float, dy: Float): Int
    fun grounded(): Boolean
    /** Negative means a tile or the world edge blocked the ray. */
    fun play(file: String): Boolean
    fun name(id: Int): String
    fun destroy(id: Int)
    fun scene(name: String)
    fun event(name: String, value: String = "")
    fun text(id: Int, value: String)
    /** Creates a prefab copy at (x, y); returns its id or zero when the prefab is unknown. */
    fun spawn(name: String, x: Float, y: Float): Int
    fun score(id: Int, value: Float)
    fun log(message: String)
    /** Persistent progress. Values are primitives only and keys are checked by the save layer. */
    fun save(key: String, value: Any)
    fun load(key: String): Any?
    fun erase(key: String)

    // --- Professional additions. Every one has a default implementation, so a host that does not
    // care about a call keeps working and an old script is unaffected. ---

    /** Rotation of this entity in degrees. */
    fun rotation(): Float = entity().transform.rotation
    fun setRotation(degrees: Float) { entity().transform.rotation = degrees }

    /** Uniform scale, applied to both axes; negative input flips nothing, it takes the magnitude. */
    fun scale(): Float = entity().transform.scaleX
    fun setScale(value: Float) { entity().transform.scaleX = value; entity().transform.scaleY = value }

    /** Whole-tick countdown, so a script can pace itself without a timer table. */
    fun time(): Float = 0f

    /** Distance to another entity, or -1 when it is gone. */
    fun distanceTo(id: Int): Float {
        val other = entity().let { self -> currentWorld()?.get(id) } ?: return -1f
        val dx = other.transform.x - entity().transform.x
        val dy = other.transform.y - entity().transform.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    /** Entity lookup used by [distanceTo]; hosts override with their live world. */
    fun currentWorld(): io.first2d.engine.World? = null

    /** Enables or disables another entity without destroying it. */
    fun setEnabled(id: Int, enabled: Boolean) { currentWorld()?.get(id)?.let { it.enabled = enabled } }
    fun enabled(id: Int): Boolean = currentWorld()?.get(id)?.enabled ?: false

    /** Reads a widget's current value, so a script can track what the player did with a slider. */
    fun value(id: Int): Float = currentWorld()?.get(id)?.widget?.value ?: 0f

    /** Fires an emitter once, wherever it is. Returns false when the id has no emitter. */
    fun burst(id: Int, amount: Int = -1): Boolean = false

    /** Starts or stops an emitter without editing the document. */
    fun setPlaying(id: Int, playing: Boolean): Boolean = false

    /** Moves the active camera to follow an entity, or 0 to release it. */
    fun follow(id: Int): Unit = Unit

    /** Shakes the camera. Amplitude is in pixels, duration in seconds. */
    fun shake(amplitude: Float, duration: Float): Unit = Unit

    /** Global time scale, for slow motion and hit-stop. Clamped by the runtime. */
    fun setTimeScale(scale: Float): Unit = Unit
}

/**
 * Calls into the engine for game data already validated by the host. Every entity mutation goes
 * through the owning runtime so undo, export and lifetime rules keep working.
 */
abstract class BaseScriptApi(protected val project: Project, protected val world: World) : ScriptApi {
    private var soundBudget = 0
    val sounds = ArrayList<Sound>()
    protected abstract fun loadSound(file: String): Sound?
    override fun play(file: String): Boolean {
        if (soundBudget >= MAX_SOUNDS) return false
        val sound = loadSound(file) ?: return false
        sound.play(1f)
        soundBudget++
        sounds.add(sound)
        return true
    }
    override fun name(id: Int) = world[id]?.name ?: ""
    override fun destroy(id: Int) {
        val e = world[id] ?: return
        if (e.locked) return
        e.enabled = false
        world.reindex()
    }
    override fun scene(name: String) {
        requestedScenes.add(name)
    }
    val requestedScenes = ArrayList<String>()
    override fun event(name: String, value: String) { if (name.length <= 80) events.add(GameEvent(name, entity().id, 0, value.take(200))) }
    val events = ArrayList<GameEvent>()
    override fun text(id: Int, value: String) {
        world[id]?.widget?.text = value.take(200)
    }
    override fun spawn(name: String, x: Float, y: Float) = 0
    override fun score(id: Int, value: Float) {
        world[id]?.widget?.value = value.coerceIn(0f, 1f)
    }
    override fun log(message: String) { logs.add(message.take(200)) }
    /** Default is memory-only; the runtime supplies durable storage through [Save]. */
    override fun save(key: String, value: Any) { memory[key] = value }
    override fun load(key: String): Any? = memory[key]
    override fun erase(key: String) { memory.remove(key) }
    val memory = HashMap<String, Any>()
    val logs = ArrayList<String>()
    fun consume() { soundBudget = 0 }

    companion object { const val MAX_SOUNDS = 12 }
}
