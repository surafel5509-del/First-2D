package io.first2d.runtime

import io.first2d.engine.*
import io.first2d.project.Codec

/**
 * Templates a script can instantiate at run time. A prefab is a real entity stored in the project,
 * so a designer authors it in the Studio (give it the name `Prefab:Bullet`) and a script spawns
 * copies with `spawn("Prefab:Bullet", x, y)`.
 *
 * A prefab is never part of the running scene: [resolve] removes it from the world so its own
 * script, body and sprite never run, and every spawn is a deep copy with a fresh id. Instantiation
 * is bounded per tick so a runaway script cannot allocate without limit.
 */
object Prefabs {
    const val PREFIX = "Prefab:"
    const val LIMIT = 256

    fun isPrefab(e: Entity) = e.name.startsWith(PREFIX, ignoreCase = true)

    /** Prefab name as scripts address it: the entity name without the marker. */
    fun key(e: Entity) = e.name.removePrefix(PREFIX).removePrefix(PREFIX.lowercase())

    fun find(scene: Scene, name: String): Entity? = scene.entities.firstOrNull {
        isPrefab(it) && key(it).equals(name, ignoreCase = true)
    }

    /**
     * Removes prefab definitions from a run-time scene and reports the keys that are available.
     * The caller keeps the authored document untouched; only the play copy is edited.
     */
    fun resolve(scene: Scene): List<String> {
        val keys = scene.entities.filter(::isPrefab).map(::key)
        scene.entities.removeAll { isPrefab(it) }
        return keys
    }

    /**
     * Instantiate [prefab] into [scene] at (x, y). The copy is independent: no shared component
     * objects, a new positive id that cannot collide, and the prefab flag removed.
     */
    fun instantiate(scene: Scene, prefab: Entity, x: Float = prefab.transform.x, y: Float = prefab.transform.y): Entity {
        val copy = Codec.read(Entity::class.java, Codec.encode(prefab))
        copy.id = scene.nextId()
        copy.name = prefab.name.removePrefix(PREFIX).ifBlank { "Spawned" }
        copy.transform.x = x
        copy.transform.y = y
        // A prefab may carry a script; the copy keeps it, the definition never runs.
        scene.entities.add(copy)
        return copy
    }
}
