package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.scene.*
import dev.first2d.projects.Project
import dev.first2d.projects.Template
import dev.first2d.projects.pilot
import kotlin.math.max
import kotlin.test.*

class CanvasCameraTest {
    /** A flat level twice as wide as the stage, its only object a player near the left edge. */
    private fun wide(follow: Boolean, camera: CameraSettings = CameraSettings()): Project = Template.BLANK.create("Wide").let { project ->
        project.copy(scenes = listOf(project.scene.copy(
            objects = listOf(GameObject("Player", Transform(96f, 408f, 64f, 64f), pilot, Role.PLAYER)),
            world = World(width = 1920, follow = follow, camera = camera))))
    }

    /** RGB of one rendered pixel. */
    private fun Raster.pixel(x: Float, y: Float): Int {
        val p = frame.getRGB(x.toInt(), y.toInt())
        return p and 0xffffff
    }

    private fun red(p: Int) = p shr 16 and 255
    private fun green(p: Int) = p shr 8 and 255
    private fun blue(p: Int) = p and 255

    @Test fun aFollowingLevelOpensFramedOnTheWindowWherePlayStarts() = StudioHarness(1120, 630) { it.load(); it.save(wide(follow = true)) }.use { rig -> with(rig) {
        studio.prefs.grid = false
        draw(); tap("Open Wide")
        val workspace = studio.workspace!!
        val scene = workspace.session.scene
        val camera = workspace.viewport.camera
        assertEquals(scene.world.bounds, camera.region)
        assertEquals(STAGE, workspace.startWindow(scene, scene.objects.single { it.role == Role.PLAYER }))
        assertTrue(camera.zoom > 1f, "the start window is framed, not the whole level")
        // The window sits centred in the canvas at 96% of its limiting dimension, aspect preserved; the rest of the level waits beside it.
        val gate = camera.screen(STAGE)
        val view = camera.view
        assertTrue(gate.x > view.x && gate.y > view.y && gate.right < view.right && gate.bottom < view.bottom, "$gate in $view")
        assertEquals(.96f, max(gate.w / view.w, gate.h / view.h), .01f)
        assertEquals(16f / 9f, gate.w / gate.h, .01f)
        assertEquals(view.cx, gate.cx, 2f); assertEquals(view.cy, gate.cy, 2f)
        // Its outline is the one cool colour on a flat backdrop: the rest of the level continues to its right, nothing below it.
        val outline = (0..6).map { surface.pixel(gate.right - 5f + it, gate.cy) }
        assertTrue(outline.any { blue(it) - red(it) > 60 }, "no gate outline along the window's right edge: $outline")
        assertEquals(0x242832, surface.pixel(gate.right + 12f, gate.cy))
        assertEquals(0x101115, surface.pixel(gate.cx, gate.bottom + 12f), "past the level's floor is the canvas, not the level")
        // The corner tag names the window.
        val tag = surface.pixel(gate.x + 2f + 67f, gate.y + 2f + 10f)
        assertTrue(red(tag) in 18..26 && green(tag) in 30..38 && blue(tag) in 43..51, "tag shaded: ${red(tag)} ${green(tag)} ${blue(tag)}")
        // Fit scene returns to the whole level; the window keeps its share of it.
        tap("Fit scene")
        assertEquals(1f, camera.zoom)
        assertEquals(camera.screen(scene.world.bounds).w / 2f, camera.screen(STAGE).w, .5f)
    } }

    @Test fun aFixedCameraShowsItsViewCentredInsideTheWholeLevel() = StudioHarness(1120, 630) { it.load(); it.save(wide(follow = false, camera = CameraSettings(zoom = 2f))) }.use { rig -> with(rig) {
        studio.prefs.grid = false
        draw(); tap("Open Wide")
        val workspace = studio.workspace!!
        val scene = workspace.session.scene
        val camera = workspace.viewport.camera
        assertEquals(1f, camera.zoom, "nothing follows, so the whole level is framed")
        assertEquals("View", gateTitle(follow = false)); assertEquals("Start", gateTitle(follow = true))
        val stage = camera.screen(scene.world.bounds)
        val gate = camera.screen(Box(720f, 135f, 480f, 270f))
        assertEquals(stage.cx, gate.cx, .5f); assertEquals(stage.cy, gate.cy, .5f)
        assertEquals(stage.w / 4f, gate.w, .5f); assertEquals(stage.h / 2f, gate.h, .5f)
        val outline = (0..6).map { surface.pixel(gate.right - 5f + it, gate.cy) }
        assertTrue(outline.any { blue(it) - red(it) > 60 }, "no gate outline: $outline")
    } }

    @Test fun theShowcaseLevelOpensOnItsFirstStage() = StudioHarness(1120, 630).use { rig -> with(rig) {
        draw(); tap("View all"); tap("Open Lantern Grove")
        val workspace = studio.workspace!!
        val scene = workspace.session.scene
        val camera = workspace.viewport.camera
        assertEquals(STAGE, workspace.startWindow(scene, scene.objects.single { it.role == Role.PLAYER }))
        assertTrue(scene.world.bounds.w > STAGE.w && camera.zoom > 1f, "the camera follows, so play starts on the first stage")
        assertEquals(STAGE.center, camera.focus)
    } }
}
