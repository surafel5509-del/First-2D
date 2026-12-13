package dev.first2d.engine.input

enum class Button { LEFT, RIGHT, JUMP, UP, DOWN, FIRE }

/** Separate keyboard and touch sources so releasing one doesn't cancel the other. */
class GameInput {
    private val keys = mutableSetOf<Button>()
    private val touches = IntArray(Button.entries.size)
    private var jumpQueued = false
    fun clear() { keys.clear(); touches.fill(0); jumpQueued = false }
    fun key(button: Button, down: Boolean) {
        if (down) {
            if (keys.add(button) && button == Button.JUMP) jumpQueued = true
        } else keys.remove(button)
    }
    fun touch(button: Button, down: Boolean) {
        val i = button.ordinal
        if (down && button == Button.JUMP) jumpQueued = true
        touches[i] = (touches[i] + if (down) 1 else -1).coerceAtLeast(0)
    }
    fun held(button: Button) = button in keys || touches[button.ordinal] > 0
    val axis get() = (if (held(Button.RIGHT)) 1 else 0) - (if (held(Button.LEFT)) 1 else 0)
    val vertical get() = (if (held(Button.DOWN)) 1 else 0) - (if (held(Button.UP)) 1 else 0)
    fun takeJump(): Boolean = jumpQueued.also { jumpQueued = false }
}
