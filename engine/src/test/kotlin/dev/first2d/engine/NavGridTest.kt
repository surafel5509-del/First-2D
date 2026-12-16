package dev.first2d.engine

import dev.first2d.engine.ai.Chasers
import dev.first2d.engine.ai.NavGrid
import dev.first2d.engine.behaviour.Chase
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.tile.Collision
import dev.first2d.engine.tile.Tile
import dev.first2d.engine.tile.TileMap
import kotlin.math.abs
import kotlin.test.*

class NavGridTest {
    private fun solid(name: String, x: Float, y: Float, w: Float, h: Float, role: Role = Role.SOLID) =
        GameObject(name, Transform(x, y, w, h), Sprite("pilot"), role)

    private fun length(route: List<Point>, from: Point): Float {
        var total = 0f; var at = from
        for (p in route) { total += at.distanceTo(p); at = p }
        return total
    }

    /** Samples the whole route and checks the walker never stands in a blocked cell. */
    private fun assertWalkable(grid: NavGrid, from: Point, route: List<Point>) {
        var at = from
        for (p in route) {
            val steps = (at.distanceTo(p) / 4f).toInt().coerceAtLeast(1)
            for (i in 0..steps) {
                val cell = grid.indexAt(at.lerp(p, i.toFloat() / steps))
                assertTrue(cell >= 0 && !grid.isBlocked(cell), "segment $at -> $p crosses a blocked cell")
            }
            at = p
        }
    }

    @Test fun bakingMarksPlatformsWallsAndSolidTilesButNotHiddenOrMovingProps() {
        val tiles = TileMap(mapOf(
            12 to mapOf(25 to Tile("stone", Collision.WALL)),
            13 to mapOf(25 to Tile("stone", Collision.WALL)),
            14 to mapOf(25 to Tile("stone", Collision.WALL), 20 to Tile("grass", Collision.PASS)),
            3 to mapOf(21 to Tile("ledge", Collision.LEDGE)),
        ))
        val scene = Scene(objects = listOf(
            solid("Platform", 160f, 96f, 128f, 32f),
            solid("Wall", 200f, 300f, 64f, 64f, Role.BLOCK),
            solid("Hidden", 600f, 100f, 64f, 64f, Role.BLOCK).copy(visible = false),
            solid("Lift", 700f, 400f, 64f, 32f).copy(components = Components(dx = 100, dy = 0, periodMs = 1000)),
            solid("Bush", 100f, 500f, 64f, 32f, Role.DECOR),
        ), tiles = tiles)
        val grid = NavGrid.of(scene, scene.world.bounds)
        // 540 is not a whole number of cells: the last row extends past the world so the floor is walkable.
        assertEquals(30, grid.columns); assertEquals(17, grid.rows); assertEquals(32f, grid.cell)
        assertEquals(Point.ZERO, grid.origin); assertEquals(510, grid.cells)
        // Platform 4 x 2 cells, wall 3 x 3, three solid tiles; the hidden wall, the lift, the bush and the scenery tiles are not obstacles.
        assertEquals(20, grid.blockedCount)
        assertTrue(grid.isBlocked(3, 2)); assertTrue(grid.isBlocked(6, 3)); assertFalse(grid.isBlocked(7, 2))
        assertTrue(grid.isBlocked(5, 8)); assertTrue(grid.isBlocked(7, 10)); assertFalse(grid.isBlocked(4, 8))
        assertTrue(grid.isBlocked(25, 12)); assertTrue(grid.isBlocked(25, 14)); assertFalse(grid.isBlocked(26, 12), "a tile never spills into its neighbour")
        assertFalse(grid.isBlocked(20, 2), "scenery tiles"); assertFalse(grid.isBlocked(21, 3), "one-way ledges")
        assertFalse(grid.isBlocked(18, 3), "hidden walls do not block"); assertFalse(grid.isBlocked(21, 12), "moving platforms do not block")
        assertTrue(grid.isBlocked(-1, 0)); assertTrue(grid.isBlocked(30, 0)); assertTrue(grid.isBlocked(0, 17), "outside is blocked")
        assertFalse(grid.isBlocked(0, 0))
        assertEquals(0, grid.index(0, 0)); assertEquals(29 + 16 * 30, grid.index(29, 16)); assertEquals(-1, grid.index(30, 16))
        assertEquals(29, grid.columnOf(509)); assertEquals(16, grid.rowOf(509))
        assertEquals(Point(16f, 16f), grid.center(0)); assertEquals(Box(64f, 96f, 32f, 32f), grid.bounds(2 + 3 * 30))
        assertEquals(2 + 6 * 30, grid.indexAt(Point(80f, 208f)))

        val fat = NavGrid.of(scene, scene.world.bounds, inflate = 16f)
        // Every obstacle grows by one cell on each side: 12 + 16 + 15.
        assertEquals(43, fat.blockedCount)
        assertTrue(fat.isBlocked(2, 2)); assertTrue(fat.isBlocked(7, 3)); assertFalse(fat.isBlocked(1, 2)); assertFalse(fat.isBlocked(4, 4), "inflation follows the geometry, not a fixed ring")
        assertTrue(fat.isBlocked(24, 11)); assertTrue(fat.isBlocked(26, 15)); assertFalse(fat.isBlocked(23, 11))
        assertFalse(fat.isBlocked(18, 3), "still only authored, visible, static obstacles")
    }

