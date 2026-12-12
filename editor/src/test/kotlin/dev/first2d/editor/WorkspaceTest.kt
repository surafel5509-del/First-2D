package dev.first2d.editor

import dev.first2d.engine.scene.*
import kotlin.test.*

class WorkspaceTest {
    @Test fun inspectorEditsPersistAndRecoverFromFailure() = StudioHarness(1280, 720).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Add object"); tap("Add Bush")
        val session = studio.workspace!!.session
        assertEquals("Bush", session.selected?.name)
        response = "30"; tap("Rotation"); tap("Opacity"); tap("Width"); tap("Height"); tap("Position X"); tap("Position Y")
        tap("Layer"); tap("Foreground"); tap("Role"); tap("Collectible")
        val bush = store.load().projects.first().scene.objects.last()
        assertEquals(Transform(30f, 30f, 30f, 30f, 30f), bush.transform)
        assertEquals(.3f, bush.sprite.opacity)
        assertEquals(Layer.FRONT, bush.layer)
        assertEquals(Role.PICKUP, bush.role)
        failWrites = true; tap("Delete object")
        assertEquals("Not enough space", studio.workspace!!.saveError)
        assertEquals(bush, store.load().projects.first().scene.objects.last())
        failWrites = false; tap("Save failed"); tap("Retry")
        assertNull(studio.workspace!!.saveError)
        assertFalse(bush in store.load().projects.first().scene.objects)
        tap("Undo"); assertEquals(bush, store.load().projects.first().scene.objects.last())
        tap("Redo"); tap("Back"); assertEquals(Page.HOME, studio.page)
    } }

    @Test fun dragThroughTheSurfaceAndReopen() = StudioHarness(1120, 630).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Zoom in"); tap("Fit scene"); tap("Move")
        val workspace = studio.workspace!!
        val start = workspace.viewport.camera.screen(workspace.session.selected!!.transform.bounds.center)
        studio.down(0, start.x, start.y)
        studio.move(0, start.x + 44, start.y - 40); draw()
        val preview = workspace.viewport.preview
        assertNotNull(preview)
        studio.up(0, start.x + 44, start.y - 40); draw()
        tap("Back"); tap("Open Forest Quest")
        assertEquals(preview, studio.workspace!!.session.selected)
    } }

    @Test fun manageScenesOnCompactPhone() = StudioHarness(640, 320).use { rig -> with(rig) {
        draw(); tap("Open Sky Islands"); tap("Manage scenes"); response = "Lobby"; tap("New scene")
        tap("Backdrop"); tap("City"); tap("Add object"); tap("Add Player")
        assertEquals(Backdrop.NEON, studio.project!!.scene.backdrop)
        assertEquals(2, store.load().projects.first().scenes.size)
        tap("Toggle inspector"); tap("Duplicate object"); tap("Delete object"); tap("Toggle hierarchy")
        tap("Manage scenes"); tap("Scene Level 1")
        assertEquals(Backdrop.SKIES, studio.project!!.scene.backdrop)
        tap("Manage scenes"); tap("Delete scene"); tap("Delete")
        assertEquals("Lobby", studio.project!!.scenes.single().name)
    } }
}
