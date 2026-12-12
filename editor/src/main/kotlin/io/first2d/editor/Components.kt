package io.first2d.editor

import io.first2d.engine.*

/**
 * A component type the inspector knows how to add. Registration is data, so a plugin can add a
 * component without editing the inspector, and the built-in set is one more contribution rather
 * than a hard-coded if-chain. [present] decides whether the entity already has it; [add] creates
 * the component inside the caller's transaction.
 */
class ComponentType(
    val title: String,
    val icon: String,
    val order: Int = 0,
    val present: (Entity) -> Boolean,
    val add: (Entity) -> Unit
)

/**
 * The registry every inspector consults. Built-ins are installed once; [register] rejects a
 * duplicate title so two plugins cannot silently shadow each other, and the list is ordered so the
 * Add Component menu is stable across sessions.
 */
class ComponentRegistry {
    private val entries = ArrayList<ComponentType>()
    val all: List<ComponentType> get() = entries

    fun register(type: ComponentType): ComponentRegistry {
        require(entries.none { it.title.equals(type.title, ignoreCase = true) }) {
            "Component '${type.title}' is already registered"
        }
        entries.add(type)
        entries.sortWith(compareBy({ it.order }, { it.title }))
        return this
    }

    /** Components [e] does not have yet, in menu order. */
    fun missing(e: Entity) = entries.filterNot { it.present(e) }
}

object Components {
    private val builtIn = ComponentRegistry().apply {
        register(ComponentType("Sprite Renderer", "image", 0, { it.sprite != null }) { it.sprite = Sprite() })
        register(ComponentType("Rigid body", "box", 1, { it.body != null }) { e ->
            e.body = RigidBody().apply { e.sprite?.let { width = it.width; height = it.height } }
        })
        register(ComponentType("Camera", "camera", 2, { it.camera != null }) { it.camera = Camera() })
        register(ComponentType("Animation", "film", 3, { it.animation != null }) { it.animation = Animator() })
        register(ComponentType("Tile layer", "grid-3x3", 4, { it.tiles != null }) { it.tiles = TileLayer() })
        register(ComponentType("Particle emitter", "sparkles", 5, { it.emitter != null }) { it.emitter = Emitter() })
        register(ComponentType("Light", "lightbulb", 6, { it.light != null }) { it.light = Light() })
        register(ComponentType("Audio source", "volume-2", 7, { it.sound != null }) { it.sound = AudioSource() })
        register(ComponentType("UI element", "type", 8, { it.widget != null }) { it.widget = Widget() })
    }

    /** The editor-wide registry; the Studio may install extra types at start-up. */
    val registry: ComponentRegistry = builtIn
}
