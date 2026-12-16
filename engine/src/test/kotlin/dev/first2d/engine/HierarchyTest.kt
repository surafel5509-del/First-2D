package dev.first2d.engine

import dev.first2d.engine.core.Point
import dev.first2d.engine.core.bounds
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class HierarchyTest {
    private fun obj(name: String, x: Float, y: Float, rotation: Float = 0f, parent: GameObject? = null) =
        GameObject(name, Transform(x, y, 20f, 20f, rotation), Sprite("pilot"), parentId = parent?.id)

    private fun assertPoint(expected: Point, actual: Point, message: String? = null, tolerance: Float = .001f) {
        assertEquals(expected.x, actual.x, tolerance, message); assertEquals(expected.y, actual.y, tolerance, message)
    }

    @Test fun childPosesFollowRotatedParents() {
        val parent = obj("Parent", 100f, 100f, 90f)
        val child = obj("Child", 40f, 0f, 10f, parent)
        val scene = Scene(objects = listOf(parent, child))
        // A child 40 units to the right of a parent turned 90° clockwise ends up 40 units below it.
        val pose = scene.worldPose(child)
        assertPoint(Point(100f, 140f), pose.position)
        assertEquals(100f, pose.rotation, .001f, "rotations add")
        assertEquals(20f, pose.width); assertEquals(20f, pose.height, "size is not inherited")
        assertEquals(0, scene.depthOf(parent)); assertEquals(1, scene.depthOf(child))
        assertEquals(listOf(child), scene.childrenOf(parent.id))
        assertTrue(scene.isRoot(parent)); assertFalse(scene.isRoot(child))
        assertTrue(scene.isDescendant(child, parent.id)); assertFalse(scene.isDescendant(parent, child.id))
        assertFalse(scene.isDescendant(child, child.id))
        assertEquals(parent, scene.parentOf(child)); assertNull(scene.parentOf(parent))
        assertEquals(10f, child.transform.rotation, "the authored local pose is untouched")
        assertPoint(Point(140f, 100f), child.transform.parentedBy(parent.transform.copy(rotation = 0f)).position, "unrotated parents only translate")
    }

    @Test fun chainsAreCappedAndCyclesOrMissingParentsAreRejected() {
        val root = obj("Root", 0f, 0f)
        var cursor = root
        val chain = mutableListOf(root)
        repeat(MAX_HIERARCHY_DEPTH - 1) { cursor = obj("Node$it", 0f, 10f, parent = cursor); chain += cursor }
        assertEquals(MAX_HIERARCHY_DEPTH - 1, Scene(objects = chain).depthOf(cursor))
        val deep = obj("Deep", 0f, 10f, parent = cursor)
        assertEquals(MAX_HIERARCHY_DEPTH, Scene(objects = chain + deep).depthOf(deep), "sixteen links are allowed")
        assertFailsWith<IllegalArgumentException> { Scene(objects = chain + deep + obj("Deeper", 0f, 10f, parent = deep)) }

        val a = obj("A", 0f, 0f)
        val b = obj("B", 0f, 10f, parent = a)
        assertFailsWith<IllegalArgumentException> { Scene(objects = listOf(a.copy(parentId = b.id), b)) }
        assertFailsWith<IllegalArgumentException> { Scene(objects = listOf(a.copy(parentId = a.id))) }
        assertFailsWith<IllegalArgumentException> { Scene(objects = listOf(obj("Orphan", 0f, 0f, parent = a).copy(parentId = "missing"))) }
        assertFailsWith<IllegalArgumentException> { Scene(objects = listOf(a, a.copy(name = "Copy"))) }
    }

    @Test fun canParentRejectsItselfAndItsOwnDescendants() {
        val a = obj("A", 0f, 0f)
        val b = obj("B", 0f, 10f, parent = a)
        val c = obj("C", 0f, 10f, parent = b)
        val scene = Scene(objects = listOf(a, b, c))
        assertTrue(scene.canParent(a, null))
        assertTrue(scene.canParent(a, obj("Stranger", 0f, 0f)), "an unrelated root is always a candidate")
        assertFalse(scene.canParent(a, c.copy(id = "copy")), "a copy keeps its parent chain and is still a descendant")
        assertFalse(scene.canParent(a, a)); assertFalse(scene.canParent(a, b)); assertFalse(scene.canParent(a, c))
        assertTrue(scene.canParent(c, a))
        assertEquals(2, scene.depthOf(c))
    }

    @Test fun movingParentsCarryTheirChildrenThroughTime() {
        val parent = obj("Lift", 100f, 100f).copy(components = Components(dx = 60, dy = 0, periodMs = 1000))
        val child = obj("Rider", 0f, 10f, parent = parent)
        val scene = Scene(objects = listOf(parent, child))
        assertPoint(Point(100f, 110f), scene.worldPose(child, 0.0).position)
        assertPoint(Point(160f, 110f), scene.worldPose(child, .5).position)
        assertPoint(Point(100f, 110f), scene.worldPose(child, 1.0).position)
        assertPoint(Point(100f, 100f), scene.worldPose(parent, 1.0).position)
    }

    @Test fun pickReturnsTheFrontMostVisibleObjectContainingThePoint() {
        val back = obj("Back", 100f, 100f).copy(layer = Layer.BACK)
        val front = obj("Front", 100f, 100f).copy(layer = Layer.FRONT)
        val hidden = obj("Hidden", 100f, 100f).copy(visible = false)
        val scene = Scene(objects = listOf(front, hidden, back))
        assertSame(front, scene.pick(Point(100f, 100f)))
        assertSame(front, scene.pick(Point(110f, 100f)))
        assertNull(scene.pick(Point(112f, 100f)), "just outside")
        assertSame(front, scene.pick(Point(112f, 100f), margin = 3f))
        assertEquals(listOf("Back", "Hidden", "Front"), scene.drawOrder().map { it.name })
        assertEquals(front, scene.objectById(front.id)); assertNull(scene.objectById("nope"))
    }

    @Test fun rotatedRectanglesContainAndOutlineTheTurnedShape() {
        val turned = Transform(300f, 100f, 40f, 10f, 45f)
        assertTrue(turned.contains(Point(314f, 114f)), "along the long axis")
        assertFalse(turned.contains(Point(317f, 117f)), "beyond the tip")
        assertFalse(turned.contains(Point(300f, 112f)), "beside the short axis")
        val corners = Transform(100f, 100f, 40f, 20f, 90f).corners()
        assertEquals(4, corners.size)
        assertPoint(Point(110f, 80f), corners[0]); assertPoint(Point(110f, 120f), corners[1])
        assertPoint(Point(90f, 120f), corners[2]); assertPoint(Point(90f, 80f), corners[3])
        val outline = corners.bounds
        assertEquals(90f, outline.x, .001f); assertEquals(80f, outline.y, .001f)
        assertEquals(20f, outline.w, .001f); assertEquals(40f, outline.h, .001f)
        assertPoint(Point(0f, 10f), Point(10f, 0f).rotated(90f))
        val turnedBounds = Transform(100f, 100f, 20f, 20f).bounds.rotatedBounds(45f)
        assertPoint(Point(85.85f, 85.85f), Point(turnedBounds.x, turnedBounds.y), "a square turned 45°", .01f)
        assertEquals(28.28f, turnedBounds.w, .01f); assertEquals(28.28f, turnedBounds.h, .01f)
        assertPoint(Point(100f, 100f), turnedBounds.center)
    }
}