    @Test fun routesDetourAroundWallsWithStringPulledWaypoints() {
        val wall = Box(448f, 84f, 64f, 372f)
        val scene = Scene(objects = listOf(solid("Wall", 480f, 270f, 64f, 372f, Role.BLOCK)))
        val grid = NavGrid.of(scene, scene.world.bounds)
        assertTrue(grid.isBlocked(14, 8)); assertFalse(grid.isBlocked(14, 1)); assertFalse(grid.isBlocked(14, 15))
        val from = Point(100f, 270f); val to = Point(860f, 270f)
        val route = grid.findPath(from, to)
        assertTrue(route.size in 2..4, "a detour needs only its corners, had ${route.size}")
        assertEquals(to, route.last(), "the exact destination ends the route")
        assertFalse(route.contains(from), "the start is never included")
        val travelled = length(route, from)
        assertTrue(travelled > from.distanceTo(to) + 60f, "must leave the straight line")
        assertTrue(travelled < 1000f, "but not wander: $travelled")
        for (p in route) assertFalse(wall.contains(p), "$p is inside the wall")
        assertWalkable(grid, from, route)
        assertFalse(grid.lineOfSight(from, to)); assertTrue(grid.lineOfSight(from, Point(100f, 48f)))
        assertTrue(grid.lineOfSight(from, Point(100f, 270f)), "a zero-length look is fine")
        // The same detour exists in reverse; string pulling is greedy, so its corners may differ slightly.
        assertTrue(abs(travelled - length(grid.findPath(to, from), to)) < 20f)
    }

