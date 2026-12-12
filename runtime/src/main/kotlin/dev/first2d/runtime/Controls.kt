package dev.first2d.runtime

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import kotlin.math.hypot

/** Logical targets are also exposed to Android accessibility services. */
data class Action(val label: String, val bounds: Box)

class Scroll {
    var offset = 0f
        private set
    var limit = 0f
        set(value) { field = value.coerceAtLeast(0f); move(0f) }
    fun move(amount: Float) { offset = (offset + amount).coerceIn(0f, limit) }
    fun reset() { offset = 0f }
}

enum class Drag { MOVE, DROP, CANCEL }
typealias DragHandler = (origin: Point, current: Point, phase: Drag) -> Unit

/** Rebuilt with each frame; pointer capture keeps a drag alive across redraws and outside its hit box. */
class Controls {
    private data class Target(
        val action: Action, val scroll: Scroll?, val drag: DragHandler?, val hold: ((Boolean) -> Unit)?, val tap: (Point) -> Unit,
    )
    private data class Press(val target: Target, val at: Point, var point: Point = at, var moved: Boolean = false)
    private val targets = mutableListOf<Target>()
    private val pressed = mutableMapOf<Int, Press>()
    var clip: Box? = null
    var scroll: Scroll? = null
    var hover: Point? = null
    val actions get() = targets.map { it.action }.filter { it.label.isNotEmpty() }

    fun clear() { targets.clear() }
    fun hit(area: Box, label: String = "", drag: DragHandler? = null, hold: ((Boolean) -> Unit)? = null,
            tap: (Point) -> Unit = {}) {
        val visible = clip?.intersect(area) ?: area
        if (visible.w > 0 && visible.h > 0) targets += Target(Action(label, visible), scroll, drag, hold, tap)
    }

    fun pressed(area: Box) = pressed.values.any { it.target.action.bounds == area && !it.moved }
    private fun target(p: Point) = targets.lastOrNull { p in it.action.bounds }
    fun down(id: Int, p: Point) {
        val target = target(p) ?: return
        pressed[id] = Press(target, p)
        target.hold?.invoke(true)
    }
    fun move(id: Int, p: Point) {
        val press = pressed[id] ?: return
        if (hypot(p.x - press.at.x, p.y - press.at.y) > 4f) press.moved = true
        if (press.moved) {
            val drag = press.target.drag
            if (drag != null) drag(press.at, p, Drag.MOVE)
            else press.target.scroll?.move(press.point.y - p.y)
        }
        press.point = p
    }
    fun up(id: Int, p: Point, cancel: Boolean = false) {
        val press = pressed.remove(id) ?: return
        val target = press.target
        target.hold?.invoke(false)
        if (press.moved) target.drag?.invoke(press.at, p, if (cancel) Drag.CANCEL else Drag.DROP)
        else if (!cancel && p in target.action.bounds) target.tap(p)
    }
    fun cancel() = pressed.toMap().forEach { (id, press) -> up(id, press.point, true) }
    fun wheel(p: Point, amount: Float) = target(p)?.scroll?.move(amount)
}
