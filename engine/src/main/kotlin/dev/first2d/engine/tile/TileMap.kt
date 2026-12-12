package dev.first2d.engine.tile

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import kotlin.math.floor

const val TILE = 32
const val MAX_TILES = 16_384

enum class Collision(val title: String) { WALL("Solid"), LEDGE("One-way"), PASS("Scenery") }

data class Tile(val key: String, val collision: Collision) {
    init { require(key.isNotBlank()) }
}

data class Cell(val x: Int, val y: Int) {
    val bounds get() = Box((x * TILE).toFloat(), (y * TILE).toFloat(), TILE.toFloat(), TILE.toFloat())
    companion object {
        fun at(point: Point) = Cell(floor(point.x / TILE).toInt(), floor(point.y / TILE).toInt())
    }
}

/** Sparse persistent rows: history snapshots only copy rows touched by the last brush stroke. */
data class TileMap(val rows: Map<Int, Map<Int, Tile>> = emptyMap()) {
    val count = rows.values.sumOf { it.size }
    private val maxX = rows.values.maxOfOrNull { it.keys.maxOrNull() ?: -1 } ?: -1
    private val maxY = rows.keys.maxOrNull() ?: -1
    val keys = rows.values.flatMap { row -> row.values.map { it.key } }.toSet()
    val hasCollision = rows.values.any { row -> row.values.any { it.collision != Collision.PASS } }

    init {
        require(count <= MAX_TILES) { "A scene can contain up to $MAX_TILES tiles." }
        require(rows.keys.all { it in 0..269 } && rows.values.all { row ->
            row.isNotEmpty() && row.keys.all { it in 0..479 }
        }) { "Invalid tile coordinates." }
    }
    fun fits(world: Box) = maxX * TILE < world.w && maxY * TILE < world.h
    operator fun get(cell: Cell) = rows[cell.y]?.get(cell.x)

    fun paint(changes: Map<Cell, Tile?>): TileMap {
        if (changes.isEmpty()) return this
        val copy = rows.toMutableMap()
        for ((y, edits) in changes.entries.groupBy { it.key.y }) {
            val row = rows[y].orEmpty().toMutableMap()
            for ((cell, tile) in edits) {
                if (tile == null) row.remove(cell.x) else row[cell.x] = tile
            }
            if (row.isEmpty()) copy.remove(y) else copy[y] = row
        }
        return TileMap(copy)
    }

    /** Both physics and rendering visit only the cells in their small query rectangle. */
    inline fun visit(area: Box, draw: (x: Int, y: Int, tile: Tile) -> Unit) {
        if (rows.isEmpty() || area.w <= 0 || area.h <= 0) return
        val x0 = floor(area.x / TILE).toInt().coerceAtLeast(0)
        val x1 = floor(area.right / TILE).toInt().coerceAtMost(479)
        val y0 = floor(area.y / TILE).toInt().coerceAtLeast(0)
        val y1 = floor(area.bottom / TILE).toInt().coerceAtMost(269)
        for (y in y0..y1) {
            val row = rows[y] ?: continue
            if (row.size * 2 < x1 - x0) {
                for ((x, tile) in row) if (x in x0..x1) draw(x, y, tile)
            } else for (x in x0..x1) row[x]?.let { draw(x, y, it) }
        }
    }
}
