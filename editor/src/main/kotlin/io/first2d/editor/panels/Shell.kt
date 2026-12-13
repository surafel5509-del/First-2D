package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.Align
import io.first2d.editor.*
import io.first2d.editor.model.*
import io.first2d.editor.ui.*
import kotlin.math.*

/** Dock geometry and chrome are independent of scene/world coordinates. */
class Shell(private val app: Studio) {
    private val ui get() = app.ui
    private val layout get() = app.layout
    private val doc get() = app.doc
    private var dragOrigin = 0
    private var drawer = ""
    private val compact get() = ui.w < 1090 || ui.h < 625
    private val toolbar get() = if (ui.touch) 58 else 52
    private val footer get() = if (compact) 0 else 26
    private val rail get() = if (compact) 44 else 0
    private val stopped get() = app.player == null

    fun draw() = with(ui) {
        val full = layout.maximize
        val left = if (!full && !compact && layout.hierarchy) min(layout.left, w / 3) else 0
        val right = if (!full && !compact && layout.inspector) min(layout.right, w / 3) else 0
        val bottom = if (!full && !compact && layout.dock) min(layout.bottom, h - toolbar - 300) else 0
        val split = w - right
        val by = h - footer - bottom
        val top = toolbar
        if (compact && !full) compactBar()
        if (full || !compact) drawer = ""
        val block = drawer.isNotEmpty() && !full
        val old = blocked
        if (block) blocked = true
        app.scenePanel.draw(Area(left, top, split - left, by - top - rail))
        if (left > 0) app.hierarchy.draw(Area(0, top, left, by - top))
        if (right > 0) app.inspector.draw(Area(split, top, right, h - top - footer))
        if (bottom > 0) app.browser.draw(Area(0, by, split, bottom))
        if (left > 0) resize("left", Area(left - 2, top, 5, by - top), layout.left)
        if (right > 0) resize("right", Area(split - 2, top, 5, h - top - footer), layout.right)
        if (bottom > 0) resize("bottom", Area(0, by - 2, split, 5), layout.bottom)
        blocked = old
        if (block) {
            val height = h - top - rail
            val dw = min(w - 55, 342)
            val bounds = when (drawer) {
                "hierarchy" -> Area(0, top, dw, height)
                "inspector" -> Area(w - dw, top, dw, height)
                else -> Area(0, top + height / 4, w, height - height / 4)
            }
            fill(0, top, w, height, 0x000000, .44f)
            when (drawer) {
                "hierarchy" -> app.hierarchy.draw(bounds)
                "inspector" -> app.inspector.draw(bounds)
                else -> app.browser.draw(bounds)
            }
            if (hit(0, top, w, height) && !hover(bounds)) later { drawer = "" }
        }
        topBar()
        if (!compact) status()
    }
    private fun resize(id: String, area: Area, current: Int) = with(ui) {
        val p = pointer
        fill(area.x + 1, area.y + 1, max(2, area.w - 3), max(2, area.h - 3), Ink.BASE)
        if (hover(area) || p.capture == id) {
            fill(area.x + 1, area.y + 1, area.w - 3, area.h - 3, Ink.BLUE)
            if (p.pressed) { dragOrigin = current; p.capture = id }
            if (p.capture == id && p.held) when (id) {
                "left" -> layout.left = (dragOrigin + p.dx).coerceIn(186, 440)
                "right" -> layout.right = (dragOrigin - p.dx).coerceIn(264, 520)
                else -> layout.bottom = (dragOrigin - p.dy).coerceIn(150, 600)
            }
        }
    }
    private fun compactBar() = with(ui) {
        fill(0, h - rail, w, rail, Ink.BAR)
        val entries = listOf("hierarchy" to "list-tree", "project" to "folder", "inspector" to "sliders-horizontal")
        for ((index, pair) in entries.withIndex()) {
            val x = w * index / 3
            val current = drawer == pair.first
            if (current) fill(x, h - rail, w / 3, 2, Ink.BLUE)
            val color = if (current) Ink.BLUE else Ink.SOFT
            icon(pair.second, x + w / 6 - 43, h - 22, 18, color)
            text(pair.first.replaceFirstChar { it.uppercase() }, x + w / 6 - 26, h - 22, 100, color, 14)
            if (hit(x, h - rail, w / 3, rail)) later { drawer = if (current) "" else pair.first }
        }
    }
    private fun topBar() = with(ui) {
        val cy = toolbar / 2
        val by = cy - 16
        val small = w < 790
        fill(0, 0, w, toolbar, Ink.BACK)
        fill(0, toolbar - 1, w, 1, Ink.BASE)
        icon("brand", 28, cy, 30, Ink.WHITE)
        if (!small) {
            text("FIRST2D", 50, cy, 90, Ink.WHITE, 17, true)
            fill(140, cy - 11, 1, 22, Ink.EDGE)
            icon("folder-open", 168, cy, 17, Ink.MUTED)
        }
        val x = if (small) 50 else 186
        val titleWidth = min(if (small) w / 2 - 136 else w / 2 - 306, doc.project.title.length * 9 + 4)
        text(doc.project.title, x, cy, titleWidth, Ink.TEXT, 14, true)
        icon("chevron-down", x + titleWidth + 10, cy, 15)
        if (stopped && hit(0, 0, x + titleWidth + 25, toolbar)) later { app.projectMenu() }
        // A discoverable way in: the palette is the fastest route to every command, and nobody
        // finds it from a keystroke alone.
        if (w > 760) {
            if (push("Commands", "command", w / 2 - 174, by, 96)) later { app.palette.show(app.commands()) }
        }
        if (w > 990) {
            val ax = x + titleWidth + 42
            fill(ax, cy - 11, 1, 22, Ink.EDGE)
            if (button("undo-2", "Undo   Ctrl+Z", ax + 16, by, enabled = stopped && doc.canUndo)) later(doc::undo)
            if (button("redo-2", "Redo   Ctrl+Y", ax + 51, by, enabled = stopped && doc.canRedo)) later(doc::redo)
        }
        val center = w / 2
        val game = app.player
        val bh = if (touch) 40 else 34
        val top = cy - bh / 2
        card(center - 65, top, 130, bh, Ink.CARD)
        card(center - 65, top, 44, bh, if (game == null) Ink.ACCENT else 0xcd535e)
        icon(if (game == null) "play" else "square", center - 43, cy, 17, Ink.WHITE)
        if (hover(center - 65, top, 44, bh)) hint(if (stopped) "Play fullscreen   F5" else "Stop   F5")
        if (hit(center - 65, top, 44, bh)) later { drawer = ""; app.play(fullscreen = true) }
        if (button("minimize-2", "Play in dock   Shift+F5", center - 112, top, width = 42, height = bh,
                enabled = stopped)) later { drawer = ""; app.play(fullscreen = false) }
        // Pause is studio state, not just the Player's, because the fullscreen view reads it too.
        if (button("pause", "Pause   P", center - 20, top, layout.paused, width = 42, height = bh,
                enabled = game != null)) later {
            layout.paused = !layout.paused
            game?.paused = layout.paused
        }
        fill(center + 22, top + 6, 1, bh - 12, Ink.EDGE)
        if (button("step-forward", "Single step", center + 23, top, width = 42, height = bh,
                enabled = game != null)) later { game?.step() }
        var rx = w - 12
        if (!small) {
            rx -= 104
            if (push("Export", "upload", rx, by, 104)) later { app.archive() }
        } else {
            rx -= 38
            if (button("upload", "Export project", rx, by, color = Ink.BLUE, size = 21)) later { app.archive() }
        }
        rx -= 47
        if (button("settings", "Workspace", rx, by, size = 19)) later { workspaceMenu() }
        if (button("save", "Save   Ctrl+S", rx - 38, by, color = if (doc.dirty) Ink.BLUE else Ink.SOFT, size = 19))
            later { app.save(); app.report("Saved ${doc.project.title}") }
        if (w > 850) {
            fill(rx - 54, cy - 10, 1, 20, Ink.EDGE)
            if (button("layers", "Scenes", rx - 232, by, enabled = stopped)) later { app.sceneMenu() }
            text(doc.scene.name, rx - 195, cy, 105, Ink.SOFT, 13)
            icon("chevron-down", rx - 76, cy, 14)
            if (stopped && hit(rx - 198, by, 138, 33)) later { app.sceneMenu() }
        }
    }
    private fun workspaceMenu() = ui.menu(buildList {
        if (!compact) {
            add(Option("Toggle hierarchy", "panel-left") { layout.hierarchy = !layout.hierarchy })
            add(Option("Toggle inspector", "panel-right") { layout.inspector = !layout.inspector })
            add(Option("Toggle bottom dock", "panel-bottom") { layout.dock = !layout.dock })
        }
        add(Option("Audio mix", "sliders-horizontal") { if (stopped) app.mixer.show() })
        add(Option("Maximize / restore", "maximize-2") { layout.maximize = !layout.maximize })
        add(Option("Grid: ${layout.spacing} px", "grid-3x3") { app.ask("Grid spacing (1-1024)", layout.spacing.toString()) {
            layout.spacing = it.toInt().coerceIn(1, 1024)
        } })
        if (stopped) {
            add(Option("Scenes", "layers") { app.sceneMenu() })
            add(Option("Undo", "undo-2", doc::undo)); add(Option("Redo", "redo-2", doc::redo))
        }
        add(Option("Save layout", "save", layout::save))
    })
    private fun status() = with(ui) {
        val y = h - footer / 2
        fill(0, h - footer, w, footer, Ink.BACK)
        fill(0, h - footer, w, 1, Ink.BASE)
        icon(if (doc.dirty) "circle-dot" else "circle-check", 18, y, 14, if (doc.dirty) Ink.GOLD else Ink.GREEN)
        text(if (doc.dirty) "Unsaved changes" else "All changes saved", 32, y, 152, Ink.SOFT, 12)
        val count = app.player?.session?.world?.scene?.entities?.size ?: doc.scene.entities.size
        icon("box", w - 410, y, 13, Ink.MUTED)
        text("$count objects", w - 397, y, 96, Ink.SOFT, 12)
        icon("activity", w - 295, y, 14, Ink.MUTED)
        text("${Gdx.graphics.framesPerSecond} FPS", w - 280, y, 70, Ink.SOFT, 12)
        fill(w - 208, y - 7, 1, 14, Ink.EDGE)
        icon("smartphone", w - 188, y, 14, Ink.MUTED)
        text("Android", w - 174, y, 72, Ink.SOFT, 12)
        text("First2D  0.1", w - 108, y, 90, Ink.MUTED, 12, align = Align.right)
    }
}
