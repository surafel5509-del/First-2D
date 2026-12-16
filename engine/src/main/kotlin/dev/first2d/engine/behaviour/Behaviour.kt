package dev.first2d.engine.behaviour

import dev.first2d.engine.core.Point
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import kotlin.math.abs

/**
 * Attachable object modules. A scene stores plain data here; the runtime interprets it. Unlike the
 * fixed role/components fields, behaviours are open-ended: at most one of each kind per object.
 */
sealed interface Behaviour {
    val title: String
    companion object {
        const val MAX_PER_OBJECT = 8
        const val MAX_TEXT = 256
        const val MAX_WAYPOINTS = 32
    }
}

/** Upright text drawn at the object's world position. Size and offsets are in world units. */
data class Text(
    val value: String = "Text",
    val size: Float = 24f,
    val color: Int = 0xffffffff.toInt(),
    val weight: Weight = Weight.MEDIUM,
    val align: Align = Align.CENTER,
    val dx: Float = 0f,
    val dy: Float = 0f,
    /** Zero measures the text naturally; a positive width truncates long text with an ellipsis. */
    val width: Float = 0f,
) : Behaviour {
    override val title get() = "Text"
    init {
        require(value.length <= Behaviour.MAX_TEXT && value.none(Char::isISOControl)) { "Use up to ${Behaviour.MAX_TEXT} printable characters." }
        require(size in 6f..200f) { "Text size must be 6–200." }
        require(dx.isFinite() && dy.isFinite() && abs(dx) <= 4096 && abs(dy) <= 4096) { "Text offset is out of range." }
        require(width == 0f || width in 16f..4096f) { "Text width must be 0 or 16–4096." }
    }
}

/** Simulated by the rigid-body solver. BOX uses the object's transform; CIRCLE its smaller half-extent. */
data class RigidBody(
    val type: BodyType = BodyType.DYNAMIC,
    val shape: BodyShape = BodyShape.BOX,
    val density: Float = 1f,
    val restitution: Float = 0f,
    val friction: Float = .4f,
    val gravityScale: Float = 1f,
    val linearDamping: Float = 0f,
    val angularDamping: Float = .1f,
    val fixedRotation: Boolean = false,
    /** Sensor bodies report contacts but never push or block anything. */
    val sensor: Boolean = false,
) : Behaviour {
    override val title get() = "Rigid body"
    init {
        require(density in .05f..50f && density.isFinite()) { "Density must be 0.05–50." }
        require(restitution in 0f..1f && friction in 0f..2f) { "Invalid material." }
        require(gravityScale in -2f..2f && gravityScale.isFinite()) { "Gravity scale must be -2–2." }
        require(linearDamping in 0f..100f && angularDamping in 0f..10f) { "Damping is out of range." }
    }
}

enum class BodyShape(val title: String) { BOX("Box"), CIRCLE("Circle") }

/** A point light that follows its object. Flicker modulates intensity with deterministic noise. */
data class Light(
    val radius: Float = 240f,
    val color: Int = 0xffffe0a0.toInt(),
    val intensity: Float = 1f,
    val flicker: Float = 0f,
    val dx: Float = 0f,
    val dy: Float = 0f,
) : Behaviour {
    override val title get() = "Light"
    init {
        require(radius in 8f..4096f && intensity in 0f..1f) { "Light radius or intensity is out of range." }
        require(flicker in 0f..0.95f) { "Flicker must be 0–0.95." }
        require(dx.isFinite() && dy.isFinite() && abs(dx) <= 4096 && abs(dy) <= 4096) { "Light offset is out of range." }
    }
}

enum class PatrolMode(val title: String) { LOOP("Loop"), PING_PONG("Ping-pong"), ONCE("Once") }

data class PatrolWaypoint(val dx: Float, val dy: Float, val wait: Float = 0f) {
    init {
        require(dx.isFinite() && dy.isFinite() && abs(dx) <= 4096 && abs(dy) <= 4096) { "Waypoint is out of range." }
        require(wait.isFinite() && wait in 0f..60f) { "Waypoint wait must be 0–60 seconds." }
    }
}

