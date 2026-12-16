package dev.first2d.engine

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.core.Polygon
import dev.first2d.engine.core.bounds
import dev.first2d.engine.core.encloses
import dev.first2d.engine.render.CasterSet
import dev.first2d.engine.render.LightStamp
import dev.first2d.engine.render.Shadows
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class ShadowsTest {
    private fun square(cx: Float, cy: Float, half: Float) = Transform(cx, cy, half * 2, half * 2).corners()

    @Test fun silhouetteVerticesSpanAnUmbraOutToTheLightsReach() {
        val quad = Shadows.umbra(Point.ZERO, 500f, square(200f, 0f, 20f))!!
        assertEquals(4, quad.size)
        // The pillar's near face is the silhouette seen from a light straight to its left.
        assertEquals(Point(180f, -20f), quad[0]); assertEquals(Point(180f, 20f), quad[1])
        // Both far corners sit on the light's 500 unit reach: 500 / |(180, 20)| = 2.7614.
        assertEquals(496.9f, quad[2].x, .1f); assertEquals(55.2f, quad[2].y, .1f)
        assertEquals(496.9f, quad[3].x, .1f); assertEquals(-55.2f, quad[3].y, .1f)
        assertEquals(500f, quad[2].length, .05f); assertEquals(500f, quad[3].length, .05f)
        assertEquals(40f, quad[0].distanceTo(quad[1]), .001f, "the caster's near face")

        val above = Shadows.umbra(Point(200f, -100f), 500f, square(200f, 0f, 20f))!!
        assertEquals(setOf(Point(180f, -20f), Point(220f, -20f)), above.take(2).toSet(), "the lit face is the near edge")
        assertTrue(above[2].y > 100f && above[3].y > 100f, "the shadow falls away from the light")
        assertTrue(above[2].x < 200f && above[3].x > 200f, "and spreads out")

        val behind = Shadows.umbra(Point.ZERO, 500f, square(-200f, 0f, 20f))!!
        assertTrue(behind.all { it.x <= -180f }, "a caster left of the light shades further left: $behind")
        assertEquals(setOf(Point(-180f, -20f), Point(-180f, 20f)), behind.take(2).toSet())

        val wide = Transform(300f, 0f, 80f, 40f).corners()
        val slab = Shadows.umbra(Point.ZERO, 400f, wide)!!
        assertEquals(setOf(Point(260f, -20f), Point(260f, 20f)), slab.take(2).toSet())
        assertEquals(400f, slab[2].length, .05f)
    }

    @Test fun anUmbraEnclosesOnlyWhatLiesBehindItsCaster() {
        val quad = Shadows.umbra(Point.ZERO, 500f, square(200f, 0f, 20f))!!
        // Its sides run from the near face at x = 180 out to the reach, widening as y = ±x / 9.
        for (point in listOf(Point(181f, 0f), Point(300f, 0f), Point(300f, 25f), Point(490f, 50f))) assertTrue(quad.encloses(point), "$point")
        // Ground in front of the pillar, beside the wedge and beyond the reach stays lit.
        for (point in listOf(Point(100f, 0f), Point(179f, 0f), Point(300f, 35f), Point(300f, -35f), Point(600f, 0f))) assertFalse(quad.encloses(point), "$point")
        assertFalse(emptyList<Point>().encloses(Point.ZERO), "no polygon"); assertFalse(quad.take(2).encloses(Point.ZERO), "a segment is no polygon")
    }

    @Test fun castersContainingOrTouchingTheLightCastNothing() {
        assertNull(Shadows.umbra(Point.ZERO, 500f, square(0f, 0f, 20f)), "the light is inside")
        assertNull(Shadows.umbra(Point(5f, 5f), 500f, square(0f, 0f, 20f)), "even off-centre")
        assertNull(Shadows.umbra(Point(180f, -20f), 500f, square(200f, 0f, 20f)), "the light sits on a silhouette vertex")
        assertNull(Shadows.umbra(Point(180f, 0f), 500f, square(200f, 0f, 20f)), "or on its face")
        assertNull(Shadows.umbra(Point(200f, 0f), 500f, square(200f, 0f, 20f)))
        assertNull(Shadows.umbra(Point.ZERO, 500f, emptyList()), "degenerate polygons")
        assertNull(Shadows.umbra(Point.ZERO, 500f, listOf(Point(0f, 0f), Point(1f, 1f))))
        assertNull(Shadows.umbra(Point.ZERO, 0f, square(200f, 0f, 20f)), "no reach, no shadow")
        assertNull(Shadows.umbra(Point.ZERO, -1f, square(200f, 0f, 20f)))
        // A thin sliver seen from very far away still casts a quad.
        assertNotNull(Shadows.umbra(Point.ZERO, 4096f, square(2000f, 0f, 2f)))
    }

    @Test fun castRejectsDistantCastersAndCapsThePass() {
        val near = square(200f, 0f, 20f)
        val far = (1..40).map { square(5000f + it * 100f, 0f, 20f) }
        val polygons: List<Polygon> = far + listOf(near)
        val boxes = polygons.map { it.bounds }
        val cast = Shadows.cast(Point.ZERO, 500f, polygons, boxes)
        assertEquals(1, cast.size)
        assertEquals(near[0], cast.single()[0], "only the nearby caster is shaded")
        val crowd = (0..39).map { square(300f, it * 10f - 200f, 10f) }
        val crowdBounds = crowd.map { it.bounds }
        assertEquals(Shadows.MAX_CASTERS, Shadows.cast(Point.ZERO, 5000f, crowd, crowdBounds).size)
        assertEquals(3, Shadows.cast(Point.ZERO, 5000f, crowd, crowdBounds, limit = 3).size)
        assertEquals(0, Shadows.cast(Point.ZERO, 5000f, emptyList<Polygon>(), emptyList<Box>()).size)
        // A caster whose bounds touch the light's circle is kept, even if the umbra is degenerate.
        val touching = listOf(square(100f, 0f, 20f))
        assertEquals(1, Shadows.cast(Point.ZERO, 80f, touching, touching.map { it.bounds }).size)
        assertEquals(0, Shadows.cast(Point.ZERO, 79f, touching, touching.map { it.bounds }).size)
        assertEquals(32, Shadows.MAX_CASTERS)
    }

    @Test fun lightStampsValidateTheirInputs() {
        val stamp = LightStamp(Point(10f, 10f), 100f, 0xffff0000.toInt(), .5f)
        assertEquals(Point(10f, 10f), stamp.center); assertTrue(stamp.shadows.isEmpty())
        assertFailsWith<IllegalArgumentException> { LightStamp(Point(10f, 10f), 0f, 0, .5f) }
        assertFailsWith<IllegalArgumentException> { LightStamp(Point(10f, 10f), -1f, 0, .5f) }
        assertFailsWith<IllegalArgumentException> { LightStamp(Point(10f, 10f), Float.NaN, 0, .5f) }
        assertFailsWith<IllegalArgumentException> { LightStamp(Point(10f, 10f), 100f, 0, 1.5f) }
        assertFailsWith<IllegalArgumentException> { LightStamp(Point(10f, 10f), 100f, 0, -.1f) }
        LightStamp(Point(10f, 10f), 100f, 0, 0f); LightStamp(Point(10f, 10f), 100f, 0, 1f)
    }

    @Test fun lightStampsIlluminateInProportionToTheirIntensity() {
        val half = LightStamp(Point.ZERO, 100f, 0xffffcb82.toInt(), .5f)
        // The darkness thins by the full intensity at the light and falls off evenly to nothing at the edge of the disc.
        assertEquals(.5f, half.reach(0f), 1e-6f); assertEquals(.25f, half.reach(.5f), 1e-6f)
        assertEquals(0f, half.reach(1f), 0f); assertEquals(0f, half.reach(1.5f), 0f); assertEquals(0f, half.reach(-.5f), 0f)
        assertEquals(0f, LightStamp(Point.ZERO, 100f, 0, 0f).reach(0f), 0f)
        // The colour follows the reach and is capped, so a light always leaves more of the scene than it replaces.
        assertEquals(LightStamp.TINT * .25f, half.tint(.5f), 1e-6f); assertEquals(0f, half.tint(1f), 0f)
        val full = LightStamp(Point.ZERO, 100f, 0xffffffff.toInt(), 1f)
        assertEquals(1f, full.reach(0f), 0f); assertEquals(LightStamp.TINT, full.tint(0f), 0f)
        assertTrue(LightStamp.TINT in 0f..(.5f), "a light must show more scene than colour: ${LightStamp.TINT}")
        assertEquals(full.tint(.5f), half.tint(0f), 1e-6f)
    }

    @Test fun casterSetsKeepSolidVisiblePropsNearestFirst() {
        fun prop(name: String, x: Float, y: Float, role: Role, w: Float = 40f, h: Float = 40f) =
            GameObject(name, Transform(x, y, w, h), Sprite("pilot"), role)
        val platform = prop("Platform", 100f, 100f, Role.SOLID)
        val wall = prop("Wall", 300f, 300f, Role.BLOCK, 20f, 20f)
        val objects = listOf(
            prop("Hidden", 50f, 50f, Role.BLOCK).copy(visible = false),
            prop("Decor", 10f, 10f, Role.DECOR),
            prop("Oversized", 20f, 20f, Role.SOLID, w = 2000f),
            prop("Pickup", 5f, 5f, Role.PICKUP),
            wall, platform,
            prop("Narrow", 20f, 20f, Role.BLOCK, w = 20f, h = 2000f),
        )
        val set = CasterSet.of(objects, around = Point.ZERO)
        val narrow = objects.last().transform
        assertEquals(listOf(narrow.corners(), platform.transform.corners(), wall.transform.corners()), set.polygons, "only the width decides what is too big to cast")
        assertEquals(listOf(narrow.bounds, platform.transform.bounds, wall.transform.bounds), set.bounds)
        assertEquals(wall.transform.corners(), CasterSet.of(objects, around = Point(290f, 290f)).polygons.first(), "nearest first")
        assertEquals(1, CasterSet.of(objects, around = Point(290f, 290f), limit = 1).polygons.size)
        assertEquals(3, CasterSet.of(objects).polygons.size, "without a focus every castable prop is kept, in list order")
        assertEquals(setOf(Role.SOLID, Role.BLOCK), CasterSet.CASTERS)
        assertTrue(CasterSet.EMPTY.polygons.isEmpty() && CasterSet.EMPTY.bounds.isEmpty())
        val edge = Transform(1024f, 1024f, 1024f, 1024f)
        assertEquals(1, CasterSet.of(listOf(GameObject("Edge", edge, Sprite("pilot"), Role.BLOCK))).polygons.size, "1024 is still castable")
        val turned = Transform(100f, 100f, 40f, 20f, 90f)
        val outline = CasterSet.of(listOf(GameObject("Turned", turned, Sprite("pilot"), Role.SOLID))).polygons.single().bounds
        assertEquals(Box(90f, 80f, 20f, 40f), outline, "bounds stay axis-aligned around the turned shape")
    }
}
