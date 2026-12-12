package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import io.first2d.editor.*
import io.first2d.editor.model.Tool
import io.first2d.editor.ui.*
import io.first2d.engine.*
import io.first2d.runtime.graphics.View
import kotlin.math.*

class ScenePanel(private val app: Studio) {
    val hudCanvas = HudCanvas(app)
    private val ui get() = app.ui
    private val state get() = app.layout
    private val doc get() = app.doc
    private val p get() = app.pointer
    val view = View()
    private val tools = listOf("hand", "mouse-pointer-2", "move", "rotate-cw", "scaling")
    private val start = HashMap<Int, Transform>()
    private var fromX = 0f
    private var fromY = 0f
    lateinit var bounds: Area
        private set
    val tileEditor = TileCanvas(app)
    val sheetEditor = SheetEditor(app)
    val debug = DebugOverlay(app)
    private fun px(i: Int) = (i * ui.scale).roundToInt()
    fun worldX(x: Int) = view.worldX(x * ui.scale)
    fun worldY(y: Int) = view.worldY((ui.h - y) * ui.scale)
    private fun screenX(x: Float) = (view.screenX(x) / ui.scale).roundToInt()
    private fun screenY(y: Float) = ui.h - (view.screenY(y) / ui.scale).roundToInt()

    fun draw(area: Area) = with(ui) {
        val bar = if (touch) 44 else 38
        header(area, bar)
        bounds = Area(area.x, area.y + bar, area.w, area.h - bar)
        val a = bounds
        fill(a.x, a.y, a.w, a.h, Ink.BASE)
        val x = px(a.x); val y = px(h - a.bottom)
        val width = px(a.w); val height = px(a.h)
        endBatch()
        val game = app.player
        if (game != null) {
            game.frame(app.renderer, Gdx.graphics.deltaTime, x, y, width, height)
        } else {
            view.set(x, y, width, height)
            if (state.game) view.game(doc.world) else {
                view.centerX = state.x; view.centerY = state.y
                val fit = max(1060f / width, 602f / height)
                view.units = fit / state.zoom
            }
            // Emitters are simulated in edit mode too, so a particle change is visible as it is made.
            previewParticles(Gdx.graphics.deltaTime)
            app.renderer.render(doc.world, view, pool)
        }
        beginBatch()
        clip(bounds)
        if (!state.game) {
            if (hudCanvas.active) hudCanvas.draw(bounds, doc.scene.viewWidth, doc.scene.viewHeight)
            else if (tileEditor.active) tileEditor.draw(bounds)
            else if (sheetEditor.active) sheetEditor.draw(bounds)
            else {
                if (state.grid) grid()
                selection()
                gizmo()
                toolbox()
                if (state.debug) debug.draw(bounds, ::screen, view.units / ui.scale)
                input()
            }
        } else {
            if (state.debug) debug.draw(bounds, ::screen, view.units / ui.scale)
            if (game != null) playbar(a)
        }
        clip(null)
    }
    /**
     * Live VFX preview. Every visible emitter runs off one pool in edit mode, stepped with a clamped
     * delta so a stalled frame does not blow a burst across the screen. The pool is reset when the
     * entity set changes, otherwise removing an emitter would leave its particles until they expire.
     */
    private val pool = io.first2d.systems.Particles()
    private var emitters = -1
    var previewVfx = true
    fun previewParticles(dt: Float) {
        val live = doc.world.drawOrder.count { it.enabled && it.emitter != null }
        if (!previewVfx || live == 0) {
            if (emitters != 0) { emitters = 0; pool.clear() }
            return
        }
        if (live != emitters) { emitters = live; pool.clear() }
        val step = dt.coerceIn(1f / 240f, 1f / 20f)
        for (e in doc.world.drawOrder) {
            val spec = e.emitter ?: continue
            if (!e.enabled) continue
            pool.emit(e.id, e.transform.x, e.transform.y, spec, step)
        }
        pool.step(step) { id -> doc.world[id]?.emitter }
    }
    private fun header(a: Area, bar: Int) = with(ui) {
        val y = a.y + bar / 2
        fill(a.x, a.y, a.w, bar, Ink.PANEL)
        for (i in 0..1) {
            val x = a.x + i * 100
            val selected = state.game == (i == 1)
            val color = if (selected) Ink.TEXT else Ink.MUTED
            if (selected) { fill(x, a.y, 100, bar, Ink.CARD); fill(x, a.y + bar - 2, 100, 2, Ink.BLUE) }
            icon(if (i == 0) "box" else "gamepad-2", x + 24, y, 17, if (selected) Ink.BLUE else color)
            text(if (i == 0) "Scene" else "Game", x + 41, y, 58, color, 13, true)
            if (hit(x, a.y, 100, bar)) later { if (i == 0) app.stop() else state.game = true }
        }
        if (button(if (state.maximize) "minimize-2" else "maximize-2", "Maximize / restore", a.end - 37, y - 15, size = 16))
            later { state.maximize = !state.maximize }
        if (!state.game && a.w >= 560) {
            if (button("panels-top-left", "Design HUD", a.end - 189, y - 15, hudCanvas.active, size = 16)) later {
                hudCanvas.toggle(); if (hudCanvas.active) { tileEditor.active = false; sheetEditor.active = false }
            }
            if (button("grid-3x3", "Paint tiles", a.end - 225, y - 15, tileEditor.active, size = 16)) later {
                tileEditor.toggle(); if (tileEditor.active) { hudCanvas.active = false; sheetEditor.active = false }
            }
            if (a.w >= 630) {
                if (button("film", "Animate frames", a.end - 261, y - 15, sheetEditor.active, size = 16)) later {
                    sheetEditor.toggle(); if (sheetEditor.active) { hudCanvas.active = false; tileEditor.active = false }
                }
            }
        }
        if (!state.game && a.w >= 380) {
            if (button("grid-3x3", "Grid", a.end - 153, y - 15, state.grid)) later { state.grid = !state.grid }
            if (button("magnet", "Snap", a.end - 117, y - 15, state.snap)) later { state.snap = !state.snap }
            if (button("focus", "Frame selection   F", a.end - 81, y - 15)) later { app.focus() }
            if (a.w >= 491) {
                val x = a.end - 253
                if (button("minus", "Zoom out", x, y - 15, width = 23, size = 14)) later { zoom(.8f) }
                if (button("plus", "Zoom in", x + 68, y - 15, width = 23, size = 14)) later { zoom(1.25f) }
                text("${(state.zoom * 100).roundToInt()}%", x + 23, y, 45, Ink.SOFT, 12, align = com.badlogic.gdx.utils.Align.center)
                if (hover(x + 22, y - 12, 45, 24)) hint("Reset scene view")
                if (hit(x + 22, y - 12, 45, 24)) later { state.home() }
            }
        }
    }
    /** Screen position of a world point, matching the transform used by View. */
    private fun screen(x: Float, y: Float) = screenX(x) to screenY(y)

