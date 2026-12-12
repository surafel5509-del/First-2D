package com.first2d.core.model

/**
 * Components are the unit of reusable behaviour in First2D.
 *
 * Objects are plain containers with a [Transform2D]; everything that makes them
 * interesting (how they look, whether they collide, how the player moves) lives
 * in a component. Painters, physics and the future visual-script system all read
 * the same component list, which is what keeps editor play and engine runtime
 * behaviour identical.
 */
sealed interface Component {
    val type: String

    /**
     * Draws the object. A missing [assetId] falls back to a solid color rectangle,
     * so an object is always visible even before art is imported.
     */
    data class SpriteRenderer(
        val assetId: String? = null,
        val color: String = "#FF8A3D",
        val alpha: Float = 1f,
        val flipX: Boolean = false,
        val flipY: Boolean = false,
        /** Tile the image across the transform rectangle instead of stretching. */
        val tile: Boolean = false,
        /** < 1 moves slower than the camera for depth, 1 is in the world plane. */
        val parallax: Float = 1f,
        val rounded: Boolean = false,
        val label: String? = null,
    ) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "sprite"
        }
    }

    /**
     * Axis-aligned box collider. Solid boxes block movement; [trigger] boxes are
     * overlap sensors (coins, goals) and never push the player.
     */
    data class BoxCollider(
        val solid: Boolean = true,
        val trigger: String? = null,
        val friction: Float = 0.9f,
    ) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "collider"
        }
    }

    /** Turns an object into the player-controlled character. */
    data class PlatformerController(
        val moveSpeed: Float = 420f,
        val acceleration: Float = 3200f,
        val jumpSpeed: Float = 1180f,
        val gravityScale: Float = 1f,
        val coyoteTime: Float = 0.1f,
        val jumpBuffer: Float = 0.12f,
        val jumpCutMultiplier: Float = 0.45f,
    ) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "platformer"
        }
    }

    /** Collectible pickup. Plays a small pop and adds [points] to the score. */
    data class Collectible(val points: Int = 1, val bob: Boolean = true) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "collectible"
        }
    }

    /** Level exit. Ends the run, or transitions to [nextSceneId] when set. */
    data class Goal(val nextSceneId: String? = null) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "goal"
        }
    }

    companion object {
        val TYPES: List<String> = listOf(
            SpriteRenderer.TYPE,
            BoxCollider.TYPE,
            PlatformerController.TYPE,
            Collectible.TYPE,
            Goal.TYPE,
        )
    }
}

/** Convenience lookups used across the engine and the editor inspector. */
fun GameObject.spriteRenderer(): Component.SpriteRenderer? =
    components.filterIsInstance<Component.SpriteRenderer>().firstOrNull()

fun GameObject.collider(): Component.BoxCollider? =
    components.filterIsInstance<Component.BoxCollider>().firstOrNull()

fun GameObject.platformer(): Component.PlatformerController? =
    components.filterIsInstance<Component.PlatformerController>().firstOrNull()

fun GameObject.collectible(): Component.Collectible? =
    components.filterIsInstance<Component.Collectible>().firstOrNull()

fun GameObject.goal(): Component.Goal? =
    components.filterIsInstance<Component.Goal>().firstOrNull()

/** Replaces the first component of the same runtime class and keeps list order. */
fun List<Component>.replacing(component: Component): List<Component> {
    val index = indexOfFirst { it.javaClass == component.javaClass }
    return if (index == -1) this + component else toMutableList().also { it[index] = component }
}

fun List<Component>.without(type: String): List<Component> = filterNot { it.type == type }
