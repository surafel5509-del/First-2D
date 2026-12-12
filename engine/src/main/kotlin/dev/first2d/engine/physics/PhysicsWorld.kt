package dev.first2d.engine.physics

import dev.first2d.engine.core.Point
import kotlin.math.*

/** Shapes are centered on their body's position. Rotation is intentionally deferred. */
sealed interface Shape2D {
    data class Box(val halfWidth: Float, val halfHeight: Float) : Shape2D {
        init { require(halfWidth > 0f && halfWidth.isFinite() && halfHeight > 0f && halfHeight.isFinite()) }
    }
    data class Circle(val radius: Float) : Shape2D {
        init { require(radius > 0f && radius.isFinite()) }
    }
}

enum class BodyType { STATIC, KINEMATIC, DYNAMIC }

data class Material2D(val restitution: Float = 0f, val friction: Float = .4f) {
    init { require(restitution in 0f..1f && friction in 0f..2f) }
}

/** A deterministic, allocation-light body. Apply force/impulse between fixed simulation steps. */
class Body2D(
    val id: String,
    var position: Point,
    var velocity: Point = Point(0f, 0f),
    val shape: Shape2D,
    val type: BodyType = BodyType.DYNAMIC,
    mass: Float = 1f,
    val material: Material2D = Material2D(),
    var gravityScale: Float = 1f,
    var linearDamping: Float = 0f,
) {
    var mass: Float = mass
        set(value) { require(value > 0f && value.isFinite()); field = value }
    private var accumulatedForce = Point(0f, 0f)
    val inverseMass get() = if (type == BodyType.DYNAMIC) 1f / mass else 0f
    init {
        require(id.isNotBlank() && mass > 0f && mass.isFinite())
        require(gravityScale.isFinite() && linearDamping in 0f..100f)
        require(position.x.isFinite() && position.y.isFinite() && velocity.x.isFinite() && velocity.y.isFinite())
    }
    fun force(value: Point) { accumulatedForce += value }
    fun impulse(value: Point) { if (type == BodyType.DYNAMIC) velocity += value * inverseMass }
    internal fun consumeForce() = accumulatedForce.also { accumulatedForce = Point(0f, 0f) }
}

data class Contact2D(val first: String, val second: String, val normal: Point, val penetration: Float)

/**
 * Small custom 2D rigid-body solver for game-scale scenes. Uses swept x-axis broadphase,
 * circle/box narrowphase, semi-implicit Euler and iterative normal/friction impulses.
 * The editor's legacy character controller remains independently tuned for platform games.
 */
