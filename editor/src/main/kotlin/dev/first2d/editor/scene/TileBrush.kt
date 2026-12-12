package dev.first2d.editor.scene

import dev.first2d.engine.core.*
import dev.first2d.engine.tile.*
import dev.first2d.runtime.Drag
import kotlin.math.*

enum class BrushTool(val title: String, val icon: String) {
    DRAW("Paint", "paintbrush"), RECT("Fill rectangle", "square-dashed"), ERASE("Erase", "eraser"),
    PICK("Sample tile", "pipette"), PAN("Pan terrain", "hand"),
}

/** A stroke is a transaction, not a series of edits per screen pixel. */
internal class TileBrush(private val session: EditSession, private val view: Viewport, private val notify: (String) -> Unit) {
    var tool = BrushTool.DRAW
    var tile = Tile("sod", Collision.WALL)
    private val changes = mutableMapOf<Cell, Tile?>()
    private var start: Cell? = null
    private var last: Cell? = null
    private var pan: Point? = null
    private var preview: TileMap? = null
    private var overflow = false
    val displayed get() = preview ?: session.scene.tiles

    fun tap(point: Point) = draw(point, point, Drag.DROP)
    fun cancel() {
        start = null; last = null; pan = null; preview = null; overflow = false; changes.clear()
    }
    fun draw(from: Point, current: Point, phase: Drag) {
        if (phase == Drag.CANCEL) return cancel()
        val camera = view.camera
        if (tool == BrushTool.PAN) {
            val origin = pan ?: camera.focus.also { pan = it }
            camera.centerOn(origin - (current - from) * (1f / camera.scale))
            if (phase == Drag.DROP) cancel()
            return
        }
        val region = session.scene.world.bounds
        val origin = camera.world(from)
        if (origin !in region) return
        val first = start ?: Cell.at(origin).also { start = it }
        val world = camera.world(current)
        val cell = Cell.at(Point(world.x.coerceIn(0f, region.w - 1), world.y.coerceIn(0f, region.h - 1)))
        if (tool == BrushTool.PICK) {
            if (phase == Drag.DROP) {
                val found = session.scene.tiles[cell]
                if (found == null) notify("Tap a painted tile to sample it.")
                else { tile = found; tool = BrushTool.DRAW }
                cancel()
            }
            return
        }
        if (cell != last) {
            if (tool == BrushTool.RECT) {
                changes.clear()
                val xs = min(first.x, cell.x)..max(first.x, cell.x)
                val ys = min(first.y, cell.y)..max(first.y, cell.y)
                overflow = xs.count() * ys.count() > MAX_TILES
                if (!overflow) for (x in xs) for (y in ys) changes[Cell(x, y)] = tile
            } else {
                val previous = last ?: first
                val dx = cell.x - previous.x; val dy = cell.y - previous.y
                val steps = maxOf(1, abs(dx), abs(dy))
                for (i in 0..steps) {
                    val x = previous.x + (dx * i / steps.toFloat()).roundToInt()
                    val y = previous.y + (dy * i / steps.toFloat()).roundToInt()
                    changes[Cell(x, y)] = if (tool == BrushTool.ERASE) null else tile
                }
            }
            last = cell
            preview = if (overflow) null else try { session.scene.tiles.paint(changes) } catch (_: IllegalArgumentException) { null }
        }
        if (phase == Drag.DROP) {
            val next = preview
            if (next == null) notify("Up to $MAX_TILES tiles per scene. Try a smaller stroke.")
            else session.paint(next)
            cancel()
        }
    }
}
