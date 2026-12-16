package dev.first2d.engine

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.CameraRig
import dev.first2d.engine.render.isEnabled
import dev.first2d.engine.scene.CameraSettings
import dev.first2d.engine.scene.STAGE
import dev.first2d.engine.scene.World
import kotlin.test.*

class CameraRigTest {
    private val world = World(width = 1920, height = 1080)
    private val step = 1f / 120f

    @Test fun defaultSettingsReproduceTheLegacyWindow() {
        assertFalse(CameraSettings().isEnabled)
        val rig = CameraRig(world.camera, world.bounds)
        for (x in listOf(0f, 100f, 480f, 1200f, 1920f)) for (y in listOf(0f, 270f, 540f, 1080f)) {
            val target = Point(x, y)
            rig.reset(target)
            assertEquals(world.window(target), rig.view, "reset at ($x, $y)")
            rig.step(step, target, 1)
            assertEquals(world.window(target), rig.view, "step at ($x, $y)")
        }
        assertEquals(STAGE, CameraRig(CameraSettings(), World().bounds).view, "a stage-sized world shows everything")
        assertEquals(STAGE.copy(x = 480f, y = 270f), CameraRig.initial(CameraSettings(), world.bounds, true, Point(960f, 540f)))
    }

    @Test fun deadZoneHoldsTheViewUntilTheTargetLeavesIt() {
        val rig = CameraRig(CameraSettings(deadZoneWidth = 200, deadZoneHeight = 100), world.bounds)
        rig.reset(Point(960f, 540f))
        assertEquals(Box(480f, 270f, 960f, 540f), rig.view)
        rig.step(step, Point(1050f, 590f))
        assertEquals(Box(480f, 270f, 960f, 540f), rig.view, "the target is still inside the dead zone")
        rig.step(step, Point(1061f, 540f))
        assertEquals(481f, rig.view.x, .001f, "the view follows just enough to keep the target on the zone's edge")
        assertEquals(270f, rig.view.y, .001f)
        rig.step(step, Point(1061f, 591f))
        assertEquals(271f, rig.view.y, .001f, "and down just enough for the lower edge")
        rig.step(step, Point(980f, 540f))
        assertEquals(481f, rig.view.x, .001f, "moving back inside the zone does not drag the view")
        assertEquals(271f, rig.view.y, .001f)
        rig.step(step, Point(950f, 500f))
        assertEquals(Box(481f, 271f, 960f, 540f), rig.view, "still inside")
        rig.step(step, Point(850f, 500f))
        assertEquals(470f, rig.view.x, .001f, "leaving on the left snaps the zone's left edge to the target")
    }

    @Test fun lookAheadLeadsInTheFacingDirectionAndRelaxesWhenItChanges() {
        val rig = CameraRig(CameraSettings(lookAhead = 120), world.bounds)
        rig.reset(Point(960f, 540f))
        repeat(120) { rig.step(step, Point(960f, 540f), 1) }
        assertEquals(120f, rig.view.cx - 960f, 1f, "the view leads 120 units to the right after a second")
        repeat(240) { rig.step(step, Point(960f, 540f), -1) }
        assertEquals(840f, rig.view.cx, 1f, "and 120 units to the left after turning around")
        assertEquals(270f, rig.view.y, .001f)
    }

    @Test fun smoothingEasesTheViewTowardsItsTargetAndKeepsThePreviousView() {
        val rig = CameraRig(CameraSettings(smoothing = .5f), world.bounds)
        rig.reset(Point(960f, 540f))
        assertEquals(rig.view, rig.previous)
        rig.step(step, Point(1160f, 540f))
        assertTrue(rig.view.cx > 960f && rig.view.cx < 1000f, "the first step only closes part of the gap: ${rig.view.cx}")
        assertEquals(Box(480f, 270f, 960f, 540f), rig.previous)
        repeat(600) { rig.step(step, Point(1160f, 540f)) }
        assertEquals(1160f, rig.view.cx, .5f)
        assertEquals(rig.view, rig.previous, "once settled the view no longer moves")
        rig.step(step, Point(960f, 540f))
        assertEquals(1160f, rig.previous.cx, .5f, "previous is the view before the last step")
        assertTrue(rig.view.cx < 1160f && rig.view.cx > 1100f, "and the view eases after a jump: ${rig.view.cx}")
        rig.reset(Point(480f, 270f))
        assertEquals(rig.view, rig.previous, "a reset clears the interpolation history")
    }