    /**
     * Play-mode debugger: pause, single step, frame-by-frame advance and a live readout of the
     * simulation. Controls act on the running session, so what is stepped is the shipped game.
     */
    private fun playbar(a: Area) = with(ui) {
        val game = app.player ?: return@with
        val w = if (a.w > 470) 470 else a.w - 20
        card(a.x + 10, a.bottom - 42, w, 32, Ink.BACK, .93f)
        if (game.paused) {
            text("PAUSED", a.x + 22, a.bottom - 26, 62, Ink.GOLD, 11, true)
        } else {
            text("PLAYING", a.x + 22, a.bottom - 26, 62, Ink.GREEN, 11, true)
        }
        val x = a.x + 92
        // On mobile the editor only redraws on demand, so every one of these must ask for a frame
        // or the viewport would keep showing the paused image.
        if (button(if (game.paused) "play" else "pause", if (game.paused) "Resume" else "Pause", x, a.bottom - 39, size = 15)) later {
            game.paused = !game.paused
            Gdx.graphics.requestRendering()
        }
        if (button("step-forward", "Advance one tick", x + 34, a.bottom - 39, size = 15)) later {
            game.step()
            Gdx.graphics.requestRendering()
        }
        if (button("fast-forward", "Advance one second", x + 68, a.bottom - 39, size = 15)) later {
            game.paused = true; game.advance(60)
            Gdx.graphics.requestRendering()
        }
        val session = game.session
        val ticks = session.clock.ticks
        text("t=$ticks  entities=${session.world.scene.entities.size}  particles=${session.particles.live}",
            x + 100, a.bottom - 26, w - 210, Ink.SOFT, 10)
        if (w > 430) text("${session.clock.hz} Hz", a.x + w - 4, a.bottom - 26, 52, Ink.MUTED, 10, align = com.badlogic.gdx.utils.Align.right)
    }

