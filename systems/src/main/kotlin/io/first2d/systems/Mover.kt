package io.first2d.systems

import io.first2d.engine.*
import kotlin.math.abs
import kotlin.math.floor

/** Static geometry queries shared by movement, triggers and raycasts. */
object Space {
    fun blocker(e: Entity) = e.enabled && e.body != null && e.body!!.motion != io.first2d.engine.Motion.KINEMATIC

    fun cellAt(layerAt: Entity, layer: TileLayer, x: Float, y: Float): Int {
        val col = floor((x - layerAt.transform.x) / layer.size).toInt()
        val row = floor((y - layerAt.transform.y) / layer.size).toInt()
        if (col < 0 || row < 0 || col >= layer.columns || row >= layer.rows) return 0
        return layer.cells[row * layer.columns + col]
    }

    fun solid(layer: TileLayer, cell: Int) = layer.solid && cell != 0

    fun solidTile(world: World, x: Float, y: Float): Boolean {
        for (i in world.drawOrder.indices) {
            val e = world.drawOrder[i]
            val layer = e.tiles ?: continue
            if (!e.enabled || !layer.solid) continue
            if (solid(layer, cellAt(e, layer, x, y))) return true
        }
        return false
    }

    fun overlap(a: Entity, b: Entity): Boolean {
        if (!a.enabled || !b.enabled) return false
        return abs(a.transform.x - b.transform.x) < a.halfWidth() + b.halfWidth() &&
            abs(a.transform.y - b.transform.y) < a.halfHeight() + b.halfHeight()
    }

    /** True when any solid tile intersects the box. */
    fun touchesTiles(world: World, mover: Entity): Entity? {
        val hw = mover.halfWidth(); val hh = mover.halfHeight(); val t = mover.transform
        val left = t.x - hw; val right = t.x + hw; val bottom = t.y - hh; val top = t.y + hh
        for (e in world.drawOrder) {
            val layer = e.tiles ?: continue
            if (!layer.solid || !e.enabled) continue
            val size = layer.size
            var row = floor((bottom - e.transform.y) / size).toInt()
            while (row * size + e.transform.y <= top) {
                var col = floor((left - e.transform.x) / size).toInt()
                while (col * size + e.transform.x <= right) {
                    if (col in 0 until layer.columns && row in 0 until layer.rows &&
                        solid(layer, layer.cells[row * layer.columns + col])) return e
                    col++
                }
                row++
            }
        }
        return null
    }
}

/**
 * Axis-separated move and slide used when a body has no Box2D solver. It is deterministic,
 * allocation free after warm-up, and keeps platforming response predictable.
 */
class Mover(listener: ((Entity, Entity, Boolean) -> Unit)? = null) : Bodies {
    private val notify = listener
    var gravity = -22f
    private val velocity = HashMap<Int, FloatArray>()
    private val grounding = HashMap<Int, Boolean>()
    private val touching = HashMap<Int, HashSet<Int>>()
    private var world: World? = null

    fun grounded(id: Int) = grounding[id] == true

    override fun velocityX(id: Int) = velocity[id]?.get(0) ?: 0f
    override fun velocityY(id: Int) = velocity[id]?.get(1) ?: 0f
    override fun setVelocity(id: Int, vx: Float, vy: Float) {
        val v = velocity.getOrPut(id) { FloatArray(2) }; v[0] = vx; v[1] = vy
    }
    override fun teleport(id: Int, x: Float, y: Float) {
        world?.get(id)?.transform?.apply { this.x = x; this.y = y }
        velocity[id]?.fill(0f)
    }
    override fun depth(id: Int) = 0
    override fun maxDepth(id: Int) = 0f

