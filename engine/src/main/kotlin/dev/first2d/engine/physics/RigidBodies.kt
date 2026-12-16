package dev.first2d.engine.physics

import dev.first2d.engine.behaviour.BodyShape
import dev.first2d.engine.behaviour.RigidBody
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.Role
import dev.first2d.engine.scene.Scene
import dev.first2d.engine.scene.Transform
import dev.first2d.engine.scene.rigid
import dev.first2d.engine.scene.moves
import dev.first2d.engine.scene.sensor
import dev.first2d.engine.tile.Cell
import dev.first2d.engine.tile.Collision
import kotlin.math.PI
import kotlin.math.min

/**
 * Rigid-body simulation for one running scene. Bodies come from Rigid body behaviours; static
 * geometry comes from solid platforms, walls, solid tiles near the dynamic bodies and the world
 * edges. After each step the solver's poses are published in [poses] for rendering and scripting.
 * The player's own controller stays kinematic; it treats dynamic bodies as pushable blocks.
 */
class RigidBodies(private val scene: Scene) {
    private class Entry(val obj: GameObject, val body: Body2D, val spawn: Point, val dynamic: Boolean)

    val world = PhysicsWorld2D(scene.world.physics.gravity(scene.world.topDown), iterations = 8)
    private val entries = LinkedHashMap<String, Entry>()
    private val statics = HashMap<String, Box>()
    private var edges = false
    private var tiles = 0
    private var region: Box? = null

    /** Current world pose per simulated object. Only dynamic and kinematic bodies appear here. */
    val poses = HashMap<String, Transform>()
    /** Pose before the last step, for render interpolation. */
    val previous = HashMap<String, Transform>()

    val simulated get() = entries.values.count { it.dynamic }
    val active get() = entries.values.any { it.dynamic }
    val bodyCount get() = world.size

    fun add(obj: GameObject) {
        val behaviour = obj.rigid ?: return
        if (obj.id in entries) return
        val body = bodyOf(obj, behaviour) ?: return
        world.add(body)
        entries[obj.id] = Entry(obj, body, obj.transform.position, behaviour.type != BodyType.STATIC)
        if (behaviour.type != BodyType.STATIC) { poses[obj.id] = obj.transform; previous[obj.id] = obj.transform }
    }

    fun remove(id: String) {
        val entry = entries.remove(id) ?: return
        world.remove(entry.body.id)
        poses.remove(id); previous.remove(id)
    }

    fun body(id: String): Body2D? = entries[id]?.body

    /**
     * Rebuild static geometry. Called on load and whenever a wall is shown or hidden. Solid tiles are
     * limited to those near the dynamic bodies so large terrains stay cheap.
     */
    fun refreshStatics(objects: List<GameObject>, inactive: Set<String>) {
        if (!active) { if (edges) clearStatics(); return }
        val wanted = LinkedHashMap<String, Box>()
        for (obj in objects) {
            if (obj.role != Role.SOLID && obj.role != Role.BLOCK) continue
            if (obj.id in inactive || obj.moves || obj.id in entries) continue
            wanted["static:${obj.id}"] = obj.sensor()
        }
        val bounds = scene.world.bounds
        wanted["edge:top"] = Box(bounds.x - EDGE, bounds.y - EDGE, bounds.w + 2 * EDGE, EDGE)
        wanted["edge:bottom"] = Box(bounds.x - EDGE, bounds.bottom, bounds.w + 2 * EDGE, EDGE)
        wanted["edge:left"] = Box(bounds.x - EDGE, bounds.y - EDGE, EDGE, bounds.h + 2 * EDGE)
        wanted["edge:right"] = Box(bounds.right, bounds.y - EDGE, EDGE, bounds.h + 2 * EDGE)
        val near = dynamicRegion(objects)
        var budget = MAX_TILE_BODIES
        scene.tiles.visit(near) { x, y, tile ->
            if (tile.collision == Collision.WALL && budget > 0) { wanted["tile:$x,$y"] = Cell(x, y).bounds; budget-- }
        }
        for (key in statics.keys.toList()) if (key !in wanted) { world.remove(key); statics.remove(key) }
        for ((key, box) in wanted) {
            if (key in statics) continue
            world.add(Body2D(key, box.center, shape = Shape2D.Box(box.w / 2, box.h / 2), type = BodyType.STATIC,
                material = Material2D(0f, .6f)))
            statics[key] = box
        }
        edges = true
        tiles = MAX_TILE_BODIES - budget
    }