    private fun zoom(factor: Float) { state.zoom = (state.zoom * factor).coerceIn(.08f, 16f) }
    private fun grid() = with(ui) {
        var step = state.spacing.toFloat()
        while (step / view.units / scale < 12) step *= 2
        val a = bounds
        for (i in ceil(view.left / step).toInt()..floor(view.right / step).toInt())
            fill(screenX(i * step), a.y, 1, a.h, Ink.BASE, if (i % 4 == 0) .16f else .08f)
        for (i in ceil(view.bottom / step).toInt()..floor(view.top / step).toInt())
            fill(a.x, screenY(i * step), a.w, 1, Ink.BASE, if (i % 4 == 0) .16f else .08f)
    }
    private val cell get() = if (ui.touch) 42 else 34
    private fun toolbox() = with(ui) {
        val x = bounds.x + 13; val y = bounds.y + 14
        card(x - 1, y + 2, cell + 10, cell * 5 + 10, Ink.BASE, .28f)
        card(x, y, cell + 8, cell * 5 + 8, Ink.BACK, .96f)
        for (tool in Tool.entries) {
            if (button(tools[tool.ordinal], tool.name, x + 4, y + 4 + tool.ordinal * cell,
                    state.tool == tool, width = cell, height = cell, size = 19)) later { state.tool = tool }
        }
    }
    /**
     * Where the object is actually drawn. Keyed clips add their sampled offsets on top of the
     * transform, so selection and picking must use the posed values, not the base transform.
     */
    private class Posed(val x: Float, val y: Float, val rotation: Float, val scale: Float)

    private fun posed(e: Entity): Posed {
        val t = e.transform
        val offset = keyed(e) ?: return Posed(t.x, t.y, t.rotation, t.scaleX)
        return Posed(t.x + offset.x, t.y + offset.y, t.rotation + offset.rotation, t.scaleX * offset.scale)
    }



