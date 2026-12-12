package io.first2d.physics

import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.physics.box2d.*
import com.badlogic.gdx.physics.box2d.joints.DistanceJointDef
import com.badlogic.gdx.physics.box2d.joints.RevoluteJointDef
import io.first2d.engine.*
import io.first2d.engine.World as EngineWorld
import com.badlogic.gdx.physics.box2d.World as Box2DWorld
import io.first2d.engine.Joint as BodyJoint

/**
 * One Box2D world per scene. Entities keep authoring coordinates in pixels; only this class
 * converts to metres. The fixed timestep matches the engine clock, so motion is reproducible.
 */
class PhysicsWorld(scene: Scene, private val listener: ((Entity, Entity, Boolean) -> Unit)? = null) : Bodies, DisposableHolder {
    val world = Box2DWorld(Vector2(0f, scene.gravity), true)
    private val bodies = HashMap<Int, Body>()
    private val ids = HashMap<Body, Int>()

    init {
        for (e in scene.entities) if (e.enabled && e.body != null) create(e)
        // Joints need both bodies to exist.
        for (e in scene.entities) {
            val joint = e.joint ?: continue
            if (e.enabled) createJoint(e, joint)
        }
    }

    private fun create(e: Entity) {
        val data = e.body ?: return
        val def = BodyDef()
        def.type = when (data.motion) {
            io.first2d.engine.Motion.STATIC -> BodyDef.BodyType.StaticBody
            io.first2d.engine.Motion.DYNAMIC -> BodyDef.BodyType.DynamicBody
            io.first2d.engine.Motion.KINEMATIC -> BodyDef.BodyType.KinematicBody
        }
        def.position.set(e.transform.x / PPM, e.transform.y / PPM)
        def.angle = Math.toRadians(e.transform.rotation.toDouble()).toFloat()
        def.fixedRotation = data.lockRotation
        def.gravityScale = data.gravityScale
        val body = world.createBody(def)
        fixture(body, data)
        body.userData = e.id
        bodies[e.id] = body; ids[body] = e.id
    }

    private fun fixture(body: Body, data: RigidBody) {
        val def = FixtureDef()
        def.density = data.density
        def.friction = data.friction
        def.restitution = data.restitution
        def.isSensor = data.sensor
        def.filter.categoryBits = data.category.toShort()
        def.filter.maskBits = data.mask.toShort()
        when (data.collider) {
            Collider.BOX -> PolygonShape().also {
                it.setAsBox(data.width * .5f / PPM, data.height * .5f / PPM); def.shape = it
                body.createFixture(def); it.dispose()
            }
            Collider.CIRCLE -> CircleShape().also {
                it.radius = data.width * .5f / PPM; def.shape = it
                body.createFixture(def); it.dispose()
            }
            Collider.POLYGON -> PolygonShape().also {
                val points = data.points
                val vertices = FloatArray(points.size) { points[it] / PPM }
                it.set(vertices); def.shape = it
                body.createFixture(def); it.dispose()
            }
        }
    }

    private fun createJoint(e: Entity, joint: BodyJoint) {
        val a = bodies[e.id] ?: return
        val b = bodies[joint.other] ?: return
        if (joint.type == JointType.DISTANCE) {
            val def = DistanceJointDef()
            def.initialize(a, b, a.position, b.position)
            def.length = joint.length / PPM
            world.createJoint(def)
        } else {
            val def = RevoluteJointDef()
            def.initialize(a, b, b.position)
            world.createJoint(def)
        }
    }

    fun syncTo(entities: Iterable<Entity>) {
        for (e in entities) {
            val body = bodies[e.id] ?: continue
            if (!e.enabled) { body.isActive = false; continue }
            val t = e.transform
            t.x = body.position.x * PPM
            t.y = body.position.y * PPM
            t.rotation = Math.toDegrees(body.angle.toDouble()).toFloat()
        }
    }

