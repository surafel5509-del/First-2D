package dev.first2d.engine.physics

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import kotlin.math.*

/** Shapes are centered on their body's position and rotate with it. */
sealed interface Shape2D {
    data class Box(val halfWidth: Float, val halfHeight: Float) : Shape2D {
        init { require(halfWidth > 0f && halfWidth.isFinite() && halfHeight > 0f && halfHeight.isFinite()) }
    }
    data class Circle(val radius: Float) : Shape2D {
        init { require(radius > 0f && radius.isFinite()) }
    }
}

/** Bodies touching a [KINEMATIC] one never fall asleep, because it may start moving at any moment. */
enum class BodyType(val title: String) { STATIC("Static"), KINEMATIC("Kinematic"), DYNAMIC("Dynamic") }

data class Material2D(val restitution: Float = 0f, val friction: Float = .4f) {
    init { require(restitution in 0f..1f && friction in 0f..2f) }
}

/**
 * A deterministic rigid body. Angles are radians and turn clockwise on screen, matching Transform.
 * Apply forces and impulses between fixed simulation steps; they wake a sleeping body.
 */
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
        set(value) { require(value > 0f && value.isFinite()); field = value; refreshInertia() }
    var angle: Float = 0f
        set(value) { field = value; cos = cos(value); sin = sin(value) }
    var angularVelocity: Float = 0f
    var angularDamping: Float = 0f
    var fixedRotation: Boolean = false
        set(value) { field = value; refreshInertia() }
    /** Sensor bodies report contacts but neither push nor block anything. */
    var isSensor: Boolean = false
    var allowSleep: Boolean = true
    var sleeping: Boolean = false
        private set
    internal var sleepTime = 0f
    /** Scratch index the solver assigns every step; it is only valid while the world is stepping. */
    internal var slot = 0
    private var cos = 1f
    private var sin = 0f
    var inertia: Float = 1f
        private set
    val inverseMass get() = if (type == BodyType.DYNAMIC) 1f / mass else 0f
    val inverseInertia get() = if (type == BodyType.DYNAMIC && !fixedRotation) 1f / inertia else 0f
    private var accumulatedForce = Point.ZERO
    private var accumulatedTorque = 0f

    init {
        require(id.isNotBlank() && mass > 0f && mass.isFinite())
        require(gravityScale.isFinite() && linearDamping in 0f..100f)
        require(position.x.isFinite() && position.y.isFinite() && velocity.x.isFinite() && velocity.y.isFinite())
        require(angularDamping in 0f..100f && angularVelocity.isFinite())
        refreshInertia()
    }

    private fun refreshInertia() {
        inertia = when (val s = shape) {
            is Shape2D.Box -> mass * ((2 * s.halfWidth) * (2 * s.halfWidth) + (2 * s.halfHeight) * (2 * s.halfHeight)) / 12f
            is Shape2D.Circle -> mass * s.radius * s.radius / 2f
        }.coerceAtLeast(1e-4f)
    }

    val rotationDegrees get() = Math.toDegrees(angle.toDouble()).toFloat()
    fun setRotationDegrees(degrees: Float) { angle = Math.toRadians(degrees.toDouble()).toFloat() }
    fun world(local: Point) = Point(position.x + local.x * cos - local.y * sin, position.y + local.x * sin + local.y * cos)
    fun local(world: Point) = Point((world.x - position.x) * cos + (world.y - position.y) * sin, -(world.x - position.x) * sin + (world.y - position.y) * cos)
    fun aabb(): Box {
        val (hx, hy) = extents()
        val w = if (angle == 0f) hx else hx * abs(cos) + hy * abs(sin)
        val h = if (angle == 0f) hy else hx * abs(sin) + hy * abs(cos)
        return Box(position.x - w, position.y - h, 2 * w, 2 * h)
    }
    fun extents(): Point = when (val s = shape) {
        is Shape2D.Box -> Point(s.halfWidth, s.halfHeight)
        is Shape2D.Circle -> Point(s.radius, s.radius)
    }

    fun force(value: Point) { accumulatedForce += value; wake() }
    fun force(value: Point, at: Point) { force(value); accumulatedTorque += (at - position).x * value.y - (at - position).y * value.x }
    fun torque(value: Float) { accumulatedTorque += value; wake() }
    fun impulse(value: Point) { if (type == BodyType.DYNAMIC) { velocity += value * inverseMass; wake() } }
    /** Off-center impulses also spin the body unless rotation is fixed. */
    fun impulse(value: Point, at: Point) {
        if (type != BodyType.DYNAMIC) return
        impulse(value)
        val r = at - position
        angularVelocity += (r.x * value.y - r.y * value.x) * inverseInertia
    }
    fun angularImpulse(value: Float) { if (type == BodyType.DYNAMIC && !fixedRotation) { angularVelocity += value * inverseInertia; wake() } }
    fun wake() { sleeping = false; sleepTime = 0f }
    internal fun sleep() { sleeping = true; velocity = Point.ZERO; angularVelocity = 0f; sleepTime = 0f }
    /** Advances the rest timer; true while the body stays below the sleep thresholds. */
    internal fun rest(dt: Float): Boolean {
        if (!allowSleep || velocity.lengthSquared > .25f || angularVelocity * angularVelocity > .0025f) { sleepTime = 0f; return false }
        sleepTime += dt
        return true
    }
    internal fun consumeForce() = accumulatedForce.also { accumulatedForce = Point.ZERO }
    internal fun consumeTorque() = accumulatedTorque.also { accumulatedTorque = 0f }
}