class PhysicsWorld2D(
    var gravity: Point = Point(0f, 980f),
    var iterations: Int = 6,
) {
    private val bodies = linkedMapOf<String, Body2D>()
    var contacts: List<Contact2D> = emptyList()
        private set
    val size get() = bodies.size
    fun add(body: Body2D) { require(body.id !in bodies) { "Body ID already exists: ${body.id}" }; bodies[body.id] = body }
    fun remove(id: String) { bodies.remove(id) }
    fun body(id: String) = bodies[id]
    fun clear() { bodies.clear(); contacts = emptyList() }

    fun step(dt: Float) {
        require(dt in 0f..(1f / 15f) && dt > 0f) { "Physics step must be in (0, 1/15] seconds." }
        require(iterations in 1..24 && gravity.x.isFinite() && gravity.y.isFinite())
        val ordered = bodies.values.toList()
        for (body in ordered) when (body.type) {
            BodyType.STATIC -> Unit
            BodyType.KINEMATIC -> body.position += body.velocity * dt
            BodyType.DYNAMIC -> {
                val acceleration = gravity * body.gravityScale + body.consumeForce() * body.inverseMass
                body.velocity += acceleration * dt
                val damping = 1f / (1f + body.linearDamping * dt)
                body.velocity *= damping
                body.position += body.velocity * dt
            }
        }
        val active = mutableListOf<Body2D>()
        val pairs = mutableListOf<Pair<Body2D, Body2D>>()
        for (body in ordered.sortedBy { left(it) }) {
            val x = left(body)
            active.removeAll { right(it) < x }
            for (other in active) {
                if (body.inverseMass + other.inverseMass == 0f || top(body) > bottom(other) || top(other) > bottom(body)) continue
                pairs += other to body
            }
            active += body
        }
        val found = pairs.mapNotNull { (a, b) -> collide(a, b) }
        repeat(iterations) {
            found.forEach { resolveVelocity(it) }
        }
        found.forEach(::correctPosition)
        contacts = found.map { Contact2D(it.a.id, it.b.id, it.normal, it.depth) }
    }

    private data class Manifold(val a: Body2D, val b: Body2D, val normal: Point, val depth: Float)
    private fun left(b: Body2D) = b.position.x - radiusX(b)
    private fun right(b: Body2D) = b.position.x + radiusX(b)
    private fun top(b: Body2D) = b.position.y - radiusY(b)
    private fun bottom(b: Body2D) = b.position.y + radiusY(b)
    private fun radiusX(b: Body2D) = when (val s = b.shape) {
        is Shape2D.Box -> s.halfWidth
        is Shape2D.Circle -> s.radius
    }
    private fun radiusY(b: Body2D) = when (val s = b.shape) {
        is Shape2D.Box -> s.halfHeight
        is Shape2D.Circle -> s.radius
    }

    private fun collide(a: Body2D, b: Body2D): Manifold? = when {
        a.shape is Shape2D.Circle && b.shape is Shape2D.Circle -> circleCircle(a, b)
        a.shape is Shape2D.Circle && b.shape is Shape2D.Box -> circleBox(a, b, true)
        a.shape is Shape2D.Box && b.shape is Shape2D.Circle -> circleBox(b, a, false)
        else -> boxBox(a, b)
    }
    private fun boxBox(a: Body2D, b: Body2D): Manifold? {
        val dx = b.position.x - a.position.x
        val dy = b.position.y - a.position.y
        val ox = radiusX(a) + radiusX(b) - abs(dx)
        val oy = radiusY(a) + radiusY(b) - abs(dy)
        if (ox <= 0f || oy <= 0f) return null
        return if (ox < oy) Manifold(a, b, Point(if (dx >= 0) 1f else -1f, 0f), ox)
        else Manifold(a, b, Point(0f, if (dy >= 0) 1f else -1f), oy)
    }
    private fun circleCircle(a: Body2D, b: Body2D): Manifold? {
        val delta = b.position - a.position
        val distance2 = delta.x * delta.x + delta.y * delta.y
        val sum = radiusX(a) + radiusX(b)
        if (distance2 >= sum * sum) return null
        val distance = sqrt(distance2)
        val normal = if (distance > 1e-6f) delta * (1f / distance) else Point(1f, 0f)
        return Manifold(a, b, normal, sum - distance)
    }
    private fun circleBox(circle: Body2D, box: Body2D, circleFirst: Boolean): Manifold? {
        val shape = box.shape as Shape2D.Box
        val closest = Point((circle.position.x - box.position.x).coerceIn(-shape.halfWidth, shape.halfWidth) + box.position.x,
            (circle.position.y - box.position.y).coerceIn(-shape.halfHeight, shape.halfHeight) + box.position.y)
        val fromCircle = closest - circle.position
        val dist2 = fromCircle.x * fromCircle.x + fromCircle.y * fromCircle.y
        val radius = (circle.shape as Shape2D.Circle).radius
        val inside = abs(circle.position.x - box.position.x) < shape.halfWidth &&
            abs(circle.position.y - box.position.y) < shape.halfHeight
        if (!inside && dist2 >= radius * radius) return null
        val dist = sqrt(dist2)
        val towardBox: Point
        val depth: Float
        if (inside) {
            val left = circle.position.x - (box.position.x - shape.halfWidth)
            val right = box.position.x + shape.halfWidth - circle.position.x
            val top = circle.position.y - (box.position.y - shape.halfHeight)
            val bottom = box.position.y + shape.halfHeight - circle.position.y
            val nearest = minOf(left, right, top, bottom)
            when (nearest) {
                left -> towardBox = Point(1f, 0f)
                right -> towardBox = Point(-1f, 0f)
                top -> towardBox = Point(0f, 1f)
                else -> towardBox = Point(0f, -1f)
            }
            depth = radius + nearest
        } else {
            towardBox = fromCircle * (1f / dist)
            depth = radius - dist
        }
        return if (circleFirst) Manifold(circle, box, towardBox, depth)
        else Manifold(box, circle, towardBox * -1f, depth)
    }

    private fun resolveVelocity(c: Manifold) {
        val inv = c.a.inverseMass + c.b.inverseMass
        if (inv == 0f) return
        val relative = c.b.velocity - c.a.velocity
        val along = relative.x * c.normal.x + relative.y * c.normal.y
        if (along > 0f) return
        val bounce = min(c.a.material.restitution, c.b.material.restitution)
        val impulse = -(1f + bounce) * along / inv
        val normalImpulse = c.normal * impulse
        if (c.a.type == BodyType.DYNAMIC) c.a.velocity -= normalImpulse * c.a.inverseMass
        if (c.b.type == BodyType.DYNAMIC) c.b.velocity += normalImpulse * c.b.inverseMass
        val after = c.b.velocity - c.a.velocity
        val tangentRaw = after - c.normal * (after.x * c.normal.x + after.y * c.normal.y)
        val length = hypot(tangentRaw.x, tangentRaw.y)
        if (length <= 1e-6f) return
        val tangent = tangentRaw * (1f / length)
        val jt = -(after.x * tangent.x + after.y * tangent.y) / inv
        val mu = sqrt(c.a.material.friction * c.b.material.friction)
        val friction = if (abs(jt) < impulse * mu) jt else -impulse * mu * sign(jt)
        val f = tangent * friction
        if (c.a.type == BodyType.DYNAMIC) c.a.velocity -= f * c.a.inverseMass
        if (c.b.type == BodyType.DYNAMIC) c.b.velocity += f * c.b.inverseMass
    }
    private fun correctPosition(c: Manifold) {
        val inv = c.a.inverseMass + c.b.inverseMass
        if (inv == 0f) return
        val correction = c.normal * (max(c.depth - .01f, 0f) * .72f / inv)
        if (c.a.type == BodyType.DYNAMIC) c.a.position -= correction * c.a.inverseMass
        if (c.b.type == BodyType.DYNAMIC) c.b.position += correction * c.b.inverseMass
    }
}

