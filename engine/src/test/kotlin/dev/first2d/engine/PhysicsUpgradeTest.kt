package dev.first2d.engine

import dev.first2d.engine.core.Point
import dev.first2d.engine.physics.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import dev.first2d.engine.core.Box
import kotlin.test.*

class PhysicsUpgradeTest {
    private val step = 1f / 120f
    private fun floor(halfWidth: Float = 200f) = Body2D("floor", Point(0f, 100f), shape = Shape2D.Box(halfWidth, 10f), type = BodyType.STATIC)

    @Test fun boxSettlesFlatOnTwoContactPointsAndFallsAsleep() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        world.add(floor())
        val crate = Body2D("crate", Point(0f, 40f), shape = Shape2D.Box(20f, 20f))
        world.add(crate)
        repeat(360) { world.step(step) }
        assertEquals(70f, crate.position.y, .5f, "rests on the floor's top edge")
        assertEquals(0f, crate.position.x, .5f)
        assertTrue(abs(crate.angle) < .02f, "a flat box must not tip")
        assertTrue(world.contacts.single().points >= 2, "face contact clips to two points")
        assertTrue(crate.sleeping, "resting bodies sleep after half a second")
        crate.impulse(Point(0f, -50f))
        assertFalse(crate.sleeping, "impulses wake sleeping bodies")
        world.step(step)
        assertTrue(crate.velocity.y < 0f)
    }

    @Test fun tiltedBoxRotatesOntoAFlatFace() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        world.add(floor())
        val crate = Body2D("crate", Point(0f, 60f), shape = Shape2D.Box(20f, 20f)).apply { angularDamping = .5f }
        world.add(crate)
        crate.angle = Math.toRadians(40.0).toFloat()
        repeat(720) { world.step(step) }
        val face = Math.toDegrees(crate.angle.toDouble()) % 90.0
        assertTrue(minOf(abs(face), abs(90f - face)) < 12.0, "settles on a face, was ${Math.toDegrees(crate.angle.toDouble()) % 90.0}")
        assertEquals(70f, crate.position.y, 2f)
        assertTrue(crate.position.x.isFinite() && crate.velocity.isFinite)
    }

    @Test fun stackedBoxesStayStackedWithoutDrift() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        world.add(floor())
        val lower = Body2D("lower", Point(0f, 50f), shape = Shape2D.Box(20f, 20f))
        val upper = Body2D("upper", Point(0f, 0f), shape = Shape2D.Box(20f, 20f))
        world.add(lower); world.add(upper)
        repeat(480) { world.step(step) }
        assertEquals(70f, lower.position.y, 1f)
        assertEquals(30f, upper.position.y, 1f, "the upper crate rests on the lower one")
        assertTrue(abs(upper.position.x) < 1.5f && abs(lower.position.x) < 1.5f, "stack does not drift")
        assertTrue(world.contacts.all { it.points >= 1 })
    }

    @Test fun warmStartingSettlesAStackThatOtherwiseJittersForever() {
        fun tower(warm: Boolean) = PhysicsWorld2D(Point(0f, 980f)).apply {
            warmStarting = warm
            add(floor())
            add(Body2D("lower", Point(0f, 50f), shape = Shape2D.Box(20f, 20f)))
            add(Body2D("upper", Point(0f, 10f), shape = Shape2D.Box(20f, 20f)))
        }
        val warm = tower(true); val cold = tower(false)
        var warmPeak = 0f; var coldPeak = 0f
        for (frame in 1..360) {
            for (world in listOf(warm, cold)) {
                world.step(step)
                // Speed in units per second; angular speed is scaled to count alike.
                val peak = world.bodies().maxOf { maxOf(it.velocity.length, abs(it.angularVelocity) * 10f) }
                if (frame > 180 && world === warm) warmPeak = maxOf(warmPeak, peak)
                if (frame > 180 && world === cold) coldPeak = maxOf(coldPeak, peak)
            }
        }
        assertTrue(warm.bodies().filter { it.type == BodyType.DYNAMIC }.all { it.sleeping }, "the settled tower sleeps")
        assertEquals(0f, warmPeak, "sleeping bodies are perfectly still")
        assertTrue(cold.bodies().any { it.type == BodyType.DYNAMIC && !it.sleeping }, "starting every step from zero impulses, the same tower never settles")
        assertTrue(coldPeak > .5f, "its residual jitter stays above the half unit per second sleep threshold: $coldPeak")
    }

    @Test fun aThreeBoxTowerSleepsWakesTogetherAndSettlesAgain() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        world.add(floor())
        val tower = (0..2).map { Body2D("box$it", Point(0f, 50f - 40f * it), shape = Shape2D.Box(20f, 20f)) }
        tower.forEach { world.add(it) }
        val expected = listOf(70f, 30f, -10f)
        fun assertStacked() { for (i in tower.indices) assertEquals(expected[i], tower[i].position.y, 1f, "boxes stacked face to face") }
        repeat(480) { world.step(step) }
        assertTrue(tower.all { it.sleeping }, "the whole tower sleeps")
        assertStacked()
        val rest = tower.map { it.position }
        repeat(240) { world.step(step) }
        assertEquals(rest, tower.map { it.position }, "a sleeping tower never creeps")
        tower[0].impulse(Point(12f, 0f))
        assertFalse(tower[0].sleeping, "impulses wake sleeping bodies")
        world.step(step)
        assertTrue(tower.none { it.sleeping }, "and the boxes resting on it wake with it")
        repeat(480) { world.step(step) }
        assertTrue(tower.all { it.sleeping }, "and it settles back to sleep")
        assertStacked()
        assertTrue(tower.all { abs(it.position.x) < 3f }, "the nudge barely moved it: ${tower.map { it.position.x }}")
    }

    @Test fun aFallingCrateWakesTheWholeStackItLandsOnInTheSameStep() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        world.add(floor())
        val tower = (0..2).map { Body2D("box$it", Point(0f, 50f - 40f * it), shape = Shape2D.Box(20f, 20f)) }
        tower.forEach { world.add(it) }
        repeat(480) { world.step(step) }
        assertTrue(tower.all { it.sleeping })
        repeat(60) { world.step(step); assertTrue(world.ended.isEmpty(), "a sleeping stack keeps its contacts") }
        val crate = Body2D("crate", Point(0f, -90f), shape = Shape2D.Box(20f, 20f))
        world.add(crate)
        var landedAt = 0
        for (f in 1..240) {
            world.step(step)
            if (landedAt == 0 && tower.any { !it.sleeping }) {
                landedAt = f
                assertTrue(tower.none { it.sleeping }, "one step after the landing every box in the stack is awake")
            }
        }
        assertTrue(landedAt > 0, "the crate lands on the tower")
        repeat(480) { world.step(step) }
        assertTrue(tower.all { it.sleeping } && crate.sleeping, "the taller stack settles and sleeps again")
        assertEquals(-50f, crate.position.y, 1f, "the crate rests on top")
        assertTrue(tower.all { abs(it.position.x) < 3f }, "the stack stood the impact: ${tower.map { it.position.x }}")
    }

    @Test fun cratesThatDoNotTouchSleepAndWakeIndependently() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        world.add(floor())
        val lone = Body2D("lone", Point(-150f, 50f), shape = Shape2D.Box(20f, 20f))
        val lower = Body2D("lower", Point(100f, 50f), shape = Shape2D.Box(20f, 20f))
        val upper = Body2D("upper", Point(100f, 10f), shape = Shape2D.Box(20f, 20f))
        listOf(lone, lower, upper).forEach { world.add(it) }
        repeat(480) { world.step(step) }
        assertTrue(listOf(lone, lower, upper).all { it.sleeping })
        lone.impulse(Point(2f, 0f))
        world.step(step)
        assertFalse(lone.sleeping)
        assertTrue(lower.sleeping && upper.sleeping, "a crate elsewhere on the same floor is another island")
        upper.angularImpulse(.5f)
        world.step(step)
        assertFalse(upper.sleeping || lower.sleeping, "the box underneath wakes with the one that was hit")
        repeat(480) { world.step(step) }
        assertTrue(listOf(lone, lower, upper).all { it.sleeping })
        assertEquals(70f, lower.position.y, 1f); assertEquals(30f, upper.position.y, 1f)
    }

    @Test fun cargoOnAKinematicPlatformStaysAwakeAndFollowsIt() {
        val world = PhysicsWorld2D(Point(0f, 980f))
        val platform = Body2D("lift", Point(0f, 100f), shape = Shape2D.Box(100f, 10f), type = BodyType.KINEMATIC)
        val crate = Body2D("crate", Point(0f, 50f), shape = Shape2D.Box(20f, 20f))
        world.add(platform); world.add(crate)
        repeat(480) { world.step(step) }
        assertEquals(70f, crate.position.y, 1f, "the crate rests on the platform")
        assertFalse(crate.sleeping, "the platform may start moving at any moment")
        platform.velocity = Point(0f, -30f)
        repeat(60) { world.step(step) }
        assertEquals(85f, platform.position.y, .01f)
        assertEquals(55f, crate.position.y, 1f, "and carries the crate with it")
    }

    @Test fun offCentreImpulsesSpinUnconstrainedBodiesOnly() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        val free = Body2D("free", Point(0f, 0f), shape = Shape2D.Box(20f, 10f))
        val locked = Body2D("locked", Point(300f, 0f), shape = Shape2D.Box(20f, 10f)).apply { fixedRotation = true }
        world.add(free); world.add(locked)
        free.impulse(Point(0f, 10f), Point(20f, 0f))
        locked.impulse(Point(0f, 10f), Point(20f, 0f))
        assertTrue(free.angularVelocity > 0f, "clockwise on screen")
        assertEquals(0f, locked.angularVelocity)
        assertEquals(0f, locked.inverseInertia)
        world.step(step)
        assertTrue(free.angle > 0f)
        assertEquals(0f, locked.angle)
    }

    @Test fun jointsHoldBodiesTogether() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        val a = Body2D("a", Point(0f, 0f), shape = Shape2D.Circle(5f))
        val b = Body2D("b", Point(100f, 0f), shape = Shape2D.Circle(5f))
        world.add(a); world.add(b)
        world.addJoint(DistanceJoint("rope", "a", "b", restLength = 40f))
        repeat(240) { world.step(step) }
        assertEquals(40f, a.position.distanceTo(b.position), 2f)
        assertEquals(1, world.jointCount)

        val pendulum = PhysicsWorld2D(Point(0f, 500f))
        pendulum.add(Body2D("pivot", Point(100f, 0f), shape = Shape2D.Circle(2f), type = BodyType.STATIC))
        // The bob starts pulled 60 degrees to the side with its anchor still on the pivot, so gravity swings it.
        val lifted = Math.toRadians(60.0).toFloat()
        pendulum.add(Body2D("bob", Point(100f - 40f * sin(lifted), 40f * cos(lifted)), shape = Shape2D.Box(10f, 10f)).apply { angle = lifted })
        pendulum.addJoint(RevoluteJoint("pin", "pivot", "bob", anchorFirst = Point.ZERO, anchorSecond = Point(0f, -40f)))
        var farthest = 0f; var nearest = Float.MAX_VALUE; var worst = 0f
        repeat(240) {
            pendulum.step(step)
            farthest = maxOf(farthest, abs(pendulum.body("bob")!!.angle))
            nearest = minOf(nearest, abs(pendulum.body("bob")!!.angle))
            worst = maxOf(worst, pendulum.body("bob")!!.world(Point(0f, -40f)).distanceTo(Point(100f, 0f)))
        }
        assertTrue(worst < 1.5f, "revolute anchors stay pinned, drifted $worst")
        assertTrue(nearest < .15f, "the bob swings through the lowest point, nearest was $nearest")
        assertTrue(farthest > .9f && farthest < 1.15f, "the swing keeps its 60 degree amplitude, peak was $farthest")
        pendulum.removeJoint("pin")
        assertEquals(0, pendulum.jointCount)
    }

    @Test fun sensorsReportTouchesWithoutPushing() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        world.add(Body2D("zone", Point(60f, 0f), shape = Shape2D.Box(10f, 50f), type = BodyType.STATIC).apply { isSensor = true })
        val mover = Body2D("mover", Point(0f, 0f), Point(120f, 0f), Shape2D.Circle(5f))
        world.add(mover)
        var sawBegin = false; var sawEnd = false
        repeat(150) {
            world.step(step)
            if (world.began.any { it.sensor }) sawBegin = true
            if (world.ended.isNotEmpty()) sawEnd = true
            assertEquals(120f, mover.velocity.x, .01f, "sensor zones never change motion")
        }
        assertTrue(sawBegin, "entering a zone reports a began contact")
        assertTrue(sawEnd, "leaving a zone reports an ended contact")
        assertTrue(mover.position.x > 140f)
    }

    @Test fun raycastHitsBoxesCirclesAndRotatedShapesWithSurfaceNormals() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        world.add(Body2D("wall", Point(100f, 0f), shape = Shape2D.Box(10f, 10f), type = BodyType.STATIC))
        val hit = world.raycast(Point(0f, 0f), Point(200f, 0f))!!
        assertEquals("wall", hit.body)
        assertEquals(90f, hit.point.x, .01f); assertEquals(.45f, hit.fraction, .001f)
        assertEquals(Point(-1f, 0f), hit.normal)

        val turned = Body2D("turned", Point(100f, 300f), shape = Shape2D.Box(10f, 10f), type = BodyType.STATIC)
        world.add(turned); turned.angle = Math.toRadians(30.0).toFloat()
        val glancing = world.raycast(Point(0f, 300f), Point(200f, 300f))!!
        // The ray runs through the centre, so it enters the turned face at 10/cos(30°) left of it.
        assertEquals(100f - 10f / cos(.5236f), glancing.point.x, .05f)
        assertEquals(-cos(.5236f), glancing.normal.x, .001f, "normal is the turned face, in world space")
        assertEquals(-sin(.5236f), glancing.normal.y, .001f)

        val ball = Body2D("ball", Point(100f, 600f), shape = Shape2D.Circle(10f), type = BodyType.STATIC)
        world.add(ball)
        assertEquals(90f, world.raycast(Point(0f, 600f), Point(200f, 600f))!!.point.x, .01f)
        assertNull(world.raycast(Point(0f, 900f), Point(200f, 900f)), "empty space")

        val trigger = Body2D("trigger", Point(100f, 1200f), shape = Shape2D.Box(10f, 10f), type = BodyType.STATIC).apply { isSensor = true }
        world.add(trigger)
        assertNull(world.raycast(Point(0f, 1200f), Point(200f, 1200f)), "sensors are invisible to gameplay rays")
        assertEquals("trigger", world.raycast(Point(0f, 1200f), Point(200f, 1200f), includeSensors = true)!!.body)
    }

    @Test fun kinematicBodiesPushDynamicOnes() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        world.add(Body2D("piston", Point(-100f, 0f), Point(60f, 0f), Shape2D.Box(10f, 30f), type = BodyType.KINEMATIC))
        val crate = Body2D("crate", Point(0f, 0f), shape = Shape2D.Box(20f, 20f))
        world.add(crate)
        repeat(200) { world.step(step) }
        assertTrue(crate.velocity.x > 0f, "pushed along by the piston")
        assertTrue(crate.position.x > 0f)
        assertEquals(0f, world.body("piston")!!.inverseMass)
        assertTrue(world.contacts.none { it.first == "missing" })
    }

    @Test fun queryVisitsOverlappingBodies() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        world.add(Body2D("a", Point(0f, 0f), shape = Shape2D.Box(10f, 10f), type = BodyType.STATIC))
        world.add(Body2D("b", Point(500f, 500f), shape = Shape2D.Box(10f, 10f), type = BodyType.STATIC))
        val seen = mutableListOf<String>()
        world.query(Box(-20f, -20f, 40f, 40f)) { seen += it.id }
        assertEquals(listOf("a"), seen)
    }
}