    fun step(dt: Float) {
        world.step(dt.coerceIn(1f / 240f, 1f / 30f), VELOCITY_ITERATIONS, POSITION_ITERATIONS)
    }

    override fun velocityX(id: Int) = bodies[id]?.linearVelocity?.x?.times(PPM) ?: 0f
    override fun velocityY(id: Int) = bodies[id]?.linearVelocity?.y?.times(PPM) ?: 0f
    override fun setVelocity(id: Int, vx: Float, vy: Float) {
        bodies[id]?.setLinearVelocity(TMP.set(vx / PPM, vy / PPM))
    }
    override fun teleport(id: Int, x: Float, y: Float) {
        bodies[id]?.setTransform(x / PPM, y / PPM, bodies[id]!!.angle)
        bodies[id]?.setAwake(true)
    }
    override fun depth(id: Int): Int = recordedDepth[id] ?: 0
    override fun maxDepth(id: Int): Float = recordedMax[id] ?: 0f
    private val recordedDepth = HashMap<Int, Int>()
    private val recordedMax = HashMap<Int, Float>()

    /**
     * Sensor transitions are evaluated from the solved body positions, not from callback order,
     * so a script sees each pair exactly once per tick.
     */
    fun dispatch(entities: Map<Int, Entity>) {
        for (id in bodies.keys) {
            val self = entities[id] ?: continue
            if (self.body?.sensor != true || !self.enabled) continue
            val set = touching.getOrPut(id) { HashSet() }
            for (other in entities.values) {
                if (other === self || !other.enabled || other.body == null) continue
                val body = bodies[other.id] ?: continue
                val overlaps = overlaps(self, body)
                val began = if (overlaps) set.add(other.id) else set.remove(other.id)
                if (began || !overlaps) {
                    listener?.invoke(other, self, overlaps)
                    listener?.invoke(self, other, overlaps)
                }
            }
        }
    }

    private fun overlaps(sensor: Entity, other: Body): Boolean {
        val data = sensor.body ?: return false
        val radius = 0f
        return kotlin.math.abs(sensor.transform.x / PPM - other.position.x) < data.width * .5f / PPM + .001f &&
            kotlin.math.abs(sensor.transform.y / PPM - other.position.y) < data.height * .5f / PPM + .001f
    }

    private val touching = HashMap<Int, HashSet<Int>>()

    /** Blocking body under a point offset from the entity, or zero. */
    override fun raycast(id: Int, dx: Float, dy: Float): Int {
        val from = bodies[id] ?: return 0
        val distance = (kotlin.math.sqrt(dx * dx + dy * dy) / PPM).coerceAtMost(64f)
        if (distance <= 0f) return 0
        val direction = TMP.set(dx, dy).nor()
        val callback = RayCallback(id)
        world.rayCast(callback, from.position, TMP2.set(from.position).mulAdd(direction, distance))
        return callback.found
    }

    private inner class RayCallback(private val self: Int) : RayCastCallback {
        var found = 0
        override fun reportRayFixture(fixture: Fixture, point: Vector2, normal: Vector2, fraction: Float): Float {
            if (fixture.isSensor) return -1f
            val other = ids[fixture.body] ?: return 1f
            if (other == self) return -1f
            found = other
            return fraction
        }
    }

    fun rebuild(scene: Scene) {
        for (body in bodies.values) world.destroyBody(body)
        bodies.clear(); ids.clear(); touching.clear()
        for (e in scene.entities) if (e.enabled && e.body != null) create(e)
        for (e in scene.entities) if (e.enabled) e.joint?.let { createJoint(e, it) }
    }

    fun disposeWorld() { world.dispose() }
    override fun close() = disposeWorld()

    companion object {
        const val PPM = 32f
        private const val VELOCITY_ITERATIONS = 6
        private const val POSITION_ITERATIONS = 2
        private val TMP = Vector2()
        private val TMP2 = Vector2()
    }
}
