package dev.first2d.editor.scene

import dev.first2d.editor.Preferences
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.Camera2D
import dev.first2d.engine.scene.*
import dev.first2d.runtime.Drag
import kotlin.math.*

internal enum class Tool(val title: String, val icon: String) {
    MOVE("Move", "move"), ROTATE("Rotate", "rotate-cw"), SCALE("Scale", "scaling"), PAN("Pan", "hand")
}

internal class Viewport(private val session: EditSession, private val prefs: Preferences) {
    val camera = Camera2D()
    var tool = Tool.MOVE
    var preview: GameObject? = null
        private set
    private var panningFrom: Point? = null
    private var gesture = Tool.MOVE

    private fun onHandle(point: Point, obj: GameObject): Boolean {
        val t = obj.transform
        val screen = camera.screen(t.bounds).inset(-3f)
        val delta = point - screen.center
        val angle = Math.toRadians(-t.rotation.toDouble())
        val x = delta.x * cos(angle) - delta.y * sin(angle)
        val y = delta.y * cos(angle) + delta.x * sin(angle)
        return abs(abs(x) - screen.w / 2) <= 6 && abs(abs(y) - screen.h / 2) <= 6
    }
    private fun pick(screen: Point) = session.scene.pick(camera.world(screen), 4f / camera.scale)

    fun tap(screen: Point) {
        if (tool != Tool.PAN) session.select(pick(screen)?.id)
    }
    fun drag(start: Point, end: Point, phase: Drag) {
        if (phase == Drag.CANCEL) { preview = null; panningFrom = null; return }
        if (panningFrom == null && preview == null) {
            gesture = if (tool == Tool.MOVE && session.selected?.let { it.visible && onHandle(start, it) } == true)
                Tool.SCALE else tool
            val obj = when (gesture) {
                Tool.MOVE -> pick(start)
                Tool.ROTATE, Tool.SCALE -> session.selected ?: pick(start)
                Tool.PAN -> null
            }
            if (obj == null) panningFrom = camera.focus else session.select(obj.id)
        }
        val pan = panningFrom
        if (pan != null) {
            camera.centerOn(pan - (end - start) * (1f / camera.scale))
            if (phase == Drag.DROP) panningFrom = null
            return
        }
        val obj = session.selected ?: return
        val t = obj.transform
        val delta = (end - start) * (1f / camera.scale)
        val center = camera.screen(Point(t.x, t.y))
        val first = start - center
        val last = end - center
        val distance = hypot(first.x, first.y)
        val updated = when (gesture) {
            Tool.MOVE -> t.copy(x = snap(t.x + delta.x).coerceIn(0f, session.scene.world.bounds.w),
                y = snap(t.y + delta.y).coerceIn(0f, session.scene.world.bounds.h))
            Tool.ROTATE -> {
                val radians = atan2(last.y, last.x) - atan2(first.y, first.x)
                val angle = if (distance < 10f) end.x - start.x else Math.toDegrees(radians.toDouble()).toFloat()
                t.copy(rotation = normalize(snap(t.rotation + angle, 15f)))
            }
            Tool.SCALE -> {
                val ratio = if (distance < 10f) 1f + (end.x - start.x) / 80f else hypot(last.x, last.y) / distance
                t.copy(width = (t.width * ratio).coerceIn(1f, 4096f), height = (t.height * ratio).coerceIn(1f, 4096f))
            }
            Tool.PAN -> return
        }
        val changed = obj.copy(transform = updated)
        if (phase == Drag.DROP) { preview = null; session.update(changed) } else preview = changed
    }
    fun snap(n: Float, step: Float = prefs.spacing.toFloat()) = if (prefs.snap) round(n / step) * step else n
}

internal fun normalize(rotation: Float) = ((rotation % 360f) + 360f) % 360f
