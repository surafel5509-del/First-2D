package dev.kingdomsofwar.world

import dev.first2d.engine.core.Point
import dev.kingdomsofwar.data.BuildingInstance
import dev.kingdomsofwar.data.BuildingType
import dev.kingdomsofwar.data.ObstacleInstance
import kotlin.math.floor
import kotlin.math.roundToInt

enum class TileKind { GRASS, GRASS_ALT, ROAD, RIVER, BRIDGE, LAKE, MOUNTAIN, BORDER }

/**
 * 32x32 fantasy kingdom map using a crisp 3/4 top-down tile coordinate system (44px world units/tile).
 * Top-down 3/4 keeps touch placement, walls, battles, and sightlines ultra-readable on phones & tablets.
 */
object KingdomMap {
    const val GRID = 32
    const val TILE = 44f
    const val WORLD_W = GRID * TILE
    const val WORLD_H = GRID * TILE

    // Playable buildable courtyard inside scenic forest/river/mountain border
    const val BUILD_MIN = 3
    const val BUILD_MAX = 28 // inclusive (26x26 buildable zone)

    val terrain: Array<Array<TileKind>> = Array(GRID) { y ->
        Array(GRID) { x -> computeTerrain(x, y) }
    }

    private fun computeTerrain(x: Int, y: Int): TileKind {
        // Scenic river flowing along eastern edge with two wooden bridges
        if (x in 29..30 && y in 0 until GRID) {
            return if (y in 13..15 || y in 23..24) TileKind.BRIDGE else TileKind.RIVER
        }
        // Small sparkling lake in south-west corner
        if ((x - 1) * (x - 1) + (y - 29) * (y - 29) <= 9) return TileKind.LAKE
        // Northern mountain foothills
        if (y <= 1 && (x in 4..11 || x in 20..27)) return TileKind.MOUNTAIN
        // Outer forest edge
        if (x < BUILD_MIN || x > BUILD_MAX || y < BUILD_MIN || y > BUILD_MAX) return TileKind.BORDER
        // Decorative cobblestone roads meeting at Town Hall center (crossroads)
        if ((y == 15 && x in 3..28) || (x == 15 && y in 3..28)) return TileKind.ROAD
        return if ((x + y) % 2 == 0) TileKind.GRASS else TileKind.GRASS_ALT
    }

    fun tileAt(gx: Int, gy: Int): TileKind =
        if (gx in 0 until GRID && gy in 0 until GRID) terrain[gy][gx] else TileKind.BORDER

    fun isBuildableTile(gx: Int, gy: Int): Boolean =
        gx in BUILD_MIN..BUILD_MAX && gy in BUILD_MIN..BUILD_MAX &&
            tileAt(gx, gy) !in setOf(TileKind.RIVER, TileKind.LAKE, TileKind.MOUNTAIN, TileKind.BORDER)

    fun gridToWorld(gx: Float, gy: Float): Point = Point(gx * TILE, gy * TILE)
    fun worldToGrid(wx: Float, wy: Float): Pair<Int, Int> =
        floor(wx / TILE).toInt() to floor(wy / TILE).toInt()

    fun buildingCenterWorld(b: BuildingInstance): Point =
        Point((b.gridX + b.type.sizeTiles / 2f) * TILE, (b.gridY + b.type.sizeTiles / 2f) * TILE)

    fun canPlace(
        type: BuildingType,
        gx: Int,
        gy: Int,
        buildings: List<BuildingInstance>,
        obstacles: List<ObstacleInstance>,
        ignoreBuildingId: String? = null,
    ): Boolean {
        val sz = type.sizeTiles
        for (dy in 0 until sz) for (dx in 0 until sz) {
            val tx = gx + dx; val ty = gy + dy
            if (!isBuildableTile(tx, ty)) return false
        }
        val r1 = gx + sz; val b1 = gy + sz
        for (other in buildings) {
            if (other.id == ignoreBuildingId) continue
            val osz = other.type.sizeTiles
            if (gx < other.gridX + osz && r1 > other.gridX && gy < other.gridY + osz && b1 > other.gridY) return false
        }
        for (obs in obstacles) {
            val osz = obs.sizeTiles
            if (gx < obs.gridX + osz && r1 > obs.gridX && gy < obs.gridY + osz && b1 > obs.gridY) return false
        }
        return true
    }

