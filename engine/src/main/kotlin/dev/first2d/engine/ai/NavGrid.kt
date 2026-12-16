package dev.first2d.engine.ai

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.Role
import dev.first2d.engine.scene.Scene
import dev.first2d.engine.scene.moves
import dev.first2d.engine.scene.sensor
import dev.first2d.engine.tile.Cell
import dev.first2d.engine.tile.Collision
import dev.first2d.engine.tile.TILE
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Uniform grid of walkable cells over a region of the world. Blocking geometry is baked once per
 * scene load; [findPath] is A* with octile distance, no corner cutting and string-pulled waypoints.
 * Deterministic: ties expand in cell order, so a recording replays the same route.
 */
class NavGrid(
    val columns: Int,
    val rows: Int,
    val cell: Float,
    val origin: Point,
    private val blocked: BooleanArray,
) {
    init {
        require(columns in 1..MAX_SIDE && rows in 1..MAX_SIDE && cell > 0f && cell.isFinite())
        require(blocked.size == columns * rows)
    }

    /** Reused by every search so a path request allocates only its result. */
    private class Scratch(n: Int) {
        val g = FloatArray(n)
        val cameFrom = IntArray(n)
        val closed = BooleanArray(n)
        val seen = IntArray(n)
        var generation = 0
        val heap = IntArray(n + 1)
        val cost = FloatArray(n + 1)
        val place = IntArray(n)
        var size = 0
    }

    private val scratch = Scratch(columns * rows)

    val cells get() = columns * rows
    fun inside(cx: Int, cy: Int) = cx in 0 until columns && cy in 0 until rows
    fun index(cx: Int, cy: Int) = if (inside(cx, cy)) cy * columns + cx else -1
    fun columnOf(index: Int) = index % columns
    fun rowOf(index: Int) = index / columns

    /** Cell containing [point], or -1 outside the grid. */
    fun indexAt(point: Point): Int {
        val cx = floor((point.x - origin.x) / cell).toInt()
        val cy = floor((point.y - origin.y) / cell).toInt()
        return index(cx, cy)
    }

    fun isBlocked(cx: Int, cy: Int): Boolean = !inside(cx, cy) || blocked[cy * columns + cx]
    fun isBlocked(index: Int): Boolean = index < 0 || blocked[index]
    val blockedCount get() = blocked.count { it }

    fun center(index: Int): Point = Point(origin.x + (columnOf(index) + .5f) * cell, origin.y + (rowOf(index) + .5f) * cell)
    fun bounds(index: Int): Box = Box(origin.x + columnOf(index) * cell, origin.y + rowOf(index) * cell, cell, cell)

    /** Centre of the nearest open cell within twelve rings, or null when the neighbourhood is sealed. */
    fun nearestOpen(point: Point): Point? {
        val start = indexAt(point)
        if (start < 0) return null
        if (!blocked[start]) return center(start)
        val cx = columnOf(start); val cy = rowOf(start)
        for (ring in 1..12) for (dy in -ring..ring) for (dx in -ring..ring) {
            if (abs(dx) != ring && abs(dy) != ring) continue
            val i = index(cx + dx, cy + dy)
            if (i >= 0 && !blocked[i]) return center(i)
        }
        return null
    }

    /** Block or open one cell, for doors that change while the scene runs. */
    fun setBlocked(cx: Int, cy: Int, value: Boolean) {
        val i = index(cx, cy)
        if (i >= 0) blocked[i] = value
    }

    /**
     * World-space route from [from] to [to]. The start is never included; the destination is the
     * exact [to] when its cell is open, otherwise the centre of the nearest open cell. Empty when
     * no route exists within [maxVisited] expansions.
     */
    fun findPath(from: Point, to: Point, maxVisited: Int = 4096): List<Point> {
        require(maxVisited > 0)
        val start = indexAt(from)
        var goal = indexAt(to)
        if (start < 0 || goal < 0) return emptyList()
        val exact = !blocked[goal]
        if (!exact) goal = nearestOpen(to)?.let { indexAt(it) } ?: return emptyList()
        if (start == goal) return if (exact) listOf(to) else listOf(center(goal))

        val s = scratch
        val stamp = ++s.generation
        val heap = s.heap; val cost = s.cost; val place = s.place
        s.size = 0
        fun push(node: Int, estimate: Float) {
            var i = place[node]
            if (i < 0) { i = s.size++; place[node] = i }
            heap[i] = node; cost[i] = estimate
            while (i > 0) {
                val parent = (i - 1) shr 1
                if (cost[parent] <= cost[i]) break
                val n = heap[parent]; val c = cost[parent]
                heap[parent] = heap[i]; cost[parent] = cost[i]
                heap[i] = n; cost[i] = c
                place[heap[parent]] = parent; place[heap[i]] = i
                i = parent
            }
        }
        fun pop(): Int {
            val top = heap[0]
            place[top] = -1
            s.size--
            if (s.size > 0) {
                heap[0] = heap[s.size]; cost[0] = cost[s.size]; place[heap[0]] = 0
                var i = 0
                while (true) {
                    val l = 2 * i + 1; val r = l + 1
                    var m = i
                    if (l < s.size && cost[l] < cost[m]) m = l
                    if (r < s.size && cost[r] < cost[m]) m = r
                    if (m == i) break
                    val n = heap[m]; val c = cost[m]
                    heap[m] = heap[i]; cost[m] = cost[i]
                    heap[i] = n; cost[i] = c
                    place[heap[m]] = m; place[heap[i]] = i
                    i = m
                }
            }
            return top
        }
        fun heuristic(node: Int): Float {
            val dx = abs(columnOf(node) - columnOf(goal)); val dy = abs(rowOf(node) - rowOf(goal))
            return (dx + dy) + (SQRT2 - 2f) * minOf(dx, dy)
        }
        s.seen[start] = stamp; s.g[start] = 0f; s.cameFrom[start] = -1; s.closed[start] = false; place[start] = -1
        push(start, heuristic(start))
        var found = false
        var expansions = 0
        while (s.size > 0) {
            val current = pop()
            if (current == goal) { found = true; break }
            if (s.closed[current]) continue
            s.closed[current] = true
            if (++expansions > maxVisited) break
            val cx = columnOf(current); val cy = rowOf(current)
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val n = index(cx + dx, cy + dy)
                if (n < 0 || blocked[n]) continue
                // No cutting corners: both orthogonal neighbours of a diagonal step must be open.
                if (dx != 0 && dy != 0 && (isBlocked(cx + dx, cy) || isBlocked(cx, cy + dy))) continue
                val candidate = s.g[current] + if (dx != 0 && dy != 0) SQRT2 else 1f
                val fresh = s.seen[n] != stamp
                if (fresh) { s.seen[n] = stamp; s.closed[n] = false; s.g[n] = Float.MAX_VALUE; place[n] = -1 }
                if (candidate < s.g[n]) {
                    s.g[n] = candidate; s.cameFrom[n] = current
                    push(n, candidate + heuristic(n))
                }
            }
        }
        if (!found) return emptyList()
        val raw = ArrayList<Point>()
        var cursor = goal
        while (cursor != start && cursor >= 0) { raw += center(cursor); cursor = s.cameFrom[cursor] }
        raw.reverse()
        if (exact) raw[raw.lastIndex] = to
        return smooth(from, raw)
    }

    /** Whether a straight walk from [a] to [b] stays on open cells without slipping through corners. */
    fun lineOfSight(a: Point, b: Point): Boolean {
        val steps = (a.distanceTo(b) / (cell * .25f)).toInt().coerceAtLeast(1)
        var last = -1
        for (i in 0..steps) {
            val current = indexAt(a.lerp(b, i.toFloat() / steps))
            if (current < 0 || blocked[current]) return false
            if (last >= 0 && current != last) {
                val dx = columnOf(current) - columnOf(last); val dy = rowOf(current) - rowOf(last)
                if (dx != 0 && dy != 0 && (isBlocked(columnOf(last) + dx, rowOf(last)) || isBlocked(columnOf(last), rowOf(last) + dy))) return false
            }
            last = current
        }
        return true
    }

    private fun smooth(from: Point, raw: List<Point>): List<Point> {
        if (raw.size <= 1) return raw
        val out = ArrayList<Point>(raw.size)
        var anchor = from
        var i = 0
        while (i < raw.size) {
            var furthest = i
            for (j in raw.size - 1 downTo i) if (lineOfSight(anchor, raw[j])) { furthest = j; break }
            out += raw[furthest]
            anchor = raw[furthest]
            i = furthest + 1
        }
        return out
    }

    companion object {
        const val MAX_CELLS = 16_384
        const val MAX_SIDE = 1024
        private const val SQRT2 = 1.41421356f
        val OBSTACLES = setOf(Role.SOLID, Role.BLOCK)

        /**
         * Bake the static geometry of [scene] over [region]. Cells overlapping platforms, walls, solid
         * tiles or [extra] boxes become blocked. [inflate] grows obstacles by an agent's half-size.
         * The grid always covers all of [region]: the last row and column extend past it when its
         * size is not a whole number of cells, so no point inside is ever unreachable.
         */
        fun of(scene: Scene, region: Box, cell: Int = TILE, inflate: Float = 0f, extra: List<Box> = emptyList()): NavGrid {
            require(cell > 0 && inflate >= 0f && inflate.isFinite()) { "Invalid navigation cell or inflation." }
            val columns = ceil(region.w / cell).toInt().coerceAtLeast(1)
            val rows = ceil(region.h / cell).toInt().coerceAtLeast(1)
            require(columns * rows <= MAX_CELLS) { "Navigation region is too large; use a coarser cell." }
            val blocked = BooleanArray(columns * rows)
            val origin = Point(region.x, region.y)
            fun mark(box: Box) {
                val grown = box.inset(-inflate)
                // Half-open coverage: geometry that ends exactly on a cell edge does not touch the next cell.
                val x0 = floor((grown.x - origin.x) / cell).toInt().coerceIn(0, columns - 1)
                val x1 = (ceil((grown.right - origin.x) / cell - 1e-4f).toInt() - 1).coerceIn(0, columns - 1)
                val y0 = floor((grown.y - origin.y) / cell).toInt().coerceIn(0, rows - 1)
                val y1 = (ceil((grown.bottom - origin.y) / cell - 1e-4f).toInt() - 1).coerceIn(0, rows - 1)
                for (y in y0..y1) for (x in x0..x1) blocked[y * columns + x] = true
            }
            for (obj in scene.objects) if (obj.role in OBSTACLES && obj.visible && !obj.moves) mark(obj.sensor())
            for (box in extra) mark(box)
            scene.tiles.visit(region) { x, y, tile -> if (tile.collision == Collision.WALL) mark(Cell(x, y).bounds) }
            return NavGrid(columns, rows, cell.toFloat(), origin, blocked)
        }

        /** Smallest power-of-two multiple of the tile size whose grid over [region] fits the cell budget. */
        fun fittingCell(region: Box): Int {
            var cell = TILE
            while (cell < 4096 && ceil(region.w / cell).toLong() * ceil(region.h / cell).toLong() > MAX_CELLS) cell *= 2
            return cell
        }
    }
}
