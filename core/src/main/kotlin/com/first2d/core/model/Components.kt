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

    /**
     * Sprite-sheet animation. The renderer draws frame `index` of a
     * `columns` x `rows` sheet; the world advances [fps] frames per second.
     * [pingPong] reverses at the ends, [loop] restarts, otherwise the last
     * frame holds.
     */
    data class Animator(
        val frameCount: Int = 4,
        val columns: Int = 4,
        val rows: Int = 1,
        val fps: Float = 10f,
        val loop: Boolean = true,
        val pingPong: Boolean = false,
        val playing: Boolean = true,
    ) : Component {
        override val type: String get() = TYPE

        /** Frame shown at [seconds] of playback, clamped into the sheet. */
        fun frameAt(seconds: Float): Int {
            val count = frameCount.coerceIn(1, columns.coerceAtLeast(1) * rows.coerceAtLeast(1))
            if (!playing) return 0
            val raw = (seconds * fps.coerceAtLeast(0.01f)).toInt()
            if (count <= 1) return 0
            if (pingPong) {
                val period = (count - 1) * 2
                val p = Math.floorMod(raw, period)
                return if (p < count) p else period - p
            }
            return if (loop) Math.floorMod(raw, count) else raw.coerceAtMost(count - 1)
        }

        companion object {
            const val TYPE = "animator"
        }
    }

    /**
     * Walking or flying enemy. Walkers fall with gravity, patrol
     * [patrolWidth] world units and turn around at walls or the patrol edge.
     * The player defeats a [stompable] enemy by landing on it, otherwise
     * touching it deals [damage].
     */
    data class Enemy(
        val speed: Float = 130f,
        val patrolWidth: Float = 260f,
        val flying: Boolean = false,
        val patrolHeight: Float = 90f,
        val stompable: Boolean = true,
        val damage: Int = 1,
        val gravityScale: Float = 1f,
    ) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "enemy"
        }
    }

    /** Spikes, lava, saws: overlapping this object hurts the player. */
    data class Hazard(val damage: Int = 1) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "hazard"
        }
    }

    /** Sets the respawn point when the player touches it (once per run). */
    data class Checkpoint(val label: String = "Checkpoint") : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "checkpoint"
        }
    }

    /**
     * Kinematic mover: the object slides from its start position to
     * (start + dx, start + dy) and back. A solid mover carries the player
     * standing on it, which is how lifts and moving platforms work.
     */
    data class Mover(
        val dx: Float = 0f,
        val dy: Float = -320f,
        val durationSeconds: Float = 2.4f,
        val pauseSeconds: Float = 0.4f,
        val startOffset: Float = 0f,
    ) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "mover"
        }
    }

    /** A rule in the visual logic component. */
    data class LogicRule(
        val trigger: String = TRIGGER_START,
        val action: String = ACTION_TOGGLE,
        val targetObjectId: String? = null,
        /** Used by [TRIGGER_COINS]: coins needed before the rule fires. */
        val threshold: Int = 1,
    ) {
        companion object {
            const val TRIGGER_START = "start"
            const val TRIGGER_COINS = "coins"
            const val TRIGGER_COINS_LABEL = "Coins collected"
            const val TRIGGER_ALL_COINS = "allCoins"
            const val TRIGGER_CHECKPOINT = "checkpoint"
            const val TRIGGER_GOAL = "goal"
            const val ACTION_ENABLE = "enable"
            const val ACTION_DISABLE = "disable"
            const val ACTION_TOGGLE = "toggle"

            val TRIGGERS = listOf(
                TRIGGER_START, TRIGGER_COINS, TRIGGER_ALL_COINS, TRIGGER_CHECKPOINT, TRIGGER_GOAL,
            )
            val ACTIONS = listOf(ACTION_ENABLE, ACTION_DISABLE, ACTION_TOGGLE)

            /** Human-readable label for the inspector. */
            fun triggerLabel(trigger: String): String = when (trigger) {
                TRIGGER_START -> "Level starts"
                TRIGGER_COINS -> "Coins collected"
                TRIGGER_ALL_COINS -> "All coins collected"
                TRIGGER_CHECKPOINT -> "Checkpoint reached"
                TRIGGER_GOAL -> "Goal reached"
                else -> trigger
            }

            fun actionLabel(action: String): String = when (action) {
                ACTION_ENABLE -> "Enable object"
                ACTION_DISABLE -> "Disable object"
                ACTION_TOGGLE -> "Toggle object"
                else -> action
            }
        }
    }

    /**
     * Visual scripting: a list of event/action rules. Triggers fire once per
     * run; actions enable, disable or toggle another object (a gate, door or
     * hidden pickup). This is deliberately declarative so projects stay
     * readable and the runtime can evaluate rules deterministically.
     */
    data class Logic(val rules: List<LogicRule> = emptyList()) : Component {
        override val type: String get() = TYPE

        companion object {
            const val TYPE = "logic"
        }
    }

    companion object {
        val TYPES: List<String> = listOf(
            SpriteRenderer.TYPE,
            BoxCollider.TYPE,
            PlatformerController.TYPE,
            Collectible.TYPE,
            Goal.TYPE,
            Animator.TYPE,
            Enemy.TYPE,
            Hazard.TYPE,
            Checkpoint.TYPE,
            Mover.TYPE,
            Logic.TYPE,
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

fun GameObject.animator(): Component.Animator? =
    components.filterIsInstance<Component.Animator>().firstOrNull()

fun GameObject.enemy(): Component.Enemy? =
    components.filterIsInstance<Component.Enemy>().firstOrNull()

fun GameObject.hazard(): Component.Hazard? =
    components.filterIsInstance<Component.Hazard>().firstOrNull()

fun GameObject.checkpoint(): Component.Checkpoint? =
    components.filterIsInstance<Component.Checkpoint>().firstOrNull()

fun GameObject.mover(): Component.Mover? =
    components.filterIsInstance<Component.Mover>().firstOrNull()

fun GameObject.logic(): Component.Logic? =
    components.filterIsInstance<Component.Logic>().firstOrNull()

/** Replaces the first component of the same runtime class and keeps list order. */
fun List<Component>.replacing(component: Component): List<Component> {
    val index = indexOfFirst { it.javaClass == component.javaClass }
    return if (index == -1) this + component else toMutableList().also { it[index] = component }
}

fun List<Component>.without(type: String): List<Component> = filterNot { it.type == type }