    @Test fun zoomTightensTheWindowAndEasesThroughZoomTo() {
        val rig = CameraRig(CameraSettings(zoom = 2f), world.bounds)
        rig.reset(Point(960f, 540f))
        assertEquals(Box(720f, 405f, 480f, 270f), rig.view)
        assertEquals(2f, rig.zoom)
        rig.zoomTo(1f, .5f)
        rig.step(step, Point(960f, 540f))
        assertTrue(rig.zoom < 2f && rig.zoom > 1.5f, "eases away from the start: ${rig.zoom}")
        repeat(60) { rig.step(step, Point(960f, 540f)) }
        assertEquals(1f, rig.zoom, .001f)
        assertEquals(Box(480f, 270f, 960f, 540f), rig.view)
        rig.zoomTo(Float.NaN, 1f); assertEquals(1f, rig.zoom)
        rig.zoomTo(10f, 0f)
        assertEquals(3f, rig.zoom, "clamped to the authoring range")
        rig.step(step, Point(960f, 540f))
        assertEquals(Box(800f, 450f, 320f, 180f), rig.view)
    }

    @Test fun fixedCameraFramesTheWholeWorldUnlessAnOptionNarrowsIt() {
        val bounds = world.bounds
        val rig = CameraRig(CameraSettings(), bounds, follow = false)
        assertEquals(bounds, rig.view)
        rig.step(step, Point(100f, 100f), 1)
        assertEquals(bounds, rig.view, "a fixed camera ignores the target")
        val tight = CameraRig(CameraSettings(zoom = 2f), bounds, follow = false)
        tight.reset(Point(0f, 0f))
        assertEquals(Box(720f, 405f, 480f, 270f), tight.view, "zoom on a fixed camera centres on the world")
        assertEquals(tight.view, CameraRig.initial(CameraSettings(zoom = 2f), bounds, false, Point(0f, 0f)))
    }

    @Test fun shakeJittersTheViewInsideTheWorldAndAlwaysSettles() {
        val rig = CameraRig(CameraSettings(), world.bounds)
        rig.reset(Point(480f, 270f))
        rig.shake(Float.NaN, 1f); assertFalse(rig.shaking)
        rig.shake(10f, -1f); assertFalse(rig.shaking)
        rig.shake(1000f, 30f)
        assertTrue(rig.shaking)
        var moved = false
        repeat(480) {
            rig.step(step, Point(480f, 270f))
            if (rig.view != Box(0f, 0f, 960f, 540f)) moved = true
            assertTrue(rig.view.x >= 0f && rig.view.y >= 0f && rig.view.right <= 1920f && rig.view.bottom <= 1080f, "never leaves the world")
        }
        assertTrue(moved, "the view is offset during the shake")
        assertFalse(rig.shaking)
        assertEquals(STAGE, rig.view, "and returns exactly to its target")
    }

    @Test fun settingsAreValidatedOnConstruction() {
        assertFailsWith<IllegalArgumentException> { CameraSettings(deadZoneWidth = 801) }
        assertFailsWith<IllegalArgumentException> { CameraSettings(deadZoneHeight = -1) }
        assertFailsWith<IllegalArgumentException> { CameraSettings(lookAhead = 481) }
        assertFailsWith<IllegalArgumentException> { CameraSettings(smoothing = 1f) }
        assertFailsWith<IllegalArgumentException> { CameraSettings(smoothing = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { CameraSettings(zoom = .49f) }
        assertTrue(CameraSettings(deadZoneHeight = 440).isEnabled)
        assertTrue(CameraSettings(smoothing = .01f).isEnabled)
    }
}
