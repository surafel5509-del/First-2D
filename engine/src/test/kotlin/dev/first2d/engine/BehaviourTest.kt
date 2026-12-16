package dev.first2d.engine

import dev.first2d.engine.behaviour.*
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class BehaviourTest {
    private val waypoints = listOf(PatrolWaypoint(100f, 0f, wait = 1f), PatrolWaypoint(100f, 100f))

    private fun assertPoint(expected: Point, actual: Point, message: String? = null, tolerance: Float = .001f) {
        assertEquals(expected.x, actual.x, tolerance, message); assertEquals(expected.y, actual.y, tolerance, message)
    }

    @Test fun pingPongWalksToEachWaypointAndBackPausingWhereTold() {
        val path = PatrolPath(Patrol(waypoints, speed = 100f))
        // 0–1 s to the first waypoint, 1 s pause, 2–3 s to the second, then mirror back: a 6 s cycle.
        assertEquals(PatrolMode.PING_PONG, Patrol(waypoints).mode)
        assertEquals(400f, path.length); assertEquals(6f, path.cycle, .001f)
        assertPoint(Point.ZERO, path.at(0.0)); assertPoint(Point(50f, 0f), path.at(.5))
        assertPoint(Point(100f, 0f), path.at(1.0)); assertPoint(Point(100f, 0f), path.at(1.75), "waiting at the first waypoint")
        assertPoint(Point(100f, 50f), path.at(2.5)); assertPoint(Point(100f, 100f), path.at(3.0))
        assertPoint(Point(100f, 50f), path.at(3.5), "already on the way back")
        assertPoint(Point(100f, 0f), path.at(4.0)); assertPoint(Point(100f, 0f), path.at(4.75), "pauses again on the return leg")
        assertPoint(Point(50f, 0f), path.at(5.5)); assertPoint(Point.ZERO, path.at(6.0)); assertPoint(Point(50f, 0f), path.at(6.5), "cycles")
        assertEquals(listOf(Point.ZERO, Point(100f, 0f), Point(100f, 100f), Point(100f, 0f), Point.ZERO), path.route())
        assertEquals(Box(0f, 0f, 100f, 100f), path.bounds())
    }

    @Test fun loopClosesTheRouteAndOnceStopsAtTheLastWaypoint() {
        val loop = PatrolPath(Patrol(waypoints, speed = 100f, mode = PatrolMode.LOOP))
        assertPoint(Point(100f, 100f), loop.at(3.0)); assertPoint(Point(50f, 50f), loop.at(3.0 + .7071f))
        assertEquals(loop.at(0.0), loop.at(loop.cycle.toDouble()))
        assertPoint(Point(100f, 58.58f), loop.at(7.0), "wrapped around: 7 s is 2.59 s into the 4.41 s cycle", .01f)
        val once = PatrolPath(Patrol(waypoints, speed = 100f, mode = PatrolMode.ONCE))
        assertPoint(Point(50f, 0f), once.at(.5)); assertPoint(Point(100f, 0f), once.at(1.5)); assertPoint(Point(100f, 0f), once.at(2.0), "waits, then leaves")
        assertPoint(Point(100f, 50f), once.at(2.5)); assertPoint(Point(100f, 100f), once.at(3.0))
        assertPoint(Point(100f, 100f), once.at(60.0), "stays put")
        assertEquals(PatrolMode.PING_PONG, Patrol(listOf(PatrolWaypoint(0f, 0f))).mode, "ping-pong is the default")
    }

    @Test fun behaviourFlagsDecideWhoTheSolverAndTheMoverOwn() {
        val crate = GameObject("Crate", Transform(0f, 0f, 20f, 20f), Sprite("box"), behaviours = listOf(RigidBody()))
        assertTrue(crate.simulated); assertFalse(crate.moves)
        assertFalse(crate.copy(behaviours = listOf(RigidBody(type = BodyType.STATIC))).simulated, "static bodies never move")
        assertFalse(crate.copy(role = Role.PLAYER).simulated)
        val guard = GameObject("Guard", Transform(200f, 200f, 20f, 20f), Sprite("pilot"),
            behaviours = listOf(Patrol(listOf(PatrolWaypoint(100f, 0f)), speed = 100f, mode = PatrolMode.ONCE)))
        assertTrue(guard.moves); assertFalse(guard.simulated)
        assertEquals(guard.patrol, guard.behaviours.filterIsInstance<Patrol>().single())
        assertPoint(Point(250f, 200f), guard.pose(.5).position); assertPoint(Point(300f, 200f), guard.pose(10.0).position)
        assertEquals(guard.transform, guard.copy(behaviours = emptyList()).pose(.5), "without behaviours the pose is constant")
        assertFalse(guard.copy(role = Role.BLOCK).moves, "walls never travel")
        assertFalse(guard.copy(role = Role.PLAYER).moves)
    }

    @Test fun invalidBehaviourDataIsRejectedAndEachKindIsAllowedOnce() {
        assertFailsWith<IllegalArgumentException> { Patrol(emptyList()) }
        assertFailsWith<IllegalArgumentException> { Patrol(waypoints, speed = 5f) }
        assertFailsWith<IllegalArgumentException> { PatrolWaypoint(Float.NaN, 0f) }
        assertFailsWith<IllegalArgumentException> { PatrolWaypoint(0f, 0f, wait = 61f) }
        assertFailsWith<IllegalArgumentException> { Text(size = 5f) }
        assertFailsWith<IllegalArgumentException> { Text(value = "a\u0001b") }
        assertFailsWith<IllegalArgumentException> { Text(width = 10f) }
        assertFailsWith<IllegalArgumentException> { RigidBody(density = 0f) }
        assertFailsWith<IllegalArgumentException> { RigidBody(restitution = 2f) }
        assertFailsWith<IllegalArgumentException> { RigidBody(gravityScale = 3f) }
        assertFailsWith<IllegalArgumentException> { RigidBody(linearDamping = -1f) }
        assertFailsWith<IllegalArgumentException> { Light(radius = 4f) }
        assertFailsWith<IllegalArgumentException> { Light(intensity = 2f) }
        assertFailsWith<IllegalArgumentException> { Light(flicker = 1f) }
        assertFailsWith<IllegalArgumentException> { Chase(radius = 10f) }
        assertFailsWith<IllegalArgumentException> { Chase(speed = 1000f) }
        assertFailsWith<IllegalArgumentException> { Chase(repath = 0f) }
        val sprite = Sprite("pilot")
        val transform = Transform(0f, 0f, 10f, 10f)
        val twice = GameObject("Twice", transform, sprite, behaviours = listOf(Text(), Text("Second")))
        assertFailsWith<IllegalArgumentException> { Scene(objects = listOf(twice)) }
        val every = GameObject("Every", transform, sprite, behaviours = listOf(Text(), RigidBody(), Light(), Patrol(listOf(PatrolWaypoint(0f, 0f))), Chase()))
        assertEquals(5, Scene(objects = listOf(every)).objects.single().behaviours.size)
        assertEquals("Rigid body", RigidBody().title); assertEquals("Light", Light().title); assertEquals("Text", Text().title)
        assertEquals("Patrol", Patrol(listOf(PatrolWaypoint(0f, 0f))).title); assertEquals("Chase", Chase().title)
        assertEquals("Circle", BodyShape.CIRCLE.title); assertEquals("Loop", PatrolMode.LOOP.title)
        assertEquals(Weight.BOLD, Text(weight = Weight.BOLD).weight); assertEquals(Align.RIGHT, Text(align = Align.RIGHT).align)
    }
}
