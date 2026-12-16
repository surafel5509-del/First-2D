package dev.first2d.editor

import dev.first2d.editor.scene.EditSession
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import dev.first2d.projects.Project
import dev.first2d.projects.ProjectJson
import kotlin.test.*

class EngineEditorTest {

    @Test
    fun parentZIndexAndTagsPersistAndDetachOnParentDelete() {
        val parent = GameObject("Ship", Transform(200f, 200f, 80f, 60f), Sprite("pilot"), Role.PLAYER)
        val child = GameObject("Shield", Transform(200f, 200f, 96f, 96f), Sprite("gem"), Role.DECOR,
            parentId = parent.id, zIndex = 7, tags = listOf("aura", "fx"))
        val scene = Scene("Orbital", objects = listOf(parent, child))
        val project = Project("Space Test", listOf(scene))

        val encoded = ProjectJson.encode(project)
        val decoded = ProjectJson.decode(encoded)
        val loadedChild = decoded.scene.objects.first { it.name == "Shield" }
        assertEquals(parent.id, loadedChild.parentId)
        assertEquals(7, loadedChild.zIndex)
        assertEquals(listOf("aura", "fx"), loadedChild.tags)

        // Draw order respects zIndex inside same layer
        val backObj = GameObject("Star", Transform(50f, 50f, 16f, 16f), Sprite("gem"), Role.DECOR, zIndex = -5)
        val withBack = decoded.scene.copy(objects = decoded.scene.objects + backObj)
        val order = withBack.drawOrder()
        assertEquals("Star", order.first().name)
        assertEquals("Shield", order.last().name)

        // Deleting parent detaches children cleanly with full Undo/Redo
        val session = EditSession(decoded) {}
        session.select(parent.id)
        session.remove()
        assertNull(session.scene.objects.first { it.name == "Shield" }.parentId)
        session.undo()
        assertEquals(parent.id, session.scene.objects.first { it.name == "Shield" }.parentId)
    }

    @Test
    fun consoleAndParentSheetsRenderWithoutErrors() {
        StudioHarness(1120, 630).use { harness ->
            harness.studio.editShowcase()
            val ws = harness.studio.workspace!!
            ws.sheet = Sheet.CONSOLE
            harness.draw()
            ws.sheet = Sheet.PARENT
            harness.draw()
            harness.studio.back()
        }
    }
}
