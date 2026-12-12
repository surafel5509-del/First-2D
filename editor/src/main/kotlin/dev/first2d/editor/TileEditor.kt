package dev.first2d.editor

import dev.first2d.editor.scene.BrushTool
import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.engine.tile.*
import dev.first2d.projects.*
import dev.first2d.runtime.*

internal fun Workspace.tilePanel(ui: Ui, area: Box) = with(ui) {
    val tile = brush.tile
    s.rect(area, Theme.panel)
    s.line(area.x, area.y, area.x, area.bottom, Theme.border)
    val left = area.x + 16f
    val width = area.w - 32f
    s.text("Tile palette", left, area.y + 25f, 17f, Theme.text, Weight.MEDIUM)
    tool(Box(area.right - 54f, area.y + 4f, 44f, 42f), "x", "Close palette") { painting = false }
    val header = Box(left, area.y + 55f, width, 46f)
    s.rect(header, Theme.bg, 8f)
    val preview = header.inset(5f).copy(w = 36f)
    session.project.spritePath(tile.key)?.let { s.image(it, preview, smooth = false) }
    val name = terrainSprites[tile.key] ?: session.project.images.find { it.id == tile.key }?.name ?: "Image"
    label(name, left + 48f, header.cy - 9f, width - 56f, 14f, Theme.text, Weight.MEDIUM)
    label("$TILE × $TILE  ·  ${tile.collision.title}", left + 48f, header.cy + 10f, width - 56f, 12f, Theme.muted)
    val body = Box(left, header.bottom + 10f, width, area.bottom - header.bottom - 20f)
    val pitch = (width - 2f) / 4
    val images = session.project.images
    val builtins = terrainSprites.entries.toList()
    val total = pitch * ((builtins.size + images.size + 3) / 4) + 190f
    scrollable(body, paletteScroll, total) { top ->
        val first = Box(left, top + 2f, width - 8f, 40f)
        button(first, tile.collision.title, "brick-wall", font = 14f) {
            val types = Collision.entries
            brush.tile = tile.copy(collision = types[(tile.collision.ordinal + 1) % types.size])
        }
        val tip = when (tile.collision) {
            Collision.WALL -> "Blocks on all sides"
            Collision.LEDGE -> "Jump through from below"
            Collision.PASS -> "No collisions"
        }
        label(tip, left, first.bottom + 18f, width - 6f, 13f, Theme.muted)
        fun slot(i: Int, key: String, title: String) {
            val cell = Box(left + i % 4 * pitch, first.bottom + 39f + i / 4 * pitch, pitch - 6f, pitch - 6f)
            if (cell.bottom < body.y || cell.y > body.bottom) return
            s.rect(cell, Theme.bg, 6f)
            session.project.spritePath(key)?.let { s.image(it, cell.inset(5f), smooth = false) }
            if (key == tile.key) s.rect(cell.inset(1f), Theme.accent, 6f, 2f)
            feedback(cell)
            controls.hit(cell, "Paint $title") {
                if (brush.tool != BrushTool.RECT) brush.tool = BrushTool.DRAW
                brush.tile = Tile(key, when (key) {
                    "plank" -> Collision.LEDGE
                    "lagoon", "flowers" -> Collision.PASS
                    else -> Collision.WALL
                })
            }
        }
        builtins.forEachIndexed { index, entry -> slot(index, entry.key, entry.value) }
        images.forEachIndexed { index, image -> slot(index + builtins.size, image.id, image.name) }
        val bottom = first.copy(y = top + total - 92f)
        button(bottom, "Import image", "upload", font = 14f) { sheet = Sheet.ASSETS }
        label("${brush.displayed.count} / $MAX_TILES tiles", left, bottom.bottom + 26f, width - 8f, 13f, Theme.muted)
    }
}

internal fun Workspace.tileToolbar(ui: Ui, bar: Box) = with(ui) {
    val slot = 47f
    BrushTool.entries.forEachIndexed { i, mode ->
        val box = Box(bar.cx + (i - 2) * slot - 21f, bar.cy - 20f, 42f, 40f)
        tool(box, mode.icon, mode.title, brush.tool == mode) { brush.tool = mode }
    }
    val done = Box(bar.right - 99f, bar.cy - 18f, 90f, 36f)
    button(done, "Done", "check", true, font = 14f) { painting = false }
}