data class Contact2D(
    val first: String, val second: String, val normal: Point, val penetration: Float,
    val sensor: Boolean = false, val points: Int = 1,
)

data class RayHit(val body: String, val point: Point, val normal: Point, val fraction: Float)

/** Joints constrain two bodies by ID. Bodies are resolved when the world steps. */
sealed class Joint(val id: String, val first: String, val second: String) {
    init { require(id.isNotBlank() && first != second) { "A joint needs two different bodies." } }
}

/** Keeps the distance between the body centres close to a rest length. A negative rest length captures it on the first step. */
class DistanceJoint(id: String, first: String, second: String, restLength: Float = -1f,
                    val stiffness: Float = 1f, val damping: Float = 0f) : Joint(id, first, second) {
    internal var rest = restLength
    init {
        require(restLength == -1f || restLength in 0f..20_000f) { "Rest length must be 0–20000." }
        require(stiffness in .05f..1f && damping in 0f..1f) { "Joint stiffness or damping is out of range." }
    }
}

/** Pins two local anchor points together, allowing relative rotation. */
class RevoluteJoint(id: String, first: String, second: String,
                    val anchorFirst: Point = Point.ZERO, val anchorSecond: Point = Point.ZERO) : Joint(id, first, second) {
    init { require(anchorFirst.isFinite && anchorSecond.isFinite) }
}

/**
 * One contact point. Anchors are body-local; both coincide when the manifold is built, so the signed
 * separation along the normal at that moment is kept and later corrections show up as anchor drift.
 */
private class SolverContact(val localA: Point, val localB: Point, val separation: Float) {
    var rA = Point.ZERO; var rB = Point.ZERO
    var normalMass = 0f; var tangentMass = 0f
    var normalImpulse = 0f; var tangentImpulse = 0f
    var bias = 0f
}

private class Manifold(val a: Body2D, val b: Body2D, val normal: Point, val sensor: Boolean) {
    val points = ArrayList<SolverContact>(2)
    var depth = 0f
}

private fun cross(r: Point, p: Point) = r.x * p.y - r.y * p.x
private fun spin(w: Float, r: Point) = Point(-w * r.y, w * r.x)

/** Allowed penetration. Contacts persist within this gap, so resting manifolds neither flicker nor squeeze. */
private const val SLOP = .01f
/** Bodies closer than this form one island: a wake reaches them and they fall asleep together. */
private const val WAKE_MARGIN = 1f
/** A warm-started contact point matches the stored point nearest to its anchor, within this distance. */
private const val WARM_MATCH = 1f
/** Most a single contact point may move its bodies apart in one position iteration. */
private const val MAX_CORRECTION = 8f
/** An island whose every body stays below the sleep thresholds for this long falls asleep. */
private const val SLEEP_TIME = .5f

/**
 * Deterministic 2D rigid-body solver for game-scale scenes: swept-x broadphase, SAT narrowphase with
 * face clipping (two-point box contacts), circle/box and circle/circle, accumulated normal and friction
 * impulses with warm starting, iterative position correction, distance and revolute joints, sensors,
 * island sleeping and raycasts. The editor's character controller remains independently tuned for
 * platform games.
 */
