package dev.first2d.engine.physics

import dev.first2d.engine.core.Box
import dev.first2d.engine.tile.*
import kotlin.math.*

/** Kinematic sweep against continuous platforms and sparse tiles. No per-tile game objects. */
class CollisionField(
    private val platforms: List<Box>,
    private val tiles: TileMap,
    private val blocks: List<Box> = emptyList(),
    private val movingWalls: List<Box> = emptyList(),
    private val overhead: Boolean = false,
) {
    private inline fun query(area: Box, ledges: Boolean, hit: (Box) -> Unit) {
        if (ledges || overhead) for (box in platforms) hit(box)
        for (box in blocks) hit(box)
        for (box in movingWalls) hit(box)
        tiles.visit(area.inset(-.01f)) { x, y, tile ->
            if (tile.collision == Collision.WALL || ledges && tile.collision == Collision.LEDGE) hit(Cell(x, y).bounds)
        }
    }

    fun horizontal(body: Box, dx: Float): Float {
        if (dx == 0f) return 0f
        var delta = dx
        query(body.copy(x = min(body.x, body.x + dx), w = body.w + abs(dx)), false) { wall ->
            if (body.bottom > wall.y + .01f && body.y < wall.bottom - .01f) {
                if (dx > 0 && body.right <= wall.x + .01f) delta = min(delta, wall.x - body.right)
                if (dx < 0 && body.x >= wall.right - .01f) delta = max(delta, wall.right - body.x)
            }
        }
        return delta
    }
    fun vertical(body: Box, dy: Float, includePlatforms: Boolean = true): Float {
        var delta = dy
        query(body.copy(y = min(body.y, body.y + dy), h = body.h + abs(dy)), dy >= 0 && includePlatforms) { wall ->
            if (body.right > wall.x + .01f && body.x < wall.right - .01f) {
                if (dy >= 0 && body.bottom <= wall.y + .01f) delta = min(delta, wall.y - body.bottom)
                if (dy < 0 && body.y >= wall.bottom - .01f) delta = max(delta, wall.bottom - body.y)
            }
        }
        return delta
    }
}