    fun buildingAt(gx: Int, gy: Int, buildings: List<BuildingInstance>): BuildingInstance? =
        buildings.lastOrNull { b ->
            gx in b.gridX until (b.gridX + b.type.sizeTiles) &&
                gy in b.gridY until (b.gridY + b.type.sizeTiles)
        }

    fun obstacleAt(gx: Int, gy: Int, obstacles: List<ObstacleInstance>): ObstacleInstance? =
        obstacles.firstOrNull { o ->
            gx in o.gridX until (o.gridX + o.sizeTiles) &&
                gy in o.gridY until (o.gridY + o.sizeTiles)
        }

    /** True if a battle troop can be deployed at world coordinates (must be outside building footprints). */
    fun canDeployAt(gx: Int, gy: Int, buildings: List<BuildingInstance>): Boolean {
        if (gx !in 1 until GRID - 1 || gy !in 1 until GRID - 1) return false
        val t = tileAt(gx, gy)
        if (t == TileKind.RIVER || t == TileKind.LAKE || t == TileKind.MOUNTAIN) return false
        // Keep 1-tile forbidden halo around non-trap buildings
        for (b in buildings) {
            if (b.type.isTrap) continue
            val minX = b.gridX - 1
            val maxX = b.gridX + b.type.sizeTiles
            val minY = b.gridY - 1
            val maxY = b.gridY + b.type.sizeTiles
            if (gx in minX..maxX && gy in minY..maxY) return false
        }
        return true
    }

    fun clampedTile(v: Float): Int = v.roundToInt().coerceIn(BUILD_MIN, BUILD_MAX)

    /** Decor props around the scenic border outside the playable courtyard (never block gameplay). */
    data class ScenicProp(val sprite: String, val x: Float, val y: Float, val w: Float, val h: Float)

    val scenicProps: List<ScenicProp> = buildList {
        // Northern mountain range
        for (mx in listOf(4, 7, 10, 21, 24, 27)) {
            add(ScenicProp("sprites/mountain_peak.png", mx * TILE, 0.2f * TILE, 128f, 106f))
        }
        // Perimeter forest pines, oaks, golden trees, rocks
        var seed = 42
        fun nextInt(max: Int): Int {
            seed = (seed * 1103515245 + 12345) and 0x7fffffff
            return seed % max
        }
        val trees = listOf("sprites/tree_pine.png", "sprites/tree_oak.png", "sprites/tree_golden.png")
        for (x in 0 until GRID step 2) {
            add(ScenicProp(trees[nextInt(3)], x * TILE + 8f, 1.3f * TILE, 58f, 68f))
            if (x > 5) add(ScenicProp(trees[nextInt(3)], x * TILE + 4f, 29.4f * TILE, 58f, 68f))
        }
        for (y in 3 until GRID - 2 step 2) {
            add(ScenicProp(trees[nextInt(3)], 0.5f * TILE, y * TILE, 58f, 68f))
            if (y % 4 == 1) add(ScenicProp("sprites/bush_berry.png", 1.8f * TILE, y * TILE + 12f, 38f, 28f))
            if (y !in 13..15 && y !in 23..24) {
                add(ScenicProp(trees[nextInt(3)], 30.8f * TILE, y * TILE, 56f, 66f))
            }
        }
        add(ScenicProp("sprites/rock_cluster.png", 2.0f * TILE, 26.8f * TILE, 58f, 46f))
        add(ScenicProp("sprites/rock_cluster.png", 17.5f * TILE, 1.6f * TILE, 54f, 42f))
    }
}
