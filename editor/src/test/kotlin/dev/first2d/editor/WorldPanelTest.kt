package dev.first2d.editor

import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.*
import dev.first2d.projects.ProjectJson
import org.json.JSONObject
import kotlin.test.*

class WorldPanelTest {
    @Test fun resizeIsOneEditAndNeverCutsObjectsOff() = StudioHarness(600, 314).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("World"); tap("Wide"); response = "612"; tap("Move speed"); tap("Apply")
        val world = store.load().projects.first().scene.world
        assertEquals(2880, world.width); assertEquals(612, world.speed)
        tap("Undo"); assertEquals(World(), studio.project!!.scene.world)
        tap("Redo"); tap("Toggle inspector"); response = "1800"; tap("Position X")
        tap("World"); tap("Standard"); tap("Apply")
        assertEquals(Sheet.WORLD, studio.workspace!!.sheet)
        tap("Close"); tap("Back"); tap("Open Forest Quest")
        assertEquals(world, studio.project!!.scene.world)
        assertEquals(1800f, studio.workspace!!.session.selected!!.transform.x)
    } }

    @Test fun cameraAndPhysicsTabsEditTheSameDraft() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("World")
        val workspace = studio.workspace!!
        assertEquals(WorldTab.LEVEL, workspace.worldTab)
        tap("Camera"); response = "120"; tap("Dead zone width"); response = ".3"; tap("Smoothing")
        tap("Physics"); tap("Shadows: walls block light: off"); response = "0"; tap("Gravity Y"); tap("Moon")
        assertEquals(World(), workspace.session.scene.world)
        tap("Apply")
        val world = store.load().projects.first().scene.world
        assertEquals(CameraSettings(deadZoneWidth = 120, smoothing = .3f), world.camera)
        assertEquals(World(camera = world.camera, shadows = true, physics = PhysicsSettings(gravityY = 300)), world)
        // Nothing carries over between visits, and an empty answer restores the genre default.
        tap("World"); assertEquals(WorldTab.LEVEL, workspace.worldTab)
        tap("Physics"); response = ""; tap("Gravity Y"); tap("Weightless"); response = "-50"; tap("Gravity X"); tap("Apply")
        assertEquals(PhysicsSettings(gravityX = -50, gravityY = 0), store.load().projects.first().scene.world.physics)
        assertEquals(PhysicsSettings().gravity(topDown = false), Point(0f, 980f))
    } }

    @Test fun tabsStackUnderTheTitleOnANarrowScreen() = StudioHarness(540, 320).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("World"); tap("Camera")
        response = "1.5"; tap("Zoom"); tap("Apply")
        assertEquals(CameraSettings(zoom = 1.5f), store.load().projects.first().scene.world.camera)
    } }

    @Test fun originalFormatLoadsWithItsOriginalScaleAndControls() = StudioHarness().use { rig ->
        val project = rig.store.load().projects.first()
        val old = JSONObject(ProjectJson.encode(project)).put("format", 1)
        old.getJSONArray("scenes").getJSONObject(0).remove("world")
        assertEquals(project, ProjectJson.decode(old.toString()))
    }
}
