package dev.first2d.editor

import dev.first2d.editor.scene.EditSession
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.*
import dev.first2d.projects.*
import kotlin.test.*

class PrefabTest {
    @Test fun syncKeepsPlacementAndLocalChangesCanBeReverted() = StudioHarness(1120, 630).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Add object"); tap("Add Hazard"); tap("Prefab")
        response = "Scout"; tap("Save prefab"); tap("Close"); response = "120"; tap("Position X")
        tap("Manage scenes"); response = "Next"; tap("New scene"); tap("Add object"); tap("Prefabs"); tap("Place")
        response = "120"; tap("Components"); tap("Travel X"); tap("Fireflies"); tap("Apply")
        tap("Prefab"); tap("Apply to all")
        val project = store.load().projects.first()
        val instances = project.scenes.flatMap { it.objects }.filter { it.prefabId != null }
        assertEquals(2, instances.size)
        assertEquals(listOf(120f, 480f), instances.map { it.transform.x })
        assertNotEquals(instances.first().id, instances.last().id)
        assertTrue(instances.all { it.components.dx == 120 })
        tap("Undo"); assertEquals(0, studio.project!!.scenes.first().objects.last().components.dx)
        tap("Prefab"); tap("Revert"); assertEquals(0, studio.workspace!!.session.selected!!.components.dx)
        tap("Assets"); tap("Prefabs"); tap("Delete Scout prefab"); tap("Close")
        assertTrue(studio.project!!.scenes.flatMap { it.objects }.none { it.prefabId != null })
        tap("Undo"); assertEquals(1, studio.project!!.prefabs.size)
    } }

    @Test fun cannotPublishASecondPlayerOrLoseReferencedArt() {
        val image = ImageAsset("Art", 64, 64)
        val state = EditSession(Template.FOREST.create("Example").copy(images = listOf(image))) {}
        state.add(SpriteItem(image.id, image.name, 64f, 64f), Point(200f, 200f)); state.makePrefab("Art")
        val recipe = state.project.prefabs.single()
        state.remove(); assertFails { state.removeImage(image) }
        state.placePrefab(recipe, Point(400f, 400f)); state.placePrefab(recipe, Point(500f, 400f))
        state.role(Role.PLAYER)
        val before = state.project
        assertFails { state.publish(recipe) }; assertEquals(before, state.project)
        state.detach(); assertNull(state.selected!!.prefabId)
    }
}
