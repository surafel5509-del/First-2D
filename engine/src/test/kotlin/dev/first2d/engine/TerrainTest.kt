package dev.first2d.engine

import dev.first2d.engine.core.Box
import dev.first2d.engine.physics.*
import dev.first2d.engine.scene.Transform
import dev.first2d.engine.tile.*
import kotlin.test.*

class TerrainTest {
    private val wall = Tile("brick", Collision.WALL)
    private val ledge = Tile("plank", Collision.LEDGE)
    private val grid = TileMap().paint(mapOf(Cell(3, 2) to wall, Cell(3, 6) to ledge,
        Cell(4, 5) to Tile("flowers", Collision.PASS)))

    @Test fun sparseEditsAndRectangularQueries() {
        val next = grid.paint(mapOf(Cell(3, 2) to null, Cell(417, 130) to wall))
        assertSame(grid.rows[6], next.rows[6])
        assertEquals(wall, grid[Cell(3, 2)]); assertNull(next[Cell(3, 2)])
        val found = mutableListOf<Tile>()
        next.visit(Box(91f, 181f, 30f, 35f)) { _, _, tile -> found.add(tile) }
        assertEquals(listOf(ledge), found)
        assertFalse(next.fits(Box(0f, 0f, 960f, 540f)))
    }
    @Test fun continuousSweepsRespectAllThreeTileTypes() {
        val field = CollisionField(emptyList(), grid)
        val rect = Box(98f, 8f, 28f, 20f)
        assertEquals(36f, field.vertical(rect, 800f))
        assertEquals(-54f, field.vertical(rect.copy(y = 150f), -300f))
        assertEquals(72f, field.vertical(rect.copy(y = 100f), 250f))
        assertEquals(-144f, field.vertical(rect.copy(y = 240f), -300f))
        assertEquals(300f, field.vertical(rect.copy(x = 132f), 300f))
        assertEquals(58f, field.horizontal(rect.copy(x = 10f, y = 70f), 190f))
        assertEquals(-42f, field.horizontal(rect.copy(x = 170f, y = 70f), -100f))
        assertEquals(190f, field.horizontal(rect.copy(x = 10f, y = 201f), 190f))
    }
    @Test fun landingAndWalkingAwayFromATile() {
        val body = PlatformBody(Transform(109f, 30f, 20f, 20f), emptyList(), tiles = grid)
        repeat(60) { body.step(0, false, 1f / 120) }
        assertTrue(body.grounded); assertEquals(54f, body.transform.y, .01f)
        repeat(45) { body.step(1, false, 1f / 120) }
        assertFalse(body.grounded); assertTrue(body.transform.y > 54)
    }
}