    private fun dynamicRegion(objects: List<GameObject>): Box {
        region?.let { return it }
        var union: Box? = null
        for (entry in entries.values) if (entry.dynamic) union = (union ?: entry.obj.transform.bounds).union(entry.obj.transform.bounds)
        val box = (union ?: scene.world.bounds.centered(1f, 1f)).inset(-RIGID_REACH).intersect(scene.world.bounds.inset(-EDGE))
        region = box
        return box
    }

    private fun clearStatics() {
        for (key in statics.keys) world.remove(key)
        statics.clear(); edges = false; tiles = 0
    }

    fun step(dt: Float) {
        if (!active) return
        for (entry in entries.values) if (entry.dynamic) {
            val body = entry.body
            if (!body.position.isFinite || !body.velocity.isFinite || !body.angularVelocity.isFinite()) {
                body.position = entry.spawn; body.velocity = Point.ZERO; body.angle = 0f; body.angularVelocity = 0f; body.wake()
            }
            previous[entry.obj.id] = poses[entry.obj.id] ?: entry.obj.transform
        }
        world.step(dt)
        for (entry in entries.values) if (entry.dynamic) {
            val body = entry.body
            poses[entry.obj.id] = Transform(body.position.x, body.position.y, entry.obj.transform.width, entry.obj.transform.height, body.rotationDegrees)
        }
    }

    /** Bounding boxes of solid dynamic bodies for the player's collision sweeps. Sleeping bodies still block. */
    fun blocks(out: MutableList<Box>) {
        if (!active) return
        for (entry in entries.values) if (entry.dynamic && !entry.body.isSensor) out += entry.body.aabb()
    }

    /**
     * The player walked into [box] while moving along [axis]: bodies touching it on that side are
     * dragged along at [speed]. Only awake-able, non-sensor bodies respond.
     */
    fun push(box: Box, axis: Int, speed: Float) {
        if (!active || axis == 0) return
        val reach = box.translate(axis * 2f, 0f).inset(-1f)
        for (entry in entries.values) {
            val body = entry.body
            if (!entry.dynamic || body.isSensor) continue
            if (!body.aabb().overlaps(reach)) continue
            body.wake()
            body.velocity = Point(axis * speed, body.velocity.y)
        }
    }

    /** Object ID for a solver body, or a terrain tag for edges and tiles. */
    fun owner(bodyId: String): String? = when {
        bodyId in entries -> bodyId
        bodyId.startsWith("static:") -> bodyId.removePrefix("static:")
        bodyId.startsWith("edge:") -> "world"
        bodyId.startsWith("tile:") -> "terrain"
        else -> null
    }

    fun raycast(from: Point, to: Point, includeSensors: Boolean = false): RayHit? =
        world.raycast(from, to, includeSensors) { it.id in entries || it.id.startsWith("static:") }

    /** Contacts with object IDs on both sides; terrain contacts are filtered out. */
    fun contacts(): List<Contact2D> = world.contacts.mapNotNull { c ->
        val a = owner(c.first) ?: return@mapNotNull null
        val b = owner(c.second) ?: return@mapNotNull null
        if (a == "world" || a == "terrain" || b == "world" || b == "terrain") return@mapNotNull null
        c.copy(first = a, second = b)
    }

    val tileBodies get() = tiles

    private fun bodyOf(obj: GameObject, behaviour: RigidBody): Body2D? {
        val t = obj.transform
        val shape = when (behaviour.shape) {
            BodyShape.BOX -> Shape2D.Box(t.width / 2, t.height / 2)
            BodyShape.CIRCLE -> Shape2D.Circle(min(t.width, t.height) / 2)
        }
        val area = when (shape) {
            is Shape2D.Box -> shape.halfWidth * shape.halfHeight * 4
            is Shape2D.Circle -> shape.radius * shape.radius * PI.toFloat()
        }
        val mass = (area * behaviour.density / 100f).coerceIn(.1f, 500f)
        val body = try {
            Body2D(obj.id, t.position, shape = shape, type = behaviour.type, mass = mass,
                material = Material2D(behaviour.restitution, behaviour.friction), gravityScale = behaviour.gravityScale,
                linearDamping = behaviour.linearDamping)
        } catch (_: IllegalArgumentException) { return null }
        body.angularDamping = behaviour.angularDamping
        body.fixedRotation = behaviour.fixedRotation
        body.isSensor = behaviour.sensor
        body.setRotationDegrees(t.rotation)
        return body
    }

    companion object {
        const val EDGE = 64f
        const val RIGID_REACH = 1024f
        const val MAX_TILE_BODIES = 512
    }
}
