package io.first2d.engine

/** Subscription changes made during emission affect the next event. Dispatch does not allocate. */
class Signal<T> {
    private var listeners = listOf<(T) -> Unit>()
    fun listen(listener: (T) -> Unit): AutoCloseable {
        listeners = listeners + listener
        return AutoCloseable { listeners = listeners.filterNot { it === listener } }
    }
    fun emit(event: T) {
        val current = listeners
        for (i in current.indices) current[i](event)
    }
}

data class GameEvent(val name: String, val source: Int = 0, val target: Int = 0, val value: String = "")

/** Only rebuild indices after a structural edit or a change to layer/z. */
class World(val scene: Scene) {
    private val index = HashMap<Int, Entity>()
    private val ordered = ArrayList<Entity>()
    val drawOrder: List<Entity> get() = ordered
    val events = Signal<GameEvent>()
    var revision = 0
        private set

    init { reindex() }

    operator fun get(id: Int): Entity? = index[id]

    fun reindex() {
        index.clear()
        ordered.clear()
        for (entity in scene.entities) {
            require(entity.id in 1..1_000_000_000 && index.put(entity.id, entity) == null) {
                "Invalid or duplicate ID ${entity.id} in ${scene.name}"
            }
            if (entity.enabled) ordered.add(entity)
        }
        ordered.sortWith(ORDER)
        revision++
    }

    fun camera(): Entity? = scene.entities.firstOrNull { it.enabled && it.camera?.active == true }

    companion object {
        private val ORDER = compareBy<Entity>({ it.transform.layer }, { it.transform.z }, { it.id })
    }
}

fun interface GameSystem { fun update(dt: Float) }

class Controls {
    private val down = HashSet<String>()
    private val pressed = HashSet<String>()
    var x = 0f
    var y = 0f
    fun set(action: String, active: Boolean) {
        if (active) {
            if (down.add(action)) pressed.add(action)
        } else down.remove(action)
    }
    fun held(action: String) = action in down
    fun justPressed(action: String) = action in pressed
    fun finishTick() = pressed.clear()
    fun reset() { down.clear(); pressed.clear() }
}
