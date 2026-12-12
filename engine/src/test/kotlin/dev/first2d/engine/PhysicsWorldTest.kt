package dev.first2d.engine

import dev.first2d.engine.core.Point
import dev.first2d.engine.physics.*
import kotlin.test.*

class PhysicsWorldTest {
    @Test fun gravityAndDampingIntegrateOnFixedSteps() {
        val world = PhysicsWorld2D(Point(0f, 100f))
        val body = Body2D("tank", Point(0f, 0f), shape = Shape2D.Circle(8f), linearDamping = 2f)
        world.add(body)
        repeat(10) { world.step(1f / 60f) }
        assertTrue(body.position.y > 0)
        assertTrue(body.velocity.y < 17f)
        assertEquals(1, world.size)
    }

    @Test fun staticBoxStopsAndBouncesDynamicCircle() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        world.add(Body2D("barrier", Point(20f, 0f), shape = Shape2D.Box(2f, 40f),
            type = BodyType.STATIC, material = Material2D(restitution = .8f, friction = .2f)))
        val shot = Body2D("shell", Point(0f, 0f), Point(400f, 0f), Shape2D.Circle(4f),
            material = Material2D(restitution = .8f, friction = .2f))
        world.add(shot)
        world.step(.05f)
        assertEquals(1, world.contacts.size)
        assertEquals("shell", world.contacts.single().first)
        assertTrue(shot.velocity.x < 0f, "the shell should rebound from the wall")
        assertTrue(shot.position.x < 18f)
    }

    @Test fun circleCircleAndBoxBoxContactsResolveWithoutNaN() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        val bounce = Material2D(restitution = .8f)
        val a = Body2D("a", Point(0f, 0f), Point(12f, 0f), Shape2D.Circle(5f), material = bounce)
        val b = Body2D("b", Point(8f, 0f), Point(-12f, 0f), Shape2D.Circle(5f), material = bounce)
        world.add(a); world.add(b)
        world.step(1f / 120f)
        assertEquals(1, world.contacts.size)
        assertTrue(a.velocity.x < b.velocity.x)
        val boxes = PhysicsWorld2D(Point(0f, 0f))
        val left = Body2D("left", Point(0f, 0f), Point(10f, 0f), Shape2D.Box(4f, 4f))
        val right = Body2D("right", Point(7f, 0f), Point(-10f, 0f), Shape2D.Box(4f, 4f))
        boxes.add(left); boxes.add(right); boxes.step(1f / 120f)
        assertEquals(1, boxes.contacts.size)
        assertTrue(left.position.x < right.position.x)
        assertTrue(left.velocity.x.isFinite() && right.velocity.x.isFinite())
    }

    @Test fun impulsesForcesAndBodyTypesBehavePredictably() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        val mover = Body2D("mover", Point(0f, 0f), shape = Shape2D.Circle(2f), mass = 2f)
        val anchor = Body2D("anchor", Point(100f, 0f), Point(10f, 0f), Shape2D.Circle(2f), type = BodyType.KINEMATIC)
        world.add(mover); world.add(anchor)
        mover.impulse(Point(4f, 0f)); mover.force(Point(0f, 20f))
        world.step(.05f)
        assertEquals(2f, mover.velocity.x, .001f)
        assertEquals(.5f, mover.velocity.y, .001f)
        assertEquals(Point(100.5f, 0f), anchor.position)
        assertEquals(0f, anchor.inverseMass)
        world.remove("anchor"); assertNull(world.body("anchor"))
    }

    @Test fun broadphaseSkipsSeparatedBodiesAndReportsStableContacts() {
        val world = PhysicsWorld2D(Point(0f, 0f))
        world.add(Body2D("far", Point(1000f, 0f), shape = Shape2D.Box(3f, 3f)))
        world.add(Body2D("near-a", Point(0f, 0f), shape = Shape2D.Box(4f, 4f)))
        world.add(Body2D("near-b", Point(6f, 0f), shape = Shape2D.Box(4f, 4f)))
        world.step(1f / 60f)
        assertEquals(listOf("near-a" to "near-b"), world.contacts.map { it.first to it.second })
        assertFails { world.step(0f) }
    }
}
