package io.first2d.systems

import io.first2d.engine.Entity
import io.first2d.engine.TileLayer

/** Authoring operations on [TileLayer] grids. Pure data, so the editor and tests share them. */
object Tilemaps {
    fun inside(layer: TileLayer, column: Int, row: Int) =
        column in 0 until layer.columns && row in 0 until layer.rows

    fun get(layer: TileLayer, column: Int, row: Int): Int =
        if (inside(layer, column, row)) layer.cells[row * layer.columns + column] else 0

    fun set(layer: TileLayer, column: Int, row: Int, id: Int) {
        if (inside(layer, column, row)) layer.cells[row * layer.columns + column] = id
    }

    fun paint(layer: TileLayer, column: Int, row: Int, brush: Int, size: Int = 1) {
        val radius = size / 2
        for (r in row - radius..row - radius + size - 1) for (c in column - radius..column - radius + size - 1) {
            set(layer, c, r, brush)
        }
    }

    fun rectangle(layer: TileLayer, x0: Int, y0: Int, x1: Int, y1: Int, brush: Int) {
        for (r in minOf(y0, y1)..maxOf(y0, y1)) for (c in minOf(x0, x1)..maxOf(x0, x1)) set(layer, c, r, brush)
    }

    /** 4-connected flood fill over cells sharing the start value. */
    fun flood(layer: TileLayer, column: Int, row: Int, brush: Int): Int {
        if (!inside(layer, column, row)) return 0
        val from = get(layer, column, row)
        if (from == brush) return 0
        var painted = 0
        val stack = IntArray(layer.columns * 2 + 64)
        val seen = BooleanArray(layer.cells.size)
        var top = 0
        stack[top++] = row * layer.columns + column
        while (top > 0) {
            val index = stack[--top]
            if (index < 0 || index >= layer.cells.size || seen[index] || layer.cells[index] != from) continue
            seen[index] = true
            layer.cells[index] = brush
            painted++
            val c = index % layer.columns; val r = index / layer.columns
            if (c > 0) stack[top++] = index - 1
            if (c < layer.columns - 1) stack[top++] = index + 1
            if (r > 0) stack[top++] = index - layer.columns
            if (r < layer.rows - 1) stack[top++] = index + layer.columns
        }
        return painted
    }

    /** Terrain variant from painted neighbours: bit 1 north, 2 east, 4 south, 8 west. */
    fun autotile(layer: TileLayer, column: Int, row: Int, first: Int): Int {
        var mask = 0
        if (get(layer, column, row + 1) != 0) mask = mask or 1
        if (get(layer, column + 1, row) != 0) mask = mask or 2
        if (get(layer, column, row - 1) != 0) mask = mask or 4
        if (get(layer, column - 1, row) != 0) mask = mask or 8
        return first + mask
    }

    fun refreshAuto(layer: TileLayer) {
        for (r in 0 until layer.rows) for (c in 0 until layer.columns) {
            if (layer.cells[r * layer.columns + c] != 0) layer.cells[r * layer.columns + c] = autotile(layer, c, r, layer.count)
        }
    }

    /** Test-facing wrapper used after hand edits so invariant checks stay readable. */
    fun refreshApplied(layer: TileLayer): Int {
        var changed = 0
        for (r in 0 until layer.rows) for (c in 0 until layer.columns) {
            val index = r * layer.columns + c
            if (layer.cells[index] == 0) continue
            layer.cells[index] = autotile(layer, c, r, layer.count)
            changed++
        }
        return changed
    }

    /** World-space AABB of the grid, for fit-to-view and gizmos. */
    fun bounds(layer: TileLayer, at: Entity) = com.badlogic.gdx.math.Rectangle(
        at.transform.x, at.transform.y, (layer.columns * layer.size).toFloat(), (layer.rows * layer.size).toFloat()
    )

    /** World point converted to a cell; null when outside the layer. */
    fun cell(layerAt: Entity, layer: TileLayer, x: Float, y: Float): Pair<Int, Int>? {
        val c = kotlin.math.floor((x - layerAt.transform.x) / layer.size).toInt()
        val r = kotlin.math.floor((y - layerAt.transform.y) / layer.size).toInt()
        return if (inside(layer, c, r)) c to r else null
    }

    /** Snapshot copy, used for one undo step covering a stroke. */
    fun copy(layer: TileLayer) = TileLayer(layer.columns, layer.rows, layer.size).apply {
        image = layer.image; solid = layer.solid; auto = layer.auto
        animated = layer.animated; count = layer.count; fps = layer.fps
        layer.cells.copyInto(cells)
    }
}