class PhysicsWorld2D(
    var gravity: Point = Point(0f, 980f),
    var iterations: Int = 6,
) {
    var positionIterations = 3
    /** Approaching speeds at or below this do not bounce, which lets stacks settle. */
    var velocityThreshold = 1f
    var allowSleep = true
    private val bodies = linkedMapOf<String, Body2D>()
    private val joints = linkedMapOf<String, Joint>()
    var contacts: List<Contact2D> = emptyList()
        private set
    /** Touches that began or ended on the last step, for gameplay triggers. */
    var began: List<Contact2D> = emptyList()
        private set
    var ended: List<Contact2D> = emptyList()
        private set
    private var previousKeys = emptySet<Pair<String, String>>()
    /** Contact impulses accumulated last step per body pair, with each point's anchor on the first body. */
    private class Warm {
        val x = FloatArray(2); val y = FloatArray(2); val impulse = FloatArray(4)
        var count = 0; var stamp = 0
    }
    private var warm = HashMap<String, HashMap<String, Warm>>()
    private var stamp = 0
    /** Re-apply last step's contact impulses before iterating, so resting stacks converge and sleep. */
    var warmStarting = true
    /** Islands group bodies joined by near pairs or joints. Union-find over body slots, reused between steps. */
    private var parent = IntArray(16)
    private var islandAwake = BooleanArray(16)
    private var islandRest = FloatArray(16)
    /** Broadphase pairs of the last step: the island graph for the wake pass that opens the next step. */
    private var previousPairs: List<Pair<Body2D, Body2D>> = emptyList()
    val size get() = bodies.size
    val jointCount get() = joints.size

    fun add(body: Body2D) { require(body.id !in bodies) { "Body ID already exists: ${body.id}" }; bodies[body.id] = body }
    fun remove(id: String) { bodies.remove(id); warm.remove(id); previousPairs = emptyList(); joints.values.filter { it.first == id || it.second == id }.forEach { joints.remove(it.id) } }
    fun body(id: String) = bodies[id]
    fun bodies(): List<Body2D> = bodies.values.toList()
    fun clear() { bodies.clear(); joints.clear(); contacts = emptyList(); began = emptyList(); ended = emptyList(); previousKeys = emptySet(); warm = HashMap(); previousPairs = emptyList() }
    fun addJoint(joint: Joint) { require(joint.id !in joints) { "Joint ID already exists: ${joint.id}" }; joints[joint.id] = joint }
    fun removeJoint(id: String) { joints.remove(id) }
    fun joint(id: String) = joints[id]
    fun joints(): List<Joint> = joints.values.toList()

    fun step(dt: Float) {
        require(dt in 0f..(1f / 15f) && dt > 0f) { "Physics step must be in (0, 1/15] seconds." }
        require(iterations in 1..24 && gravity.x.isFinite() && gravity.y.isFinite())
        require(positionIterations in 0..8)
        val ordered = bodies.values.toList()
        val links = mutableListOf<Triple<Joint, Body2D, Body2D>>()
        for (link in joints.values) {
            val a = bodies[link.first]; val b = bodies[link.second]
            if (a != null && b != null) links += Triple(link, a, b)
        }
        // Wakes travel through last step's islands before anything integrates, so a stack regains
        // gravity as a whole and the impulses cached for its contacts stay valid.
        buildIslands(ordered, previousPairs, links)
        wakeIslands(ordered, null)

        for (body in ordered) if (body.type == BodyType.DYNAMIC && !body.sleeping) {
            val acceleration = gravity * body.gravityScale + body.consumeForce() * body.inverseMass
            body.velocity += acceleration * dt
            body.velocity *= 1f / (1f + body.linearDamping * dt)
            if (body.inverseInertia > 0f) {
                body.angularVelocity = (body.angularVelocity + body.consumeTorque() * body.inverseInertia * dt) / (1f + body.angularDamping * dt)
            }
        }
        for (body in ordered) when (body.type) {
            BodyType.STATIC, BodyType.DYNAMIC -> if (body.type == BodyType.DYNAMIC && !body.sleeping) {
                body.position += body.velocity * dt
                body.angle += body.angularVelocity * dt
            }
            BodyType.KINEMATIC -> { body.position += body.velocity * dt; body.angle += body.angularVelocity * dt }
        }

        val active = mutableListOf<Body2D>()
        val pairs = mutableListOf<Pair<Body2D, Body2D>>()
        for (body in ordered.sortedBy { left(it) }) {
            val x = left(body)
            active.removeAll { right(it) < x }
            for (other in active) {
                if (other.inverseMass + body.inverseMass == 0f || top(other) > bottom(body) || top(body) > bottom(other)) continue
                pairs += other to body
            }
            active += body
        }
        // A body that just arrived next to a sleeping island wakes it. Those bodies missed the velocity
        // integration above, so they catch up on gravity before the contacts are solved.
        buildIslands(ordered, pairs, links)
        wakeIslands(ordered, gravity * dt)
        val found = pairs.mapNotNull { (a, b) -> collide(a, b) }
        // Contacts between bodies that are all static or asleep are reported but never solved, so a
        // sleeping island cannot creep.
        val solved = found.filter { m -> !m.sensor && !(m.a.dormant && m.b.dormant) }
        val solvedLinks = links.filter { (_, a, b) -> !(a.dormant && b.dormant) }
        val invDt = 1f / dt
        for (m in solved) prepare(m, invDt)
        if (warmStarting) warmStart(solved)
        repeat(iterations) {
            for (m in solved) solveVelocity(m)
            for ((link, a, b) in solvedLinks) solveJoint(link, a, b, invDt)
        }
        repeat(positionIterations) {
            for (m in solved) solvePosition(m)
            for ((link, a, b) in solvedLinks) solveJointPosition(link, a, b)
        }
        if (warmStarting) remember(solved)
        restIslands(ordered, dt)
        previousPairs = pairs

        val keys = HashSet<Pair<String, String>>(found.size * 2)
        contacts = found.map { m ->
            keys += m.a.id to m.b.id
            Contact2D(m.a.id, m.b.id, m.normal, m.depth, m.sensor, m.points.size)
        }
        began = contacts.filter { (it.first to it.second) !in previousKeys }
        ended = if (previousKeys.isEmpty()) emptyList() else previousKeys.filter { it !in keys }
            .map { key -> Contact2D(key.first, key.second, Point.ZERO, 0f) }
        previousKeys = keys
    }

    // Extents grow by the wake margin so bodies resting a hair apart still form a pair and an island.
    private fun left(b: Body2D) = b.position.x - extentsX(b) - WAKE_MARGIN
    private fun right(b: Body2D) = b.position.x + extentsX(b) + WAKE_MARGIN
    private fun top(b: Body2D) = b.position.y - extentsY(b) - WAKE_MARGIN
    private fun bottom(b: Body2D) = b.position.y + extentsY(b) + WAKE_MARGIN
    private fun extentsX(b: Body2D) = when (val s = b.shape) {
        is Shape2D.Box -> s.halfWidth * abs(b.cosOf()) + s.halfHeight * abs(b.sinOf())
        is Shape2D.Circle -> s.radius
    }
    private fun extentsY(b: Body2D) = when (val s = b.shape) {
        is Shape2D.Box -> s.halfWidth * abs(b.sinOf()) + s.halfHeight * abs(b.cosOf())
        is Shape2D.Circle -> s.radius
    }
    private fun Body2D.cosOf() = cos(angle)
    private fun Body2D.sinOf() = sin(angle)
    /** Static or asleep: a constraint between two dormant bodies is left exactly as it is. */
    private val Body2D.dormant get() = type == BodyType.STATIC || sleeping

    private fun find(i: Int): Int {
        var root = i
        while (parent[root] != root) { parent[root] = parent[parent[root]]; root = parent[root] }
        return root
    }
    private fun union(a: Int, b: Int) {
        val ra = find(a); val rb = find(b)
        if (ra != rb) parent[maxOf(ra, rb)] = minOf(ra, rb)
    }

    /**
     * Islands join bodies that touch or nearly touch through solid contacts or joints. Static geometry
     * never links islands, so two crates on the same floor sleep independently unless they touch.
     */
    private fun buildIslands(ordered: List<Body2D>, pairs: List<Pair<Body2D, Body2D>>, links: List<Triple<Joint, Body2D, Body2D>>) {
        val count = ordered.size
        if (parent.size < count) {
            val size = maxOf(count, parent.size * 2)
            parent = IntArray(size); islandAwake = BooleanArray(size); islandRest = FloatArray(size)
        }
        for (i in 0 until count) { ordered[i].slot = i; parent[i] = i }
        for ((a, b) in pairs) {
            if (a.isSensor || b.isSensor || a.type == BodyType.STATIC || b.type == BodyType.STATIC) continue
            union(a.slot, b.slot)
        }
        for ((_, a, b) in links) union(a.slot, b.slot)
    }

    /** Wakes every sleeping body that shares an island with an awake one; [catchUp] is added to their velocity. */
    private fun wakeIslands(ordered: List<Body2D>, catchUp: Point?) {
        for (i in ordered.indices) islandAwake[i] = false
        for (body in ordered) if (body.type != BodyType.STATIC && !body.sleeping) islandAwake[find(body.slot)] = true
        for (body in ordered) {
            if (body.type == BodyType.STATIC || !body.sleeping || !islandAwake[find(body.slot)]) continue
            body.wake()
            if (catchUp != null) body.velocity += catchUp * body.gravityScale
        }
    }

    /**
     * Island sleeping: every dynamic body keeps its own rest timer, but an island only sleeps once the
     * shortest timer in it reaches [SLEEP_TIME]. A stack therefore falls asleep as a unit, and one box
     * resting on another never sleeps while its support is still awake.
     */
    private fun restIslands(ordered: List<Body2D>, dt: Float) {
        for (i in ordered.indices) islandRest[i] = Float.MAX_VALUE
        for (body in ordered) {
            val root = find(body.slot)
            val rested = when (body.type) {
                BodyType.STATIC -> continue
                BodyType.KINEMATIC -> 0f
                BodyType.DYNAMIC -> when {
                    body.sleeping -> SLEEP_TIME
                    allowSleep && body.rest(dt) -> body.sleepTime
                    else -> 0f
                }
            }
            if (rested < islandRest[root]) islandRest[root] = rested
        }
        for (body in ordered) if (body.type == BodyType.DYNAMIC && islandRest[find(body.slot)] >= SLEEP_TIME) body.sleep()
    }

    private fun collide(a: Body2D, b: Body2D): Manifold? = when {
        a.shape is Shape2D.Circle && b.shape is Shape2D.Circle -> circleCircle(a, b)
        a.shape is Shape2D.Circle && b.shape is Shape2D.Box -> circleBox(a, b, true)
        a.shape is Shape2D.Box && b.shape is Shape2D.Circle -> circleBox(b, a, false)
        else -> boxBox(a, b)
    }

    private fun circleCircle(a: Body2D, b: Body2D): Manifold? {
        val delta = b.position - a.position
        val distance2 = delta.x * delta.x + delta.y * delta.y
        val ra = (a.shape as Shape2D.Circle).radius
        val rb = (b.shape as Shape2D.Circle).radius
        val sum = ra + rb
        if (distance2 >= (sum + SLOP) * (sum + SLOP)) return null
        val distance = sqrt(distance2)
        val normal = if (distance > 1e-6f) delta * (1f / distance) else Point(1f, 0f)
        val m = Manifold(a, b, normal, a.isSensor || b.isSensor)
        m.depth = (sum - distance).coerceAtLeast(0f)
        m.points += SolverContact(normal * ra, normal * -rb, distance - sum)
        return m
    }

    /** The circle is expressed in the box's frame; both contact anchors are stored body-locally. */
    private fun circleBox(circle: Body2D, box: Body2D, circleFirst: Boolean): Manifold? {
        val shape = box.shape as Shape2D.Box
        val radius = (circle.shape as Shape2D.Circle).radius
        val local = box.local(circle.position)
        val closest = Point(local.x.coerceIn(-shape.halfWidth, shape.halfWidth), local.y.coerceIn(-shape.halfHeight, shape.halfHeight))
        val inside = local.x > -shape.halfWidth && local.x < shape.halfWidth && local.y > -shape.halfHeight && local.y < shape.halfHeight
        val outward: Point
        val face: Point
        val depth: Float
        if (inside) {
            val toLeft = local.x + shape.halfWidth; val toRight = shape.halfWidth - local.x
            val toTop = local.y + shape.halfHeight; val toBottom = shape.halfHeight - local.y
            val nearest = minOf(toLeft, toRight, toTop, toBottom)
            when (nearest) {
                toLeft -> { outward = Point(-1f, 0f); face = Point(-shape.halfWidth, local.y); depth = radius + toLeft }
                toRight -> { outward = Point(1f, 0f); face = Point(shape.halfWidth, local.y); depth = radius + toRight }
                toTop -> { outward = Point(0f, -1f); face = Point(local.x, -shape.halfHeight); depth = radius + toTop }
                else -> { outward = Point(0f, 1f); face = Point(local.x, shape.halfHeight); depth = radius + toBottom }
            }
        } else {
            val offset = local - closest
            val dist2 = offset.x * offset.x + offset.y * offset.y
            val reach = radius + SLOP
            if (dist2 >= reach * reach) return null
            val dist = sqrt(dist2)
            outward = if (dist > 1e-6f) offset * (1f / dist) else Point(0f, -1f)
            face = closest
            depth = (radius - dist).coerceAtLeast(0f)
        }
        val normalWorld = box.world(outward) - box.position
        val onFace = box.world(face)
        val onCircle = circle.position - normalWorld * radius
        val localCircle = circle.local(onCircle)
        val localBox = face
        val m = if (circleFirst) Manifold(circle, box, normalWorld * -1f, circle.isSensor || box.isSensor)
        else Manifold(box, circle, normalWorld, circle.isSensor || box.isSensor)
        m.depth = depth
        m.points += if (circleFirst) SolverContact(localCircle, localBox, -depth) else SolverContact(localBox, localCircle, -depth)
        return m
    }

    /** SAT with face clipping: one or two contact points on the incident face, normal from [a] to [b]. */
    private fun boxBox(a: Body2D, b: Body2D): Manifold? {
        val ha = a.shape as Shape2D.Box
        val hb = b.shape as Shape2D.Box
        val hA = Point(ha.halfWidth, ha.halfHeight)
        val hB = Point(hb.halfWidth, hb.halfHeight)
        val ca = a.cosOf(); val sa = a.sinOf(); val cb = b.cosOf(); val sb = b.sinOf()
        fun rotA(v: Point) = Point(v.x * ca - v.y * sa, v.x * sa + v.y * ca)
        fun rotB(v: Point) = Point(v.x * cb - v.y * sb, v.x * sb + v.y * cb)
        fun rotAT(v: Point) = Point(v.x * ca + v.y * sa, -v.x * sa + v.y * ca)
        fun rotBT(v: Point) = Point(v.x * cb + v.y * sb, -v.x * sb + v.y * cb)
        val dp = b.position - a.position
        val dA = rotAT(dp); val dB = rotBT(dp)
        // C = Ra^T * Rb, as two rotated basis vectors of B in A's frame.
        val c1 = rotAT(Point(cb, sb)); val c2 = rotAT(Point(-sb, cb))
        val absC1 = Point(abs(c1.x), abs(c1.y)); val absC2 = Point(abs(c2.x), abs(c2.y))
        val faceA = Point(abs(dA.x) - hA.x - (absC1.x * hB.x + absC2.x * hB.y), abs(dA.y) - hA.y - (absC1.y * hB.x + absC2.y * hB.y))
        if (faceA.x > SLOP || faceA.y > SLOP) return null
        val absCT1 = Point(abs(c1.x), abs(c2.x)); val absCT2 = Point(abs(c1.y), abs(c2.y))
        val faceB = Point(abs(dB.x) - hB.x - (absCT1.x * hA.x + absCT2.x * hA.y), abs(dB.y) - hB.y - (absCT1.y * hA.x + absCT2.y * hA.y))
        if (faceB.x > SLOP || faceB.y > SLOP) return null
        val a1 = rotA(Point(1f, 0f)); val a2 = rotA(Point(0f, 1f)); val b1 = rotB(Point(1f, 0f)); val b2 = rotB(Point(0f, 1f))
        // The most separating face wins; its outward normal points at the other box and becomes the reference face.
        var separation = faceA.x
        var facing = if (dA.x > 0f) a1 else -a1
        val relativeTolerance = .95f; val absoluteTolerance = .01f
        var onB = false
        if (faceA.y > relativeTolerance * separation + absoluteTolerance * hA.y) { separation = faceA.y; facing = if (dA.y > 0f) a2 else -a2 }
        if (faceB.x > relativeTolerance * separation + absoluteTolerance * hB.x) { separation = faceB.x; facing = if (dB.x > 0f) b1 else -b1; onB = true }
        if (faceB.y > relativeTolerance * separation + absoluteTolerance * hB.y) { separation = faceB.y; facing = if (dB.y > 0f) b2 else -b2; onB = true }
        val reference = if (onB) b else a
        val incident = if (onB) a else b
        val frontNormal = facing
        val normal = if (onB) -facing else facing
        val refC = if (onB) cb else ca; val refS = if (onB) sb else sa
        val refH = if (onB) hB else hA
        val refRot: (Point) -> Point = if (onB) ::rotB else ::rotA
        val useX = abs(frontNormal.x * refC + frontNormal.y * refS) > abs(-frontNormal.x * refS + frontNormal.y * refC)
        val front = reference.position.x * frontNormal.x + reference.position.y * frontNormal.y + (if (useX) refH.x else refH.y)
        val sideNormal = if (useX) refRot(Point(0f, 1f)) else refRot(Point(1f, 0f))
        val side = reference.position.x * sideNormal.x + reference.position.y * sideNormal.y
        val half = if (useX) refH.y else refH.x
        val incC = if (onB) ca else cb; val incS = if (onB) sa else sb
        val incH = if (onB) hA else hB
        // Incident face: the incident edge facing the reference box, chosen in the incident box's frame.
        val nlx = frontNormal.x * incC + frontNormal.y * incS
        val nly = -frontNormal.x * incS + frontNormal.y * incC
        val localPair: Array<Point> = if (abs(nlx) > abs(nly)) {
            if (nlx > 0f) arrayOf(Point(-incH.x, -incH.y), Point(-incH.x, incH.y)) else arrayOf(Point(incH.x, incH.y), Point(incH.x, -incH.y))
        } else {
            if (nly > 0f) arrayOf(Point(incH.x, -incH.y), Point(-incH.x, -incH.y)) else arrayOf(Point(-incH.x, incH.y), Point(incH.x, incH.y))
        }
        fun incRot(v: Point) = Point(v.x * incC - v.y * incS, v.x * incS + v.y * incC)
        var p0 = incident.position + incRot(localPair[0]); var p1 = incident.position + incRot(localPair[1])
        fun clip(nx: Float, ny: Float, offset: Float): Boolean {
            val d0 = nx * p0.x + ny * p0.y - offset
            val d1 = nx * p1.x + ny * p1.y - offset
            val in0 = d0 <= 0f; val in1 = d1 <= 0f
            if (!in0 && !in1) return false
            if (in0 && in1) return true
            val t = d0 / (d0 - d1)
            val mid = p0 + (p1 - p0) * t
            if (in0) p1 = mid else p0 = mid
            return true
        }
        if (!clip(-sideNormal.x, -sideNormal.y, -(side - half))) return null
        if (!clip(sideNormal.x, sideNormal.y, side + half)) return null
        val m = Manifold(a, b, normal, a.isSensor || b.isSensor)
        for (p in arrayOf(p0, p1)) {
            val gap = frontNormal.x * p.x + frontNormal.y * p.y - front
            // Points within the slop stay in the manifold with a positive separation, so resting contacts persist.
            if (gap > SLOP) continue
            m.points += SolverContact(a.local(p), b.local(p), gap)
            if (-gap > m.depth) m.depth = -gap
        }
        return if (m.points.isEmpty()) null else m
    }

    private fun prepare(m: Manifold, invDt: Float) {
        val invSum = m.a.inverseMass + m.b.inverseMass
        val restitution = max(m.a.material.restitution, m.b.material.restitution)
        for (c in m.points) {
            c.rA = m.a.world(c.localA) - m.a.position
            c.rB = m.b.world(c.localB) - m.b.position
            val rnA = cross(c.rA, m.normal); val rnB = cross(c.rB, m.normal)
            c.normalMass = 1f / (invSum + m.a.inverseInertia * rnA * rnA + m.b.inverseInertia * rnB * rnB)
            val tangent = Point(-m.normal.y, m.normal.x)
            val rtA = cross(c.rA, tangent); val rtB = cross(c.rB, tangent)
            c.tangentMass = 1f / (invSum + m.a.inverseInertia * rtA * rtA + m.b.inverseInertia * rtB * rtB)
            val relative = (m.b.velocity + spin(m.b.angularVelocity, c.rB)) - (m.a.velocity + spin(m.a.angularVelocity, c.rA))
            val along = relative.x * m.normal.x + relative.y * m.normal.y
            c.bias = if (along < -velocityThreshold) -restitution * along else 0f
            c.normalImpulse = 0f; c.tangentImpulse = 0f
        }
    }

    private fun solveVelocity(m: Manifold) {
        val a = m.a; val b = m.b; val n = m.normal
        val tangent = Point(-n.y, n.x)
        val friction = sqrt(a.material.friction * b.material.friction)
        for (c in m.points) {
            val relative = (b.velocity + spin(b.angularVelocity, c.rB)) - (a.velocity + spin(a.angularVelocity, c.rA))
            val along = relative.x * n.x + relative.y * n.y
            val lambda = c.normalMass * (-along + c.bias)
            val sum = max(c.normalImpulse + lambda, 0f)
            val dNormal = sum - c.normalImpulse
            c.normalImpulse = sum
            if (dNormal != 0f) applyImpulse(a, b, c, n * dNormal)
            val after = (b.velocity + spin(b.angularVelocity, c.rB)) - (a.velocity + spin(a.angularVelocity, c.rA))
            val across = after.x * tangent.x + after.y * tangent.y
            val tLambda = c.tangentMass * -across
            val limit = friction * c.normalImpulse
            val tSum = (c.tangentImpulse + tLambda).coerceIn(-limit, limit)
            val dTangent = tSum - c.tangentImpulse
            c.tangentImpulse = tSum
            if (dTangent != 0f) applyImpulse(a, b, c, tangent * dTangent)
        }
    }

    private fun applyImpulse(a: Body2D, b: Body2D, c: SolverContact, p: Point) {
        a.velocity -= p * a.inverseMass
        a.angularVelocity -= a.inverseInertia * cross(c.rA, p)
        b.velocity += p * b.inverseMass
        b.angularVelocity += b.inverseInertia * cross(c.rB, p)
    }

    /**
     * Warm starting: every continuing contact begins the step with the impulse it accumulated last
     * step, which cancels gravity before the first iteration. A resting stack then holds still
     * instead of creeping, and falls asleep. Points are matched by anchor rather than by index, so
     * the impulses survive a clipped point appearing, vanishing or swapping order.
     */
    private fun warmStart(found: List<Manifold>) {
        for (m in found) {
            if (m.sensor || m.a.sleeping || m.b.sleeping) continue
            val saved = warm[m.a.id]?.get(m.b.id) ?: continue
            val n = m.normal
            val t = Point(-n.y, n.x)
            for (c in m.points) {
                var best = -1
                var bestDistance = WARM_MATCH * WARM_MATCH
                for (j in 0 until saved.count) {
                    val dx = c.localA.x - saved.x[j]; val dy = c.localA.y - saved.y[j]
                    val d = dx * dx + dy * dy
                    if (d < bestDistance) { bestDistance = d; best = j }
                }
                if (best < 0) continue
                c.normalImpulse = saved.impulse[best * 2]
                c.tangentImpulse = saved.impulse[best * 2 + 1]
                applyImpulse(m.a, m.b, c, n * c.normalImpulse + t * c.tangentImpulse)
            }
        }
    }

    /** Stores this step's impulses and drops pairs that are no longer touching. */
    private fun remember(found: List<Manifold>) {
        stamp++
        for (m in found) {
            if (m.sensor) continue
            val saved = warm.getOrPut(m.a.id) { HashMap() }.getOrPut(m.b.id) { Warm() }
            saved.stamp = stamp
            if (m.a.sleeping || m.b.sleeping) continue
            saved.count = m.points.size
            for (i in m.points.indices) {
                val c = m.points[i]
                saved.x[i] = c.localA.x; saved.y[i] = c.localA.y
                saved.impulse[i * 2] = c.normalImpulse; saved.impulse[i * 2 + 1] = c.tangentImpulse
            }
        }
        val outer = warm.entries.iterator()
        while (outer.hasNext()) {
            val entry = outer.next()
            val inner = entry.value.entries.iterator()
            while (inner.hasNext()) if (inner.next().value.stamp != stamp) inner.remove()
            if (entry.value.isEmpty()) outer.remove()
        }
    }

    /**
     * Position correction with rotation: each point moves its bodies apart along the normal in
     * proportion to their inverse mass, and turns them by the torque that push applies. A face
     * contact therefore settles onto a shared plane instead of teetering on its deepest corner.
     */
    private fun solvePosition(m: Manifold) {
        val a = m.a; val b = m.b
        val n = m.normal
        for (c in m.points) {
            val rA = a.world(c.localA) - a.position
            val rB = b.world(c.localB) - b.position
            val drift = (b.position + rB) - (a.position + rA)
            val separation = c.separation + drift.x * n.x + drift.y * n.y
            if (separation >= -SLOP) continue
            val rnA = cross(rA, n); val rnB = cross(rB, n)
            val k = a.inverseMass + b.inverseMass + a.inverseInertia * rnA * rnA + b.inverseInertia * rnB * rnB
            val p = n * ((-separation - SLOP).coerceAtMost(MAX_CORRECTION) / k)
            a.position -= p * a.inverseMass; a.angle -= a.inverseInertia * cross(rA, p)
            b.position += p * b.inverseMass; b.angle += b.inverseInertia * cross(rB, p)
        }
    }

    private fun solveJoint(j: Joint, a: Body2D, b: Body2D, invDt: Float) {
        val invSum = a.inverseMass + b.inverseMass
        if (invSum == 0f) return
        when (j) {
            is DistanceJoint -> {
                if (j.rest < 0f) j.rest = b.position.distanceTo(a.position)
                val d = b.position - a.position
                val dist = d.length
                if (dist < 1e-6f) return
                val n = d * (1f / dist)
                val relative = b.velocity - a.velocity
                val along = relative.x * n.x + relative.y * n.y
                val bias = .2f * invDt * (dist - j.rest) * j.stiffness
                val lambda = -(along * (1f + j.damping) + bias) / invSum
                a.velocity -= n * lambda * a.inverseMass
                b.velocity += n * lambda * b.inverseMass
            }
            is RevoluteJoint -> {
                val rA = a.world(j.anchorFirst) - a.position
                val rB = b.world(j.anchorSecond) - b.position
                val relative = (b.velocity + spin(b.angularVelocity, rB)) - (a.velocity + spin(a.angularVelocity, rA))
                // The position solver below removes anchor drift, so the velocity pass only cancels relative motion.
                val k11 = invSum + a.inverseInertia * rA.y * rA.y + b.inverseInertia * rB.y * rB.y
                val k12 = -a.inverseInertia * rA.x * rA.y - b.inverseInertia * rB.x * rB.y
                val k22 = invSum + a.inverseInertia * rA.x * rA.x + b.inverseInertia * rB.x * rB.x
                val det = k11 * k22 - k12 * k12
                if (abs(det) < 1e-9f) return
                val vx = relative.x; val vy = relative.y
                val px = -(k22 * vx - k12 * vy) / det
                val py = -(-k12 * vx + k11 * vy) / det
                val p = Point(px, py)
                a.velocity -= p * a.inverseMass
                a.angularVelocity -= a.inverseInertia * cross(rA, p)
                b.velocity += p * b.inverseMass
                b.angularVelocity += b.inverseInertia * cross(rB, p)
            }
        }
    }

    private fun solveJointPosition(j: Joint, a: Body2D, b: Body2D) {
        val invSum = a.inverseMass + b.inverseMass
        if (invSum == 0f) return
        when (j) {
            is DistanceJoint -> {
                if (j.rest < 0f) return
                val d = b.position - a.position
                val dist = d.length
                if (dist < 1e-6f) return
                val n = d * (1f / dist)
                val correction = n * (dist - j.rest) * .2f * j.stiffness
                a.position += correction * (a.inverseMass / invSum)
                b.position -= correction * (b.inverseMass / invSum)
            }
            is RevoluteJoint -> {
                // Mass-weighted (Gauss-Newton) step: rotation absorbs the error along the anchor's arc and
                // translation only what rotation cannot, which keeps swinging bodies from gaining energy.
                val rA = a.world(j.anchorFirst) - a.position
                val rB = b.world(j.anchorSecond) - b.position
                val c = ((b.position + rB) - (a.position + rA)) * .5f
                val k11 = invSum + a.inverseInertia * rA.y * rA.y + b.inverseInertia * rB.y * rB.y
                val k12 = -a.inverseInertia * rA.x * rA.y - b.inverseInertia * rB.x * rB.y
                val k22 = invSum + a.inverseInertia * rA.x * rA.x + b.inverseInertia * rB.x * rB.x
                val det = k11 * k22 - k12 * k12
                if (abs(det) < 1e-9f) return
                val p = Point(-(k22 * c.x - k12 * c.y) / det, -(-k12 * c.x + k11 * c.y) / det)
                a.position -= p * a.inverseMass
                a.angle -= a.inverseInertia * cross(rA, p)
                b.position += p * b.inverseMass
                b.angle += b.inverseInertia * cross(rB, p)
            }
        }
    }

    /** First body hit along the segment, or null. Sensors are skipped unless asked for. */
    fun raycast(from: Point, to: Point, includeSensors: Boolean = false, accept: (Body2D) -> Boolean = { true }): RayHit? {
        val delta = to - from
        var best: RayHit? = null
        for (body in bodies.values) {
            if (!includeSensors && body.isSensor || !accept(body)) continue
            val local = body.local(from)
            val localDelta = delta.rotated(-body.rotationDegrees)
            val hit = when (val s = body.shape) {
                is Shape2D.Box -> slab(local, localDelta, s.halfWidth, s.halfHeight) ?: continue
                is Shape2D.Circle -> disc(local, localDelta, s.radius) ?: continue
            }
            if (hit.first < 0f || hit.first > 1f) continue
            if (best == null || hit.first < best!!.fraction) {
                val normalLocal = hit.second
                best = RayHit(body.id, from + delta * hit.first, normalLocal.rotated(body.rotationDegrees), hit.first)
            }
        }
        return best
    }

    private fun slab(origin: Point, delta: Point, hx: Float, hy: Float): Pair<Float, Point>? {
        var enter = 0f; var exit = 1f
        var normal = Point.ZERO
        for (axis in 0..1) {
            val o = if (axis == 0) origin.x else origin.y
            val d = if (axis == 0) delta.x else delta.y
            val h = if (axis == 0) hx else hy
            if (abs(d) < 1e-9f) { if (o < -h || o > h) return null; continue }
            val t1 = (-h - o) / d; val t2 = (h - o) / d
            val n = if (axis == 0) Point(-1f, 0f) else Point(0f, -1f)
            val (near, far, nearNormal) = if (t1 < t2) Triple(t1, t2, n) else Triple(t2, t1, n * -1f)
            if (near > enter) { enter = near; normal = nearNormal }
            if (far < exit) exit = far
            if (enter > exit) return null
        }
        return enter to normal
    }

    private fun disc(center: Point, delta: Point, radius: Float): Pair<Float, Point>? {
        val a = delta.lengthSquared
        val c = center.lengthSquared - radius * radius
        if (a < 1e-12f) return if (c <= 0f) 0f to Point(1f, 0f) else null
        val b = 2f * (center.x * delta.x + center.y * delta.y)
        val discriminant = b * b - 4 * a * c
        if (discriminant < 0f) return null
        val root = sqrt(discriminant)
        val t = (-b - root) / (2 * a)
        val tExit = (-b + root) / (2 * a)
        if (t < 0f && tExit < 0f) return null
        val fraction = if (t < 0f) 0f else t
        val point = center + delta * fraction
        val normal = if (point.lengthSquared > 1e-9f) point * (1f / point.length) else Point(1f, 0f)
        return fraction to normal
    }

/** Visit every body whose bounding box overlaps [area]. */
    fun query(area: Box, visit: (Body2D) -> Unit) {
        for (body in bodies.values) if (body.aabb().intersects(area)) visit(body)
    }
}
