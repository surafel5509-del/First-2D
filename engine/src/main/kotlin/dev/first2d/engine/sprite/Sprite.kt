package dev.first2d.engine.sprite

import dev.first2d.engine.animation.SpriteAnimation

/** A key is either a built-in sprite name or the ID of a project-local image. */
data class Sprite(val key: String, val opacity: Float = 1f, val animation: SpriteAnimation? = null) {
    init { require(opacity in 0f..1f) }
}
