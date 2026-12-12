package dev.first2d.projects

import dev.first2d.engine.tile.*
import org.json.JSONArray

/** Horizontal runs [row, column, length, sprite key, collision]. Never expand unbounded input. */
internal object TerrainJson {
    fun encode(tiles: TileMap) = JSONArray().apply {
        for ((y, row) in tiles.rows.toSortedMap()) {
            val columns = row.keys.sorted()
            var cursor = 0
            while (cursor < columns.size) {
                val x = columns[cursor]
                val tile = row.getValue(x)
                var length = 1
                while (row[x + length] == tile) length++
                put(JSONArray().put(y).put(x).put(length).put(tile.key).put(tile.collision.name))
                cursor += length
            }
        }
    }
    fun decode(data: JSONArray): TileMap {
        val rows = mutableMapOf<Int, MutableMap<Int, Tile>>()
        var count = 0
        for (i in 0 until data.length()) {
            val run = data.getJSONArray(i)
            val y = run.getInt(0); val x = run.getInt(1); val length = run.getInt(2)
            require(y in 0..269 && x in 0..479 && length in 1..(480 - x)) { "Invalid terrain run." }
            count += length
            require(count <= MAX_TILES) { "Too many terrain tiles." }
            val tile = Tile(run.getString(3), Collision.valueOf(run.getString(4)))
            val row = rows.getOrPut(y) { mutableMapOf() }
            repeat(length) { require(row.put(x + it, tile) == null) { "Overlapping terrain runs." } }
        }
        return TileMap(rows)
    }
}
