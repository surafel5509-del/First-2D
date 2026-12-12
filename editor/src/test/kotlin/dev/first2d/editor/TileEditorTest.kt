package dev.first2d.editor

import dev.first2d.engine.core.Point
import dev.first2d.engine.tile.*
import kotlin.test.*

class TileEditorTest {
    @Test fun singleDragInterpolatesAndIsOneSavedUndoStep() = StudioHarness(1120, 630).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Tiles"); tap("Paint Timber")
        val workspace = studio.workspace!!
        val camera = workspace.viewport.camera
        val a = camera.screen(Point(17f, 111f)); val b = camera.screen(Point(624f, 111f))
        studio.down(0, a.x, a.y); studio.move(0, b.x, b.y); draw()
        assertEquals(20, workspace.brush.displayed.count)
        assertEquals(0, workspace.session.scene.tiles.count)
        studio.up(0, b.x, b.y); draw()
        val map = store.load().projects.first().scene.tiles
        assertEquals(20, map.count); assertEquals(Collision.LEDGE, map[Cell(16, 3)]?.collision)
        tap("Undo"); assertEquals(0, workspace.session.scene.tiles.count)
        tap("Redo"); tap("Done"); tap("Back"); tap("Open Forest Quest")
        assertEquals(map, studio.project!!.scene.tiles)
    } }

    @Test fun brushRectangleCancelEraseAndImportedTileUsage() = StudioHarness(640, 320).use { rig -> with(rig) {
        draw(); tap("New project"); tap("Create project"); tap("Assets"); tap("Import image"); tap("Close")
        tap("Tiles"); tap("Paint Local image"); tap("Solid"); tap("Fill rectangle")
        val workspace = studio.workspace!!
        val camera = workspace.viewport.camera
        fun stroke(cancel: Boolean) {
            val a = camera.screen(Point(70f, 70f)); val b = camera.screen(Point(184f, 144f))
            studio.down(1, a.x * .78f, a.y * .78f); studio.move(1, b.x * .78f, b.y * .78f)
            if (cancel) studio.cancel() else studio.up(1, b.x * .78f, b.y * .78f)
            draw()
        }
        stroke(true); assertEquals(0, workspace.brush.displayed.count)
        stroke(false); assertEquals(12, workspace.session.scene.tiles.count)
        assertEquals(Collision.LEDGE, workspace.session.scene.tiles[Cell(4, 3)]!!.collision)
        val key = studio.project!!.images.single().id
        assertTrue(studio.project!!.usesImage(key))
        tap("Erase"); stroke(false); assertEquals(8, workspace.session.scene.tiles.count)
        tap("Done"); tap("Assets"); tap("Remove Local image")
        assertEquals(Sheet.ASSETS, workspace.sheet)
    } }
}
