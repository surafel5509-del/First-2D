package dev.first2d.projects

import dev.first2d.engine.animation.*
import dev.first2d.engine.scene.Role
import dev.first2d.engine.sprite.Sprite

/** Keys stored in the file format stay stable even if a user renames an image or object. */
data class SpriteItem(val key: String, val title: String, val width: Float, val height: Float, val role: Role = Role.DECOR)

val terrainSprites = linkedMapOf(
    "sod" to "Meadow", "loam" to "Soil", "basalt" to "Basalt", "brick" to "Brick",
    "slate" to "Slate", "circuit" to "Circuit", "plank" to "Timber", "lagoon" to "Water", "flowers" to "Flowers",
)

val includedSprites = listOf(
    SpriteItem("pilot", "Player", 64f, 64f, Role.PLAYER),
    SpriteItem("grass", "Platform", 192f, 48f, Role.SOLID),
    SpriteItem("gem", "Gem", 32f, 32f, Role.PICKUP),
    SpriteItem("flag", "Exit", 64f, 80f, Role.GOAL),
    SpriteItem("bush", "Bush", 80f, 60f),
    SpriteItem("metal", "Neon ledge", 192f, 48f, Role.SOLID),
    SpriteItem("cloud", "Cloud", 192f, 48f, Role.SOLID),
    SpriteItem("brick", "Wall", 64f, 64f, Role.BLOCK),
    SpriteItem("slime", "Hazard", 60f, 40f, Role.HAZARD),
    SpriteItem("beacon", "Checkpoint", 40f, 75f, Role.BEACON),
    SpriteItem("spring", "Spring", 60f, 40f, Role.SPRING),
)

val pilot = Sprite("pilot_frames", animation = SpriteAnimation(4, 2, listOf(
    Clip(Motion.IDLE, listOf(0, 0, 1, 1, 0, 0, 1, 2), 5),
    Clip(Motion.RUN, listOf(3, 4, 5, 4), 12),
    Clip(Motion.JUMP, listOf(6, 7), 5),
), Motion.IDLE))

fun Project.spritePath(key: String): String? = when {
    key in terrainSprites -> "sprites/$key.png"
    key in setOf("tank_blue", "tank_red", "tank_shell", "tank_base") -> "sprites/$key.png"
    key == pilot.key -> "sprites/pilot_frames.png"
    includedSprites.any { it.key == key } -> "sprites/$key.png"
    images.any { it.id == key } -> "projects/$id/images/$key.png"
    else -> null
}