    override fun raycast(id: Int, dx: Float, dy: Float): Int {
        val w = world ?: return 0
        val e = w[id] ?: return 0
        val t = e.transform
        val length = abs(dx) + abs(dy)
        if (length <= 0f) return 0
        val steps = (length / RAY_STEP).toInt().coerceIn(1, 512)
        val sx = dx / steps; val sy = dy / steps
        var x = t.x; var y = t.y
        repeat(steps) {
            x += sx; y += sy
            if (Space.solidTile(w, x, y)) return -TILE_ID
            for (other in w.drawOrder) {
                if (other === e || !Space.blocker(other) || other.body?.sensor == true) continue
                if (abs(x - other.transform.x) < other.halfWidth() && abs(y - other.transform.y) < other.halfHeight()) return other.id
            }
        }
        return 0
    }

    fun step(world: World, dt: Float) {
        this.world = world
        grounding.clear()
        val list = world.drawOrder
        for (i in list.indices) {
            val e = list[i]
            val body = e.body ?: continue
            if (body.motion != io.first2d.engine.Motion.DYNAMIC || !e.enabled) continue
            val t = e.transform
            val v = velocity.getOrPut(e.id) { FloatArray(2) }
            v[1] += gravity * body.gravityScale * dt
            v[1] = v[1].coerceIn(-MAX_SPEED, MAX_SPEED)
            v[0] = v[0].coerceIn(-MAX_SPEED, MAX_SPEED)
            val hitX = slide(world, e, v[0] * dt, 0f)
            if (hitX) v[0] = 0f
            val hitY = slide(world, e, 0f, v[1] * dt)
            if (hitY) {
                if (v[1] < 0f) grounding[e.id] = true
                v[1] = 0f
            }
        }
        // Contacts are evaluated once per tick after motion, and reported to both scripts.
        // Listeners may disable entities (reindexing the world), so always read the live list.
        var i = 0
        while (i < list.size) {
            val e = list[i]
            i++
            if (!e.enabled || e.body == null) continue
            var j = 0
            while (j < list.size) {
                val sensor = list[j]
                j++
                if (sensor === e || sensor.body?.sensor != true || !sensor.enabled) continue
                val set = touching.getOrPut(sensor.id) { HashSet() }
                val overlaps = Space.overlap(e, sensor)
                val began = if (overlaps) set.add(e.id) else set.remove(e.id)
                if (began || !overlaps) {
                    notify?.invoke(e, sensor, overlaps)
                    notify?.invoke(sensor, e, overlaps)
                }
            }
        }
    }

    private fun slide(world: World, e: Entity, dx: Float, dy: Float): Boolean {
        if (dx == 0f && dy == 0f) return false
        val t = e.transform
        val nx = t.x + dx; val ny = t.y + dy
        val hw = e.halfWidth(); val hh = e.halfHeight()
        for (other in world.drawOrder) {
            if (other === e || !Space.blocker(other) || other.body?.sensor == true) continue
            if (abs(nx - other.transform.x) < hw + other.halfWidth() - EPS &&
                abs(ny - other.transform.y) < hh + other.halfHeight() - EPS) {
                if (dx != 0f) t.x = if (dx > 0f) other.transform.x - other.halfWidth() - hw else other.transform.x + other.halfWidth() + hw
                else t.y = if (dy > 0f) other.transform.y - other.halfHeight() - hh else other.transform.y + other.halfHeight() + hh
                return true
            }
        }
        t.x = nx; t.y = ny
        val tile = Space.touchesTiles(world, e)
        if (tile != null) {
            // Tile fixtures are axis-aligned, so step back a pixel at a time along the move axis.
            var guard = 0
            while (Space.touchesTiles(world, e) != null && guard++ < 256) {
                if (dx != 0f) t.x -= (if (dx > 0f) 1f else -1f)
                else t.y -= (if (dy > 0f) 1f else -1f)
            }
            return true
        }
        return false
    }

    fun remove(id: Int) { velocity.remove(id); grounding.remove(id); touching.remove(id) }

    companion object {
        const val MAX_SPEED = 4000f
        const val EPS = .01f
        const val RAY_STEP = 6f
        const val TILE_ID = -1
    }
}
