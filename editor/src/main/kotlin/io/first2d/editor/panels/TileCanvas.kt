package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.Align
import io.first2d.editor.*
import io.first2d.editor.ui.*
import io.first2d.engine.*
import io.first2d.systems.Tilemaps
import kotlin.math.*
import kotlin.math.floor

/** Tile palette and painting tools over the scene view, one undo step per stroke. */
class TileCanvas(private val app: Studio) {
    private enum class Brush { PAINT, ERASE, RECT, FILL }
    private val ui get() = app.ui
    private val doc get() = app.doc
    private var brush = Brush.PAINT
    private var tile = 1
    private var size = 1
    private var anchor: Pair<Int, Int>? = null
    private var stroke = false
    private var dirty = false
    var active = false

    fun toggle() { active = !active }
    private val layer get() = doc.primary?.takeIf { it.tiles != null }
        ?: doc.scene.entities.firstOrNull { it.tiles != null && !it.locked }
    private val view get() = app.scenePanel.view

    fun draw(area: Area) = with(ui) {
        val e = layer ?: run {
            text("Add a tile layer to paint tiles", area.x, area.y + area.h / 2, area.w, Ink.MUTED, 13, align = Align.center)
            addLayer(area); return@with
        }
        val layer = e.tiles!!
        outline(e, layer, area)
        palette(area, e, layer)
        if (app.player != null) return@with
        val inside = hover(area) && pointer.x > area.x + 54
        val cell = Tilemaps.cell(e, layer, worldX(pointer.x), worldY(pointer.y))
        if (inside && pointer.context) {
            if (doc.editing) doc.cancel()
            ui.later { app.objectMenu() }
            return@with
        }
        if (inside && pointer.pressed) {
            if (cell != null) {
                doc.begin(); stroke = true; dirty = false
                anchor = cell
                apply(e, layer, cell)
                pointer.capture = "tiles"
            }
        }
        if (stroke && pointer.capture == "tiles" && pointer.held) {
            if (cell != null && (brush == Brush.PAINT || brush == Brush.ERASE)) apply(e, layer, cell)
            if (pointer.released || ui.pointer.released) {
                stroke = false
                if (doc.editing) app.attempt { doc.finish() }
                anchor = null
            }
        }
        if (stroke && ui.pointer.released) {
            stroke = false
            if (doc.editing) app.attempt { doc.finish() }
            anchor = null
        }
        if (cell != null && inside) {
            val x = screenX(e.transform.x + cell.first * layer.size)
            val y = screenY(e.transform.y + (cell.second + 1) * layer.size)
            val w = (layer.size / view.units / ui.scale).roundToInt().coerceAtLeast(3)
            border(x, y, w, w, if (brush == Brush.ERASE) 0xff6b6b else Ink.BLUE, 2)
        }
        tilePreview(e, layer, area)
    }

    private fun apply(e: Entity, layer: TileLayer, cell: Pair<Int, Int>) {
        val id = if (brush == Brush.ERASE) 0 else tile
        when (brush) {
            Brush.RECT -> {
                val start = anchor ?: return
                // Preview only: painting on release keeps dragging cheap on large maps.
                anchor = start
                rectPreview(e, layer, start, cell)
                return
            }
            Brush.FILL -> Tilemaps.flood(layer, cell.first, cell.second, id)
            Brush.ERASE, Brush.PAINT -> {
                if (brush == Brush.ERASE && layer.auto) { Tilemaps.paint(layer, cell.first, cell.second, 0, size); }
                else if (layer.auto) {
                    Tilemaps.paint(layer, cell.first, cell.second, layer.count, size)
                } else Tilemaps.paint(layer, cell.first, cell.second, id, size)
                if (layer.auto) Tilemaps.refreshAuto(layer)
            }
        }
        doc.world.reindex()
    }

    private var preview: Pair<Pair<Int, Int>, Pair<Int, Int>>? = null

    private fun rectPreview(e: Entity, layer: TileLayer, from: Pair<Int, Int>, to: Pair<Int, Int>) {
        preview = from to to
        if (ui.pointer.released && doc.editing) {
            val id = if (brush == Brush.ERASE) 0 else tile
            Tilemaps.rectangle(layer, from.first, from.second, to.first, to.second,
                if (layer.auto) layer.count else id)
            if (layer.auto) Tilemaps.refreshAuto(layer)
            app.attempt { doc.finish() }
            preview = null
        }
    }

