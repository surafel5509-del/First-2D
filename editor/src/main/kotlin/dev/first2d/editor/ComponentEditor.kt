package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.effects.*
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.*
import dev.first2d.runtime.*
import kotlin.math.abs

/** Local preview, never a second running game. Applying is a single history transaction. */
internal class ComponentDraft(val obj: GameObject) {
    var settings = obj.components
    private val start = System.nanoTime()
    private var previous = 0.0
    private val particles = Particles()
    private val camera = Camera2D()

    fun preview(surface: Surface, renderer: SceneRenderer, area: Box) {
        val now = (System.nanoTime() - start) / 1e9
        val actor = obj.copy(components = settings, visible = true)
        val begin = actor.transform
        val end = actor.pose(settings.periodMs / 2000.0)
        val pose = actor.pose(now)
        val width = maxOf(120f, abs(end.x - begin.x) + begin.width * 1.45f)
        val height = maxOf(120f, abs(end.y - begin.y) + begin.height * 1.45f)
        camera.view = area.inset(10f)
        camera.frame(Box((begin.x + end.x - width) / 2f, (begin.y + end.y - height) / 2f, width, height))
        val dt = (now - previous).coerceIn(0.0, .1)
        particles.advance(dt.toFloat())
        val rate = settings.rate
        val amount = (now * rate).toInt() - ((now - dt) * rate).toInt()
        particles.emit(pose.bounds, settings.emission, amount)
        previous = now
        surface.rect(area, Theme.bg, 10f)
        surface.clipped(area, 10f) {
            val a = camera.screen(begin.bounds.center); val b = camera.screen(end.bounds.center)
            surface.line(a.x, a.y, b.x, b.y, 0xb278dcff.toInt(), 2f)
            renderer.drawObject(surface, camera, actor.copy(transform = pose), now)
            particles.draw(surface, camera)
            if (actor.role != Role.DECOR) surface.rect(camera.screen(actor.sensor(pose)), 0xac67e9ff.toInt(), stroke = 1f)
        }
    }
}

internal fun Workspace.componentEditor(ui: Ui) = with(ui) {
    val draft = componentDraft ?: return@with
    val obj = draft.obj
    val model = draft.settings
    val area = modal("Object components", 804f, 428f) { sheet = null }
    val apply = Box(area.right - 176f, area.y + 12f, 110f, 42f)
    button(apply, "Apply", "check", true, font = 15f) {
        session.update(obj.copy(components = model)); sheet = null
    }
    tool(apply.translate(-52f, 0f).copy(w = 44f), "rotate-cw", "Reset components") { draft.settings = Components() }
    val left = area.x + 22f
    val preview = Box(left, area.y + 74f, area.w * .30f, area.h - 140f)
    draft.preview(s, renderer, preview)
    label(obj.name, left, preview.bottom + 18f, preview.w, 16f, Theme.text, Weight.MEDIUM)
    label(obj.role.title, left, preview.bottom + 42f, preview.w, 14f, Theme.muted)
    val right = preview.right + 22f
    val span = area.right - right - 22f
    val height = (area.h - 102f) / 5f
    val field = Box(right, preview.y, (span - 9f) / 2, height - 9f)
    val col = field.w + 9f
    fun number(x: Int, y: Int, title: String, n: Int, range: IntRange, setter: (Int) -> Components) {
        intField(this, field.translate(x * col, y * height), title, n, range) { draft.settings = setter(it) }
    }
    if (obj.canTravel) {
        number(0, 0, "Travel X", model.dx, -4096..4096) { model.copy(dx = it) }
        number(1, 0, "Travel Y", model.dy, -4096..4096) { model.copy(dy = it) }
        number(0, 1, "Cycle (ms)", model.periodMs, 500..60000) { model.copy(periodMs = it) }
    } else {
        val note = if (obj.role == Role.PLAYER) "Player movement is configured in World." else "Walls are stationary. Use Platform for a lift."
        label(note, right, field.cy, span, 15f, Theme.muted)
    }
    number(1, 1, "Spin °/s", model.spin, -720..720) { model.copy(spin = it) }
    if (obj.role != Role.DECOR) number(0, 2, "Sensor %", model.hitbox, 10..100) { model.copy(hitbox = it) }
    number(1, 2, "Particles/s", model.rate, 1..100) { model.copy(rate = it) }
    val y = field.y + 3 * height
    icon("sparkles", Box(right, y, 24f, height), Theme.accent, 19f)
    s.text("Particle emitter", right + 30f, y + height / 2, 16f, Theme.text, Weight.MEDIUM)
    val pitch = (span + 5f) / Emission.entries.size
    Emission.entries.forEachIndexed { i, kind ->
        val button = Box(right + pitch * i, y + height, pitch - 5f, height - 5f)
        button(button, kind.title, primary = model.emission == kind, font = 14f) { draft.settings = model.copy(emission = kind) }
    }
}