    @Test fun sealedRoomsUnreachableGoalsAndOutOfGridPointsReturnNoRoute() {
        val room = listOf(
            solid("Top", 400f, 110f, 200f, 20f, Role.BLOCK), solid("Bottom", 400f, 310f, 200f, 20f, Role.BLOCK),
            solid("Left", 310f, 210f, 20f, 220f, Role.BLOCK), solid("Right", 490f, 210f, 20f, 220f, Role.BLOCK),
            solid("Pillar", 352f, 96f, 60f, 60f, Role.BLOCK),
        )
        val grid = NavGrid.of(Scene(objects = room), Box(0f, 0f, 960f, 540f))
        val inside = Point(400f, 208f)
        assertTrue(grid.findPath(inside, Point(100f, 100f)).isEmpty(), "no way out of a sealed room")
        assertTrue(grid.findPath(Point(100f, 100f), inside).isEmpty(), "and no way in")
        assertEquals(listOf(Point(352f, 176f)), grid.findPath(inside, Point(352f, 176f)), "the room's interior is walkable")
        assertEquals(listOf(Point(60f, 55f)), grid.findPath(Point(50f, 50f), Point(60f, 55f)), "same cell: only the destination")
        assertTrue(grid.findPath(Point(-10f, 50f), Point(100f, 50f)).isEmpty(), "start outside the grid")
        assertTrue(grid.findPath(Point(50f, 50f), Point(5000f, 50f)).isEmpty(), "goal outside the grid")
        assertTrue(grid.findPath(Point(50f, 50f), Point(50f, 600f)).isEmpty(), "below the last row")
        assertEquals(Point(900f, 530f), grid.findPath(Point(100f, 100f), Point(900f, 530f)).last(), "the partial last row is walkable")
        // A goal inside a wall snaps to the nearest open cell, ring by ring, top-left first.
        assertEquals(Point(336f, 48f), grid.nearestOpen(Point(370f, 80f)))
        assertEquals(Point(304f, 48f), grid.findPath(Point(100f, 300f), Point(350f, 90f)).last())
        assertEquals(Point(400f, 208f), grid.nearestOpen(inside), "open points resolve to their own cell centre")
        assertNull(grid.nearestOpen(Point(-5f, 0f)))
        assertFailsWith<IllegalArgumentException> { grid.findPath(inside, Point(100f, 100f), maxVisited = 0) }
        assertTrue(grid.findPath(inside, Point(448f, 272f), maxVisited = 1).isEmpty(), "an exhausted budget gives up")
        assertEquals(1, grid.findPath(inside, Point(448f, 272f)).size, "the opposite corner is a straight walk")
    }

    @Test fun doorsChangeTheGridWhileTheSceneRuns() {
        val grid = NavGrid.of(Scene(), Box(0f, 0f, 960f, 540f))
        assertEquals(0, grid.blockedCount)
        repeat(grid.rows) { grid.setBlocked(5, it, true) }
        assertEquals(17, grid.blockedCount)
        val from = Point(50f, 50f); val to = Point(500f, 50f)
        assertTrue(grid.findPath(from, to).isEmpty(), "a closed door seals the level")
        grid.setBlocked(5, 7, true); grid.setBlocked(5, 7, false)
        val through = grid.findPath(from, to)
        assertTrue(through.isNotEmpty()); assertEquals(to, through.last())
        assertWalkable(grid, from, through)
        assertTrue(through.any { it.y == 240f }, "the only opening is row seven")
        grid.setBlocked(40, 40, true); grid.setBlocked(-1, 0, true)
        assertEquals(16, grid.blockedCount, "cells outside the grid are ignored")
    }

    @Test fun regionBudgetsPickACoarserCellOrRejectTheRequest() {
        assertEquals(32, NavGrid.fittingCell(Box(0f, 0f, 960f, 540f)))
        assertEquals(32, NavGrid.fittingCell(Box(0f, 0f, 4096f, 4096f)), "exactly the cell budget")
        assertEquals(64, NavGrid.fittingCell(Box(0f, 0f, 8192f, 4096f)))
        assertEquals(128, NavGrid.fittingCell(Box(0f, 0f, 15360f, 8640f)), "the largest world")
        val huge = NavGrid.of(Scene(), Box(0f, 0f, 15360f, 8640f), NavGrid.fittingCell(Box(0f, 0f, 15360f, 8640f)))
        assertEquals(120, huge.columns); assertEquals(68, huge.rows); assertEquals(128f, huge.cell)
        assertEquals(Point(0f, 0f), huge.center(0) - Point(64f, 64f))
        assertFailsWith<IllegalArgumentException> { NavGrid.of(Scene(), Box(0f, 0f, 8192f, 8192f)) }
        assertFailsWith<IllegalArgumentException> { NavGrid.of(Scene(), Box(0f, 0f, 960f, 540f), cell = 0) }
        assertFailsWith<IllegalArgumentException> { NavGrid.of(Scene(), Box(0f, 0f, 960f, 540f), inflate = -1f) }
        val extra = NavGrid.of(Scene(), Box(0f, 0f, 960f, 540f), extra = listOf(Box(10f, 10f, 10f, 10f), Box(500f, 500f, 40f, 20f)))
        assertEquals(5, extra.blockedCount, "one cell for the first box; four for the second, which reaches into the partial last row")
        assertTrue(extra.isBlocked(0, 0)); assertTrue(extra.isBlocked(15, 15)); assertTrue(extra.isBlocked(16, 15)); assertTrue(extra.isBlocked(16, 16))
        assertEquals(15 + 9 * 30, extra.indexAt(Point(500f, 300f)))
    }