    private fun selection() = with(ui) {
        for (id in doc.selected) {
            val e = doc.world[id] ?: continue
            if (!e.enabled || e.widget != null) continue
            val t = e.transform
            val show = posed(e)
            val x = screenX(show.x); val y = screenY(show.y)
            val hw = max(7, ((e.sprite?.width ?: e.body?.width ?: 44f) * abs(show.scale) / view.units / scale / 2).roundToInt())
            val hh = max(7, ((e.sprite?.height ?: e.body?.height ?: 44f) * abs(show.scale) / view.units / scale / 2).roundToInt())
            border(x - hw, y - hh, hw * 2, hh * 2, 0x2088ff, 2)
            for (i in -1..1 step 2) for (j in -1..1 step 2) {
                fill(x - 4 + i * hw, y - 4 + j * hh, 8, 8, Ink.ACCENT)
                fill(x - 2 + i * hw, y - 2 + j * hh, 4, 4, Ink.WHITE)
            }
            if (e !== doc.primary || e.locked) continue
            when (state.tool) {
                Tool.MOVE, Tool.SCALE -> {
                    val move = state.tool == Tool.MOVE
                    fill(x, y - 1, 68, 3, 0xff4748)
                    fill(x - 1, y - 68, 3, 68, 0x26e58c)
                    if (move) {
                        for (i in 0..10) {
                            fill(x + 65 + i, y - 5 + i / 2, 1, 11 - i / 2 * 2, 0xff4748)
                            fill(x - 5 + i / 2, y - 65 - i, 11 - i / 2 * 2, 1, 0x26e58c)
                        }
                    } else {
                        fill(x + 62, y - 5, 10, 10, Ink.RED); fill(x - 5, y - 72, 10, 10, Ink.GREEN)
                    }
                    fill(x - 4, y - 4, 9, 9, Ink.WHITE); fill(x - 2, y - 2, 5, 5, Ink.ACCENT)
                }
                Tool.ROTATE -> icon("rotate-cw", x, y, 84, Ink.GOLD)
                else -> Unit
            }
        }
    }
    /**
     * Records a transform key for the selected object's current clip at the viewport playhead.
     * Keys are captured from the live transform, so the gizmo result is exactly what is keyed.
     */
    private fun gizmo() = with(ui) {
        val e = doc.primary ?: return@with
        val animator = e.animation ?: return@with
        val clip = animator.clip ?: return@with
        if (e.widget != null) return@with
        val base = e.transform
        val show = posed(e)
        val x = screenX(show.x); val y = screenY(show.y)
        val bx = x + 16; val by = y + 16
        if (button("diamond", "Key transform at playhead", bx, by, size = 15)) later {
            app.attempt { doc.edit {
                // Keys store offsets from the base transform, which is what the renderer re-adds.
                val offset = keyed(e)
                io.first2d.project.Tween.key(clip, animator.elapsed.coerceAtLeast(0f),
                    offset?.x ?: 0f, offset?.y ?: 0f, offset?.rotation ?: 0f, offset?.scale ?: 1f)
            }; app.report("Key added at %.2fs".format(animator.elapsed)) }
        }
        if (clip.keys.isNotEmpty() && button("trash-2", "Clear this clip's keys", bx + 32, by, size = 14)) later {
            app.attempt { doc.edit { clip.keys.clear() }; app.report("Cleared ${clip.keys.size} keys") }
        }
        val keys = clip.keys.size
        if (keys > 0) text("$keys keys", bx + 66, by + 15, 70, Ink.GOLD, 10)
    }

    /** Offset the renderer adds for the selected object's clip at the current playhead. */
    private fun keyed(e: Entity) = e.animation?.let { a ->
        a.clip?.let { c -> if (c.keys.isEmpty()) null else io.first2d.project.Tween.sample(c, a.elapsed) }
    }

