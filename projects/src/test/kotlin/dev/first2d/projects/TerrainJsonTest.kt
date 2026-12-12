package dev.first2d.projects

import dev.first2d.engine.tile.*
import org.json.JSONArray
import kotlin.test.*

class TerrainJsonTest {
    @Test fun runEncodingRoundTripAndBoundsChecks() {
        val tile = Tile("sod", Collision.WALL)
        val grid = TileMap().paint((1..25).associate { Cell(it, 11) to tile })
        val runs = TerrainJson.encode(grid)
        assertEquals(1, runs.length())
        assertEquals(grid, TerrainJson.decode(runs))
        val blank = Template.BLANK.create("Map")
        val project = blank.replace(blank.scene.copy(tiles = grid))
        assertEquals(project, ProjectJson.decode(ProjectJson.encode(project)))
        assertFails { TerrainJson.decode(JSONArray("[[0,1,500000,\"brick\",\"WALL\"]]")) }
        assertFails { TerrainJson.decode(runs.put(runs.getJSONArray(0))) }
    }
}
