package dev.first2d.projects

import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.GameObject
import java.util.UUID

/** The stored recipe is independent of every instance, so deleting the first instance is safe. */
data class Prefab(val name: String, val prototype: GameObject, val id: String = UUID.randomUUID().toString()) {
    init {
        checkedId(id)
        require(name.isNotBlank() && name.length <= NAME_LIMIT) { "Enter a prefab name." }
        require(prototype.prefabId == null) { "A prefab cannot refer to another prefab." }
    }
    fun place(at: Point, label: String) = prototype.copy(
        name = label, id = UUID.randomUUID().toString(), prefabId = id, visible = true,
        transform = prototype.transform.copy(x = at.x, y = at.y),
    )

    /** Placement, hierarchy, visibility, name and identity are local to an instance. */
    fun synchronize(instance: GameObject) = instance.copy(
        role = prototype.role, sprite = prototype.sprite, components = prototype.components,
        transform = prototype.transform.copy(x = instance.transform.x, y = instance.transform.y),
    )
}