    @Test fun pursuersShareOneGridDetourAroundWallsAndHoldWhenOutOfRange() {
        val player = GameObject("Player", Transform(860f, 270f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
        val hunter = GameObject("Hunter", Transform(100f, 270f, 40f, 40f), Sprite("pilot"),
            behaviours = listOf(Chase(radius = 900f, speed = 100f, repath = .5f)))
        val far = GameObject("Far", Transform(900f, 500f, 40f, 40f), Sprite("pilot"), behaviours = listOf(Chase(radius = 100f)))
        val child = GameObject("Child", Transform(0f, 0f, 20f, 20f), Sprite("pilot"), parentId = player.id, behaviours = listOf(Chase()))
        val objects = listOf(player, hunter, far, child, solid("Wall", 480f, 270f, 64f, 372f, Role.BLOCK))
        val chasers = Chasers(Scene(objects = objects), objects)
        assertEquals(2, chasers.count, "the player and children never pursue")
        assertNotNull(chasers.nav); assertTrue(chasers.nav!!.blockedCount > 0, "walls are inflated by the pursuers' half-size")
        assertTrue(chasers.nav!!.isBlocked(13, 8)); assertFalse(chasers.nav!!.isBlocked(12, 8))
        val poses = mutableMapOf<String, Transform>()
        val wall = Box(448f, 84f, 64f, 372f)
        var first: Transform? = null
        repeat(1200) {
            chasers.step(1f / 120f, player.transform.position, poses)
            val pose = poses.getValue(hunter.id)
            if (first == null) first = pose
            assertFalse(wall.contains(pose.position), "walked into the wall at ${pose.position}")
        }
        assertEquals(setOf(hunter.id), poses.keys, "only the in-range pursuer moved")
        val final = poses.getValue(hunter.id).position
        assertTrue(final.distanceTo(player.transform.position) < 2f, "reached the player, stopped at $final")
        assertTrue(first!!.position.x > hunter.transform.x, "moving on the very first step")
        assertTrue(final.x > 858f && abs(final.y - 270f) < 2f)
        assertTrue(poses.getValue(hunter.id).rotation.isFinite())
        assertEquals(Chase(radius = 900f, speed = 100f, repath = .5f), hunter.chase)
    }

    @Test fun pursuersWithoutObstaclesWalkStraightAndInvalidateForcesARepath() {
        val player = GameObject("Player", Transform(400f, 100f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
        val hunter = GameObject("Hunter", Transform(100f, 100f, 40f, 40f), Sprite("pilot"), behaviours = listOf(Chase(radius = 480f, speed = 120f)))
        val objects = listOf(player, hunter)
        val chasers = Chasers(Scene(objects = objects), objects)
        assertEquals(0, chasers.nav!!.blockedCount)
        val poses = mutableMapOf<String, Transform>()
        chasers.step(.2f, player.transform.position, poses)
        assertEquals(Point(124f, 100f), poses.getValue(hunter.id).position, "120 units per second towards the player")
        assertEquals(90f, poses.getValue(hunter.id).rotation, .001f, "faces right")
        chasers.step(.2f, Point(148f, 400f), poses)
        assertEquals(Point(148f, 100f), poses.getValue(hunter.id).position, "keeps its route until the next repath")
        chasers.invalidate()
        chasers.step(.2f, Point(148f, 400f), poses)
        assertEquals(Point(148f, 124f), poses.getValue(hunter.id).position, "a stale route is dropped at once")
        assertEquals(180f, poses.getValue(hunter.id).rotation, .001f, "faces down")
        chasers.step(1f, Point(5000f, 100f), poses)
        assertEquals(Point(148f, 124f), poses.getValue(hunter.id).position, "out of range: holds position")
        assertNull(Chasers(Scene(), emptyList()).nav)
    }
}