/** Constant-speed route through waypoints relative to the authored position. A pure function of time. */
data class Patrol(
    val waypoints: List<PatrolWaypoint>,
    val speed: Float = 120f,
    val mode: PatrolMode = PatrolMode.PING_PONG,
) : Behaviour {
    override val title get() = "Patrol"
    internal val path: PatrolPath by lazy { PatrolPath(this) }
    init {
        require(waypoints.size in 1..Behaviour.MAX_WAYPOINTS) { "A patrol needs 1–${Behaviour.MAX_WAYPOINTS} waypoints." }
        require(speed in 10f..2000f) { "Patrol speed must be 10–2000." }
    }
    fun offset(time: Double): Point = path.at(time)

    /** Route vertices relative to the authored position, in traversal order: the start, every waypoint, and the return. */
    fun route(): List<Point> = path.route()
}

/** Pursues the player along the navigation grid while inside [radius]. Roots only; tank combat owns its hazards. */
data class Chase(
    /** Pursuit range in world units. Beyond it the object holds its authored position. */
    val radius: Float = 480f,
    val speed: Float = 90f,
    /** Seconds between route recalculations while pursuing. */
    val repath: Float = .5f,
) : Behaviour {
    override val title get() = "Chase"
    init {
        require(radius in 32f..4096f && speed in 10f..600f) { "Chase needs a 32–4096 radius and a 10–600 speed." }
        require(repath in .1f..3f) { "Repath interval must be 0.1–3 seconds." }
    }
}

/** Walks an expanded polyline with per-vertex pauses. Deterministic, so rewinding reproduces the same pose. */
class PatrolPath(patrol: Patrol) {
    private val vertices: Array<Point>
    private val pauses: FloatArray
    private val departures: FloatArray
    private val arrivals: FloatArray
    private val speed = patrol.speed
    private val once = patrol.mode == PatrolMode.ONCE
    val cycle: Float
    val length: Float

    init {
        val origin = Point.ZERO
        val listed = patrol.waypoints.map { Point(it.dx, it.dy) }
        val expanded = ArrayList<Point>(listed.size * 2 + 2)
        val waits = ArrayList<Float>(listed.size * 2 + 2)
        expanded += origin; waits += 0f
        when (patrol.mode) {
            PatrolMode.LOOP -> { listed.forEachIndexed { i, p -> expanded += p; waits += patrol.waypoints[i].wait }; expanded += origin; waits += 0f }
            PatrolMode.PING_PONG -> {
                listed.forEachIndexed { i, p -> expanded += p; waits += patrol.waypoints[i].wait }
                // Turn around on the last waypoint: its pause applies once, on arrival.
                for (i in listed.indices.reversed().drop(1)) { expanded += listed[i]; waits += patrol.waypoints[i].wait }
                expanded += origin; waits += 0f
            }
            PatrolMode.ONCE -> listed.forEachIndexed { i, p -> expanded += p; waits += patrol.waypoints[i].wait }
        }
        vertices = expanded.toTypedArray()
        pauses = FloatArray(vertices.size) { waits[it] }
        arrivals = FloatArray(vertices.size)
        departures = FloatArray(vertices.size)
        var length = 0f
        for (i in 1 until vertices.size) {
            length += vertices[i - 1].distanceTo(vertices[i])
            arrivals[i] = departures[i - 1] + vertices[i - 1].distanceTo(vertices[i]) / speed
            departures[i] = arrivals[i] + pauses[i]
        }
        this.length = length
        cycle = departures.last()
    }

    fun at(time: Double): Point {
        val phase = if (once) time.toFloat() else (time.toFloat() % cycle)
        for (i in 0 until vertices.size - 1) {
            if (phase < departures[i]) return vertices[i]
            val travel = arrivals[i + 1] - departures[i]
            if (phase < arrivals[i + 1]) {
                val a = vertices[i]; val b = vertices[i + 1]
                return if (travel <= 0f) b else a.lerp(b, (phase - departures[i]) / travel)
            }
        }
        return vertices.last()
    }

    /** Vertices the author placed, in traversal order, for gizmos and bounds. */
    fun route(): List<Point> = vertices.toList()

    /** Bounds of the route itself; callers expand it by the object's size. */
    fun bounds(): dev.first2d.engine.core.Box {
        var left = Float.MAX_VALUE; var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
        for (v in vertices) {
            if (v.x < left) left = v.x; if (v.y < top) top = v.y
            if (v.x > right) right = v.x; if (v.y > bottom) bottom = v.y
        }
        return dev.first2d.engine.core.Box(left, top, right - left, bottom - top)
    }
}