    private fun pick(x: Int, y: Int): Entity? {
        val list = doc.world.drawOrder
        for (i in list.lastIndex downTo 0) {
            val e = list[i]
            if (e.locked || e.widget != null || e.camera != null) continue
            val show = posed(e)
            val dx = worldX(x) - show.x; val dy = worldY(y) - show.y
            val angle = Math.toRadians(-show.rotation.toDouble())
            if (abs(dx * cos(angle) - dy * sin(angle)) <= (e.sprite?.width ?: e.body?.width ?: 48f) * abs(show.scale) / 2 &&
                abs(dx * sin(angle) + dy * cos(angle)) <= (e.sprite?.height ?: e.body?.height ?: 48f) * abs(show.scale) / 2) return e
        }
        return null
    }
    private fun input() {
        val inside = ui.hover(bounds) && !(p.x < bounds.x + cell + 24 && p.y < bounds.y + cell * 5 + 25)
        if (inside && p.wheel != 0f) {
            val x = worldX(p.x); val y = worldY(p.y); val prev = state.zoom
            zoom(1.12f.pow(-p.wheel))
            state.x += (x - state.x) * (1 - prev / state.zoom)
            state.y += (y - state.y) * (1 - prev / state.zoom)
        }
        if (inside && p.context) {
            if (doc.editing) doc.cancel()
            p.capture = ""
            pick(p.x, p.y)?.let { doc.select(it.id) }
            ui.later { app.objectMenu() }
            return
        }
        if (inside && p.pressed && p.button != Input.Buttons.RIGHT) {
            val t = doc.primary?.transform
            val dx = if (t != null) p.x - screenX(t.x) else 1000
            val dy = if (t != null) p.y - screenY(t.y) else 1000
            val axisX = dx in 14..82 && abs(dy) < 14
            val axisY = dy in -82..-14 && abs(dx) < 14
            val picked = if ((axisX || axisY) && state.tool in HANDLE_TOOLS ||
                state.tool == Tool.ROTATE && abs(dx) < 48 && abs(dy) < 48) doc.primary else pick(p.x, p.y)
            if (state.tool == Tool.PAN || p.button == Input.Buttons.MIDDLE || picked == null) {
                p.capture = "pan"; fromX = state.x; fromY = state.y
            } else {
                val toggle = state.multiple || Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                if (toggle || picked.id !in doc.selected) doc.select(picked.id, toggle)
                if (!toggle && state.tool != Tool.SELECT && !picked.locked) {
                    p.capture = if (axisX) "axisX" else if (axisY) "axisY" else "free"
                    start.clear()
                    for (id in doc.selected) {
                        val e = doc.world[id] ?: continue
                        if (!e.locked) with(e.transform) {
                            start[id] = Transform(x, y).also { it.rotation = rotation; it.scaleX = scaleX; it.scaleY = scaleY }
                        }
                    }
                }
            }
        }
        if (p.capture == "pan") {
            if (p.moved) {
                state.x = fromX - p.dx * view.units * ui.scale; state.y = fromY + p.dy * view.units * ui.scale
            } else if (p.click && state.tool != Tool.PAN) doc.select(0)
        }
        if (p.capture in DRAGS) {
            if (p.moved) {
                if (!doc.editing) doc.begin()
                for ((id, t) in start) transform(doc.world[id]?.transform ?: continue, t)
            }
            if (p.released && doc.editing) app.attempt { doc.finish() }
        }
    }
    private fun transform(to: Transform, t: Transform) {
        fun snap(v: Float, size: Float = state.spacing.toFloat()) = if (state.snap) round(v / size) * size else v
        val dx = if (p.capture == "axisY") 0 else p.dx
        val dy = if (p.capture == "axisX") 0 else -p.dy
        val owner = doc.primary
        val animator = owner?.animation
        val clip = animator?.clip
        // A clip with keys owns the visible pose. Dragging then writes a key at the playhead
        // (creating it once) instead of moving the base transform, so authoring is predictable.
        if (owner != null && animator != null && clip != null && clip.keys.isNotEmpty()) {
            val time = animator.elapsed.coerceAtLeast(0f)
            val current = io.first2d.project.Tween.sample(clip, time)
            val key = clip.keys.firstOrNull { abs(it.time - time) < .001f }
                ?: io.first2d.project.Tween.key(clip, time, current.x, current.y, current.rotation, current.scale)
            when (state.tool) {
                Tool.MOVE -> {
                    if (dx != 0) key.x = snap(current.x + dx * view.units * ui.scale)
                    if (dy != 0) key.y = snap(current.y + dy * view.units * ui.scale)
                }
                Tool.ROTATE -> key.rotation = snap(current.rotation + dx + dy, 15f)
                Tool.SCALE -> key.scale = current.scale * max(.05f, 1 + max(dx, 0) / 80f + min(dy, 0) / 80f)
                else -> Unit
            }
            return
        }
        when (state.tool) {
            Tool.MOVE -> {
                if (dx != 0) to.x = snap(t.x + dx * view.units * ui.scale)
                if (dy != 0) to.y = snap(t.y + dy * view.units * ui.scale)
            }
            Tool.ROTATE -> to.rotation = snap(t.rotation + dx + dy, 15f)
            Tool.SCALE -> {
                val free = p.capture == "free"
                to.scaleX = t.scaleX * max(.05f, 1 + (if (free) dx + dy else dx) / 80f)
                to.scaleY = t.scaleY * max(.05f, 1 + (if (free) dx + dy else dy) / 80f)
            }
            else -> Unit
        }
    }
    companion object {
        private val HANDLE_TOOLS = setOf(Tool.MOVE, Tool.SCALE)
        private val DRAGS = setOf("axisX", "axisY", "free")
    }
}
