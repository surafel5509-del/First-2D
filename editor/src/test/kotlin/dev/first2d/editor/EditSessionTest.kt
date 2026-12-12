package dev.first2d.editor

import dev.first2d.editor.scene.*
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.Camera2D
import dev.first2d.engine.scene.*
import dev.first2d.projects.*
import dev.first2d.runtime.*
import kotlin.test.*

class EditSessionTest {
    private val forest = Template.FOREST.create("Forest")
    private val saves = mutableListOf<Project>()
    private val session = EditSession(forest) { saves.add(it) }

    @Test fun oneDragIsOneUndoAndOneSave() = StudioHarness().use { rig ->
        rig.studio.prefs.snap = true
        val view = Viewport(session, rig.studio.prefs)
        val player = session.selected!!
        val start = player.transform.bounds.center
        val end = Point(207f, 253f)
        view.drag(start, end, Drag.MOVE)
        assertEquals(192f, view.preview!!.transform.x)
        assertTrue(saves.isEmpty())
        view.drag(start, end, Drag.CANCEL)
        assertEquals(player, session.selected)
        view.drag(start, end, Drag.MOVE); view.drag(start, end, Drag.DROP)
        assertEquals(1, saves.size)
        assertEquals(256f, session.selected!!.transform.y)
        session.undo(); assertEquals(player, session.selected)
        session.redo(); assertEquals(256f, session.selected!!.transform.y)
        session.undo(); session.remove(); assertFalse(session.canRedo)
    }

    @Test fun editsToASceneAndItsCopyAreIndependent() {
        session.addScene("Copy", true)
        session.select(session.scene.objects.last().id)
        session.remove()
        session.renameScene("Smaller")
        session.backdrop(Backdrop.SKIES)
        session.switch(forest.active)
        assertEquals(forest.scene, session.scene)
        session.removeScene(); session.removeScene()
        assertEquals(1, session.project.scenes.size)
        assertEquals("Smaller", session.scene.name)
        assertEquals(Backdrop.SKIES, session.scene.backdrop)
        session.undo(); assertEquals(forest.scene, session.scene)
    }

    @Test fun pickingRespectsRotationVisibilityAndOrder() {
        val obj = session.selected!!
        session.update(obj.copy(transform = Transform(96f, 256f, 90f, 10f, 90f)))
        assertEquals(obj.id, session.scene.pick(Point(96f, 224f))?.id)
        assertNull(session.scene.pick(Point(128f, 256f)))
        session.add(includedSprites.first(), Point(96f, 256f))
        assertEquals(Role.DECOR, session.selected!!.role)
        assertEquals(session.selected, session.scene.pick(Point(96f, 256f)))
        session.reorder(false); assertEquals(obj.id, session.scene.pick(Point(96f, 256f))?.id)
        session.update(session.selected!!.copy(layer = Layer.FRONT))
        assertEquals(session.selected, session.scene.pick(Point(96f, 256f)))
        session.update(session.selected!!.copy(visible = false))
        assertEquals(obj.id, session.scene.pick(Point(96f, 256f))?.id)
    }

    @Test fun transformGestures() = StudioHarness().use { rig ->
        val view = Viewport(session, rig.studio.prefs)
        val center = session.selected!!.transform.bounds.center
        view.tool = Tool.ROTATE
        view.drag(center + Point(32f, 0f), center + Point(0f, 32f), Drag.DROP)
        assertEquals(90f, session.selected!!.transform.rotation)
        view.tool = Tool.SCALE
        view.drag(center + Point(32f, 0f), center + Point(64f, 0f), Drag.DROP)
        assertEquals(128f, session.selected!!.transform.width)
        view.tool = Tool.PAN
        view.drag(center, center + Point(64f, 0f), Drag.DROP)
        assertEquals(STAGE.cx - 64f, view.camera.focus.x)
        assertEquals(2, saves.size)
    }

    @Test fun zoomKeepsWorldPointUnderFinger() {
        val camera = Camera2D(Box(40f, 56f, 730f, 475f))
        val pivot = Point(162f, 209f)
        val point = camera.world(pivot)
        camera.zoomAt(pivot, 2.5f)
        assertEquals(pivot.x, camera.screen(point).x, .001f)
        assertEquals(pivot.y, camera.screen(point).y, .001f)
        camera.zoomAt(pivot, 10f); assertEquals(8f, camera.zoom)
    }
}