    private fun outline(e: Entity, layer: TileLayer, area: Area) = with(ui) {
        val x = screenX(e.transform.x)
        val y = screenY(e.transform.y + layer.rows * layer.size)
        val w = (layer.columns * layer.size / view.units / ui.scale).roundToInt()
        val h = (layer.rows * layer.size / view.units / ui.scale).roundToInt()
        border(x, y, w, h, Ink.GOLD)
        for (c in 0..layer.columns) {
            val cx = screenX(e.transform.x + c * layer.size)
            if (cx >= area.x && cx <= area.end) fill(cx, y, 1, h, Ink.GOLD, .18f)
        }
        for (r in 0..layer.rows) {
            val ry = screenY(e.transform.y + r * layer.size)
            if (ry >= area.y && ry <= area.bottom) fill(x, ry, w, 1, Ink.GOLD, .18f)
        }
        preview?.let { (from, to) ->
            val px = min(from.first, to.first); val py = min(from.second, to.second)
            val pw = abs(to.first - from.first) + 1; val ph = abs(to.second - from.second) + 1
            fill(screenX(e.transform.x + px * layer.size), screenY(e.transform.y + (py + ph) * layer.size),
                (pw * layer.size / view.units / ui.scale).roundToInt(),
                (ph * layer.size / view.units / ui.scale).roundToInt(), Ink.BLUE, .25f)
        }
    }

    private fun palette(area: Area, e: Entity, layer: TileLayer) = with(ui) {
        val x = area.x + 4
        val y = area.y + 6
        card(x, y, 46, 320, Ink.BACK, .96f)
        val entries = listOf(Brush.PAINT to "paintbrush", Brush.ERASE to "eraser", Brush.RECT to "square-dashed", Brush.FILL to "paint-bucket")
        for ((i, pair) in entries.withIndex()) {
            if (button(pair.second, pair.first.name.lowercase(), x + 4, y + 4 + i * 36, brush == pair.first,
                    width = 38, height = 34, size = 18)) later { brush = pair.first }
        }
        if (button("minus", "Smaller brush", x + 4, y + 152, width = 18, height = 26, size = 13)) later { size = (size - 2).coerceAtLeast(1) }
        if (button("plus", "Larger brush", x + 24, y + 152, width = 18, height = 26, size = 13)) later { size = (size + 2).coerceAtMost(9) }
        card(x + 4, y + 182, 38, 34, Ink.SELECT)
        text(size.toString(), x + 4, y + 199, 38, Ink.TEXT, 13, true, Align.center)
        if (button("magnet", "Auto-tile", x + 4, y + 222, layer.auto, width = 38, height = 34, size = 18)) later {
            doc.edit { layer.auto = !layer.auto }
        }
        if (button("box", "Solid tiles", x + 4, y + 260, layer.solid, width = 38, height = 34, size = 18)) later {
            doc.edit { layer.solid = !layer.solid }
        }
    }

    private fun tilePreview(e: Entity, layer: TileLayer, area: Area) = with(ui) {
        if (layer.image.isEmpty()) return@with
        val region = app.resources.image(layer.image)
        val cols = (region.regionWidth / layer.size).coerceAtLeast(1)
        val rows = (region.regionHeight / layer.size).coerceAtLeast(1)
        val cells = (cols * rows).coerceAtMost(40)
        val bar = minOf(area.w - 60, cells * 26)
        card(area.end - bar - 10, area.y + 8, bar, 34, Ink.BACK, .95f)
        for (i in 0 until cells) {
            val x = area.end - bar - 10 + 4 + i * ((bar - 8) / cells)
            val r = com.badlogic.gdx.graphics.g2d.TextureRegion(region,
                (i % cols) * layer.size, (i / cols) * layer.size, layer.size, layer.size)
            picture(r, x, area.y + 12, (bar - 8) / cells - 2, 26)
            if (tile == i + 1) border(x, area.y + 12, (bar - 8) / cells - 2, 26, Ink.BLUE, 2)
            if (hover(x, area.y + 12, (bar - 8) / cells - 2, 26) && pointer.click) later { tile = i + 1 }
        }
    }

    private fun addLayer(area: Area) = with(ui) {
        if (push("Add tile layer", "grid-3x3", area.x + area.w / 2 - 80, area.y + area.h / 2 + 22, 160, 30)) later {
            doc.add("Tiles") {
                transform = Transform(-256f, -256f).apply { layer = -2 }
                tiles = TileLayer(24, 16, 32).apply { image = app.browser.files.firstOrNull { it.endsWith("Moss Tiles.png") }.orEmpty() }
            }
        }
    }

    private fun worldX(x: Int) = view.worldX(x * ui.scale)
    private fun worldY(y: Int) = view.worldY((ui.h - y) * ui.scale)
    private fun screenX(x: Float) = (view.screenX(x) / ui.scale).roundToInt()
    private fun screenY(y: Float) = ui.h - (view.screenY(y) / ui.scale).roundToInt()
}
