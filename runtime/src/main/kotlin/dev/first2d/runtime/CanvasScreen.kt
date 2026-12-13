package dev.first2d.runtime

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.core.Point
import dev.first2d.engine.input.Button
import dev.first2d.engine.render.Surface
import kotlin.math.min

abstract class CanvasScreen(private val redraw: (Long) -> Unit) {
    protected val controls = Controls()
    protected var scale = 1f
        private set
    abstract val game: Game?
    abstract fun back(): Boolean
    protected abstract fun draw(ui: Ui)
    open fun zoom(x: Float, y: Float, factor: Float) = false

    /** Host passes density-independent dimensions. Also scale down for very small multi-window surfaces. */
    fun render(surface: Surface, width: Float, height: Float) {
        if (width <= 0 || height <= 0) return
        val preferred = min(width / 1120f, height / 630f).coerceIn(.78f, 1.35f)
        scale = minOf(preferred, width / 756f, height / 390f)
        val ui = Ui(surface, Box(0f, 0f, width / scale, height / scale), controls)
        controls.clear()
        surface.save()
        surface.scale(scale)
        surface.rect(ui.screen, Theme.bg)
        draw(ui)
        surface.restore()
    }

    val actions: List<Action> get() = controls.actions.map { (label, area) ->
        Action(label, Box(area.x * scale, area.y * scale, area.w * scale, area.h * scale))
    }
    fun down(id: Int, x: Float, y: Float) { controls.down(id, Point(x / scale, y / scale)); redraw(0) }
    fun move(id: Int, x: Float, y: Float) { controls.move(id, Point(x / scale, y / scale)); redraw(0) }
    fun up(id: Int, x: Float, y: Float) { controls.up(id, Point(x / scale, y / scale)); redraw(0) }
    fun cancel() { controls.cancel(); redraw(0) }
    fun hover(x: Float, y: Float) { controls.hover = Point(x / scale, y / scale); redraw(0) }
    open val running get() = game?.status == Game.Status.RUNNING
    fun frame(nanos: Long) { game?.frame(nanos) }
    open fun pause() { controls.cancel(); game?.pause(); redraw(0) }
    fun key(key: String, down: Boolean): Boolean {
        val game = game ?: return false
        when (key) {
            "left", "right", "jump", "down", "up", "fire" -> if (running) {
                val button = if (key == "up" && !game.scene.world.topDown) Button.JUMP else Button.valueOf(key.uppercase())
                game.input.key(button, down)
            }
            "pause" -> if (down) { if (running) pause() else game.resume() }
            "restart" -> if (down) game.restart()
            else -> return false
        }
        redraw(0)
        return true
    }
    fun wheel(x: Float, y: Float, amount: Float) {
        if (zoom(x, y, if (amount < 0) 1.15f else .87f)) return
        controls.wheel(Point(x / scale, y / scale), amount / scale)
        redraw(0)
    }
}
